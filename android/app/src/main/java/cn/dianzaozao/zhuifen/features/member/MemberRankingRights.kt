package cn.dianzaozao.zhuifen.features.member

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.Serializable

/** 单场特殊战绩。 */
data class AchievementRecord(
    val key: String,
    val label: String,
    val count: Int,
) {
    val id: String
        get() = key
}

/** 战报里的排位权益说明，迁移小程序 `utils/member-ranking-rights.js` 与 iOS `MemberRankingRights.swift`。 */
data class RankingRightsSummary(
    val badgeText: String,
    val title: String,
    val description: String,
    /** slate / blue / emerald / gold。 */
    val tone: String,
    val countedInRanking: Boolean,
    val capped: Boolean,
    val recordedAchievementsText: String,
)

/** 对局排位分结算明细行，对应后端 `MatchRankDetail`。 */
@Serializable
data class RankingRightsDetail(
    val label: String,
    val value: Int,
)

/** 排位权益说明需要读取的对局字段。 */
data class MatchRankingRightsInput(
    val matchMode: String? = null,
    val rankRulesVersion: Int? = null,
    val achievements: Map<String, Int>? = null,
    val myRankDetails: List<RankingRightsDetail>? = null,
)

object MemberRankingRights {
    private val DEFINITIONS: List<Pair<String, String>> = listOf(
        "break_clear" to "炸清",
        "continue_clear" to "接清",
        "golden_break" to "小金",
        "nine_on_break" to "大金",
        "break_50" to "单杆50+",
        "break_100" to "单杆100+",
        "break_147" to "147",
    )

    fun achievementRecords(achievements: Map<String, Int>?): List<AchievementRecord> =
        DEFINITIONS.mapNotNull { (key, label) ->
            val count = max(0, achievements?.get(key) ?: 0)
            if (count > 0) AchievementRecord(key = key, label = label, count = count) else null
        }

    fun summary(match: MatchRankingRightsInput): RankingRightsSummary {
        val records = achievementRecords(match.achievements)
        val recordText = formatRecords(records)

        if (match.matchMode == "practice") {
            return RankingRightsSummary(
                badgeText = "练习赛",
                title = "练习赛不计入排位",
                description = if (recordText.isEmpty()) {
                    "练习赛的胜负和战绩不影响排位分。"
                } else {
                    "本场记录了 $recordText，高光会保留在战报和成就里。"
                },
                tone = "slate",
                countedInRanking = false,
                capped = false,
                recordedAchievementsText = recordText,
            )
        }

        if (match.rankRulesVersion == 2) {
            return if (recordText.isEmpty()) {
                RankingRightsSummary(
                    badgeText = "只看胜负",
                    title = "本场排位只看胜负与对手实力",
                    description = "排位分由赛前胜率、赛制长度和胜负决定，会员与普通用户规则相同。",
                    tone = "slate",
                    countedInRanking = false,
                    capped = false,
                    recordedAchievementsText = "",
                )
            } else {
                RankingRightsSummary(
                    badgeText = "高光不计分",
                    title = "本场高光已记录",
                    description = "本场记录了 $recordText，高光会保留在战报和成就里；排位分只看胜负与对手实力，会员与普通用户规则相同。",
                    tone = "blue",
                    countedInRanking = false,
                    capped = false,
                    recordedAchievementsText = recordText,
                )
            }
        }

        val details = match.myRankDetails.orEmpty()
        val countedScore = details
            .filter { isAchievementRankDetail(it) }
            .sumOf { max(0, it.value) }
        val capReduction = details
            .filter { isDailyCapDetail(it) }
            .sumOf { abs(min(0, it.value)) }

        if (records.isEmpty()) {
            return RankingRightsSummary(
                badgeText = "无高光排位分",
                title = "本场没有可计入排位的特殊战绩",
                description = "本场排位只按基础分结算。",
                tone = "slate",
                countedInRanking = false,
                capped = false,
                recordedAchievementsText = "",
            )
        }

        if (countedScore > 0) {
            val capped = capReduction > 0
            return RankingRightsSummary(
                badgeText = if (capped) "已计入并触发封顶" else "高光已计入排位",
                title = if (capped) "本场高光已部分计入排位" else "本场高光已计入排位",
                description = if (capped) {
                    "本场记录了 $recordText，其中 $countedScore 分特殊战绩已计入排位，另有 $capReduction 分受到VIP特殊战绩单日上限影响。"
                } else {
                    "本场记录了 $recordText，特殊战绩分已计入排位，具体结算以排位变化明细为准。"
                },
                tone = if (capped) "gold" else "emerald",
                countedInRanking = true,
                capped = capped,
                recordedAchievementsText = recordText,
            )
        }

        return RankingRightsSummary(
            badgeText = "高光仅记录",
            title = "本场高光未计入排位",
            description = "本场记录了 $recordText，但这场排位未计入高光分。普通用户高光会保留记录，VIP用户才会按等级倍率计入。",
            tone = "blue",
            countedInRanking = false,
            capped = false,
            recordedAchievementsText = recordText,
        )
    }

    private fun isAchievementRankDetail(detail: RankingRightsDetail): Boolean =
        detail.label.contains("VIP特殊战绩分") ||
            detail.label.contains("成就奖励") ||
            detail.label.contains("特殊战绩")

    private fun isDailyCapDetail(detail: RankingRightsDetail): Boolean =
        detail.label.contains("每日封顶")

    private fun formatRecords(records: List<AchievementRecord>): String =
        records.joinToString("、") { "${it.label}x${it.count}" }
}
