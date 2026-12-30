package cn.dianzaozao.zhuifen.features.achievement

import androidx.compose.ui.graphics.vector.ImageVector
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 成就详情页面快照状态，1:1 对齐 iOS `AchievementDetailModel.swift`。 */
data class AchievementDetailUiState(
    val achievement: AchievementDef? = null,
    val isLoading: Boolean = false,
    val failure: LoadFailure? = null,
) {
    val hasLoaded: Boolean
        get() = achievement != null

    val isInitialLoading: Boolean
        get() = isLoading && achievement == null

    val failureFeedback: LoadFailure.Feedback?
        get() = failure?.feedback(resource = "成就详情")

    /** 权限与不存在不重试，直接返回上一页（对应小程序 `detail.vue` 的错误动作）。 */
    val dismissesOnError: Boolean
        get() {
            val category = failure?.category ?: return false
            return category == LoadFailure.Category.PERMISSION ||
                category == LoadFailure.Category.NOT_FOUND
        }

    val progressPercent: Int
        get() {
            val item = achievement ?: return 0
            return AchievementPageRules.detailProgressPercent(
                progress = item.progress,
                threshold = item.threshold,
                unlocked = item.unlocked,
            )
        }

    val progressText: String
        get() {
            val item = achievement ?: return "0 / 0"
            return "${max(0, item.progress)} / ${max(0, item.threshold)}"
        }

    val categoryLabel: String
        get() = AchievementPageRules.categoryLabel(achievement?.category)

    val gameTypeLabel: String
        get() = AchievementPageRules.gameTypeLabel(achievement?.gameType ?: 0)

    val categoryIcon: ImageVector
        get() = AchievementPageRules.categoryIcon(achievement?.category)
}

/** 成就详情：一次直读，只采纳最新请求，结果绑定发起时的身份。 */
class AchievementDetailModel(
    private val session: SessionStore,
    val achievementId: Long,
    private val skipPreloadedErrorAutoLoad: Boolean = false,
) {
    private val api = AchievementApi(session)
    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0

    private val _state = MutableStateFlow(AchievementDetailUiState())
    val state: StateFlow<AchievementDetailUiState> = _state.asStateFlow()

    val achievement: AchievementDef? get() = _state.value.achievement
    val isLoading: Boolean get() = _state.value.isLoading
    val failure: LoadFailure? get() = _state.value.failure

    val hasLoaded: Boolean get() = _state.value.hasLoaded
    val isInitialLoading: Boolean get() = _state.value.isInitialLoading
    val isInitialError: Boolean
        get() = _state.value.let { it.achievement == null && it.failure != null && !it.isLoading && session.currentIdentity != null }
    val failureFeedback: LoadFailure.Feedback? get() = _state.value.failureFeedback
    val dismissesOnError: Boolean get() = _state.value.dismissesOnError
    val progressPercent: Int get() = _state.value.progressPercent
    val progressText: String get() = _state.value.progressText
    val categoryLabel: String get() = _state.value.categoryLabel
    val gameTypeLabel: String get() = _state.value.gameTypeLabel
    val categoryIcon: ImageVector get() = _state.value.categoryIcon

    suspend fun loadIfNeeded() {
        syncIdentity()
        val current = _state.value
        if (skipPreloadedErrorAutoLoad && current.failure != null && current.achievement == null) return
        if (session.currentIdentity == null || current.achievement != null || current.isLoading) return
        fetch()
    }

    suspend fun retry() {
        syncIdentity()
        if (session.currentIdentity == null || _state.value.isLoading) return
        fetch()
    }

    /** 身份变化时作废在途请求并清空页面；相同身份不做任何事。 */
    fun syncIdentity() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        _state.value = AchievementDetailUiState()
    }

    private suspend fun fetch() {
        val requestOwner = session.currentIdentity ?: return
        requestToken += 1
        val token = requestToken
        _state.value = _state.value.copy(
            isLoading = true,
            failure = null,
        )

        try {
            val response = api.detail(achievementId = achievementId)
            if (token != requestToken || session.currentIdentity != requestOwner) return
            _state.value = _state.value.copy(
                achievement = response.achievement,
                isLoading = false,
            )
        } catch (error: CancellationException) {
            if (token == requestToken && session.currentIdentity == requestOwner) {
                _state.value = _state.value.copy(isLoading = false)
            }
            throw error
        } catch (error: Throwable) {
            if (token != requestToken || session.currentIdentity != requestOwner) return
            if (error is ApiError && error.kind == ApiError.Kind.CANCELED) {
                _state.value = _state.value.copy(isLoading = false)
                return
            }
            val loadFailure = LoadFailure(error)
            // 全局会话失效流程已接管重新登录，页面不重复展示失败态。
            if (loadFailure.category == LoadFailure.Category.SESSION) {
                _state.value = _state.value.copy(isLoading = false)
                return
            }
            _state.value = _state.value.copy(
                isLoading = false,
                failure = loadFailure,
            )
        }
    }

    companion object {
        /** 供快照测试与预览直接注入成就详情，不触发真实网络请求。 */
        fun preloaded(
            session: SessionStore,
            achievementId: Long,
            achievement: AchievementDef? = null,
            failure: LoadFailure? = null,
        ): AchievementDetailModel {
            val model = AchievementDetailModel(
                session = session,
                achievementId = achievementId,
                skipPreloadedErrorAutoLoad = failure != null,
            )
            model._state.value = AchievementDetailUiState(
                achievement = achievement,
                isLoading = false,
                failure = failure,
            )
            return model
        }
    }
}
