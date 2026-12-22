package cn.dianzaozao.zhuifen.features.match.history

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.PageResult
import kotlinx.serialization.Serializable

/**
 * 对局记录读取入口，全部经由 `SessionStore.authorizedRequest`。
 */
class MatchHistoryApi(
    private val session: SessionStore,
) {
    suspend fun participantPage(page: Int): PageResult<MatchListItem> {
        val path = ApiQuery.path(
            "/api/match/list",
            mapOf("page" to page, "page_size" to PAGE_SIZE),
        )
        val response: MatchListPagedResponse = session.authorizedRequest(path)
        return PageResult(items = response.list, total = response.total)
    }

    suspend fun refereePage(page: Int): PageResult<RefereeHistoryItem> {
        val path = ApiQuery.path(
            "/api/match/referee/history",
            mapOf("page" to page, "page_size" to PAGE_SIZE),
        )
        val response: RefereeHistoryPagedResponse = session.authorizedRequest(path)
        return PageResult(items = response.list, total = response.total)
    }

    /** 当前进行中的对局；没有时服务端返回 `match: null`。 */
    suspend fun currentMatch(): RefereeOngoingMatch? {
        val response: CurrentMatchEnvelope = session.authorizedRequest("/api/match/current")
        return response.match
    }

    companion object {
        const val PAGE_SIZE = 20
    }
}

@Serializable
private data class MatchListPagedResponse(
    val total: Int = 0,
    val list: List<MatchListItem>,
)

@Serializable
private data class RefereeHistoryPagedResponse(
    val total: Int = 0,
    val list: List<RefereeHistoryItem>,
)

@Serializable
private data class CurrentMatchEnvelope(
    val match: RefereeOngoingMatch? = null,
)
