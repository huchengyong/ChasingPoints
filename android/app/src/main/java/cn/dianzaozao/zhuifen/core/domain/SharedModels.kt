package cn.dianzaozao.zhuifen.core.domain

import kotlinx.serialization.Serializable

/** GCJ-02 坐标；后端与小程序统一使用该坐标系。 */
data class Coordinate(
    val latitude: Double,
    val longitude: Double,
)

/** 好友主页（或他人战绩）的目标身份；`null` 表示查看自己的过往对手。 */
data class OpponentRecordTarget(
    val userId: Long,
    val name: String,
    val avatar: String,
)

/** 发起约球页可预填的对手。 */
data class ChallengeComposeTarget(
    val userId: Long,
    val nickname: String,
    val avatar: String,
    val gameType: Int? = null,
    val matchMode: String? = null,
)

/** 好友主页的身份信息来自好友列表，接口不返回目标用户自己的资料。 */
data class FriendHomepageTarget(
    val userId: Long,
    val name: String,
    val avatar: String,
    val rankName: String,
    val vipLevel: Int,
    val rankLevel: Int,
)

/** 赛果页「再来一局」带入的上下文，只接受原对手的匹配码。 */
data class ScanRematch(
    val opponentId: Long,
    val gameType: Int,
    val matchMode: String? = null,
    val visibility: String? = null,
)

/** 进行中页面透传展示的最后一次动作。 */
@Serializable
data class MatchLastAction(
    val actionType: String? = null,
    val actor: Int? = null,
    val scoreChange: Int? = null,
    val serverRevision: Long? = null,
    val description: String? = null,
)
