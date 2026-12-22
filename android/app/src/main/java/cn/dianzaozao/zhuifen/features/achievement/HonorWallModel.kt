package cn.dianzaozao.zhuifen.features.achievement

import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 荣誉墙页面快照状态，1:1 对齐 iOS `HonorWallModel.swift`。 */
data class HonorWallUiState(
    val wall: HonorWallResponse? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isHistoryLoading: Boolean = false,
    val failure: LoadFailure? = null,
    /** 需要以轻提示告知用户的刷新或称号操作结果。 */
    val notice: String? = null,
    val currentGameType: Int = 3,
    val activeTab: HonorWallTab = HonorWallTab.CAREER,
    val selectedHistorySeasonId: Long = 0L,
    val titleList: List<TitleInfo> = emptyList(),
    val isTitleListLoading: Boolean = false,
    val isTitleListLoaded: Boolean = false,
    val isTitleListFailed: Boolean = false,
    val isTitleSubmitting: Boolean = false,
) {
    val hasLoaded: Boolean
        get() = wall != null

    val isInitialLoading: Boolean
        get() = isLoading && wall == null

    val loadError: HonorWallLoadError?
        get() = failure?.let { HonorWallRules.loadError(category = it.category) }

    val isSelf: Boolean
        get() = wall?.viewerScope != "friend"

    val tabs: List<HonorWallTab>
        get() = HonorWallRules.tabs(viewerScope = wall?.viewerScope ?: "self")

    val currentGameTypeLabel: String
        get() = GameTypeCatalog.label(gameType = currentGameType)

    val profileName: String
        get() {
            val name = wall?.profile?.nickname
            if (!name.isNullOrEmpty()) return name
            return if (isSelf) "我的荣誉" else "球友"
        }

    val profileKicker: String
        get() = if (isSelf) "" else "好友公开荣誉"

    val profileNote: String
        get() = if (isSelf) "" else "仅展示已获得成就与永久荣誉"

    val equippedTitleName: String
        get() = wall?.equippedTitle?.titleName ?: "暂未佩戴称号"

    val equippedTitleSource: String
        get() {
            val title = wall?.equippedTitle ?: return ""
            return AchievementPageRules.titleSourceDescription(title)
        }

    val activeTitleActionText: String
        get() = if (wall?.equippedTitle == null) "选择" else "更换"

    val summaryItems: List<HonorWallSummaryItem>
        get() = HonorWallRules.careerSummaryItems(
            summary = wall?.summary ?: EMPTY_SUMMARY,
            gameType = currentGameType,
            gameTypeLabel = currentGameTypeLabel,
        )

    val recentHonors: List<HonorWallRecentHonor>
        get() = wall?.recentHonors.orEmpty().map(HonorWallRules::recentHonor)

    val universalGroups: List<AchievementGroup>
        get() = AchievementPageRules.groupUniversalAchievements(wall?.careerAchievements.orEmpty())

    val specialtyAchievements: List<AchievementDef>
        get() = AchievementPageRules.filterSpecialtyAchievements(
            list = wall?.careerAchievements.orEmpty(),
            gameType = currentGameType,
            unlockedOnly = !isSelf,
        )

    val upcomingSection: HonorWallUpcomingSection
        get() = HonorWallRules.upcomingSection(
            achievements = wall?.careerAchievements.orEmpty(),
            gameType = currentGameType,
            viewerScope = wall?.viewerScope ?: "self",
        )

    val upcomingEmptyText: String
        get() = HonorWallRules.upcomingEmptyText(upcomingSection, gameTypeLabel = currentGameTypeLabel)

    val currentSeasonState: HonorWallSeasonState
        get() = HonorWallRules.currentSeasonState(
            currentSeason = wall?.currentSeason,
            seasonState = wall?.seasonState.orEmpty(),
        )

    val currentSeasonName: String
        get() = wall?.currentSeason?.seasonName ?: "当前赛季"

    val seasonDateText: String
        get() = HonorWallRules.seasonDateText(wall?.currentSeason)

    val currentChallenges: List<HonorWallChallengeItem>
        get() = wall?.currentSeason?.challenges.orEmpty().map(HonorWallRules::challengeItem)

    val archivedChallenges: List<HonorWallChallengeItem>
        get() = wall?.history?.challengeRecords.orEmpty().map(HonorWallRules::challengeItem)

    val historyHonors: List<HonorItem>
        get() = wall?.history?.honors.orEmpty()

    val historyTotalText: String
        get() = (wall?.history?.total ?: 0L).toString()

    val historySeasonOptions: List<HonorWallSeasonOption>
        get() = HonorWallRules.historySeasonOptions(historyHonors)

    val hasMoreHistory: Boolean
        get() = historyHonors.size.toLong() < (wall?.history?.total ?: 0L)

    val currentTitleId: Long
        get() = wall?.equippedTitle?.id ?: 0L

    val titleOptions: List<TitleInfo>
        get() = AchievementPageRules.sortTitleOptions(titleList)

    companion object {
        private val EMPTY_SUMMARY = HonorWallSummary(
            careerUnlocked = 0,
            careerTotal = 0,
            universalUnlocked = 0,
            universalTotal = 0,
            specialtyGameType = 3,
            specialtyUnlocked = 0,
            specialtyTotal = 0,
            seasonHonors = 0,
            tournamentHonors = 0,
        )
    }
}

/**
 * 荣誉墙页面状态管理：本人按球种读取，好友视图由服务端收窄。
 *
 * - 只采纳最新一次请求；切换球种、退出或切号后，在途结果一律丢弃。
 * - 已有内容时刷新或切换失败保留旧内容，只给轻提示。
 */
class HonorWallModel(
    private val session: SessionStore,
    gameType: Int,
    userId: Long = 0L,
    tab: HonorWallTab = HonorWallTab.CAREER,
    historySeasonId: Long = 0L,
    internal val skipAutoRolloverCheck: Boolean = false,
    private val skipPreloadedErrorAutoLoad: Boolean = false,
) {
    private val api = AchievementApi(session)
    private val targetUserId: Long = max(0L, userId)
    private var historyPage: Int = 1
    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0
    private var titleRequestToken: Int = 0

    private val _state = MutableStateFlow(
        HonorWallUiState(
            currentGameType = HonorWallRules.normalizeGameType(gameType),
            activeTab = tab,
            selectedHistorySeasonId = max(0L, historySeasonId),
        ),
    )
    val state: StateFlow<HonorWallUiState> = _state.asStateFlow()

    // 便捷只读属性，与 iOS `HonorWallModel` 保持一致。
    val wall: HonorWallResponse? get() = _state.value.wall
    val isLoading: Boolean get() = _state.value.isLoading
    val isRefreshing: Boolean get() = _state.value.isRefreshing
    val isHistoryLoading: Boolean get() = _state.value.isHistoryLoading
    val failure: LoadFailure? get() = _state.value.failure
    val notice: String? get() = _state.value.notice
    val currentGameType: Int get() = _state.value.currentGameType
    val activeTab: HonorWallTab get() = _state.value.activeTab
    val selectedHistorySeasonId: Long get() = _state.value.selectedHistorySeasonId
    val titleList: List<TitleInfo> get() = _state.value.titleList
    val isTitleListLoading: Boolean get() = _state.value.isTitleListLoading
    val isTitleListLoaded: Boolean get() = _state.value.isTitleListLoaded
    val isTitleListFailed: Boolean get() = _state.value.isTitleListFailed
    val isTitleSubmitting: Boolean get() = _state.value.isTitleSubmitting

    val hasLoaded: Boolean get() = _state.value.hasLoaded
    val isInitialLoading: Boolean get() = _state.value.isInitialLoading
    val isInitialFailure: Boolean
        get() = _state.value.let { it.wall == null && it.failure != null && !it.isLoading && session.currentIdentity != null }
    val loadError: HonorWallLoadError? get() = _state.value.loadError
    val isSelf: Boolean get() = _state.value.isSelf
    val tabs: List<HonorWallTab> get() = _state.value.tabs
    val currentGameTypeLabel: String get() = _state.value.currentGameTypeLabel
    val profileName: String get() = _state.value.profileName
    val profileKicker: String get() = _state.value.profileKicker
    val profileNote: String get() = _state.value.profileNote
    val equippedTitleName: String get() = _state.value.equippedTitleName
    val equippedTitleSource: String get() = _state.value.equippedTitleSource
    val activeTitleActionText: String get() = _state.value.activeTitleActionText
    val summaryItems: List<HonorWallSummaryItem> get() = _state.value.summaryItems
    val recentHonors: List<HonorWallRecentHonor> get() = _state.value.recentHonors
    val universalGroups: List<AchievementGroup> get() = _state.value.universalGroups
    val specialtyAchievements: List<AchievementDef> get() = _state.value.specialtyAchievements
    val upcomingSection: HonorWallUpcomingSection get() = _state.value.upcomingSection
    val upcomingEmptyText: String get() = _state.value.upcomingEmptyText
    val currentSeasonState: HonorWallSeasonState get() = _state.value.currentSeasonState
    val currentSeasonName: String get() = _state.value.currentSeasonName
    val seasonDateText: String get() = _state.value.seasonDateText
    val currentChallenges: List<HonorWallChallengeItem> get() = _state.value.currentChallenges
    val archivedChallenges: List<HonorWallChallengeItem> get() = _state.value.archivedChallenges
    val historyHonors: List<HonorItem> get() = _state.value.historyHonors
    val historyTotalText: String get() = _state.value.historyTotalText
    val historySeasonOptions: List<HonorWallSeasonOption> get() = _state.value.historySeasonOptions
    val hasMoreHistory: Boolean get() = _state.value.hasMoreHistory
    val currentTitleId: Long get() = _state.value.currentTitleId
    val titleOptions: List<TitleInfo> get() = _state.value.titleOptions

    // 读取

    suspend fun loadIfNeeded() {
        syncIdentity()
        val current = _state.value
        if (skipPreloadedErrorAutoLoad && current.failure != null && current.wall == null) return
        if (session.currentIdentity == null || current.wall != null || current.isLoading) return
        fetch(appendHistory = false)
    }

    suspend fun retry() {
        syncIdentity()
        val current = _state.value
        if (session.currentIdentity == null || current.isLoading || current.isRefreshing) return
        fetch(appendHistory = false)
    }

    suspend fun refresh() {
        syncIdentity()
        val current = _state.value
        if (session.currentIdentity == null || current.isLoading || current.isRefreshing) return
        historyPage = 1
        fetch(appendHistory = false)
    }

    fun switchTab(tab: HonorWallTab) {
        _state.value = _state.value.copy(activeTab = tab)
    }

    suspend fun selectGameType(gameType: Int) {
        val normalized = HonorWallRules.normalizeGameType(gameType)
        if (normalized == _state.value.currentGameType) return
        historyPage = 1
        _state.value = _state.value.copy(
            currentGameType = normalized,
            failure = null,
        )
        fetch(appendHistory = false)
    }

    suspend fun selectHistorySeason(seasonId: Long) {
        if (seasonId == _state.value.selectedHistorySeasonId) return
        historyPage = 1
        _state.value = _state.value.copy(
            selectedHistorySeasonId = seasonId,
            failure = null,
        )
        fetch(appendHistory = false)
    }

    suspend fun loadMoreHistory() {
        val current = _state.value
        if (!current.hasMoreHistory || current.isHistoryLoading || current.isLoading || current.isRefreshing) {
            return
        }
        historyPage += 1
        fetch(appendHistory = true)
    }

    fun clearNotice() {
        _state.value = _state.value.copy(notice = null)
    }

    // 称号

    suspend fun prepareTitleSelector() {
        if (!isSelf) return
        if (_state.value.isTitleListLoaded) {
            syncEquippedTitleFromList()
            return
        }
        loadTitles()
    }

    suspend fun loadTitles() {
        val requestOwner = session.currentIdentity ?: return
        if (_state.value.isTitleListLoading) return
        titleRequestToken += 1
        val token = titleRequestToken
        _state.value = _state.value.copy(
            isTitleListLoading = true,
            isTitleListFailed = false,
        )

        try {
            val response = api.titles()
            if (token != titleRequestToken || session.currentIdentity != requestOwner) return
            val updatedList = response.list
            val current = _state.value
            _state.value = current.copy(
                titleList = updatedList,
                isTitleListLoaded = true,
                isTitleListLoading = false,
                wall = current.wall?.copy(equippedTitle = updatedList.firstOrNull { it.equipped }),
            )
        } catch (error: CancellationException) {
            if (token == titleRequestToken && session.currentIdentity == requestOwner) {
                _state.value = _state.value.copy(isTitleListLoading = false)
            }
            throw error
        } catch (_: Throwable) {
            if (token != titleRequestToken || session.currentIdentity != requestOwner) return
            _state.value = _state.value.copy(
                isTitleListLoading = false,
                isTitleListFailed = true,
            )
        }
    }

    /** 返回是否关闭称号选择面板：同选项或提交成功关闭，提交失败留在面板内。 */
    suspend fun selectTitle(title: TitleInfo?): Boolean {
        if (_state.value.isTitleSubmitting) return false
        val selection = AchievementPageRules.resolveTitleSelection(
            currentTitleId = currentTitleId,
            selectedTitleId = title?.id ?: 0L,
        )
        val titleId: Long
        val equip: Boolean
        when (selection) {
            TitleSelectionAction.Close -> return true
            is TitleSelectionAction.Equip -> {
                titleId = selection.titleId
                equip = true
            }
            is TitleSelectionAction.Unequip -> {
                titleId = selection.titleId
                equip = false
            }
        }

        val requestOwner = session.currentIdentity
        _state.value = _state.value.copy(isTitleSubmitting = true)
        return try {
            api.equipTitle(titleId = titleId, equip = equip)
            if (session.currentIdentity != requestOwner) return false
            applyTitleSelection(selection)
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (session.currentIdentity != requestOwner) return false
            val message = error.message?.trim().orEmpty()
            _state.value = _state.value.copy(
                notice = message.ifEmpty { "称号切换失败" },
            )
            false
        } finally {
            if (session.currentIdentity == requestOwner) {
                _state.value = _state.value.copy(isTitleSubmitting = false)
            }
        }
    }

    suspend fun selectNoTitle(): Boolean = selectTitle(null)

    /** 身份变化时作废在途请求并清空本页状态；相同身份不做任何事。 */
    fun syncIdentity() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        titleRequestToken += 1
        historyPage = 1
        _state.value = _state.value.copy(
            wall = null,
            isLoading = false,
            isRefreshing = false,
            isHistoryLoading = false,
            failure = null,
            notice = null,
            titleList = emptyList(),
            isTitleListLoading = false,
            isTitleListLoaded = false,
            isTitleListFailed = false,
            isTitleSubmitting = false,
        )
    }

    private suspend fun fetch(appendHistory: Boolean) {
        val requestOwner = session.currentIdentity ?: return
        requestToken += 1
        val token = requestToken
        val startState = _state.value
        val requestedGameType = startState.currentGameType
        val requestedSeasonId = startState.selectedHistorySeasonId
        val requestedUserId = targetUserId
        val requestedPage = historyPage

        _state.value = startState.copy(
            isLoading = if (!appendHistory && startState.wall == null) true else startState.isLoading,
            isRefreshing = if (!appendHistory && startState.wall != null) true else startState.isRefreshing,
            isHistoryLoading = if (appendHistory) true else startState.isHistoryLoading,
            failure = null,
        )

        try {
            val response = api.honorWall(
                userId = requestedUserId,
                gameType = requestedGameType,
                historySeasonId = requestedSeasonId,
                historyPage = requestedPage,
                historyPageSize = HISTORY_PAGE_SIZE,
            )
            val current = _state.value
            if (token != requestToken ||
                session.currentIdentity != requestOwner ||
                current.currentGameType != requestedGameType ||
                current.selectedHistorySeasonId != requestedSeasonId
            ) {
                return
            }

            val existingWall = current.wall
            val next = if (appendHistory && existingWall != null) {
                response.copy(
                    history = response.history.copy(
                        honors = existingWall.history.honors + response.history.honors,
                    ),
                )
            } else {
                response
            }
            val nextTabs = HonorWallRules.tabs(viewerScope = next.viewerScope)
            val nextActiveTab = if (current.activeTab in nextTabs) {
                current.activeTab
            } else {
                HonorWallTab.CAREER
            }

            _state.value = current.copy(
                wall = next,
                activeTab = nextActiveTab,
                isLoading = false,
                isRefreshing = false,
                isHistoryLoading = false,
            )
        } catch (error: CancellationException) {
            if (token == requestToken && session.currentIdentity == requestOwner) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    isRefreshing = false,
                    isHistoryLoading = false,
                )
            }
            throw error
        } catch (error: Throwable) {
            val current = _state.value
            if (token != requestToken ||
                session.currentIdentity != requestOwner ||
                current.currentGameType != requestedGameType ||
                current.selectedHistorySeasonId != requestedSeasonId
            ) {
                return
            }
            if (appendHistory) {
                historyPage = max(1, historyPage - 1)
            }
            if (isCanceledApiError(error)) {
                _state.value = current.copy(
                    isLoading = false,
                    isRefreshing = false,
                    isHistoryLoading = false,
                )
                return
            }
            val loadFailure = LoadFailure(error)
            // 全局会话失效流程已接管清理与重新登录，页面不重复展示失败态。
            if (loadFailure.category == LoadFailure.Category.SESSION) {
                _state.value = current.copy(
                    isLoading = false,
                    isRefreshing = false,
                    isHistoryLoading = false,
                )
                return
            }
            if (current.wall == null) {
                _state.value = current.copy(
                    isLoading = false,
                    isRefreshing = false,
                    isHistoryLoading = false,
                    failure = loadFailure,
                )
            } else {
                val message = error.message?.trim().orEmpty()
                _state.value = current.copy(
                    isLoading = false,
                    isRefreshing = false,
                    isHistoryLoading = false,
                    notice = message.ifEmpty { "荣誉墙更新失败" },
                )
            }
        }
    }

    private fun syncEquippedTitleFromList() {
        val current = _state.value
        val equipped = current.titleList.firstOrNull { it.equipped }
        _state.value = current.copy(
            wall = current.wall?.copy(equippedTitle = equipped),
        )
    }

    private fun applyTitleSelection(selection: TitleSelectionAction) {
        val current = _state.value
        when (selection) {
            TitleSelectionAction.Close -> Unit
            is TitleSelectionAction.Equip -> {
                val updatedTitles = current.titleList.map { title ->
                    title.copy(equipped = title.id == selection.titleId)
                }
                val equipped = updatedTitles.firstOrNull { it.equipped }
                _state.value = current.copy(
                    titleList = updatedTitles,
                    wall = current.wall?.copy(equippedTitle = equipped),
                    notice = "已佩戴「${equipped?.titleName.orEmpty()}」",
                )
            }
            is TitleSelectionAction.Unequip -> {
                val updatedTitles = current.titleList.map { it.copy(equipped = false) }
                _state.value = current.copy(
                    titleList = updatedTitles,
                    wall = current.wall?.copy(equippedTitle = null),
                    notice = "已停止展示称号",
                )
            }
        }
    }

    private fun isCanceledApiError(error: Throwable): Boolean =
        error is ApiError && error.kind == ApiError.Kind.CANCELED

    companion object {
        private const val HISTORY_PAGE_SIZE = 20

        /** 供快照测试与预览直接注入荣誉墙状态，不触发真实网络请求与换季通知拉取。 */
        fun preloaded(
            session: SessionStore,
            wall: HonorWallResponse? = null,
            gameType: Int = 3,
            userId: Long = 0L,
            tab: HonorWallTab = HonorWallTab.CAREER,
            historySeasonId: Long = 0L,
            failure: LoadFailure? = null,
            titleList: List<TitleInfo> = emptyList(),
        ): HonorWallModel {
            val model = HonorWallModel(
                session = session,
                gameType = gameType,
                userId = userId,
                tab = tab,
                historySeasonId = historySeasonId,
                skipAutoRolloverCheck = true,
                skipPreloadedErrorAutoLoad = failure != null,
            )
            val resolvedTabs = HonorWallRules.tabs(viewerScope = wall?.viewerScope ?: "self")
            val resolvedTab = if (tab in resolvedTabs) tab else HonorWallTab.CAREER
            model._state.value = model._state.value.copy(
                wall = wall,
                activeTab = resolvedTab,
                failure = failure,
                titleList = titleList,
                isTitleListLoaded = titleList.isNotEmpty(),
            )
            return model
        }
    }
}
