package cn.dianzaozao.zhuifen.features.h2h

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import java.time.ZoneId

/**
 * 交锋记录读取入口，全部经由 `SessionStore.authorizedRequest`。
 */
class H2HApi(
    private val session: SessionStore,
    private val zoneId: ZoneId = AppFormat.currentZoneId,
) {
    /** 首屏概览：统计与当页历史一次返回，月份区间跟随当前选择的月份。 */
    suspend fun overview(
        targetUserId: Long,
        opponentId: Long,
        opponentName: String,
        monthKey: String,
    ): H2HOverviewResponse {
        val path = ApiQuery.path(
            "/api/match/h2h/overview",
            buildParams(
                page = 1,
                targetUserId = targetUserId,
                opponentId = opponentId,
                opponentName = opponentName,
                monthKey = monthKey,
            ),
        )
        return session.authorizedRequest(path)
    }

    suspend fun history(
        page: Int,
        targetUserId: Long,
        opponentId: Long,
        opponentName: String,
        monthKey: String,
    ): H2HHistoryResponse {
        val path = ApiQuery.path(
            "/api/match/h2h/history",
            buildParams(
                page = page,
                targetUserId = targetUserId,
                opponentId = opponentId,
                opponentName = opponentName,
                monthKey = monthKey,
            ),
        )
        return session.authorizedRequest(path)
    }

    /** 与小程序 `buildH2HParams` 一致：概览也带 `page`，服务端忽略该参数。 */
    private fun buildParams(
        page: Int,
        targetUserId: Long,
        opponentId: Long,
        opponentName: String,
        monthKey: String,
    ): Map<String, Any?> {
        val range = H2HRules.monthDateRange(monthKey, zoneId = zoneId)
        return H2HRules.historyParams(
            targetUserId = targetUserId,
            opponentId = opponentId,
            opponentName = opponentName,
            page = page,
            pageSize = PAGE_SIZE,
            startAt = range?.startAt.orEmpty(),
            endAt = range?.endAt.orEmpty(),
        )
    }

    companion object {
        const val PAGE_SIZE = 20
    }
}
