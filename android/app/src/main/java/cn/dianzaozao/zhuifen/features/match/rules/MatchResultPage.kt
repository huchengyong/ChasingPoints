package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.features.match.history.MatchFormatting
import cn.dianzaozao.zhuifen.features.match.history.MatchOutcome
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** 赛果页奖励区的展示模型；`state == MatchRewardState.Hidden` 时整块不渲染。 */
data class MatchRewardView(
    val state: MatchRewardState,
    val message: String,
    val shouldRetry: Boolean,
) {
    val visible: Boolean
        get() = state !is MatchRewardState.Hidden

    val rewards: List<MatchRewardItem>
        get() = (state as? MatchRewardState.Ready)?.items.orEmpty()
}

/** 逐条对应小程序 `utils/match-result-page.js` 与 iOS `MatchResultPage.swift`。 */
object MatchResultPage {
    const val REWARD_MAX_ATTEMPTS: Int = 3
    const val REWARD_RETRY_DELAY_MS: Int = 800
    const val REWARD_MESSAGE_FALLBACK: String = "本场荣誉奖励仍在处理中"

    private val timeStatLabels = setOf("结束时间", "记录时间")

    /** 顶部已展示双方胜率、分差和时间，「本场数据」不再重复。 */
    private val heroStatLabels = timeStatLabels + setOf("我的胜率", "对手胜率", "本场分差")

    /** 只有这些数据的说明补充了标签没有的信息，其余说明只是复述标签。 */
    private val explainedStatLabels = setOf("我的特殊胜局", "总得分", "我的最高单杆", "对手最高单杆")

    /** 已结算结果优先：整场认输时胜方可能局分较少；旧响应缺少 `result` 时按比分判断。 */
    fun outcome(result: Int?, myScore: Int, opponentScore: Int): MatchOutcome {
        result?.let { MatchOutcome.fromResult(it) }?.let { return it }
        return MatchOutcome.fromScores(myScore = myScore, opponentScore = opponentScore)
    }

    /** 九球追分「得分构成」卡片对选手与裁判均可见（裁判视角采用中立文案，不受个人亮点开关隐藏）。 */
    fun chasingScoreView(report: MatchReport): ChasingScoreView? {
        if (report.gameType != 2) return null
        return ChasingScore.resolveView(
            breakdown = report.scoreBreakdown,
            swap = report.isPlayer1 == false,
            neutral = report.isRefereeView,
        )
    }

    /** 赛果页比分下方摘要；整场认输按认输事件说明，避免局分方向与胜负相反时出现误导文案。 */
    fun scoreSummaryText(
        isReferee: Boolean,
        outcome: MatchOutcome,
        gameType: Int,
        myScore: Int,
        opponentScore: Int,
        isMatchConcession: Boolean,
    ): String {
        if (isReferee) return if (gameType == 2) "本场最终比分" else "本场最终局数"
        if (outcome == MatchOutcome.DRAW) return if (gameType == 2) "双方比分持平" else "双方局数持平"
        if (isMatchConcession) {
            return if (outcome == MatchOutcome.WIN) "对手整场认输，本场获胜" else "整场认输，本场告负"
        }
        val gap = abs(myScore - opponentScore)
        val unit = MatchFormatting.scoreUnit(gameType)
        if (outcome == MatchOutcome.WIN) {
            if (myScore <= opponentScore || gap <= 0) return "本场获胜"
            return "领先 ${gap.toString()} ${unit}收下对局"
        }
        if (myScore >= opponentScore || gap <= 0) return "本场告负"
        return "落后 ${gap.toString()} ${unit}结束对局"
    }

    /** 荣誉墙只支持四个球种，缺失或不支持时回落到中式八球。 */
    fun honorWallGameType(gameType: Int?): Int {
        if (gameType == null || !GameTypeCatalog.isSupported(gameType)) return 3
        return gameType
    }

    /** 「本场数据」要展示的行：去掉顶部和「本场亮点」已有的内容；为空时整块不渲染。 */
    fun statRows(
        stats: List<MatchSummaryItem>?,
        highlights: List<MatchSummaryItem>?,
    ): List<MatchSummaryItem> {
        val highlightLabels = highlights.orEmpty().mapTo(HashSet()) { it.label }
        return stats.orEmpty()
            .filter { it.label !in heroStatLabels && it.label !in highlightLabels }
            .map(::keepingUsefulDesc)
    }

    /** 战绩海报的「本场数据」：顶部已有对局时间，不再放时间卡；说明的取舍与战报页一致。 */
    fun posterStats(stats: List<MatchSummaryItem>?): List<MatchSummaryItem> =
        stats.orEmpty()
            .filter { it.label !in timeStatLabels }
            .map(::keepingUsefulDesc)

    private fun keepingUsefulDesc(item: MatchSummaryItem): MatchSummaryItem =
        if (item.label in explainedStatLabels) item else item.copy(desc = null)

    fun resolveRewardSummary(
        summary: MatchRewardSummary,
        attempt: Int = 1,
        maxAttempts: Int = REWARD_MAX_ATTEMPTS,
    ): MatchRewardView {
        val status = summary.status.lowercase()
        val message = summary.message.orEmpty()

        if (status == "pending") {
            return MatchRewardView(
                state = MatchRewardState.Pending,
                message = message.ifEmpty { REWARD_MESSAGE_FALLBACK },
                shouldRetry = attempt < maxAttempts,
            )
        }

        if (status == "ready" && summary.list.isNotEmpty()) {
            return MatchRewardView(
                state = MatchRewardState.Ready(summary.list),
                message = "本场首次解锁 ${summary.list.size.toString()} 项荣誉",
                shouldRetry = false,
            )
        }

        if (status == "ready") {
            return MatchRewardView(state = MatchRewardState.Hidden, message = "", shouldRetry = false)
        }

        return MatchRewardView(
            state = MatchRewardState.Hidden,
            message = message.ifEmpty { "奖励摘要暂时不可用" },
            shouldRetry = false,
        )
    }

    /** 赛果页的「结束方式」只对排位赛展示，练习赛无法区分手动与达标结束。 */
    fun makeFinishInput(report: MatchReport): FinishMatchDetailInput = FinishMatchDetailInput(
        matchMode = report.matchMode,
        completionSource = report.completionSource,
        player1Id = report.player1Id ?: 0L,
        player2Id = report.player2Id ?: 0L,
        completedByUserId = report.completedByUserId,
        viewerRole = report.viewerRole,
        isPlayer1 = report.isPlayer1 ?: false,
        opponentName = report.opponentName,
    )

    /** 与服务端时间一致的结束时刻：接口只给开始时间，已完成且有时长时按「开始 + 时长」还原。 */
    fun endTime(
        report: MatchReport,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): Instant? {
        val seconds = report.durationSeconds
        if (report.status != 2 || seconds == null || seconds <= 0L) return null
        val start = AppFormat.parseDateTime(report.createdAt, zoneId) ?: return null
        return start.plusSeconds(seconds)
    }

    /** 结束时间缺失时回落到开始时间；都不可用时显示“刚刚结束”。 */
    fun relativeTimeText(
        report: MatchReport,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val end = endTime(report, zoneId)
        if (end != null) {
            return AppFormat.relativeTime(AppFormat.formatIso8601(end, zoneId), now = now, zoneId = zoneId)
        }
        val relative = AppFormat.relativeTime(report.createdAt, now = now, zoneId = zoneId)
        return relative.ifEmpty { "刚刚结束" }
    }

    fun fullTimeText(
        report: MatchReport,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val end = endTime(report, zoneId)
        if (end != null) {
            return AppFormat.dateTime(AppFormat.formatIso8601(end, zoneId), zoneId = zoneId)
        }
        val full = AppFormat.dateTime(report.createdAt, zoneId = zoneId)
        return full.ifEmpty { "时间待同步" }
    }

    fun timeMetaLabel(
        report: MatchReport,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String = if (endTime(report, zoneId) == null) "开始时间" else "结束时间"
}
