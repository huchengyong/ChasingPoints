package cn.dianzaozao.zhuifen.features.ranking

import kotlinx.serialization.Serializable

/**
 * 排行榜单条记录，字段与 `backend/chasing_points.api` 的 `LeaderboardItem` 对齐。
 */
@Serializable
data class LeaderboardItem(
    val rank: Int = 0,
    val userId: Long = 0L,
    val nickname: String = "",
    val avatar: String = "",
    val rankLevel: Int = 0,
    val rankName: String = "",
    val rankScore: Int = 0,
    val winRate: Int = 0,
    /** 旧服务端可能不返回会员等级。 */
    val vipLevel: Int? = null,
) {
    val id: Long
        get() = userId
}

/**
 * 排行榜单页数据。
 */
data class LeaderboardPage(
    val total: Int,
    val topThree: List<LeaderboardItem>,
    val myRanking: LeaderboardItem?,
    val list: List<LeaderboardItem>,
)

/**
 * 领奖台位置：显示顺序固定为第二名、第一名、第三名，缺位留空。
 */
data class PodiumSlot(
    val placement: String,
    val rank: Int,
    val user: LeaderboardItem?,
) {
    val id: String
        get() = placement

    companion object {
        private val PLACEMENTS = listOf("second", "first", "third")
        private val SOURCE_INDEX = mapOf(
            "second" to 1,
            "first" to 0,
            "third" to 2,
        )

        /** 对应小程序 `buildLeaderboardPodiumSlots` 与 iOS `PodiumSlot.build`：固定三个位置，缺位留空。 */
        fun build(topThree: List<LeaderboardItem>): List<PodiumSlot> {
            val normalized = topThree.take(3)
            return PLACEMENTS.map { placement ->
                val index = SOURCE_INDEX[placement] ?: 0
                PodiumSlot(
                    placement = placement,
                    rank = index + 1,
                    user = normalized.getOrNull(index),
                )
            }
        }
    }
}
