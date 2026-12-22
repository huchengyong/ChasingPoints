package cn.dianzaozao.zhuifen.features.ranking

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlin.math.max
import kotlinx.serialization.Serializable

/**
 * 排行榜读取入口：公开可读，登录后由服务端额外返回 `my_ranking`。
 */
class RankingApi(
    private val session: SessionStore,
) {
    suspend fun leaderboard(gameType: Int, page: Int): LeaderboardPage {
        val path = ApiQuery.path(
            path = "/api/public/rank/leaderboard",
            items = mapOf(
                "game_type" to gameType,
                "page" to page,
                "page_size" to PAGE_SIZE,
            ),
        )
        val response: LeaderboardResponse = session.optionalAuthRequest(path)
        return LeaderboardPage(
            total = max(response.total, 0),
            topThree = response.topThree.orEmpty(),
            myRanking = response.myRanking,
            list = response.list.orEmpty(),
        )
    }

    @Serializable
    private data class LeaderboardResponse(
        val total: Int = 0,
        val topThree: List<LeaderboardItem>? = null,
        val myRanking: LeaderboardItem? = null,
        val list: List<LeaderboardItem>? = null,
    )

    companion object {
        const val PAGE_SIZE: Int = 20
    }
}
