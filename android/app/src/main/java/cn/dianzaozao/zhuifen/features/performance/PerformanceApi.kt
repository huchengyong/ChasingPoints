package cn.dianzaozao.zhuifen.features.performance

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore

/** 表现分析的读取入口，经由 [SessionStore.authorizedRequest]。 */
class PerformanceApi(
    private val session: SessionStore,
) {
    suspend fun performance(gameType: Int): PerformanceResponse {
        val path = ApiQuery.path("/api/member/performance", mapOf("game_type" to gameType))
        return session.authorizedRequest(path)
    }
}
