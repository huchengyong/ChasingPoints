package cn.dianzaozao.zhuifen.features.rank

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.features.profile.RankInfo
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** 段位列表项，对应 `/api/public/rank/configs` 的段位配置。 */
@Serializable
data class RankItem(
    val level: Int,
    val name: String,
    val icon: String,
    val minScore: Int,
) {
    val id: Int
        get() = level
}

enum class RankGrowthState(val rawValue: String) {
    CURRENT("current"),
    REACHED("reached"),
    PENDING("pending"),
}

data class RankGrowthStep(
    val level: Int,
    val name: String,
    val icon: String,
    val minScore: Int,
    val rangeText: String,
    val state: RankGrowthState,
    val stateText: String,
) {
    val id: Int
        get() = level
}

data class RankHeroModel(
    val level: Int,
    val name: String,
    val icon: String,
    val rankScore: Int,
    val placementRemaining: Int,
    val isMax: Boolean,
    val progressPercent: Int,
    val nextName: String?,
    val nextScore: Int?,
    val earned: Int?,
    val span: Int?,
    val remaining: Int?,
    val chaseGapHint: String = "",
)

data class RankRuleStat(
    val value: String,
    val label: String,
)

data class RankRuleRow(
    val title: String,
    val description: String,
)

data class RankRuleExample(
    val title: String,
    val formula: String,
)

data class RankRules(
    val version: Int,
    val summaryStats: List<RankRuleStat>,
    val note: String,
    val detailRows: List<RankRuleRow>,
    val example: RankRuleExample,
    val notice: String,
) {
    fun withNotice(notice: String): RankRules = copy(notice = notice)
}

data class RankRulesState(
    val active: Boolean,
    val scheduled: Boolean,
    val effectiveDateText: String,
)

/** 段位说明的纯规则，逐条迁移自 `uniapp/utils/rank-explain.js` 与 iOS `RankExplainRules.swift`。 */
object RankExplainRules {
    const val MAX_RANK_LEVEL: Int = 6

    private const val RULES_VERSION_LEGACY = 1
    private const val RULES_VERSION_V2 = 2

    /** 旧规则：只在排位规则 V2 生效前展示。 */
    val legacyRules = RankRules(
        version = RULES_VERSION_LEGACY,
        summaryStats = listOf(
            RankRuleStat(value = "+8～40", label = "胜方基础分"),
            RankRuleStat(value = "约一半", label = "败方基础扣分"),
            RankRuleStat(value = "+500", label = "每日上涨上限"),
        ),
        note = "实际结算还会受到完成局数、同一对手场次、对手剩余排位分和会员特殊战绩影响。",
        detailRows = listOf(
            RankRuleRow(title = "完成局数", description = "胜方基础分随完成局数递增，最低 +8，最高 +40。"),
            RankRuleRow(title = "败方扣分", description = "败方扣胜方基础分的一半；排位分不会低于 0。"),
            RankRuleRow(
                title = "同一对手",
                description = "当天同一对手前 2 场按 100% 结算，第 3 场按 80%，第 4～6 场按 30%（只缩减胜方加分），第 7 场起不计排位分和胜率。",
            ),
            RankRuleRow(title = "对手剩余分", description = "对手剩余排位分不足时，胜方实际基础分会相应降低，最低 +2。"),
            RankRuleRow(
                title = "会员特殊战绩",
                description = "会员赢球时，特殊战绩按会员等级倍率计入排位分，单日最多 200 分；输球不计，普通用户只记录不计分。",
            ),
            RankRuleRow(title = "每日封顶", description = "每个球种每天最多上涨 500 排位分。"),
        ),
        example = RankRuleExample(
            title = "算分示例 · 5 局制胜利",
            formula = "基础分 +20；若这是当天与同一对手的第 3 场，则按 80% 结算为 +16。",
        ),
        notice = "",
    )

    /** 排位规则 V2：示例分值来自服务端同一公式。 */
    val ratingV2Rules = RankRules(
        version = RULES_VERSION_V2,
        summaryStats = listOf(
            RankRuleStat(value = "±45", label = "抢 5 同分胜负"),
            RankRuleStat(value = "+68", label = "赢高 500 分的对手"),
            RankRuleStat(value = "10 场", label = "定级赛涨跌加倍"),
        ),
        note = "排位分只看胜负和对手实力：赢比你强的人加得多，输给比你强的人扣得少，赛制越长分值越大。会员身份和特殊战绩都不影响排位分。",
        detailRows = listOf(
            RankRuleRow(
                title = "赛前胜率",
                description = "按双方排位分算出赛前胜率：分差 500 分时，高分方单局胜率约 61%，抢 5 约 76%。结果越出乎意料，分数变化越大。",
            ),
            RankRuleRow(
                title = "赛制分值",
                description = "同分对手胜负：抢 1 为 ±20，抢 3 为 ±35，抢 5 为 ±45，抢 9 为 ±60，更长赛制按抢 9 计。5:0 与 5:4 分值相同；自由局按赢局较多一方的局数计。",
            ),
            RankRuleRow(
                title = "定级赛",
                description = "每个球种前 10 场为定级赛，涨跌加倍；已定级的球手遇到定级中的对手，涨跌减半。",
            ),
            RankRuleRow(
                title = "同一对手",
                description = "当天同一对手前 2 场按 100% 结算，第 3 场按 80%，第 4～6 场按 30%，双方同比例；第 7 场起不计排位分和胜率。",
            ),
            RankRuleRow(title = "每日封顶", description = "每个球种每天最多上涨 500 排位分；排位分不会低于 0。"),
            RankRuleRow(
                title = "高光不计分",
                description = "炸清、接清、单杆等高光照常记录在战报和成就里，但不改变排位分，会员与普通用户规则相同。",
            ),
            RankRuleRow(
                title = "赛季排名",
                description = "赛季内该球种打满 5 场、遇到至少 3 位不同对手才参与赛季排名与称号；排位分跨赛季延续，不做重置。",
            ),
        ),
        example = RankRuleExample(
            title = "算分示例 · 抢 5",
            formula = "两人同分时胜方 +45、负方 −45；你比对手低 500 分并获胜得 +68；输给比你高 500 分的对手只扣 21。",
        ),
        notice = "",
    )

    /** 成长路径：按王者到青铜的顺序返回六级段位，每一级带分数区间与状态。 */
    fun growthPath(
        rankList: List<RankItem>,
        currentLevel: Int,
        rankScore: Int,
    ): List<RankGrowthStep> {
        val ascending = normalized(rankList)
        val steps = ascending.mapIndexed { index, item ->
            val rangeText = if (index + 1 < ascending.size) {
                val upper = ascending[index + 1]
                "${item.minScore}–${upper.minScore - 1} 分"
            } else {
                "${item.minScore} 分以上"
            }
            val state = when {
                item.level == currentLevel -> RankGrowthState.CURRENT
                rankScore >= item.minScore -> RankGrowthState.REACHED
                else -> RankGrowthState.PENDING
            }
            RankGrowthStep(
                level = item.level,
                name = item.name,
                icon = item.icon,
                minScore = item.minScore,
                rangeText = rangeText,
                state = state,
                stateText = stateText(state),
            )
        }
        return steps.reversed()
    }

    /** 英雄卡展示模型：等级 1–5 计算级内进度，等级 6 返回满级状态。 */
    fun heroModel(
        rankInfo: RankInfo?,
        rankList: List<RankItem>,
    ): RankHeroModel? {
        if (rankInfo == null) return null

        val level = rankInfo.level
        val isMax = level >= MAX_RANK_LEVEL
        val placementRemaining = max(0, rankInfo.placementRemaining ?: 0)
        val chaseGapHint = formatChaseGapHint(
            enabled = rankInfo.chasePointsEnabled,
            chaseLine = rankInfo.chaseLine,
            chaseGap = rankInfo.chaseGap,
        )
        if (isMax) {
            return RankHeroModel(
                level = level,
                name = rankInfo.name,
                icon = rankInfo.icon,
                rankScore = rankInfo.rankScore,
                placementRemaining = placementRemaining,
                isMax = true,
                progressPercent = 100,
                nextName = null,
                nextScore = null,
                earned = null,
                span = null,
                remaining = null,
                chaseGapHint = chaseGapHint,
            )
        }

        val currentConfig = normalized(rankList).firstOrNull { it.level == level }
        val minScore = currentConfig?.minScore ?: 0
        val nextScore = rankInfo.nextScore
        val earned = max(0, rankInfo.rankScore - minScore)
        val span = max(0, nextScore - minScore)
        val progressPercent = if (span > 0) {
            clampPercent((earned * 100.0) / span.toDouble())
        } else {
            clampPercent(rankInfo.progress.toDouble())
        }

        return RankHeroModel(
            level = level,
            name = rankInfo.name,
            icon = rankInfo.icon,
            rankScore = rankInfo.rankScore,
            placementRemaining = placementRemaining,
            isMax = false,
            progressPercent = progressPercent,
            nextName = rankInfo.nextName,
            nextScore = nextScore,
            earned = earned,
            span = span,
            remaining = max(0, nextScore - rankInfo.rankScore),
            chaseGapHint = chaseGapHint,
        )
    }

    /** 优先按生效时刻判断 V2 是否已生效或已排期。 */
    fun rulesState(
        rulesVersion: Int,
        rulesEffectiveAt: String,
        now: Instant,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): RankRulesState {
        val effectiveAt = AppFormat.parseDateTime(rulesEffectiveAt)
            ?: return RankRulesState(
                active = rulesVersion == RULES_VERSION_V2,
                scheduled = false,
                effectiveDateText = "",
            )
        val active = !now.isBefore(effectiveAt)
        return RankRulesState(
            active = active,
            scheduled = !active,
            effectiveDateText = formatEffectiveDate(effectiveAt, zoneId = zoneId),
        )
    }

    /** 选择要展示的计分规则与规则切换提示。 */
    fun rules(
        rulesVersion: Int,
        rulesEffectiveAt: String,
        now: Instant,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): RankRules {
        val state = rulesState(
            rulesVersion = rulesVersion,
            rulesEffectiveAt = rulesEffectiveAt,
            now = now,
            zoneId = zoneId,
        )
        if (state.active) {
            val notice = if (state.effectiveDateText.isEmpty()) {
                ""
            } else {
                "新排位规则已于${state.effectiveDateText}生效，此前的赛季成绩与称号保持不变。"
            }
            return ratingV2Rules.withNotice(notice)
        }
        val notice = if (state.scheduled) {
            "新排位规则将于${state.effectiveDateText}起生效：排位分改为按对手实力计算，生效时用新规则重算你的历史排位确定初始分，前 10 场为定级赛。"
        } else {
            ""
        }
        return legacyRules.withNotice(notice)
    }

    internal fun formatChaseGapHint(
        enabled: Boolean?,
        chaseLine: Int?,
        chaseGap: Int?,
    ): String {
        if (enabled != true || chaseLine == null || chaseLine <= 0) return ""
        val gap = max(0, chaseGap ?: 0)
        return if (gap == 0) {
            "本季追分线 $chaseLine 分 · 下场赢球即可刷新最高赚追分值"
        } else {
            "本季追分线 $chaseLine 分 · 再追 $gap 分刷新最高"
        }
    }

    private fun normalized(rankList: List<RankItem>): List<RankItem> =
        rankList.filter { it.level > 0 }.sortedBy { it.level }

    private fun stateText(state: RankGrowthState): String = when (state) {
        RankGrowthState.CURRENT -> "当前"
        RankGrowthState.REACHED -> "已达成"
        RankGrowthState.PENDING -> "待晋级"
    }

    private fun clampPercent(value: Double): Int {
        if (!value.isFinite()) return 0
        return min(100, max(0, value.roundToInt()))
    }

    private fun formatEffectiveDate(instant: Instant, zoneId: ZoneId): String {
        val zdt = instant.atZone(zoneId)
        return "${zdt.year}年${zdt.monthValue}月${zdt.dayOfMonth}日"
    }
}
