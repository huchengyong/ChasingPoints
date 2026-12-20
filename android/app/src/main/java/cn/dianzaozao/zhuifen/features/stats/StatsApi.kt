package cn.dianzaozao.zhuifen.features.stats

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore

/** 竞技分析的读取入口：一次概览接口取回页面所有区块。 */
class StatsApi(
    private val session: SessionStore,
) {
    suspend fun overview(gameType: Int): StatsOverviewResponse {
        val path = ApiQuery.path(
            "/api/stats/overview",
            mapOf(
                "game_type" to gameType,
                "trend_limit" to 100,
            ),
        )
        return session.authorizedRequest(path)
    }
}
