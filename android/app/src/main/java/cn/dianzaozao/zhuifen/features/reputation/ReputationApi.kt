package cn.dianzaozao.zhuifen.features.reputation

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.PageResult
import cn.dianzaozao.zhuifen.features.profile.ReputationStatus
import cn.dianzaozao.zhuifen.features.profile.UserOverview

/** 信誉明细的读取入口，全部经由 [SessionStore.authorizedRequest]。 */
class ReputationApi(
    private val session: SessionStore,
) {
    /** 页面只用到概览里的信誉分区；分区不可用时与小程序/iOS 一样按业务失败处理。 */
    suspend fun status(): ReputationStatus {
        val overview: UserOverview = session.authorizedRequest("/api/user/overview")
        return overview.availableReputation
            ?: throw ApiError(message = "信誉状态暂时不可用", kind = ApiError.Kind.BUSINESS)
    }

    suspend fun logsPage(page: Int): PageResult<ReputationLog> {
        val path = ApiQuery.path(
            "/api/user/reputation/logs",
            mapOf("page" to page, "page_size" to PAGE_SIZE),
        )
        val response: ReputationLogsResponse = session.authorizedRequest(path)
        return PageResult(
            items = response.list.orEmpty(),
            total = response.total,
        )
    }

    companion object {
        const val PAGE_SIZE: Int = 20
    }
}
