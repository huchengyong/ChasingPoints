package cn.dianzaozao.zhuifen.features.settings

import cn.dianzaozao.zhuifen.core.config.AppFlags
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.serialization.Serializable

/**
 * 通知管理页偏好读取与保存，1:1 复刻 `iOS/iOS/Features/Settings/NotificationPreferencesModel.swift`。
 * 合规模式下隐藏「新关注提醒」（`FOLLOW`），但保存接口仍完整提交五个字段。
 */
class NotificationPreferencesModel(
    private val session: SessionStore,
    val showFollowPreference: Boolean = AppFlags.canShowSocialPublishing,
) {
    enum class Phase {
        IDLE,
        LOADING,
        READY,
        FAILED,
    }

    enum class Preference(
        val title: String,
        val key: String,
    ) {
        MATCH_RESULT("对局结果提醒", "match_result_enabled"),
        FRIEND_REQUEST("好友申请提醒", "friend_request_enabled"),
        CHALLENGE("约球提醒", "challenge_enabled"),
        TOURNAMENT("赛事报名提醒", "tournament_enabled"),
        FOLLOW("新关注提醒", "follow_enabled"),
    }

    data class Preferences(
        val matchResult: Boolean = true,
        val friendRequest: Boolean = true,
        val challenge: Boolean = true,
        val tournament: Boolean = true,
        val follow: Boolean = true,
    ) {
        fun valueFor(preference: Preference): Boolean = when (preference) {
            Preference.MATCH_RESULT -> matchResult
            Preference.FRIEND_REQUEST -> friendRequest
            Preference.CHALLENGE -> challenge
            Preference.TOURNAMENT -> tournament
            Preference.FOLLOW -> follow
        }

        fun with(preference: Preference, value: Boolean): Preferences = when (preference) {
            Preference.MATCH_RESULT -> copy(matchResult = value)
            Preference.FRIEND_REQUEST -> copy(friendRequest = value)
            Preference.CHALLENGE -> copy(challenge = value)
            Preference.TOURNAMENT -> copy(tournament = value)
            Preference.FOLLOW -> copy(follow = value)
        }
    }

    data class State(
        val phase: Phase = Phase.IDLE,
        val preferences: Preferences = Preferences(),
        val errorMessage: String? = null,
        val failure: LoadFailure? = null,
        val isSaving: Boolean = false,
    )

    private val lock = Any()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val phase: Phase
        get() = _state.value.phase

    val preferences: Preferences
        get() = _state.value.preferences

    val errorMessage: String?
        get() = _state.value.errorMessage

    val failure: LoadFailure?
        get() = _state.value.failure

    val isSaving: Boolean
        get() = _state.value.isSaving

    val visiblePreferences: List<Preference>
        get() = Preference.entries.filter { it != Preference.FOLLOW || showFollowPreference }

    suspend fun load() {
        val identity = synchronized(lock) {
            if (_state.value.phase == Phase.LOADING) return
            val id = session.currentIdentity
            if (id == null) {
                resetLocked()
                return
            }
            _state.value = _state.value.copy(
                phase = Phase.LOADING,
                errorMessage = null,
                failure = null,
            )
            id
        }

        try {
            val response: NotificationPreferencesResponse =
                session.authorizedRequest("/api/notification/preferences")
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                if (response.success == false) {
                    throw ApiError(
                        message = response.message ?: "加载通知偏好失败",
                        kind = ApiError.Kind.BUSINESS,
                    )
                }
                _state.value = _state.value.copy(
                    phase = Phase.READY,
                    preferences = response.toPreferences(),
                    errorMessage = null,
                    failure = null,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                val loadFailure = LoadFailure(error)
                _state.value = _state.value.copy(
                    phase = Phase.FAILED,
                    failure = loadFailure,
                    errorMessage = loadFailure.feedback(resource = "通知偏好").description,
                )
            }
        }
    }

    suspend fun retry() {
        load()
    }

    suspend fun identityChanged() {
        synchronized(lock) {
            resetLocked()
        }
        if (session.currentIdentity != null) {
            load()
        }
    }

    /** 保存整份偏好；失败回滚到保存前的值并返回 Toast 文案。 */
    suspend fun toggle(preference: Preference, value: Boolean): String? {
        val (identity, previous, updated) = synchronized(lock) {
            val current = _state.value
            if (current.isSaving || current.phase != Phase.READY) return null
            val id = session.currentIdentity ?: return null
            val prev = current.preferences
            val next = prev.with(preference, value)
            _state.value = current.copy(
                preferences = next,
                isSaving = true,
            )
            Triple(id, prev, next)
        }

        return try {
            val response: NotificationPreferencesResponse = session.authorizedPost(
                path = "/api/notification/preferences",
                body = NotificationPreferencesPayload(
                    matchResultEnabled = updated.matchResult,
                    friendRequestEnabled = updated.friendRequest,
                    challengeEnabled = updated.challenge,
                    tournamentEnabled = updated.tournament,
                    followEnabled = updated.follow,
                ),
            )
            synchronized(lock) {
                if (session.currentIdentity != identity) return null
                if (response.success == false) {
                    throw ApiError(
                        message = response.message ?: "保存失败，请重试",
                        kind = ApiError.Kind.BUSINESS,
                    )
                }
                _state.value = _state.value.copy(
                    preferences = response.toPreferences(),
                    isSaving = false,
                )
                null
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(lock) {
                    if (session.currentIdentity == identity) {
                        _state.value = _state.value.copy(
                            preferences = previous,
                            isSaving = false,
                        )
                    }
                }
                throw error
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return null
                _state.value = _state.value.copy(
                    preferences = previous,
                    isSaving = false,
                )
                "保存失败，请重试"
            }
        }
    }

    private fun resetLocked() {
        _state.value = State()
    }

    @Serializable
    private data class NotificationPreferencesPayload(
        val matchResultEnabled: Boolean,
        val friendRequestEnabled: Boolean,
        val challengeEnabled: Boolean,
        val tournamentEnabled: Boolean,
        val followEnabled: Boolean,
    )

    @Serializable
    private data class NotificationPreferencesResponse(
        val success: Boolean? = null,
        val message: String? = null,
        val matchResultEnabled: Boolean = true,
        val friendRequestEnabled: Boolean = true,
        val challengeEnabled: Boolean = true,
        val tournamentEnabled: Boolean = true,
        val followEnabled: Boolean = true,
    ) {
        fun toPreferences(): Preferences = Preferences(
            matchResult = matchResultEnabled,
            friendRequest = friendRequestEnabled,
            challenge = challengeEnabled,
            tournament = tournamentEnabled,
            follow = followEnabled,
        )
    }
}
