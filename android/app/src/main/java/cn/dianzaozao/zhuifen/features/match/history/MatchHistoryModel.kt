package cn.dianzaozao.zhuifen.features.match.history

import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.PageResult
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 对局记录页状态模型：参赛与执裁各自持有独立 [PagedHistoryList]，并加载顶部「继续执裁」卡片。
 */
class MatchHistoryModel(
    private val session: SessionStore,
    initialSection: HistorySection = HistorySection.PARTICIPANT,
    initialOngoingMatch: OngoingRefereeMatch? = null,
    participantList: PagedHistoryList<MatchListItem>? = null,
    refereeList: PagedHistoryList<RefereeHistoryItem>? = null,
    initialOngoingLoaded: Boolean = initialOngoingMatch != null,
) {
    private val api = MatchHistoryApi(session)

    val participant: PagedHistoryList<MatchListItem> = participantList ?: PagedHistoryList(session) { page ->
        api.participantPage(page)
    }

    val referee: PagedHistoryList<RefereeHistoryItem> = refereeList ?: PagedHistoryList(session) { page ->
        api.refereePage(page)
    }

    private val _section = MutableStateFlow(initialSection)
    val section: StateFlow<HistorySection> = _section.asStateFlow()

    private val _ongoingMatch = MutableStateFlow(initialOngoingMatch)
    val ongoingMatch: StateFlow<OngoingRefereeMatch?> = _ongoingMatch.asStateFlow()

    private var owner: SessionIdentity? = session.currentIdentity
    private var ongoingLoaded: Boolean = initialOngoingLoaded
    private var ongoingToken: Int = 0

    fun selectSection(next: HistorySection) {
        _section.value = next
    }

    suspend fun onAppear() {
        syncIdentityIfNeeded()
        if (session.currentIdentity == null) return
        loadCurrentSectionIfNeeded()
        loadOngoingMatch()
    }

    suspend fun loadCurrentSectionIfNeeded() {
        if (session.currentIdentity == null) return
        when (_section.value) {
            HistorySection.PARTICIPANT -> participant.loadIfNeeded()
            HistorySection.REFEREE -> referee.loadIfNeeded()
        }
    }

    /** 检查当前进行中的执裁对局；失败静默，不影响历史列表。 */
    suspend fun loadOngoingMatch() {
        val identity = session.currentIdentity ?: return
        if (ongoingLoaded) return
        ongoingLoaded = true
        ongoingToken += 1
        val token = ongoingToken
        try {
            val ongoing = api.currentMatch()
            if (token != ongoingToken || session.currentIdentity != identity) return
            _ongoingMatch.value = OngoingRefereeMatch.from(ongoing)
        } catch (e: CancellationException) {
            if (token == ongoingToken && session.currentIdentity == identity) {
                ongoingLoaded = false
            }
            throw e
        } catch (_: Throwable) {
            // 没有进行中的对局或读取失败都按无卡片处理。
        }
    }

    suspend fun onIdentityChanged() {
        if (!syncIdentityIfNeeded()) return
        if (session.currentIdentity != null) {
            loadCurrentSectionIfNeeded()
            loadOngoingMatch()
        }
    }

    private fun syncIdentityIfNeeded(): Boolean {
        val current = session.currentIdentity
        if (current == owner) return false
        owner = current
        ongoingToken += 1
        ongoingLoaded = false
        _ongoingMatch.value = null
        participant.syncIdentity()
        referee.syncIdentity()
        return true
    }

    companion object {
        /** 供单元测试与亮/暗快照预填数据；不会发起真实网络请求。 */
        suspend fun prefilled(
            session: SessionStore,
            section: HistorySection = HistorySection.PARTICIPANT,
            participantItems: List<MatchListItem> = emptyList(),
            participantTotal: Int = participantItems.size,
            refereeItems: List<RefereeHistoryItem> = emptyList(),
            refereeTotal: Int = refereeItems.size,
            ongoingMatch: OngoingRefereeMatch? = null,
        ): MatchHistoryModel {
            val participantList = PagedHistoryList(session) {
                PageResult(items = participantItems, total = participantTotal)
            }
            val refereeList = PagedHistoryList(session) {
                PageResult(items = refereeItems, total = refereeTotal)
            }
            if (session.currentIdentity != null) {
                participantList.loadIfNeeded()
                refereeList.loadIfNeeded()
            }
            return MatchHistoryModel(
                session = session,
                initialSection = section,
                initialOngoingMatch = ongoingMatch,
                participantList = participantList,
                refereeList = refereeList,
                initialOngoingLoaded = true,
            )
        }
    }
}
