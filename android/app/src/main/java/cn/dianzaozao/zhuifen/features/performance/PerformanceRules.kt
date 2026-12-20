package cn.dianzaozao.zhuifen.features.performance

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// 1:1 迁移自 iOS `PerformanceRules.swift` 与小程序 `utils/member-performance-view.js`。

enum class PerformanceTone(val rawValue: String) {
    UP("up"),
    DOWN("down"),
    FLAT("flat"),
}

data class PerformanceRatingView(
    val available: Boolean,
    val value: String,
    val qualifier: String,
    val text: String,
)

data class PerformanceSummaryView(
    val available: Boolean,
    val sampleText: String,
    val wins: Int,
    val expectedText: String,
    val diffText: String,
    val tone: PerformanceTone,
    val headline: String,
    val rating: PerformanceRatingView,
    val ratingHint: String,
)

enum class PerformanceMonthStatus(val rawValue: String) {
    READY("ready"),
    INCOMPLETE("incomplete"),
    INSUFFICIENT("insufficient"),
}

data class PerformanceMonthBar(
    val month: String,
    val label: String,
    val isCurrent: Boolean,
    val status: PerformanceMonthStatus,
    val sampleCount: Int,
    val ratingText: String,
    val qualifier: String,
    /** 当月表现分在共享刻度里的位置；不可用时为 0.0。 */
    val heightPercent: Double,
    val ratingValue: Int?,
    val endRankScore: Int,
    /** 月末排位分在共享刻度里的位置；为 0 时没有点。 */
    val dotPercent: Double?,
    val note: String,
) {
    val id: String
        get() = month
}

data class PerformanceMonthChart(
    val hasData: Boolean,
    val scaleMin: Int,
    val scaleMax: Int,
    val bars: List<PerformanceMonthBar>,
)

enum class PerformanceNotableKind(val rawValue: String) {
    BEST_WIN("best_win"),
    WORST_LOSS("worst_loss"),
}

data class PerformanceNotableMatchView(
    val kind: PerformanceNotableKind,
    val title: String,
    val matchId: Long,
    val opponentName: String,
    val opponentAvatar: String,
    val headline: String,
    val detail: String,
    val playedAt: String,
) {
    val id: PerformanceNotableKind
        get() = kind
}

data class PerformancePreview(
    val monthText: String,
    val available: Boolean,
    val ratingText: String,
    val qualifier: String,
    val value: String,
    val sampleCount: Int,
    val hint: String,
)

data class PerformanceLockedView(
    val sampleText: String,
    val hasSamples: Boolean,
    val features: List<String>,
    val preview: PerformancePreview,
    val showPurchase: Boolean,
)

object PerformanceRules {
    const val sampleCap: Int = 200
    const val minSummarySamples: Int = 5
    const val minMonthSamples: Int = 3
    const val monthFootnote: String =
        "每月满 $minMonthSamples 场排位才显示表现分；读取上限内放不下的月份会标为数据不全。"
    const val note: String = "表现分只反映这段时间打出的水平，不改变排位分。"

    val features: List<String> = listOf(
        "近 90 天实际胜场与期望胜场对比",
        "近 90 天表现分",
        "最佳胜利与爆冷失利",
        "最近 6 个月实力曲线",
    )

    /** 失效版本：对局结算（rank）或会员状态变化（member）后，下一次进入页面回源。 */
    fun version(rankVersion: Int, memberVersion: Int): String =
        "$rankVersion:$memberVersion"

    fun formatSampleCount(count: Int): String {
        val value = max(0, count)
        return if (value >= sampleCap) "${sampleCap}+" else value.toString()
    }

    /** 表现分的展示：精确值直接显示；全胜/全负按求解边界显示「至少 / 至多」；样本不足为空。 */
    fun resolveRatingView(rating: PerformanceRating?): PerformanceRatingView {
        if (rating == null) {
            return PerformanceRatingView(
                available = false,
                value = "",
                qualifier = "",
                text = "—",
            )
        }
        val value = rating.rating.toString()
        val qualifier = when (rating.bound) {
            "at_least" -> "至少"
            "at_most" -> "至多"
            else -> ""
        }
        return PerformanceRatingView(
            available = true,
            value = value,
            qualifier = qualifier,
            text = if (qualifier.isEmpty()) value else "$qualifier$value",
        )
    }

    /** 90 天摘要：实际胜场与期望胜场的差值，以及一句口径明确的解读。 */
    fun resolveSummaryView(
        summary: PerformanceSummary?,
        sampleCount: Int,
    ): PerformanceSummaryView {
        val samples = max(0, sampleCount)
        if (summary == null) {
            return PerformanceSummaryView(
                available = false,
                sampleText = formatSampleCount(samples),
                wins = 0,
                expectedText = "",
                diffText = "",
                tone = PerformanceTone.FLAT,
                headline = "",
                rating = resolveRatingView(null),
                ratingHint = "",
            )
        }

        val diff = summary.winsDiff
        val tone = when {
            diff >= 0.5 -> PerformanceTone.UP
            diff <= -0.5 -> PerformanceTone.DOWN
            else -> PerformanceTone.FLAT
        }
        val headline = when (tone) {
            PerformanceTone.UP -> "近 90 天打得比对手实力预期更好"
            PerformanceTone.DOWN -> "近 90 天赢的场次略少于对手实力预期"
            PerformanceTone.FLAT -> "近 90 天的战绩与对手实力预期基本一致"
        }
        val rating = resolveRatingView(summary.rating)

        return PerformanceSummaryView(
            available = true,
            sampleText = formatSampleCount(samples),
            wins = max(0, summary.wins),
            expectedText = toFixed1(summary.expectedWins),
            diffText = formatSigned(diff),
            tone = tone,
            headline = headline,
            rating = rating,
            ratingHint = if (rating.available) {
                ""
            } else {
                "近 90 天样本不足 $minSummarySamples 场，打满后显示表现分"
            },
        )
    }

    /**
     * 6 个月实力曲线：柱是当月表现分，点是月末排位分。柱与点共用同一个刻度，刻度按数据范围向外取整到 100。
     * 样本不足或被读取上限截断的月份不画柱，并说明原因，避免把残缺数据当成水平。
     */
    fun buildMonthChart(months: List<PerformanceMonthItem>?): PerformanceMonthChart {
        val list = months.orEmpty()
        val values = mutableListOf<Int>()
        for (item in list) {
            val rating = resolveRatingView(item.rating)
            if (rating.available && item.incomplete != true) {
                values.add(item.rating?.rating ?: 0)
            }
            if (item.endRankScore > 0) {
                values.add(item.endRankScore)
            }
        }
        val minValue = values.minOrNull()
        val maxValue = values.maxOrNull()
        if (minValue == null || maxValue == null) {
            return PerformanceMonthChart(
                hasData = false,
                scaleMin = 0,
                scaleMax = 0,
                bars = emptyList(),
            )
        }

        var scaleMin = floor((minValue.toDouble() - 50.0) / 100.0).toInt() * 100
        var scaleMax = ceil((maxValue.toDouble() + 50.0) / 100.0).toInt() * 100
        if (scaleMax - scaleMin < 200) scaleMax = scaleMin + 200
        scaleMin = max(0, scaleMin)

        val bars = list.mapIndexed { index, item ->
            val rating = resolveRatingView(item.rating)
            val incomplete = item.incomplete == true
            val endRankScore = max(0, item.endRankScore)
            val sampleCount = max(0, item.sampleCount)
            val ready = rating.available && !incomplete
            val status = when {
                ready -> PerformanceMonthStatus.READY
                incomplete -> PerformanceMonthStatus.INCOMPLETE
                else -> PerformanceMonthStatus.INSUFFICIENT
            }
            val ratingValue = if (ready) item.rating?.rating else null

            PerformanceMonthBar(
                month = item.month,
                label = chartMonthLabel(item.month),
                isCurrent = index == list.lastIndex,
                status = status,
                sampleCount = sampleCount,
                ratingText = if (ready) rating.text else "—",
                qualifier = if (ready) rating.qualifier else "",
                heightPercent = ratingValue?.let {
                    toPercent(it.toDouble(), min = scaleMin.toDouble(), max = scaleMax.toDouble())
                } ?: 0.0,
                ratingValue = ratingValue,
                endRankScore = endRankScore,
                dotPercent = if (endRankScore > 0) {
                    toPercent(endRankScore.toDouble(), min = scaleMin.toDouble(), max = scaleMax.toDouble())
                } else {
                    null
                },
                note = when {
                    ready -> ""
                    incomplete -> "数据不全"
                    else -> "样本不足"
                },
            )
        }

        return PerformanceMonthChart(
            hasData = true,
            scaleMin = scaleMin,
            scaleMax = scaleMax,
            bars = bars,
        )
    }

    /** 最佳胜利 / 爆冷失利：展示对手、赛前对手排位分与赛前整场胜率。 */
    fun resolveNotableMatchView(
        item: PerformanceMatchItem?,
        kind: PerformanceNotableKind,
    ): PerformanceNotableMatchView? {
        if (item == null) return null
        val rateText = percentText(item.expectedWinRate)
        val name = item.opponentName.ifEmpty { "对手" }
        val isWin = kind == PerformanceNotableKind.BEST_WIN

        return PerformanceNotableMatchView(
            kind = kind,
            title = if (isWin) "最佳胜利" else "爆冷失利",
            matchId = item.matchId,
            opponentName = name,
            opponentAvatar = item.opponentAvatar,
            headline = if (isWin) "击败 $name" else "负于 $name",
            detail = if (isWin) {
                "对手赛前排位分 ${item.opponentBeforeScore}，赛前你的胜率只有 $rateText"
            } else {
                "对手赛前排位分 ${item.opponentBeforeScore}，赛前你的胜率有 $rateText"
            },
            playedAt = item.playedAt,
        )
    }

    /**
     * 锁定态（非有效会员）：只展示权益说明、服务端给出的样本数与本月表现分预览。
     * 开通入口是否出现完全由调用方传入的合规开关决定，页面不自行判断。
     */
    fun resolveLockedView(
        response: PerformanceResponse?,
        canShowPurchase: Boolean,
    ): PerformanceLockedView {
        val samples = max(0, response?.sampleCount ?: 0)
        val preview = response?.monthPreview
        val previewRating = resolveRatingView(preview?.rating)
        val previewSamples = max(0, preview?.sampleCount ?: 0)
        val rawMonth = preview?.month.orEmpty()
        val monthText = if (rawMonth.isNotEmpty()) monthLabel(rawMonth) else "本月"

        return PerformanceLockedView(
            sampleText = formatSampleCount(samples),
            hasSamples = samples > 0,
            features = features,
            preview = PerformancePreview(
                monthText = monthText,
                available = previewRating.available,
                ratingText = previewRating.text,
                qualifier = previewRating.qualifier,
                value = previewRating.value,
                sampleCount = previewSamples,
                hint = if (previewRating.available) {
                    "基于${monthText}已打的 $previewSamples 场排位"
                } else {
                    "${monthText}已打 $previewSamples 场排位，满 $minMonthSamples 场后显示表现分"
                },
            ),
            showPurchase = canShowPurchase,
        )
    }

    // 私有辅助

    private fun toPercent(value: Double, min: Double, max: Double): Double {
        if (max <= min) return 0.0
        return min(100.0, max(0.0, (value - min) / (max - min) * 100.0))
    }

    private fun formatSigned(value: Double): String {
        val rounded = toFixed1(abs(value)).toDoubleOrNull() ?: 0.0
        if (rounded == 0.0) return toFixed1(0.0)
        val sign = if (value > 0.0) "+" else "-"
        return "$sign${toFixed1(rounded)}"
    }

    private fun toFixed1(value: Double): String =
        String.format(Locale.US, "%.1f", value)

    private fun percentText(value: Double): String {
        val text = if (floor(value) == value) value.toInt().toString() else toFixed1(value)
        return "$text%"
    }

    /** 曲线列标签：`YYYY-MM` 取月份数字，非法值原样展示。 */
    private fun chartMonthLabel(month: String): String {
        val number = monthNumber(month)
        return if (number != null && number in 1..12) "${number}月" else month
    }

    /** 预览月份标签：无法解析时回落到「本月」。 */
    private fun monthLabel(month: String): String {
        val number = monthNumber(month)
        return if (number != null && number in 1..12) "${number}月" else "本月"
    }

    private fun monthNumber(month: String): Int? {
        if (month.length < 7) return null
        return month.substring(5, 7).toIntOrNull()
    }
}
