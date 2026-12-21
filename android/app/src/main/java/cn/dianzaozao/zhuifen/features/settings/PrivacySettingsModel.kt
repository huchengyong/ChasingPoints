package cn.dianzaozao.zhuifen.features.settings

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.serialization.Serializable

/**
 * 设置页隐私开关的读取与保存，1:1 复刻 `iOS/iOS/Features/Settings/PrivacySettingsModel.swift`。
 *
 * - `hideMatchRecord` 乐观更新，失败时回滚。
 * - `friendsOnlyChallenges` 不乐观更新，以服务端返回值准。
 * - 每次提交仅携带修改的单个字段；退出或切号后迟到响应一律丢弃。
 */
class PrivacySettingsModel(
    private val session: SessionStore,
) {
    enum class Phase {
        IDLE,
        LOADING,
        READY,
        FAILED,
    }

    data class State(
        val phase: Phase = Phase.IDLE,
        val hideMatchRecord: Boolean = false,
        val friendsOnlyChallenges: Boolean = false,
        val isSavingHideMatch: Boolean = false,
        val isSavingFriendsOnly: Boolean = false,
    )

    private val lock = Any()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val phase: Phase
        get() = _state.value.phase

    val hideMatchRecord: Boolean
        get() = _state.value.hideMatchRecord

    val friendsOnlyChallenges: Boolean
        get() = _state.value.friendsOnlyChallenges

    val isSavingHideMatch: Boolean
        get() = _state.value.isSavingHideMatch

    val isSavingFriendsOnly: Boolean
        get() = _state.value.isSavingFriendsOnly

    suspend fun load(force: Boolean = false) {
        val identity = synchronized(lock) {
            val current = _state.value
            if (current.phase == Phase.LOADING) return
            if (!force && current.phase == Phase.READY) return
            val id = session.currentIdentity
            if (id == null) {
                resetLocked()
                return
            }
            _state.value = current.copy(phase = Phase.LOADING)
            id
        }

        try {
            val response: PrivacyResponse = session.authorizedRequest("/api/user/privacy")
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                if (response.success == false) {
                    throw ApiError(message = "读取隐私设置失败", kind = ApiError.Kind.BUSINESS)
                }
                _state.value = _state.value.copy(
                    phase = Phase.READY,
                    hideMatchRecord = response.hideMatchRecord,
                    friendsOnlyChallenges = response.friendsOnlyChallenges,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                _state.value = _state.value.copy(phase = Phase.FAILED)
            }
        }
    }

    /** 退出、切号或会话失效后清空旧状态；新身份登录后重新读取。 */
    suspend fun identityChanged() {
        synchronized(lock) {
            resetLocked()
        }
        if (session.currentIdentity != null) {
            load(force = true)
        }
    }

    suspend fun toggleHideMatch(): String? {
        val (identity, previousValue, nextValue) = synchronized(lock) {
            val current = _state.value
            if (current.isSavingHideMatch) return null
            if (current.phase != Phase.READY) {
                null
            } else {
                val id = session.currentIdentity ?: return null
                val prev = current.hideMatchRecord
                val next = !prev
                _state.value = current.copy(
                    hideMatchRecord = next,
                    isSavingHideMatch = true,
                )
                Triple(id, prev, next)
            }
        } ?: run {
            load(force = true)
            return null
        }

        return try {
            val response: UpdatePrivacyResponse = session.authorizedPost(
                path = "/api/user/privacy",
                body = UpdatePrivacyRequest(hideMatchRecord = nextValue, friendsOnlyChallenges = null),
            )
            synchronized(lock) {
                if (session.currentIdentity != identity) return null
                if (!response.success) {
                    throw ApiError(
                        message = response.message ?: "更新失败",
                        kind = ApiError.Kind.BUSINESS,
                    )
                }
                _state.value = _state.value.copy(
                    hideMatchRecord = response.hideMatchRecord,
                    isSavingHideMatch = false,
                )
                if (response.hideMatchRecord) "已隐藏战绩" else "已公开战绩"
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(lock) {
                    if (session.currentIdentity == identity) {
                        _state.value = _state.value.copy(
                            hideMatchRecord = previousValue,
                            isSavingHideMatch = false,
                        )
                    }
                }
                throw error
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return null
                _state.value = _state.value.copy(
                    hideMatchRecord = previousValue,
                    isSavingHideMatch = false,
                )
                errorMessage(error, fallback = "更新失败")
            }
        }
    }

    suspend fun toggleFriendsOnlyChallenges(): String? {
        val (identity, nextValue) = synchronized(lock) {
            val current = _state.value
            if (current.isSavingFriendsOnly) return null
            if (current.phase != Phase.READY) {
                null
            } else {
                val id = session.currentIdentity ?: return null
                _state.value = current.copy(isSavingFriendsOnly = true)
                id to !current.friendsOnlyChallenges
            }
        } ?: run {
            load(force = true)
            return null
        }

        return try {
            val response: UpdatePrivacyResponse = session.authorizedPost(
                path = "/api/user/privacy",
                body = UpdatePrivacyRequest(hideMatchRecord = null, friendsOnlyChallenges = nextValue),
            )
            synchronized(lock) {
                if (session.currentIdentity != identity) return null
                if (!response.success) {
                    throw ApiError(
                        message = response.message ?: "保存失败，请重试",
                        kind = ApiError.Kind.BUSINESS,
                    )
                }
                _state.value = _state.value.copy(
                    friendsOnlyChallenges = response.friendsOnlyChallenges,
                    isSavingFriendsOnly = false,
                )
                if (response.friendsOnlyChallenges) "已开启仅好友约球" else "已允许非好友约球"
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(lock) {
                    if (session.currentIdentity == identity) {
                        _state.value = _state.value.copy(isSavingFriendsOnly = false)
                    }
                }
                throw error
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return null
                _state.value = _state.value.copy(isSavingFriendsOnly = false)
                "保存失败，请重试"
            }
        }
    }

    private fun resetLocked() {
        _state.value = State()
    }

    private fun errorMessage(error: Throwable, fallback: String): String {
        val text = error.message?.trim().orEmpty()
        return text.ifEmpty { fallback }
    }

    @Serializable
    private data class PrivacyResponse(
        val success: Boolean? = null,
        val hideMatchRecord: Boolean = false,
        val friendsOnlyChallenges: Boolean = false,
    )

    @Serializable
    private data class UpdatePrivacyRequest(
        val hideMatchRecord: Boolean? = null,
        val friendsOnlyChallenges: Boolean? = null,
    )

    @Serializable
    private data class UpdatePrivacyResponse(
        val success: Boolean = false,
        val message: String? = null,
        val hideMatchRecord: Boolean = false,
        val friendsOnlyChallenges: Boolean = false,
    )
}
