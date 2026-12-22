package cn.dianzaozao.zhuifen.features.season

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore

/** 赛季接口门面：当前赛季与排行榜公开可读，其余需要登录。 */
class SeasonApi(
    private val session: SessionStore,
) {
    suspend fun current(): SeasonCurrentResponse =
        session.optionalAuthRequest("/api/season/current")

    suspend fun leaderboard(
        seasonId: Long,
        gameType: Int,
        page: Int,
    ): SeasonLeaderboardResponse {
        val path = ApiQuery.path(
            "/api/season/leaderboard",
            mapOf(
                "season_id" to seasonId.takeIf { it > 0L },
                "game_type" to gameType,
                "page" to page,
                "page_size" to LEADERBOARD_PAGE_SIZE,
            ),
        )
        return session.optionalAuthRequest(path)
    }

    suspend fun overview(gameType: Int): SeasonOverviewResponse {
        val path = ApiQuery.path("/api/season/overview", mapOf("game_type" to gameType))
        return session.authorizedRequest(path)
    }

    suspend fun report(seasonId: Long, gameType: Int): SeasonReportResponse {
        val path = ApiQuery.path(
            "/api/season/report",
            mapOf(
                "season_id" to seasonId,
                "game_type" to gameType,
            ),
        )
        return session.authorizedRequest(path)
    }

    suspend fun history(gameType: Int, page: Int): SeasonHistoryResponse {
        val path = ApiQuery.path(
            "/api/season/history",
            mapOf(
                "game_type" to gameType,
                "page" to page,
                "page_size" to SeasonHistoryRules.pageSize,
            ),
        )
        return session.authorizedRequest(path)
    }

    companion object {
        const val LEADERBOARD_PAGE_SIZE: Int = 20
    }
}
