package cn.dianzaozao.zhuifen.features.pkreport

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.features.h2h.H2HRules
import cn.dianzaozao.zhuifen.features.h2h.H2HStats
import cn.dianzaozao.zhuifen.features.match.history.MatchListItem
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/** PK 报表头部摘要。 */
data class PKReportHero(
    val title: String,
    val scoreText: String,
    val metaText: String,
)

/** PK 报表海报渲染载荷。 */
data class PKPosterPayload(
    val myName: String,
    val opponentName: String,
    val myWins: Int,
    val opponentWins: Int,
    val totalMatches: Int,
    val winRateLabel: String,
    val avgScoreDiffLabel: String,
    val maxWinStreak: Int,
    val summaryText: String,
    val gameTypeLabel: String,
)

/**
 * PK 报表的纯规则，1:1 迁移自 `uniapp/utils/pk-report-view-model.js`、`h2h-copywriting.js`
 * 与 iOS `PKReportRules.swift`。
 */
object PKReportRules {
    const val PARTIAL_FAILURE_MESSAGE: String = "PK 报表部分数据加载失败，请稍后重试"
    const val DEFAULT_GAME_TYPE_LABEL: String = "真实交锋数据"
    const val ENTRY_LINK_BASE: String = "https://www.zhuifen.cn/go"

    fun hero(
        stats: H2HStats?,
        opponentName: String,
        history: List<MatchListItem>,
    ): PKReportHero {
        @Suppress("UNUSED_EXPRESSION")
        history
        val totalMatches = stats?.totalMatches ?: 0
        val myWins = stats?.myWins ?: 0
        val opponentWins = stats?.opponentWins ?: 0
        val name = opponentName.ifEmpty { "对手" }

        return PKReportHero(
            title = H2HRules.title(
                totalMatches = totalMatches,
                myWins = myWins,
                opponentWins = opponentWins,
                opponentName = name,
            ),
            scoreText = "$myWins : $opponentWins",
            metaText = "胜率 ${percent(stats?.winRate ?: 0.0)}%",
        )
    }

    fun evidence(stats: H2HStats?, history: List<MatchListItem>): List<String> {
        if ((stats?.totalMatches ?: 0) <= 0 && history.isEmpty()) {
            return emptyList()
        }
        val (wins, losses) = countResults(history)
        val items = mutableListOf<String>()
        if (history.isNotEmpty()) {
            items.add("近 ${min(history.size, 5)} 场 $wins 胜 $losses 负")
        }

        val streak = stats?.maxWinStreak ?: 0
        if (streak > 0) {
            items.add("当前最长连胜 $streak 场")
        } else {
            items.add("平均分差 ${signedDiff(stats?.avgScoreDiff ?: 0.0)}")
        }
        return items.take(2)
    }

    fun posterPayload(
        hero: PKReportHero,
        evidence: List<String>,
        stats: H2HStats?,
        userName: String,
        opponentName: String,
        gameTypeLabel: String,
    ): PKPosterPayload {
        val diff = stats?.avgScoreDiff ?: 0.0
        val summary = (listOf(hero.title) + evidence)
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
        return PKPosterPayload(
            myName = userName.ifEmpty { "我" },
            opponentName = opponentName.ifEmpty { "对手" },
            myWins = stats?.myWins ?: 0,
            opponentWins = stats?.opponentWins ?: 0,
            totalMatches = stats?.totalMatches ?: 0,
            winRateLabel = "${percent(stats?.winRate ?: 0.0)}%",
            avgScoreDiffLabel = signedDiff(diff),
            maxWinStreak = stats?.maxWinStreak ?: 0,
            summaryText = summary,
            gameTypeLabel = gameTypeLabel.ifEmpty { DEFAULT_GAME_TYPE_LABEL },
        )
    }

    fun latestMatchSummary(
        item: MatchListItem?,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String? {
        if (item == null) return null
        val resultText = when (item.result) {
            1 -> "你赢了"
            2 -> "你输了"
            else -> "打平了"
        }
        val dateText = matchDate(item.matchTime, now = now, zoneId = zoneId)
        val gameType = item.gameTypeName.ifEmpty { "台球" }
        return "$dateText · $gameType · $resultText ${item.myScore} : ${item.opponentScore}"
    }

    fun matchDate(
        text: String,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val monthDay = AppFormat.monthDay(text, zoneId = zoneId) ?: return "未知时间"
        return "$monthDay · ${AppFormat.relativeTime(text, now = now, zoneId = zoneId)}"
    }

    fun shareSummary(
        hero: PKReportHero,
        evidence: List<String>,
        totalMatches: Int,
    ): String {
        if (totalMatches <= 0) return ""
        val focus = evidence.firstOrNull() ?: hero.metaText
        return "${hero.title}，历史交锋 ${hero.scoreText}。$focus。"
    }

    fun posterEmptyText(totalMatches: Int): String =
        if (totalMatches > 0) "海报暂未生成" else "至少完成一场真实交锋后再生成海报"

    private fun countResults(history: List<MatchListItem>): Pair<Int, Int> {
        var wins = 0
        var losses = 0
        for (item in history.take(5)) {
            when (item.result) {
                1 -> wins += 1
                2 -> losses += 1
            }
        }
        return wins to losses
    }

    private fun percent(value: Double): Int = value.roundToInt()

    private fun signedDiff(value: Double): String {
        val prefix = if (value > 0.0) "+" else ""
        return "$prefix${String.format(Locale.US, "%.1f", value)}"
    }
}
