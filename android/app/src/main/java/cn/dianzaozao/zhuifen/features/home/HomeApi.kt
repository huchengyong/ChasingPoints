package cn.dianzaozao.zhuifen.features.home

import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.news.EventNewsApi
import cn.dianzaozao.zhuifen.features.news.EventNewsFilter
import cn.dianzaozao.zhuifen.features.news.EventNewsItem
import cn.dianzaozao.zhuifen.features.spectate.SpectatorMatch
import cn.dianzaozao.zhuifen.features.venue.VenueApi
import cn.dianzaozao.zhuifen.features.venue.VenueInfo
import kotlinx.serialization.Serializable

/**
 * 首页各区块的读取入口：全部访客可读，有凭据时沿用会话刷新规则。
 * 1:1 复刻 iOS `HomeAPI.swift`。
 */
class HomeApi(
    private val session: SessionStore,
) {
    suspend fun leaderboardSummary(gameType: Int = 3): LeaderboardSummary {
        val path = ApiQuery.path(
            "/api/public/rank/leaderboard-summary",
            mapOf("game_type" to gameType),
        )
        return session.optionalAuthRequest(path)
    }

    suspend fun topEventNews(): EventNewsItem? {
        val page = EventNewsApi(session).list(
            filter = EventNewsFilter(),
            page = 1,
            pageSize = 1,
        )
        return page.items.firstOrNull()
    }

    /** 公开大厅进行中对局预览，对应小程序 `page_size = 4`。 */
    suspend fun livePreview(): List<SpectatorMatch> {
        val path = ApiQuery.path(
            "/api/public/matches",
            mapOf(
                "scope" to "hall",
                "status" to 1,
                "page" to 1,
                "page_size" to LIVE_PREVIEW_SIZE,
            ),
        )
        val response: HomeLiveMatchResponse = session.optionalAuthRequest(path)
        return response.list
    }

    suspend fun nearbyVenues(params: HomeNearbyVenueParams): List<VenueInfo> {
        val page = VenueApi(session).nearby(
            coordinate = Coordinate(latitude = params.latitude, longitude = params.longitude),
            radius = params.radius,
            limit = params.limit,
        )
        return page.items.take(params.limit)
    }

    @Serializable
    private data class HomeLiveMatchResponse(
        val list: List<SpectatorMatch> = emptyList(),
    )

    companion object {
        const val LIVE_PREVIEW_SIZE: Int = 4
    }
}
