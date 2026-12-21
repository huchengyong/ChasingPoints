package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.domain.GearDefaultInfo
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearMineResponse
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 本人装备的用户级缓存与跨页交接，对应小程序 `utils/gear-cache.js` + `store/gear.js` 与 iOS `GearStore.swift`。
 * 只缓存本人装备；好友装备每次回源，不进这里。
 */
class GearStore(
    private val session: SessionStore,
    private val api: GearApi = GearApi(session),
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private data class InFlightLoad(
        val version: Int,
        val token: Int,
        val identity: SessionIdentity,
        val deferred: CompletableDeferred<GearMineResponse?>,
    )

    private data class PendingPick(
        val token: String,
        val handler: (GearProductInfo?) -> Unit,
    )

    private val lock = Any()

    private val _data = MutableStateFlow<GearMineResponse?>(null)
    val data: StateFlow<GearMineResponse?> = _data.asStateFlow()

    /** 刚登记成功的装备，供详情页显示一次「已添加」提示。 */
    private val _justAddedItemId = MutableStateFlow<Long?>(null)
    val justAddedItemId: StateFlow<Long?> = _justAddedItemId.asStateFlow()

    private var owner: SessionIdentity? = null
    private var fetchedAtMs: Long? = null
    /** 每次失效 +1；缓存只在「版本一致且未过期」时复用。 */
    private var version: Int = 0
    private var dataVersion: Int = -1
    private var inFlight: InFlightLoad? = null
    private var inFlightToken: Int = 0
    private var pendingPick: PendingPick? = null

    // MARK: - 身份

    /** 退出、切号或认证代次变化时整体清空；返回当前身份。 */
    fun syncIdentity(): SessionIdentity? = synchronized(lock) {
        syncIdentityLocked()
    }

    fun isCurrent(identity: SessionIdentity): Boolean = syncIdentity() == identity

    /** 读取已有缓存而不触发请求；身份不一致时返回 null。 */
    fun peek(): GearMineResponse? = synchronized(lock) {
        if (syncIdentityLocked() == null) return@synchronized null
        _data.value
    }

    // MARK: - 读取

    /** force 跳过 TTL；并发读取共用同一个请求。返回 null 表示读取期间身份已变化。 */
    suspend fun load(force: Boolean = false): GearMineResponse? {
        val action = synchronized(lock) {
            val identity = syncIdentityLocked() ?: return@synchronized LoadAction.SignedOut

            val cached = _data.value
            val cachedAt = fetchedAtMs
            if (!force && cached != null && dataVersion == version && cachedAt != null &&
                nowMs() - cachedAt < TTL_MS
            ) {
                return@synchronized LoadAction.Cached(cached)
            }

            val existing = inFlight
            if (!force && existing != null && existing.version == version && existing.identity == identity) {
                return@synchronized LoadAction.Join(existing.deferred, identity)
            }

            val startVersion = version
            inFlightToken += 1
            val token = inFlightToken
            val deferred = CompletableDeferred<GearMineResponse?>()
            val nextFlight = InFlightLoad(
                version = startVersion,
                token = token,
                identity = identity,
                deferred = deferred,
            )
            inFlight = nextFlight
            LoadAction.Start(nextFlight)
        }

        return when (action) {
            LoadAction.SignedOut -> null
            is LoadAction.Cached -> action.response
            is LoadAction.Join -> {
                try {
                    val result = action.deferred.await()
                    if (isCurrent(action.identity)) result else null
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    if (!isCurrent(action.identity)) return null
                    throw error
                }
            }
            is LoadAction.Start -> executeLoad(action.flight)
        }
    }

    /** 静默按需刷新（供宿主或外层不关心异常详情时调用）。 */
    suspend fun refreshIfNeeded(): GearMineResponse? = try {
        load(force = false)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Throwable) {
        peek()
    }

    /** 请求进行中失效：旧响应既不写缓存，也不当作最新结果。 */
    fun invalidate() {
        synchronized(lock) {
            version += 1
        }
    }

    fun markDirty() {
        invalidate()
    }

    // MARK: - 写操作后的本地更新

    fun applyCreated(item: GearItemInfo) {
        synchronized(lock) {
            val current = _data.value ?: return
            val nextItems = current.items.filterNot { it.id == item.id } + item
            _data.value = current.copy(items = nextItems)
        }
    }

    fun applyUpdated(item: GearItemInfo) {
        synchronized(lock) {
            val current = _data.value ?: return
            val index = current.items.indexOfFirst { it.id == item.id }
            if (index < 0) return
            val nextItems = current.items.toMutableList().apply { this[index] = item }
            // 退役会由服务端取消主力设置，本地同步去掉。
            val nextDefaults = if (item.status != GearItemStatus.ACTIVE.rawValue) {
                current.defaults.filterNot { it.itemId == item.id }
            } else {
                current.defaults
            }
            _data.value = current.copy(items = nextItems, defaults = nextDefaults)
        }
    }

    fun applyDeleted(itemId: Long) {
        synchronized(lock) {
            val current = _data.value ?: return
            _data.value = current.copy(
                items = current.items.filterNot { it.id == itemId },
                defaults = current.defaults.filterNot { it.itemId == itemId },
            )
        }
    }

    fun applyDefault(gameType: Int, slot: GearSlot, itemId: Long) {
        synchronized(lock) {
            val current = _data.value ?: return
            val filtered = current.defaults.filterNot { it.gameType == gameType && it.slot == slot.rawValue }
            val nextDefaults = if (itemId != 0L && current.items.any { it.id == itemId }) {
                filtered + GearDefaultInfo(gameType = gameType, slot = slot.rawValue, itemId = itemId)
            } else {
                filtered
            }
            _data.value = current.copy(defaults = nextDefaults)
        }
    }

    // MARK: - 刚添加的交接

    fun markJustAdded(itemId: Long) {
        synchronized(lock) {
            _justAddedItemId.value = itemId
        }
    }

    fun consumeJustAdded(itemId: Long): Boolean = synchronized(lock) {
        if (_justAddedItemId.value != itemId) return@synchronized false
        _justAddedItemId.value = null
        true
    }

    // MARK: - 皮头 / 巧克选择交接

    fun beginPick(token: String, handler: (GearProductInfo?) -> Unit) {
        synchronized(lock) {
            pendingPick = PendingPick(token = token, handler = handler)
        }
    }

    fun finishPick(token: String, product: GearProductInfo?) {
        val pick = synchronized(lock) {
            val current = pendingPick
            if (current == null || current.token != token) return
            pendingPick = null
            current
        }
        pick.handler(product)
    }

    fun cancelPick(token: String) {
        synchronized(lock) {
            if (pendingPick?.token == token) {
                pendingPick = null
            }
        }
    }

    /** 供测试与快照预填当前身份下的缓存数据。 */
    fun seedForPreview(response: GearMineResponse, justAddedId: Long? = null) {
        synchronized(lock) {
            owner = session.currentIdentity
            _data.value = response
            dataVersion = version
            fetchedAtMs = nowMs()
            _justAddedItemId.value = justAddedId
        }
    }

    private suspend fun executeLoad(flight: InFlightLoad): GearMineResponse? {
        try {
            val response = api.mine()
            val delivered = synchronized(lock) {
                if (inFlight?.token == flight.token) {
                    inFlight = null
                }
                if (syncIdentityLocked() != flight.identity) {
                    null
                } else if (version == flight.version) {
                    _data.value = response
                    dataVersion = flight.version
                    fetchedAtMs = nowMs()
                    response
                } else {
                    // 请求期间已有更新的读取：旧响应不写缓存；若新读取已落缓存，返回它，避免旧数据盖回去。
                    _data.value ?: response
                }
            }
            flight.deferred.complete(delivered)
            return delivered
        } catch (error: Throwable) {
            val stillCurrent = synchronized(lock) {
                if (inFlight?.token == flight.token) {
                    inFlight = null
                }
                syncIdentityLocked() == flight.identity
            }
            if (!stillCurrent) {
                // 退登会作废代次并让在途请求抛错：身份已变化的迟到失败同样丢弃。
                flight.deferred.complete(null)
                return null
            }
            flight.deferred.completeExceptionally(error)
            throw error
        }
    }

    private fun syncIdentityLocked(): SessionIdentity? {
        val current = session.currentIdentity
        if (current == owner) return current
        owner = current
        resetLocked()
        return current
    }

    private fun resetLocked() {
        _data.value = null
        dataVersion = -1
        fetchedAtMs = null
        version = 0
        inFlight = null
        inFlightToken += 1
        pendingPick = null
        _justAddedItemId.value = null
    }

    private sealed interface LoadAction {
        data object SignedOut : LoadAction
        data class Cached(val response: GearMineResponse) : LoadAction
        data class Join(
            val deferred: CompletableDeferred<GearMineResponse?>,
            val identity: SessionIdentity,
        ) : LoadAction
        data class Start(val flight: InFlightLoad) : LoadAction
    }

    companion object {
        const val TTL_MS: Long = 60_000L
    }
}
