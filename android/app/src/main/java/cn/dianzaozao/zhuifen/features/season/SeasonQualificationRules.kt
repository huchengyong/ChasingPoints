package cn.dianzaozao.zhuifen.features.season

import kotlin.math.max
import kotlin.math.min

// 1:1 迁移自 iOS `SeasonQualificationRules.swift` 与小程序 `utils/season-qualification.js`。

data class SeasonQualification(
    val hasThreshold: Boolean,
    val minMatches: Int,
    val minOpponents: Int,
    val qualified: Boolean,
    val progressText: String,
    val thresholdText: String,
)

data class SeasonLeaderboardRank(
    val rank: Int,
    val text: String,
    val unqualified: Boolean,
)

/** 榜单展示行：服务端名次与原始条目组合，未达标记录不给名次。 */
data class SeasonLeaderboardRow(
    val item: SeasonLeaderboardItem,
    val rank: SeasonLeaderboardRank,
) {
    val id: Long
        get() = item.userId
}

object SeasonQualificationRules {
    /** 门槛来自服务端赛季信息，旧赛季门槛为 0（全员参与排名）。 */
    fun qualification(season: SeasonInfo?, record: SeasonRecordInfo?): SeasonQualification {
        val minMatches = max(0, season?.qualifyMinMatches ?: 0)
        val minOpponents = max(0, season?.qualifyMinOpponents ?: 0)
        val hasThreshold = minMatches > 0
        val matches = max(0, record?.matchesPlayed ?: 0)
        val opponents = max(0, record?.distinctOpponents ?: 0)

        return SeasonQualification(
            hasThreshold = hasThreshold,
            minMatches = minMatches,
            minOpponents = minOpponents,
            qualified = !hasThreshold || record?.qualified == true,
            progressText = if (hasThreshold) {
                "场次 ${min(matches, minMatches)}/$minMatches · 不同对手 ${min(opponents, minOpponents)}/$minOpponents"
            } else {
                ""
            },
            thresholdText = if (hasThreshold) {
                "本季打满 $minMatches 场、遇到 $minOpponents 位不同对手即参与赛季排名"
            } else {
                ""
            },
        )
    }

    fun netChange(record: SeasonRecordInfo?): String {
        if (record == null) return ""
        val delta = record.endRankScore - record.startRankScore
        return if (delta > 0) "+$delta" else delta.toString()
    }

    /** 分页之间名次可能变化，同一用户只保留首次出现，避免重复行。 */
    fun mergeLeaderboard(
        current: List<SeasonLeaderboardItem>,
        incoming: List<SeasonLeaderboardItem>,
    ): List<SeasonLeaderboardItem> {
        val seen = current.mapTo(hashSetOf()) { it.userId }
        val merged = current.toMutableList()
        for (item in incoming) {
            if (seen.add(item.userId)) {
                merged.add(item)
            }
        }
        return merged
    }

    /** 服务端对未达标记录返回 rank = 0，不显示名次。 */
    fun leaderboardRank(item: SeasonLeaderboardItem): SeasonLeaderboardRank {
        val rank = max(0, item.rank)
        return SeasonLeaderboardRank(
            rank = rank,
            text = if (rank > 0) rank.toString() else "—",
            unqualified = item.qualified == false,
        )
    }
}
