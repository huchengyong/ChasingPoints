package cn.dianzaozao.zhuifen.features.pkreport

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.h2h.H2HOverviewResponse

/**
 * PK 报表接口门面：复用交锋概览接口，固定只读最近 5 场。
 * 1:1 复刻 iOS `PKReportAPI.swift`。
 */
class PKReportApi(
    private val session: SessionStore,
) {
    suspend fun overview(opponentId: Long, opponentName: String): H2HOverviewResponse {
        val params = linkedMapOf<String, Any?>("page_size" to PAGE_SIZE)
        if (opponentId > 0L) {
            params["opponent_id"] = opponentId
        } else if (opponentName.isNotEmpty()) {
            params["opponent_name"] = opponentName
        }
        return session.authorizedRequest(ApiQuery.path("/api/match/h2h/overview", params))
    }

    companion object {
        const val PAGE_SIZE: Int = 5
    }
}
