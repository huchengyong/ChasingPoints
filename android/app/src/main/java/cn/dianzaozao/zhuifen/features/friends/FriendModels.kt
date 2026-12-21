package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.features.opponents.OpponentRecord
import kotlinx.serialization.Serializable

// 好友模块的窄解码模型，字段与 `backend/chasing_points.api` 好友段及 iOS `FriendModels.swift` 1:1 对齐。

@Serializable
data class FriendInfo(
    val id: Long = 0L,
    val userId: Long = 0L,
    val nickname: String = "",
    val avatar: String = "",
    val rankLevel: Int = 0,
    val rankName: String = "",
    val vipLevel: Int = 0,
    val createdAt: String = "",
) {
    /** 好友的稳定用户 ID：后端 `FriendInfo` 同时给出关系记录 id 与 user_id。 */
    val friendUserId: Long
        get() = if (userId > 0L) userId else id
}

@Serializable
data class FriendListResponse(
    val success: Boolean = true,
    val total: Long = 0L,
    val list: List<FriendInfo>? = null,
)

@Serializable
data class FriendRequestInfo(
    val id: Long = 0L,
    val fromUserId: Long = 0L,
    val nickname: String = "",
    val avatar: String = "",
    val message: String = "",
    val status: Int = 0,
    val createdAt: String = "",
) {
    /** 申请人 ID 只在 `from_user_id`，拉黑时按同一规范取值。 */
    val applicantUserId: Long
        get() = fromUserId
}

@Serializable
data class FriendRequestListResponse(
    val success: Boolean = true,
    val total: Long = 0L,
    val list: List<FriendRequestInfo>? = null,
)

@Serializable
data class FriendBlacklistItem(
    val userId: Long = 0L,
    val nickname: String = "",
    val avatar: String = "",
    val createdAt: String = "",
) {
    /** 后端黑名单项只有 `user_id`，与好友列表归一成同一个字段。 */
    val friendUserId: Long
        get() = userId

    val id: Long
        get() = userId
}

@Serializable
data class FriendBlacklistResponse(
    val success: Boolean = true,
    val total: Long = 0L,
    val list: List<FriendBlacklistItem>? = null,
)

@Serializable
data class SearchUserItem(
    val userId: Long = 0L,
    val nickname: String = "",
    val avatar: String = "",
    val rankName: String = "",
    val isFriend: Boolean = false,
    val hasPendingRequest: Boolean = false,
) {
    val id: Long
        get() = userId
}

@Serializable
data class SearchUserResponse(
    val success: Boolean = true,
    val list: List<SearchUserItem>? = null,
)

@Serializable
data class FriendCommonResponse(
    val success: Boolean = true,
    val message: String? = null,
)

/** 搜索结果里的按钮状态，对应小程序 `normalizeSearchResultItem` 的 status。 */
enum class FriendSearchStatus {
    ADDABLE,
    PENDING,
    FRIEND,
}

/** 好友写操作（接受/拒绝/拉黑/发送请求/移出黑名单）的统一返回。 */
sealed interface FriendActionOutcome {
    data object Success : FriendActionOutcome
    data class Failure(val message: String) : FriendActionOutcome
}

/** 好友主页一次性读取的战绩数据。 */
data class FriendHomepageData(
    val totalMatches: Int = 0,
    val totalWins: Int = 0,
    val lastMatchAt: String = "",
    val hidden: Boolean = false,
    val opponents: List<OpponentRecord> = emptyList(),
)
