package cn.dianzaozao.zhuifen.features.spectate

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlin.math.max
import kotlinx.serialization.Serializable

/**
 * 观赛大厅读取入口；大厅公开可看，好友维度需要登录后由服务端按当前用户过滤。
 */
class SpectatorLobbyApi(
    private val session: SessionStore,
) {
    suspend fun matches(
        scope: String,
        status: Int,
        gameType: Int,
        page: Int,
    ): SpectatorMatchPage {
        val params = SpectatorLobbyRules.listParams(
            scope = scope,
            status = status,
            gameType = gameType,
            page = page,
            pageSize = SpectatorLobbyRules.PAGE_SIZE,
        )
        val path = ApiQuery.path("/api/public/matches", params)
        val response: SpectatorMatchListResponse = session.optionalAuthRequest(path)
        return SpectatorMatchPage(
            items = response.list.orEmpty(),
            total = max(response.total, 0),
        )
    }

    @Serializable
    private data class SpectatorMatchListResponse(
        val total: Int = 0,
        val list: List<SpectatorMatch>? = null,
    )
}
