package cn.dianzaozao.zhuifen.features.stats

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// 1:1 迁移自 iOS `StatsDetailRules.swift` 与小程序 `utils/stats-detail.js`。

enum class StatsLoadingMode {
    INITIAL,
    REFRESHING,
    IDLE,
}

data class StatsDurationValues(
    val average: Int,
    val fastest: Int,
    val longest: Int,
    val total: Int,
)

data class StatsOpponentStrengthRow(
    val index: Int,
    val tierName: String,
    val matches: Int,
    val wins: Int,
    val winRate: Double,
) {
    val id: Int
        get() = index
}

data class StatsHighScoreSummary(
    val personalBest: Int?,
    val monthBest: Int?,
)

data class StatsTrendCell(
    val dateKey: String,
    val day: Int,
    val isCurrentMonth: Boolean,
    val winCount: Int,
    val lossCount: Int,
    val drawCount: Int,
    val matchCount: Int,
) {
    val id: String
        get() = dateKey
    val hasMatches: Boolean
        get() = matchCount > 0
}

data class StatsTrendSummary(
    val matchCount: Int,
    val winCount: Int,
    val lossCount: Int,
    val drawCount: Int,
    val winRate: Int,
)

data class StatsTrendCalendar(
    val monthKey: String,
    val title: String,
    val weekdays: List<String>,
    val summary: StatsTrendSummary,
    val cells: List<StatsTrendCell>,
)

data class StatsRankDay(
    val dateKey: String,
    val day: Int,
    val label: String,
    val delta: Int,
    val hasChange: Boolean,
    val isUp: Boolean,
    val isDown: Boolean,
    val heightPercent: Int,
    val showTick: Boolean,
) {
    val id: String
        get() = dateKey
}

data class StatsRankSummary(
    val netDelta: Int,
    val upDays: Int,
    val downDays: Int,
    val maxGain: Int,
    val maxLoss: Int,
)

data class StatsRankDeltaChart(
    val monthKey: String,
    val title: String,
    val maxAbsDelta: Int,
    val summary: StatsRankSummary,
    val days: List<StatsRankDay>,
)

data class StatsRankTrend(
    val currentScore: Int?,
    val peakScore: Int?,
)

object StatsDetailRules {
    val weekdays: List<String> = listOf("日", "一", "二", "三", "四", "五", "六")

    private val MONTH_KEY_REGEX = Regex("^\\d{4}-\\d{2}$")

    fun loadingMode(hasLoadedOnce: Boolean, isFetching: Boolean): StatsLoadingMode {
        if (!isFetching) return StatsLoadingMode.IDLE
        return if (hasLoadedOnce) StatsLoadingMode.REFRESHING else StatsLoadingMode.INITIAL
    }

    fun shouldApplyResponse(requestId: Int, latestRequestId: Int): Boolean =
        requestId == latestRequestId

    fun normalizeDurationStats(stats: StatsDurationStats?): StatsDurationValues =
        StatsDurationValues(
            average = stats?.averageSeconds ?: 0,
            fastest = stats?.fastestSeconds ?: 0,
            longest = stats?.longestSeconds ?: 0,
            total = stats?.totalMatches ?: 0,
        )

    fun normalizeOpponentStrengthStats(
        list: List<StatsOpponentStrengthItem>?,
    ): List<StatsOpponentStrengthRow> =
        list.orEmpty().mapIndexed { index, item ->
            StatsOpponentStrengthRow(
                index = index,
                tierName = item.rankRange.ifEmpty { "段位${index + 1}" },
                matches = item.matches,
                wins = item.wins,
                winRate = item.winRate,
            )
        }

    fun normalizeGameTypeStats(
        list: List<StatsGameTypeStats>?,
    ): Map<Int, StatsGameTypeStats> {
        val map = linkedMapOf<Int, StatsGameTypeStats>()
        for (item in list.orEmpty()) {
            if (GameTypeCatalog.isSupported(item.gameType)) {
                map[item.gameType] = item
            }
        }
        return map
    }

    /** 个人最佳取列表首项（服务端按分数倒序返回），本月最佳按当前自然月前缀筛选。 */
    fun normalizeHighScoreStats(
        list: List<StatsHighScoreRecord>?,
        now: Instant,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): StatsHighScoreSummary {
        val records = list.orEmpty()
        val monthKey = AppFormat.monthKey(now, zoneId = zoneId)
        var monthBest: Int? = null
        for (item in records) {
            if (item.matchTime.isNotEmpty() && AppFormat.monthKey(item.matchTime, zoneId = zoneId) == monthKey) {
                monthBest = max(monthBest ?: item.score, item.score)
            }
        }
        return StatsHighScoreSummary(
            personalBest = records.firstOrNull()?.score,
            monthBest = monthBest,
        )
    }

    fun shiftMonthKey(
        monthKey: String,
        offset: Int,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val parts = monthComponents(monthKey)
            ?: monthComponents(AppFormat.monthKey(now, zoneId = zoneId))
            ?: return AppFormat.monthKey(now, zoneId = zoneId)
        val shifted = YearMonth.of(parts.first, parts.second).plusMonths(offset.toLong())
        return String.format(Locale.US, "%04d-%02d", shifted.year, shifted.monthValue)
    }

    fun trendCalendar(
        matches: List<StatsTrendPoint>,
        monthKey: String,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): StatsTrendCalendar {
        val resolved = resolveMonth(
            dates = matches.map { it.matchTime },
            monthKey = monthKey,
            now = now,
            zoneId = zoneId,
        )
        val currentKey = String.format(Locale.US, "%04d-%02d", resolved.first, resolved.second)

        val byDay = linkedMapOf<String, DayTally>()
        var winCount = 0
        var lossCount = 0
        var drawCount = 0

        for (item in matches) {
            val instant = AppFormat.parseDateTime(item.matchTime, zoneId = zoneId) ?: continue
            if (AppFormat.monthKey(instant, zoneId = zoneId) != currentKey) continue
            val key = AppFormat.dayKey(instant, zoneId = zoneId)
            val tally = byDay.getOrPut(key) { DayTally() }
            when (item.result) {
                1 -> {
                    tally.wins += 1
                    winCount += 1
                }
                2 -> {
                    tally.losses += 1
                    lossCount += 1
                }
                else -> {
                    tally.draws += 1
                    drawCount += 1
                }
            }
            tally.count += 1
        }

        val matchCount = winCount + lossCount + drawCount
        val summary = StatsTrendSummary(
            matchCount = matchCount,
            winCount = winCount,
            lossCount = lossCount,
            drawCount = drawCount,
            winRate = if (matchCount > 0) {
                ((winCount.toDouble() / matchCount.toDouble()) * 100.0).roundToInt()
            } else {
                0
            },
        )

        val firstDay = LocalDate.of(resolved.first, resolved.second, 1)
        // 周首为周日：DayOfWeek 中 MONDAY=1..SATURDAY=6, SUNDAY=7 → % 7 后 SUNDAY=0, MONDAY=1..SATURDAY=6。
        val leadingDays = (firstDay.dayOfWeek.value % 7).toLong()
        val startDate = firstDay.minusDays(leadingDays)

        val cells = (0 until 42).map { index ->
            val date = startDate.plusDays(index.toLong())
            val key = String.format(Locale.US, "%04d-%02d-%02d", date.year, date.monthValue, date.dayOfMonth)
            val cellMonthKey = String.format(Locale.US, "%04d-%02d", date.year, date.monthValue)
            val tally = byDay[key]
            StatsTrendCell(
                dateKey = key,
                day = date.dayOfMonth,
                isCurrentMonth = cellMonthKey == currentKey,
                winCount = tally?.wins ?: 0,
                lossCount = tally?.losses ?: 0,
                drawCount = tally?.draws ?: 0,
                matchCount = tally?.count ?: 0,
            )
        }

        return StatsTrendCalendar(
            monthKey = currentKey,
            title = "${resolved.first}年${resolved.second}月",
            weekdays = weekdays,
            summary = summary,
            cells = cells,
        )
    }

    fun rankDeltaChart(
        points: List<StatsTrendPoint>,
        monthKey: String,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): StatsRankDeltaChart {
        val changes = normalizeRankChanges(points)
        val resolved = resolveMonth(
            dates = changes.map { it.first },
            monthKey = monthKey,
            now = now,
            zoneId = zoneId,
        )
        val currentKey = String.format(Locale.US, "%04d-%02d", resolved.first, resolved.second)
        val daysInMonth = YearMonth.of(resolved.first, resolved.second).lengthOfMonth()

        val byDate = linkedMapOf<String, Int>()
        for ((dateText, delta) in changes) {
            val instant = AppFormat.parseDateTime(dateText, zoneId = zoneId) ?: continue
            if (AppFormat.monthKey(instant, zoneId = zoneId) != currentKey) continue
            val key = AppFormat.dayKey(instant, zoneId = zoneId)
            byDate[key] = (byDate[key] ?: 0) + delta
        }

        val deltas = byDate.values.toList()
        val maxAbsDelta = deltas.fold(0) { acc, v -> max(acc, abs(v)) }
        val days = (1..max(daysInMonth, 1)).map { day ->
            val dateKey = "$currentKey-${String.format(Locale.US, "%02d", day)}"
            val delta = byDate[dateKey] ?: 0
            val absDelta = abs(delta)
            StatsRankDay(
                dateKey = dateKey,
                day = day,
                label = "${day}日",
                delta = delta,
                hasChange = delta != 0,
                isUp = delta > 0,
                isDown = delta < 0,
                heightPercent = if (maxAbsDelta > 0) {
                    max(8, ((absDelta.toDouble() / maxAbsDelta.toDouble()) * 100.0).roundToInt())
                } else {
                    0
                },
                showTick = day == 1 || day == 10 || day == 20 || day == daysInMonth,
            )
        }

        return StatsRankDeltaChart(
            monthKey = currentKey,
            title = "${resolved.first}年${resolved.second}月",
            maxAbsDelta = maxAbsDelta,
            summary = StatsRankSummary(
                netDelta = deltas.sum(),
                upDays = deltas.count { it > 0 },
                downDays = deltas.count { it < 0 },
                maxGain = deltas.fold(0) { acc, v -> max(acc, v) },
                maxLoss = deltas.fold(0) { acc, v -> min(acc, v) },
            ),
            days = days,
        )
    }

    fun rankTrend(points: List<StatsTrendPoint>): StatsRankTrend {
        val scores = points.mapNotNull { it.rankScore }
        return StatsRankTrend(
            currentScore = scores.firstOrNull(),
            peakScore = scores.maxOrNull(),
        )
    }

    fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return "—"
        val totalMinutes = seconds / 60
        if (totalMinutes < 1) return "${seconds}秒"
        if (totalMinutes < 60) return "${totalMinutes}分"

        val hours = totalMinutes / 60
        val remainMinutes = totalMinutes % 60
        if (hours < 24) {
            return if (remainMinutes > 0) {
                "${hours}小时${remainMinutes}分"
            } else {
                "${hours}小时"
            }
        }

        val days = hours / 24
        val remainHours = hours % 24
        return if (remainHours > 0) {
            "${days}天${remainHours}小时"
        } else {
            "${days}天"
        }
    }

    /** 保留两位小数，去掉无意义的尾零，整数不带小数点。 */
    fun formatPercent(value: Double): String {
        if (!value.isFinite()) return "0"
        val scaled = abs(value * 100.0)
        val roundedInt = floor(scaled + 0.5).toLong() * (if (value < 0.0) -1L else 1L)
        if (roundedInt % 100L == 0L) {
            return (roundedInt / 100L).toString()
        }
        val rounded = roundedInt.toDouble() / 100.0
        var text = String.format(Locale.US, "%.2f", rounded)
        while (text.endsWith('0')) text = text.dropLast(1)
        if (text.endsWith('.')) text = text.dropLast(1)
        return text
    }

    private class DayTally(
        var wins: Int = 0,
        var losses: Int = 0,
        var draws: Int = 0,
        var count: Int = 0,
    )

    private fun normalizeRankChanges(points: List<StatsTrendPoint>): List<Pair<String, Int>> =
        points.mapIndexed { index, item ->
            val previous = points.getOrNull(index + 1)
            val previousScore = previous?.rankScore ?: item.rankScore ?: 0
            val score = item.rankScore ?: 0
            item.matchTime to (score - previousScore)
        }

    private fun resolveMonth(
        dates: List<String>,
        monthKey: String,
        now: Instant,
        zoneId: ZoneId,
    ): Pair<Int, Int> {
        monthComponents(monthKey)?.let { return it }
        val parsed = dates.firstNotNullOfOrNull { AppFormat.parseDateTime(it, zoneId = zoneId) }
        val date = (parsed ?: now).atZone(zoneId)
        return date.year to date.monthValue
    }

    private fun monthComponents(monthKey: String): Pair<Int, Int>? {
        if (!MONTH_KEY_REGEX.matches(monthKey)) return null
        val parts = monthKey.split('-')
        if (parts.size != 2) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        if (month !in 1..12) return null
        return year to month
    }
}
