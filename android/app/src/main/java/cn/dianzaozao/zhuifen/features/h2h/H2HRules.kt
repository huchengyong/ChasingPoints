package cn.dianzaozao.zhuifen.features.h2h

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.features.match.history.MatchListItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/** 迁移自 `uniapp/utils/h2h-copywriting.js`、`h2h-view-model.js` 与 `h2h-record.js` 的纯规则。 */
enum class AdvantageLevel(val rawValue: String) {
    NO_SAMPLE("no_sample"),
    BALANCED("balanced"),
    SLIGHT_LEAD("slight_lead"),
    SLIGHT_TRAIL("slight_trail"),
    CLEAR_LEAD("clear_lead"),
    CLEAR_TRAIL("clear_trail"),
}

data class H2HViewModel(
    val isTargetMode: Boolean,
    val navigationTitle: String,
    val subjectName: String,
    val winRateLabel: String,
    val isOpponentMe: Boolean,
)

data class H2HLoadFailureAction(
    val toastMessage: String,
)

data class H2HHero(
    val title: String,
    val subtitle: String,
    val scoreText: String,
    val leftName: String,
    val leftAvatar: String,
    val rightName: String,
    val rightAvatar: String,
    val badges: List<String>,
    val advantageLevel: AdvantageLevel,
    val primaryActionText: String,
)

data class H2HCalendarCell(
    val dateKey: String,
    val day: Int,
    val isCurrentMonth: Boolean,
    val winCount: Int,
    val lossCount: Int,
    val drawCount: Int,
    val matchCount: Int,
    val matchIds: List<Long>,
) {
    val hasMatches: Boolean
        get() = matchCount > 0
}

data class H2HCalendar(
    val monthKey: String,
    val title: String,
    val cells: List<H2HCalendarCell>,
) {
    companion object {
        val WEEKDAYS = listOf("日", "一", "二", "三", "四", "五", "六")
    }
}

data class H2HMatchCard(
    val id: Long,
    val result: Int,
    val dateText: String,
    val gameTypeText: String,
    val scoreText: String,
    val resultText: String,
    val diffText: String,
    val tags: List<String>,
)

enum class H2HPageStatus {
    LOADING,
    ERROR,
    PARTIAL,
    READY,
    EMPTY,
}

enum class H2HHistoryViewMode {
    CALENDAR,
    LIST,
}

data class MonthDateRange(
    val startAt: String,
    val endAt: String,
)

object H2HRules {
    const val HIDDEN_TITLE = "对方已隐藏战绩"
    private val MONTH_KEY_REGEX = Regex("^\\d{4}-\\d{2}$")

    // MARK: - 关系与文案

    fun advantageLevel(totalMatches: Int, myWins: Int, opponentWins: Int): AdvantageLevel {
        if (totalMatches <= 0) return AdvantageLevel.NO_SAMPLE
        if (myWins == opponentWins) return AdvantageLevel.BALANCED

        val lead = myWins - opponentWins
        val isLead = lead > 0
        if (totalMatches < 5) {
            return if (isLead) AdvantageLevel.SLIGHT_LEAD else AdvantageLevel.SLIGHT_TRAIL
        }
        if (abs(lead) >= 3) {
            return if (isLead) AdvantageLevel.CLEAR_LEAD else AdvantageLevel.CLEAR_TRAIL
        }
        return if (isLead) AdvantageLevel.SLIGHT_LEAD else AdvantageLevel.SLIGHT_TRAIL
    }

    fun title(
        totalMatches: Int,
        myWins: Int,
        opponentWins: Int,
        opponentName: String = "对手",
        subjectName: String = "你",
    ): String = when (advantageLevel(totalMatches, myWins, opponentWins)) {
        AdvantageLevel.NO_SAMPLE -> "${subjectName}和${opponentName}还没形成交锋样本"
        AdvantageLevel.BALANCED -> "${subjectName}和${opponentName}目前势均力敌"
        AdvantageLevel.SLIGHT_LEAD -> "${subjectName}对${opponentName}略占上风"
        AdvantageLevel.SLIGHT_TRAIL -> "${subjectName}对${opponentName}略处下风"
        AdvantageLevel.CLEAR_LEAD -> "${subjectName}对${opponentName}明显占优"
        AdvantageLevel.CLEAR_TRAIL -> "${subjectName}最近被${opponentName}压制"
    }

    fun subtitle(
        myWins: Int = 0,
        opponentWins: Int = 0,
        recentHistory: List<MatchListItem>,
    ): String {
        @Suppress("UNUSED_EXPRESSION")
        myWins
        @Suppress("UNUSED_EXPRESSION")
        opponentWins
        if (recentHistory.isEmpty()) return ""
        val recent = resultCounts(recentHistory.take(5))
        val count = min(recentHistory.size, 5)
        var recentPart = "近 $count 场 ${recent.wins} 胜 ${recent.losses} 负"
        if (recent.draws > 0) {
            recentPart += " ${recent.draws} 平"
        }
        return recentPart
    }

    fun primaryActionText(level: AdvantageLevel): String = when (level) {
        AdvantageLevel.CLEAR_LEAD, AdvantageLevel.SLIGHT_LEAD -> "再约一场，扩大优势"
        AdvantageLevel.CLEAR_TRAIL, AdvantageLevel.SLIGHT_TRAIL -> "发起复仇局"
        AdvantageLevel.BALANCED -> "约一场决胜局"
        AdvantageLevel.NO_SAMPLE -> "约一场见真章"
    }

    fun viewModel(
        targetUserId: Long,
        targetName: String,
        opponentId: Long,
        currentUserId: Long = 0L,
        opponentName: String,
    ): H2HViewModel {
        val isTargetMode = targetUserId > 0L
        val isOpponentMe = isTargetMode && currentUserId > 0L && opponentId == currentUserId
        val resolvedOpponentName = opponentName.ifEmpty { "对手" }

        if (!isTargetMode) {
            return H2HViewModel(
                isTargetMode = false,
                navigationTitle = "交锋记录 - $resolvedOpponentName",
                subjectName = "你",
                winRateLabel = "你对${resolvedOpponentName}的胜率是",
                isOpponentMe = false,
            )
        }

        val resolvedTargetName = targetName.ifEmpty { "这位球友" }
        return H2HViewModel(
            isTargetMode = true,
            navigationTitle = "${resolvedTargetName}的交锋记录",
            subjectName = resolvedTargetName,
            winRateLabel = "$resolvedTargetName 对${resolvedOpponentName}的胜率是",
            isOpponentMe = isOpponentMe,
        )
    }

    /** 好友关系失效时提示并返回上一页；其余错误按普通失败处理。 */
    fun loadFailureAction(targetUserId: Long, message: String): H2HLoadFailureAction? {
        if (targetUserId <= 0L || message != "仅可查看好友的对方战绩") return null
        return H2HLoadFailureAction(toastMessage = message)
    }

    // MARK: - 首屏概览

    fun hero(
        stats: H2HStats?,
        opponent: H2HOpponent?,
        history: List<MatchListItem>,
        subjectName: String,
        subjectAvatar: String,
    ): H2HHero {
        val totalMatches = stats?.totalMatches ?: 0
        val myWins = stats?.myWins ?: 0
        val opponentWins = stats?.opponentWins ?: 0
        val level = advantageLevel(totalMatches, myWins, opponentWins)
        val rightName = opponentDisplayName(opponent)

        return H2HHero(
            title = title(
                totalMatches = totalMatches,
                myWins = myWins,
                opponentWins = opponentWins,
                opponentName = rightName,
                subjectName = subjectName,
            ),
            subtitle = subtitle(myWins = myWins, opponentWins = opponentWins, recentHistory = history),
            scoreText = "$myWins : $opponentWins",
            leftName = subjectName,
            leftAvatar = subjectAvatar,
            rightName = rightName,
            rightAvatar = opponent?.avatar.orEmpty(),
            badges = listOf(momentumBadge(history)),
            advantageLevel = level,
            primaryActionText = primaryActionText(level),
        )
    }

    fun opponentDisplayName(opponent: H2HOpponent?): String {
        val name = opponent?.name
        return if (name.isNullOrEmpty()) "对手" else name
    }

    fun momentumBadge(history: List<MatchListItem>): String {
        val recent = history.take(5)
        if (recent.isEmpty()) return "等待首场交锋"
        val net = recent.fold(0) { total, item ->
            when (item.result) {
                1 -> total + 1
                2 -> total - 1
                else -> total
            }
        }
        if (recent.size == 1) {
            if (net > 0) return "先下一城"
            if (net < 0) return "首战惜败"
            return "五五开"
        }
        if (net >= 2) return "近期强势"
        if (net <= -2) return "近期回落"
        return "五五开"
    }

    // MARK: - 请求参数

    fun historyParams(
        targetUserId: Long = 0L,
        opponentId: Long = 0L,
        fallbackOpponentId: Long = 0L,
        opponentName: String = "",
        page: Int = 1,
        pageSize: Int = 20,
        result: Int = 0,
        startAt: String = "",
        endAt: String = "",
    ): Map<String, Any?> {
        val resolvedOpponentId = if (opponentId > 0L) opponentId else fallbackOpponentId
        val params = linkedMapOf<String, Any?>(
            "page" to page,
            "page_size" to pageSize,
        )

        if (targetUserId > 0L) {
            params["target_user_id"] = targetUserId
        }
        if (resolvedOpponentId > 0L) {
            params["opponent_id"] = resolvedOpponentId
        } else if (opponentName.isNotEmpty()) {
            params["opponent_name"] = opponentName
        }
        if (result > 0) {
            params["result"] = result
        }
        if (startAt.isNotEmpty()) {
            params["start_at"] = startAt
        }
        if (endAt.isNotEmpty()) {
            params["end_at"] = endAt
        }
        return params
    }

    fun monthDateRange(
        monthKey: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): MonthDateRange? {
        val (year, month) = monthComponents(monthKey) ?: return null
        val startDate = LocalDate.of(year, month, 1)
        val endDate = startDate.plusMonths(1)
        val startInstant = startDate.atStartOfDay(zoneId).toInstant()
        val endInstant = endDate.atStartOfDay(zoneId).toInstant()
        return MonthDateRange(
            startAt = AppFormat.formatIso8601(startInstant, zoneId),
            endAt = AppFormat.formatIso8601(endInstant, zoneId),
        )
    }

    fun currentMonthKey(
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String = AppFormat.monthKey(now, zoneId)

    fun shiftMonthKey(
        monthKey: String,
        offset: Int,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val (year, month) = monthComponents(monthKey) ?: return currentMonthKey(now, zoneId)
        val shifted = LocalDate.of(year, month, 1).plusMonths(offset.toLong())
        return String.format(Locale.US, "%04d-%02d", shifted.year, shifted.monthValue)
    }

    // MARK: - 月历与对局卡

    fun calendar(
        history: List<MatchListItem>,
        monthKey: String,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): H2HCalendar {
        val (year, month) = resolveCalendarMonth(history, monthKey, now, zoneId)
        val currentKey = String.format(Locale.US, "%04d-%02d", year, month)

        val byDay = mutableMapOf<String, DayAccumulator>()
        for (item in history) {
            val instant = AppFormat.parseDateTime(item.matchTime, zoneId) ?: continue
            if (AppFormat.monthKey(instant, zoneId) != currentKey) continue
            val key = AppFormat.dayKey(instant, zoneId)
            val acc = byDay.getOrPut(key) { DayAccumulator() }
            when (item.result) {
                1 -> acc.wins += 1
                2 -> acc.losses += 1
                3 -> acc.draws += 1
            }
            acc.count += 1
            if (item.id != 0L) {
                acc.ids.add(item.id)
            }
        }

        val firstDay = LocalDate.of(year, month, 1)
        // 周首为周日（ISO DayOfWeek 7 -> 0, 1 -> 1, ..., 6 -> 6），与小程序 getDay() 一致。
        val sundayOffset = firstDay.dayOfWeek.value % 7
        val startDate = firstDay.minusDays(sundayOffset.toLong())

        val cells = (0 until 42).map { index ->
            val date = startDate.plusDays(index.toLong())
            val key = String.format(Locale.US, "%04d-%02d-%02d", date.year, date.monthValue, date.dayOfMonth)
            val acc = byDay[key]
            val dateMonthKey = String.format(Locale.US, "%04d-%02d", date.year, date.monthValue)
            H2HCalendarCell(
                dateKey = key,
                day = date.dayOfMonth,
                isCurrentMonth = dateMonthKey == currentKey,
                winCount = acc?.wins ?: 0,
                lossCount = acc?.losses ?: 0,
                drawCount = acc?.draws ?: 0,
                matchCount = acc?.count ?: 0,
                matchIds = acc?.ids?.toList() ?: emptyList(),
            )
        }

        return H2HCalendar(
            monthKey = currentKey,
            title = "${year}年${month}月",
            cells = cells,
        )
    }

    fun calendarCellAccessibilityLabel(cell: H2HCalendarCell): String {
        if (!cell.isCurrentMonth || !cell.hasMatches) {
            return "${cell.day}日，无对局"
        }
        val drawPart = if (cell.drawCount > 0) "${cell.drawCount}平" else ""
        return "${cell.day}日，${cell.winCount}胜${cell.lossCount}负$drawPart"
    }

    fun matchCards(history: List<MatchListItem>): List<H2HMatchCard> = history.map { item ->
        val diff = item.myScore - item.opponentScore
        val tags = buildList {
            if (item.result == 1 && diff >= 4) {
                add("大胜")
            } else if (item.result == 2 && diff <= -4) {
                add("被压制")
            }
        }

        H2HMatchCard(
            id = item.id,
            result = item.result,
            dateText = item.matchTime,
            gameTypeText = item.gameTypeName.ifEmpty { "台球" },
            scoreText = "${item.myScore} : ${item.opponentScore}",
            resultText = resultLabel(item.result),
            diffText = "${if (diff > 0) "+" else ""}$diff",
            tags = tags,
        )
    }

    fun matchDateText(
        text: String,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val monthDay = AppFormat.monthDay(text, zoneId) ?: return ""
        return "$monthDay · ${AppFormat.relativeTime(text, now = now, zoneId = zoneId)}"
    }

    fun formatAvgScoreDiff(diff: Double): String {
        val safe = if (diff.isFinite()) diff else 0.0
        val prefix = if (safe > 0.0) "+" else ""
        return "$prefix${String.format(Locale.US, "%.1f", safe)}"
    }

    // MARK: - 页面状态

    fun pageStatus(
        statsLoaded: Boolean,
        historyLoaded: Boolean,
        totalMatches: Int,
        historyLength: Int,
        hasError: Boolean,
    ): H2HPageStatus {
        if (hasError && (statsLoaded || historyLoaded)) return H2HPageStatus.PARTIAL
        if (hasError) return H2HPageStatus.ERROR
        if (statsLoaded && historyLoaded) {
            return if (totalMatches <= 0 && historyLength <= 0) {
                H2HPageStatus.EMPTY
            } else {
                H2HPageStatus.READY
            }
        }
        return H2HPageStatus.LOADING
    }

    fun shouldShowSummaryCard(pageStatus: H2HPageStatus, statsLoaded: Boolean): Boolean =
        statsLoaded && pageStatus != H2HPageStatus.LOADING && pageStatus != H2HPageStatus.ERROR

    // MARK: - 私有

    private fun monthComponents(monthKey: String): Pair<Int, Int>? {
        if (!MONTH_KEY_REGEX.matches(monthKey)) return null
        val parts = monthKey.split('-')
        if (parts.size != 2) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        if (month !in 1..12) return null
        return year to month
    }

    private fun resolveCalendarMonth(
        history: List<MatchListItem>,
        monthKey: String,
        now: Instant,
        zoneId: ZoneId,
    ): Pair<Int, Int> {
        monthComponents(monthKey)?.let { return it }
        val latest = history.firstNotNullOfOrNull { AppFormat.parseDateTime(it.matchTime, zoneId) } ?: now
        val zdt = latest.atZone(zoneId)
        return zdt.year to zdt.monthValue
    }

    private data class ResultCounts(
        val wins: Int,
        val losses: Int,
        val draws: Int,
    )

    private fun resultCounts(items: List<MatchListItem>): ResultCounts {
        var wins = 0
        var losses = 0
        var draws = 0
        for (item in items) {
            when (item.result) {
                1 -> wins += 1
                2 -> losses += 1
                3 -> draws += 1
            }
        }
        return ResultCounts(wins = wins, losses = losses, draws = draws)
    }

    private fun resultLabel(result: Int): String = when (result) {
        1 -> "胜"
        2 -> "负"
        else -> "平"
    }

    private class DayAccumulator(
        var wins: Int = 0,
        var losses: Int = 0,
        var draws: Int = 0,
        var count: Int = 0,
        val ids: MutableList<Long> = mutableListOf(),
    )
}
