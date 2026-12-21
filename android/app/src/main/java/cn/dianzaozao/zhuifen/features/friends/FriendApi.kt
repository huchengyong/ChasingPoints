package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.opponents.OpponentListResponse
import cn.dianzaozao.zhuifen.features.opponents.OpponentRecordRules
import kotlinx.serialization.Serializable

/** 好友模块接口门面，全部经由 [SessionStore.authorizedRequest] / [SessionStore.authorizedPost]。 */
class FriendApi(
    private val session: SessionStore,
) {
    suspend fun list(page: Int): FriendListResponse =
        session.authorizedRequest(pagePath("/api/friend/list", page))

    suspend fun requests(page: Int): FriendRequestListResponse =
        session.authorizedRequest(pagePath("/api/friend/requests", page))

    suspend fun blacklist(page: Int): FriendBlacklistResponse =
        session.authorizedRequest(pagePath("/api/friend/blacklist/list", page))

    suspend fun search(keyword: String): SearchUserResponse {
        val path = ApiQuery.path("/api/friend/search", mapOf("keyword" to keyword))
        return session.authorizedRequest(path)
    }

    suspend fun sendRequest(toUserId: Long): FriendCommonResponse =
        session.authorizedPost(
            path = "/api/friend/request",
            body = SendFriendRequestBody(toUserId = toUserId, message = ""),
        )

    suspend fun accept(requestId: Long): FriendCommonResponse =
        session.authorizedPost(
            path = "/api/friend/accept",
            body = FriendRequestActionBody(requestId = requestId),
        )

    suspend fun reject(requestId: Long): FriendCommonResponse =
        session.authorizedPost(
            path = "/api/friend/reject",
            body = FriendRequestActionBody(requestId = requestId),
        )

    suspend fun delete(friendUserId: Long): FriendCommonResponse =
        session.authorizedPost(
            path = "/api/friend/delete",
            body = FriendUserIdBody(friendUserId = friendUserId),
        )

    suspend fun addToBlacklist(friendUserId: Long): FriendCommonResponse =
        session.authorizedPost(
            path = "/api/friend/blacklist",
            body = FriendUserIdBody(friendUserId = friendUserId),
        )

    suspend fun removeFromBlacklist(friendUserId: Long): FriendCommonResponse =
        session.authorizedPost(
            path = "/api/friend/unblacklist",
            body = FriendUserIdBody(friendUserId = friendUserId),
        )

    /** 好友主页直接复用目标模式的对手列表：一次拿到总场次、总胜场和战绩列表。 */
    suspend fun homepage(userId: Long): FriendHomepageData {
        if (userId <= 0L) {
            throw ApiError(
                message = "好友信息异常，请返回好友列表后重试。",
                statusCode = 404,
                reason = null,
            )
        }
        val path = ApiQuery.path(
            "/api/opponent/list",
            OpponentRecordRules.requestParams(
                page = 1,
                pageSize = HOMEPAGE_PAGE_SIZE,
                keyword = "",
                targetUserId = userId,
            ),
        )
        val response: OpponentListResponse = session.authorizedRequest(path)
        val list = response.list.orEmpty()
        val hidden = response.hidden || response.message == FriendHomepageRules.HIDDEN_TITLE
        val totalMatches = if (response.totalMatches > 0) {
            response.totalMatches
        } else {
            list.sumOf { it.totalMatches }
        }
        return FriendHomepageData(
            totalMatches = totalMatches,
            totalWins = response.totalWins,
            lastMatchAt = list.firstOrNull()?.lastMatchAt.orEmpty(),
            hidden = hidden,
            opponents = if (hidden) emptyList() else list,
        )
    }

    private fun pagePath(path: String, page: Int): String =
        ApiQuery.path(path, mapOf("page" to page, "page_size" to PAGE_SIZE))

    @Serializable
    private data class FriendUserIdBody(
        val friendUserId: Long,
    )

    @Serializable
    private data class FriendRequestActionBody(
        val requestId: Long,
    )

    @Serializable
    private data class SendFriendRequestBody(
        val toUserId: Long,
        val message: String,
    )

    companion object {
        const val PAGE_SIZE: Int = 20
        const val HOMEPAGE_PAGE_SIZE: Int = 100
    }
}
