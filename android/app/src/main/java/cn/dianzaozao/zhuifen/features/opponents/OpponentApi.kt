package cn.dianzaozao.zhuifen.features.opponents

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore

/**
 * 过往对手读取入口，全部经由 `SessionStore.authorizedRequest`。
 */
class OpponentApi(
    private val session: SessionStore,
) {
    suspend fun page(
        page: Int,
        keyword: String,
        targetUserId: Long,
    ): OpponentListResponse {
        val path = ApiQuery.path(
            "/api/opponent/list",
            OpponentRecordRules.requestParams(
                page = page,
                pageSize = PAGE_SIZE,
                keyword = keyword,
                targetUserId = targetUserId,
            ),
        )
        return session.authorizedRequest(path)
    }

    companion object {
        const val PAGE_SIZE = 20
    }
}
