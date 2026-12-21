package cn.dianzaozao.zhuifen.core.state

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 单个资源的读取状态，结果绑定发起时的身份。
 *
 * - 只采纳最新一次请求的结果；退出或切号后，在途结果一律丢弃。
 * - 不做跨页面缓存，由调用方决定实例的生命周期。
 */
class ResourceLoader<T>(
    private val session: SessionStore,
    private val access: Access = Access.SIGNED_IN,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val load: suspend () -> T,
) {
    enum class Access {
        /** 必须登录：没有身份时不请求。 */
        SIGNED_IN,

        /** 访客可读：没有身份也请求。 */
        ANYONE,
    }

    sealed interface Phase<out T> {
        data object Idle : Phase<Nothing>
        data object Loading : Phase<Nothing>
        data class Loaded<out T>(val value: T) : Phase<T>
        data class Failed(val message: String) : Phase<Nothing>
    }

    data class State<out T>(
        val phase: Phase<T> = Phase.Idle,
        val isRefreshing: Boolean = false,
        /** 已有数据时刷新失败的提示；数据保持不变。 */
        val refreshError: String? = null,
        /** 首次加载失败的分类提示；开始新读取、读取成功或身份变化时清空。 */
        val failure: LoadFailure? = null,
    ) {
        val value: T?
            get() = (phase as? Phase.Loaded)?.value

        val isLoading: Boolean
            get() = phase is Phase.Loading

        val failureMessage: String?
            get() = (phase as? Phase.Failed)?.message
    }

    private val stateLock = Any()

    private val _state = MutableStateFlow<State<T>>(State())
    val state: StateFlow<State<T>> = _state.asStateFlow()

    val value: T?
        get() = _state.value.value

    val isLoading: Boolean
        get() = _state.value.isLoading

    val failureMessage: String?
        get() = _state.value.failureMessage

    private var owner: SessionIdentity? = null
    private var requestToken: Int = 0
    /** 写操作成功后置位，下次出现时以刷新方式重读。 */
    private var isStale: Boolean = false
    /** 最近一次成功采纳结果的时刻，供按时间判断新鲜度使用。 */
    private var lastLoadedAtMs: Long? = null
    /** 同步感知调用方协程取消，避免页面重启时撞上尚未回落 Idle 的 Loading 窗口。 */
    private var activeFirstLoadJob: Job? = null
    private var activeRefreshJob: Job? = null

    /** 身份变化时作废在途请求并清空状态；相同身份不做任何事。 */
    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    /** 传 `maxAgeMs` 时，已加载的数据超过该时长也会以刷新方式重读（旧数据保留到新结果返回）。 */
    suspend fun loadIfNeeded(maxAgeMs: Long? = null) {
        val isFirstLoad: Boolean = synchronized(stateLock) {
            syncIdentityLocked()
            if (!canRequestLocked()) return
            when (_state.value.phase) {
                is Phase.Idle -> true
                is Phase.Loading -> {
                    if (activeFirstLoadJob?.isCancelled == true) true else return
                }
                is Phase.Loaded -> {
                    if (isStale || isExpiredLocked(maxAgeMs)) false else return
                }
                is Phase.Failed -> return
            }
        }
        fetch(isFirstLoad = isFirstLoad)
    }

    suspend fun refresh() {
        val isFirstLoad: Boolean = synchronized(stateLock) {
            syncIdentityLocked()
            if (!canRequestLocked()) return
            if (_state.value.isRefreshing && activeRefreshJob?.isCancelled != true) return
            _state.value.phase !is Phase.Loaded
        }
        fetch(isFirstLoad = isFirstLoad)
    }

    suspend fun retry() {
        val shouldFirstLoad: Boolean = synchronized(stateLock) {
            syncIdentityLocked()
            if (!canRequestLocked()) return
            _state.value.phase is Phase.Failed
        }
        if (shouldFirstLoad) {
            fetch(isFirstLoad = true)
        } else {
            refresh()
        }
    }

    /** 仅做过期标记（写操作成功后由调用方调用），不发请求。 */
    fun invalidate() {
        synchronized(stateLock) {
            isStale = true
        }
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        _state.value = State()
        isStale = false
        lastLoadedAtMs = null
        activeFirstLoadJob = null
        activeRefreshJob = null
    }

    private fun canRequestLocked(): Boolean = access == Access.ANYONE || owner != null

    /** 未传 `maxAgeMs` 或还没有成功记录时都不算过期。 */
    private fun isExpiredLocked(maxAgeMs: Long?): Boolean {
        val maxAge = maxAgeMs ?: return false
        val loadedAt = lastLoadedAtMs ?: return false
        return nowMs() - loadedAt > maxAge
    }

    private suspend fun fetch(isFirstLoad: Boolean) {
        val currentJob = coroutineContext[Job]
        val (token, requestOwner) = synchronized(stateLock) {
            requestToken += 1
            val nextToken = requestToken
            val currentOwner = session.currentIdentity
            if (isFirstLoad) {
                activeFirstLoadJob = currentJob
                _state.value = _state.value.copy(
                    phase = Phase.Loading,
                    failure = null,
                )
            } else {
                activeRefreshJob = currentJob
                _state.value = _state.value.copy(
                    isRefreshing = true,
                    failure = null,
                )
            }
            nextToken to currentOwner
        }

        try {
            val loadedValue = load()
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != requestOwner) return
                if (isFirstLoad) activeFirstLoadJob = null else activeRefreshJob = null
                _state.value = State(
                    phase = Phase.Loaded(loadedValue),
                    isRefreshing = false,
                    refreshError = null,
                    failure = null,
                )
                lastLoadedAtMs = nowMs()
                // 只有刷新成功才算补上过期数据；失败或取消时保留标记，下次出现继续重读。
                isStale = false
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (token == requestToken && session.currentIdentity == requestOwner) {
                    if (isFirstLoad) activeFirstLoadJob = null else activeRefreshJob = null
                    if (isCancellation(error)) {
                        _state.value = _state.value.copy(
                            phase = if (isFirstLoad) Phase.Idle else _state.value.phase,
                            isRefreshing = false,
                        )
                    } else {
                        val message = error.message.orEmpty()
                        _state.value = if (isFirstLoad) {
                            _state.value.copy(
                                phase = Phase.Failed(message),
                                isRefreshing = false,
                                failure = LoadFailure(error),
                            )
                        } else {
                            _state.value.copy(
                                isRefreshing = false,
                                refreshError = message,
                            )
                        }
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }
}
