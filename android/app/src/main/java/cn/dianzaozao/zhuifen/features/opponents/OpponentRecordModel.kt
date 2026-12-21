package cn.dianzaozao.zhuifen.features.opponents

import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.PageResult
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OpponentRecordUiState(
    val keyword: String = "",
    val totalOpponents: Int? = null,
    val totalWins: Int? = null,
)

/**
 * 过往对手页状态模型：列表分页由 [PagedHistoryList] 负责，总对手数 / 总胜场跟随最新一次响应更新。
 * 1:1 复刻 iOS `OpponentRecordModel.swift`。
 */
class OpponentRecordModel(
    private val session: SessionStore,
    val targetUserId: Long = 0L,
    val targetName: String = "",
    val targetAvatar: String = "",
    initialKeyword: String = "",
    initialTotalOpponents: Int? = null,
    initialTotalWins: Int? = null,
    customList: PagedHistoryList<OpponentRecord>? = null,
) {
    private val api = OpponentApi(session)
    private val stateLock = Any()

    private val _uiState = MutableStateFlow(
        OpponentRecordUiState(
            keyword = initialKeyword,
            totalOpponents = initialTotalOpponents,
            totalWins = initialTotalWins,
        ),
    )
    val uiState: StateFlow<OpponentRecordUiState> = _uiState.asStateFlow()

    /** 只采纳最新一次响应的统计，避免旧搜索的结果覆盖新结果。 */
    private var statsToken: Int = 0
    private var owner: SessionIdentity? = session.currentIdentity

    val list: PagedHistoryList<OpponentRecord> = customList ?: PagedHistoryList(session) { page ->
        loadPage(page)
    }

    var keyword: String
        get() = _uiState.value.keyword
        set(value) {
            updateKeyword(value)
        }

    val totalOpponents: Int?
        get() = _uiState.value.totalOpponents

    val totalWins: Int?
        get() = _uiState.value.totalWins

    val viewModel: OpponentRecordViewModel
        get() = OpponentRecordRules.viewModel(targetName = targetName, targetUserId = targetUserId)

    val totalOpponentsText: String
        get() = OpponentRecordRules.statDisplayText(totalOpponents, isFailed = isStatsUnavailable)

    val totalWinsText: String
        get() = OpponentRecordRules.statDisplayText(totalWins, isFailed = isStatsUnavailable)

    private val isStatsUnavailable: Boolean
        get() {
            val state = list.state.value
            return state.phase is PagedHistoryList.Phase.Failed && state.items.isEmpty()
        }

    val cards: List<OpponentCard>
        get() = OpponentRecordRules.cards(
            opponents = list.state.value.items,
            subjectName = viewModel.subjectName,
        )

    fun updateKeyword(value: String) {
        synchronized(stateLock) {
            _uiState.value = _uiState.value.copy(keyword = value)
        }
    }

    suspend fun onAppear() {
        if (session.currentIdentity == null) {
            owner = null
            list.syncIdentity()
            resetStats()
            return
        }
        owner = session.currentIdentity
        list.loadIfNeeded()
    }

    suspend fun search() {
        list.refresh()
    }

    suspend fun refresh() {
        list.refresh()
    }

    suspend fun retry() {
        list.retry()
    }

    suspend fun onIdentityChanged() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        list.syncIdentity()
        resetStats()
        onAppear()
    }

    private suspend fun loadPage(page: Int): PageResult<OpponentRecord> {
        val (token, requestOwner, currentKeyword) = synchronized(stateLock) {
            statsToken += 1
            Triple(statsToken, session.currentIdentity, _uiState.value.keyword)
        }
        val response = api.page(
            page = page,
            keyword = currentKeyword,
            targetUserId = targetUserId,
        )
        synchronized(stateLock) {
            if (token == statsToken && session.currentIdentity == requestOwner) {
                _uiState.value = _uiState.value.copy(
                    totalOpponents = response.totalOpponents,
                    totalWins = response.totalWins,
                )
            }
        }
        return PageResult(
            items = response.list ?: emptyList(),
            total = response.total.toInt(),
        )
    }

    private fun resetStats() {
        synchronized(stateLock) {
            statsToken += 1
            _uiState.value = _uiState.value.copy(
                totalOpponents = null,
                totalWins = null,
            )
        }
    }

    companion object {
        const val PAGE_SIZE = OpponentApi.PAGE_SIZE

        /** 供单元测试与亮/暗快照预填数据；不会发起真实网络请求。 */
        suspend fun prefilled(
            session: SessionStore,
            items: List<OpponentRecord>,
            totalOpponents: Int = items.size,
            totalWins: Int = items.sumOf { it.wins },
            total: Int = items.size,
            targetUserId: Long = 0L,
            targetName: String = "",
            targetAvatar: String = "",
            keyword: String = "",
        ): OpponentRecordModel {
            val pagedList = PagedHistoryList(session) {
                PageResult(items = items, total = total)
            }
            if (session.currentIdentity != null) {
                pagedList.loadIfNeeded()
            }
            return OpponentRecordModel(
                session = session,
                targetUserId = targetUserId,
                targetName = targetName,
                targetAvatar = targetAvatar,
                initialKeyword = keyword,
                initialTotalOpponents = totalOpponents,
                initialTotalWins = totalWins,
                customList = pagedList,
            )
        }
    }
}
