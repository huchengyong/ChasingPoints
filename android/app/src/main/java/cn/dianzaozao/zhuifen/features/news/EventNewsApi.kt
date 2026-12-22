package cn.dianzaozao.zhuifen.features.news

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.serialization.Serializable

/** 赛讯列表与详情的读取入口。访客可读，有凭据时沿用会话的刷新与失效规则。 */
class EventNewsApi(
    private val session: SessionStore,
) {
    suspend fun list(
        filter: EventNewsFilter = EventNewsFilter(),
        page: Int = 1,
        pageSize: Int = 10,
    ): EventNewsPage {
        val path = ApiQuery.path(
            "/api/event-news/list",
            SaiXunFilter.buildEventNewsListParams(filter, page = page, pageSize = pageSize),
        )
        val response: EventNewsListResponse = session.optionalAuthRequest(path)
        return EventNewsPage(
            items = response.list.orEmpty(),
            total = response.total,
        )
    }

    suspend fun view(eventId: Long): EventNewsView {
        val path = ApiQuery.path("/api/event-news/view", mapOf("event_id" to eventId))
        val response: RawEventNewsViewResponse = session.optionalAuthRequest(path)
        return EventNewsView(
            eventNews = response.eventNews,
            tournament = response.tournament,
            matches = response.matches.orEmpty(),
        )
    }

    @Serializable
    private data class EventNewsListResponse(
        val total: Int = 0,
        val list: List<EventNewsItem>? = null,
    )

    @Serializable
    private data class RawEventNewsViewResponse(
        val eventNews: EventNewsItem? = null,
        val tournament: TournamentInfo? = null,
        val matches: List<EventNewsMatchInfo>? = null,
    )
}
