package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import kotlin.math.abs
import kotlin.math.max

data class ReplaySummaryRow(
    val label: String,
    val mine: String,
    val opponent: String,
)

data class ReplayTag(
    val key: String,
    val label: String,
)

data class ReplayDetailRow(
    val label: String,
    val mine: String,
    val opponent: String,
)

data class ReplayTrendColumn(
    val step: Int,
    val diff: Int,
    /** `"up"` / `"down"` / `"flat"`。 */
    val direction: String,
    val heightPercent: Double,
)

data class ReplayTrend(
    val hasData: Boolean,
    val maxAbs: Int,
    val columns: List<ReplayTrendColumn>,
)

data class ReplayFrameView(
    val frameNo: Int,
    val title: String,
    /** `"me"` / `"opponent"` / `"none"`。 */
    val winner: String,
    val winnerText: String,
    val scoreText: String,
    val winTypeText: String,
    val durationText: String,
    val deficitText: String,
    val tags: List<ReplayTag>,
    val isKey: Boolean,
    val details: List<ReplayDetailRow>,
    val trend: ReplayTrend,
)

data class ReplaySequenceItem(
    val frameNo: Int,
    /** `"me"` / `"opponent"` / `"none"`。 */
    val winner: String,
)

/** 复盘页展示模型；locked 时只有局数与功能清单，明细字段为 null。 */
data class ReplayView(
    val gameType: Int,
    val gameTypeLabel: String,
    val frameCount: Int,
    val wholeMatch: Boolean,
    val locked: Boolean,
    val showPurchase: Boolean = false,
    val features: List<String>? = null,
    val title: String? = null,
    val scoreText: String? = null,
    val summaryRows: List<ReplaySummaryRow>? = null,
    val winTypeRows: List<ReplaySummaryRow>? = null,
    val sequence: List<ReplaySequenceItem>? = null,
    val frames: List<ReplayFrameView>? = null,
    val keyFrames: List<ReplayFrameView>? = null,
    val notice: String? = null,
    val hasDetail: Boolean? = null,
    val empty: Boolean? = null,
)

/**
 * 逐条对应小程序 `utils/member-replay-view.js` 与 iOS `MemberReplayView.swift`：单场复盘页的文案与图表比例。
 * 数据来自 `GET /api/member/match-replay`，统一为「我 / 对手」视角。
 */
object MemberReplayView {
    const val GAME_TYPE_SNOOKER: Int = 1
    const val GAME_TYPE_NINE_BALL: Int = 2
    const val GAME_TYPE_CHINESE_EIGHT: Int = 3
    const val GAME_TYPE_AMERICAN_NINE: Int = 4

    val winTypeLabels: Map<String, String> = mapOf(
        "normal" to "普胜",
        "break_clear" to "炸清",
        "continue_clear" to "接清",
        "small_gold" to "小金",
        "big_gold" to "大金",
    )

    private val KEY_TAG_LABELS: Map<String, String> = mapOf(
        "decider" to "决胜局",
        "comeback" to "逆转局",
    )

    const val MAX_TREND_COLUMNS: Int = 60

    private fun isPoolGame(gameType: Int): Boolean =
        gameType == GAME_TYPE_CHINESE_EIGHT || gameType == GAME_TYPE_AMERICAN_NINE

    private fun toCount(value: Int?): Int = max(0, value ?: 0)

    fun formatFrameDuration(seconds: Int?): String {
        val total = toCount(seconds)
        if (total == 0) return ""
        val minutes = total / 60
        val rest = total % 60
        if (minutes == 0) return "${rest.toString()}秒"
        return if (rest == 0) "${minutes.toString()}分" else "${minutes.toString()}分${rest.toString()}秒"
    }

    /** 以 0 为轴的走势柱：正数（我方领先）向上，负数向下。高度按本局最大绝对分差归一。 */
    fun buildTrendColumns(trend: List<ReplayTrendPoint>?): ReplayTrend {
        val points = trend.orEmpty().take(MAX_TREND_COLUMNS)
        val maxAbs = points.fold(0) { acc, item -> max(acc, abs(item.diff)) }
        return ReplayTrend(
            hasData = points.size > 1 && maxAbs > 0,
            maxAbs = maxAbs,
            columns = points.map { point ->
                val diff = point.diff
                ReplayTrendColumn(
                    step = point.step,
                    diff = diff,
                    direction = when {
                        diff > 0 -> "up"
                        diff < 0 -> "down"
                        else -> "flat"
                    },
                    heightPercent = if (maxAbs > 0) abs(diff).toDouble() / maxAbs.toDouble() * 100.0 else 0.0,
                )
            },
        )
    }

    /** 中式八球、美式九球的逐局胜负序列（我赢 / 对手赢）。 */
    fun buildFrameSequence(frames: List<ReplayFrame>?): List<ReplaySequenceItem> =
        frames.orEmpty().map {
            ReplaySequenceItem(frameNo = toCount(it.frameNo), winner = frameWinner(it.winner))
        }

    fun resolveReplayView(
        response: MatchReplayResponse,
        canShowPurchase: Boolean = false,
    ): ReplayView {
        val gameType = toCount(response.gameType)
        val frameCount = toCount(response.frameCount)
        val wholeMatch = gameType == GAME_TYPE_NINE_BALL
        val label = GameTypeCatalog.label(gameType)

        if (response.locked) {
            return ReplayView(
                gameType = gameType,
                gameTypeLabel = label,
                frameCount = frameCount,
                wholeMatch = wholeMatch,
                locked = true,
                showPurchase = canShowPurchase,
                features = if (wholeMatch) {
                    listOf(
                        "整场走势：谁领先、什么时候被追上",
                        "双方普胜、小金、大金次数对照",
                        "犯规次数与送分",
                        "最大连续得分",
                    )
                } else {
                    listOf(
                        "每局走势：谁领先、什么时候被追上",
                        "单杆与连续得分、犯规统计",
                        "逐局胜负序列与胜局方式",
                        "决胜局与逆转局标注",
                    )
                },
            )
        }

        if (wholeMatch) {
            return resolveChasingReplayView(response = response, label = label)
        }

        val frames = response.frames.orEmpty()
        val serverWinTypeLabels = LinkedHashMap<String, String>()
        for (item in response.summary?.winTypeStats.orEmpty()) {
            if (item.winType.isNotEmpty() && item.label.isNotEmpty()) {
                serverWinTypeLabels[item.winType] = item.label
            }
        }
        val frameViews = frames.map { frameView(it, gameType = gameType, serverWinTypeLabels = serverWinTypeLabels) }
        val truncated = response.detailTruncated == true
        val frameOnly = response.frameOnly == true
        val notice = when {
            truncated -> "这场对局的记录太长，只显示每局结果。"
            frameOnly -> "这场对局没有逐杆记录，只显示每局结果。"
            else -> ""
        }
        return ReplayView(
            gameType = gameType,
            gameTypeLabel = label,
            frameCount = frameCount,
            wholeMatch = false,
            locked = false,
            title = "${label}复盘",
            scoreText = "${toCount(response.summary?.myFrameWins).toString()} : ${toCount(response.summary?.opponentFrameWins).toString()}",
            summaryRows = buildSummaryRows(response.summary, gameType = gameType),
            winTypeRows = response.summary?.winTypeStats.orEmpty()
                .map {
                    ReplaySummaryRow(
                        label = it.label,
                        mine = toCount(it.myCount).toString(),
                        opponent = toCount(it.opponentCount).toString(),
                    )
                }
                .filter { it.label.isNotEmpty() },
            sequence = if (isPoolGame(gameType)) buildFrameSequence(frames) else emptyList(),
            frames = frameViews,
            keyFrames = frameViews.filter { it.isKey },
            notice = notice,
            hasDetail = !truncated && !frameOnly,
            empty = frameViews.isEmpty(),
        )
    }

    /** 九球追分整场口径：单片段代表整场，得分构成来自 `score_breakdown`。 */
    private fun resolveChasingReplayView(
        response: MatchReplayResponse,
        label: String,
    ): ReplayView {
        val frame = response.frames?.firstOrNull()
        val myScore = toCount(frame?.myScore)
        val opponentScore = toCount(frame?.opponentScore)
        val scoreView = ChasingScore.resolveView(
            breakdown = response.summary?.scoreBreakdown,
            swap = toCount(response.viewerActor) == 2,
        )
        val summaryRows = buildList {
            if (scoreView != null) {
                scoreView.rows.forEach {
                    add(ReplaySummaryRow(label = it.label, mine = it.left, opponent = it.right))
                }
            } else {
                add(ReplaySummaryRow(label = "总分", mine = myScore.toString(), opponent = opponentScore.toString()))
            }
            val myRun = toCount(response.summary?.myMaxRun)
            val opponentRun = toCount(response.summary?.opponentMaxRun)
            if (myRun > 0 || opponentRun > 0) {
                add(
                    ReplaySummaryRow(
                        label = "最大连续得分",
                        mine = myRun.toString(),
                        opponent = opponentRun.toString(),
                    ),
                )
            }
        }

        val frames = if (frame != null) {
            val base = frameView(frame, gameType = GAME_TYPE_NINE_BALL, serverWinTypeLabels = emptyMap())
            listOf(
                ReplayFrameView(
                    frameNo = base.frameNo,
                    title = "整场走势",
                    winner = base.winner,
                    winnerText = base.winnerText,
                    scoreText = base.scoreText,
                    // 整场只有一个片段：胜局方式与连续得分已在上方整场数据里。
                    winTypeText = "",
                    durationText = base.durationText,
                    deficitText = base.deficitText,
                    tags = emptyList(),
                    isKey = false,
                    details = emptyList(),
                    trend = base.trend,
                ),
            )
        } else {
            emptyList()
        }

        val truncated = response.detailTruncated == true
        val frameOnly = response.frameOnly == true
        val notice = when {
            truncated -> "这场对局的记录太长，只显示总分。"
            frameOnly -> "这场对局的记分记录不完整，只显示总分。"
            else -> ""
        }
        return ReplayView(
            gameType = GAME_TYPE_NINE_BALL,
            gameTypeLabel = label,
            frameCount = toCount(response.frameCount),
            wholeMatch = true,
            locked = false,
            title = "${label}复盘",
            scoreText = "${myScore.toString()} : ${opponentScore.toString()}",
            summaryRows = summaryRows,
            winTypeRows = emptyList(),
            sequence = emptyList(),
            frames = frames,
            keyFrames = emptyList(),
            notice = notice,
            hasDetail = !truncated && !frameOnly,
            empty = frames.isEmpty(),
        )
    }

    private fun frameView(
        frame: ReplayFrame,
        gameType: Int,
        serverWinTypeLabels: Map<String, String>,
    ): ReplayFrameView {
        val winner = frameWinner(frame.winner)
        val tags = frame.keyTags.orEmpty().mapNotNull { tag ->
            val label = KEY_TAG_LABELS[tag].orEmpty()
            if (label.isEmpty()) null else ReplayTag(key = tag, label = label)
        }
        val pool = isPoolGame(gameType)
        val details = buildList {
            val myRun = toCount(frame.myMaxRun)
            val opponentRun = toCount(frame.opponentMaxRun)
            if (myRun > 0 || opponentRun > 0) {
                add(
                    ReplayDetailRow(
                        label = if (gameType == GAME_TYPE_SNOOKER) "单杆最高" else "最大连续得分",
                        mine = myRun.toString(),
                        opponent = opponentRun.toString(),
                    ),
                )
            }
            val myFouls = toCount(frame.myFoulCount)
            val opponentFouls = toCount(frame.opponentFoulCount)
            if (gameType == GAME_TYPE_SNOOKER && (myFouls > 0 || opponentFouls > 0)) {
                add(
                    ReplayDetailRow(
                        label = "犯规（次 / 罚分）",
                        mine = "${myFouls.toString()} / ${toCount(frame.myFoulPoints).toString()}",
                        opponent = "${opponentFouls.toString()} / ${toCount(frame.opponentFoulPoints).toString()}",
                    ),
                )
            }
        }
        val maxDeficit = toCount(frame.maxDeficit)
        val frameNo = toCount(frame.frameNo)
        val winType = frame.winType.orEmpty()
        return ReplayFrameView(
            frameNo = frameNo,
            title = "第 ${frameNo.toString()} 局",
            winner = winner,
            winnerText = when (winner) {
                "me" -> "我赢"
                "opponent" -> "对手赢"
                else -> "未分胜负"
            },
            // 中式八球、美式九球每局只记胜负，没有比分可言。
            scoreText = if (pool) {
                ""
            } else {
                "${toCount(frame.myScore).toString()} : ${toCount(frame.opponentScore).toString()}"
            },
            winTypeText = if (winType.isEmpty()) {
                ""
            } else {
                serverWinTypeLabels[winType] ?: winTypeLabels[winType].orEmpty()
            },
            durationText = formatFrameDuration(frame.durationSeconds),
            deficitText = if (maxDeficit > 0 && winner != "none") {
                "${if (winner == "me") "我" else "对手"}曾落后 ${maxDeficit.toString()} 分后赢下"
            } else {
                ""
            },
            tags = tags,
            isKey = tags.isNotEmpty(),
            details = details,
            trend = buildTrendColumns(frame.trend),
        )
    }

    private fun buildSummaryRows(
        summary: ReplaySummary?,
        gameType: Int,
    ): List<ReplaySummaryRow> {
        if (summary == null) return emptyList()
        return buildList {
            add(
                ReplaySummaryRow(
                    label = "赢下局数",
                    mine = toCount(summary.myFrameWins).toString(),
                    opponent = toCount(summary.opponentFrameWins).toString(),
                ),
            )
            val myRun = toCount(summary.myMaxRun)
            val opponentRun = toCount(summary.opponentMaxRun)
            if (myRun > 0 || opponentRun > 0) {
                add(
                    ReplaySummaryRow(
                        label = if (gameType == GAME_TYPE_SNOOKER) "单杆最高" else "最大连续得分",
                        mine = myRun.toString(),
                        opponent = opponentRun.toString(),
                    ),
                )
            }
            val myStreak = toCount(summary.myLongestStreak)
            val opponentStreak = toCount(summary.opponentLongestStreak)
            if (isPoolGame(gameType) && (myStreak > 0 || opponentStreak > 0)) {
                add(
                    ReplaySummaryRow(
                        label = "最长连胜（局）",
                        mine = myStreak.toString(),
                        opponent = opponentStreak.toString(),
                    ),
                )
            }
        }
    }

    private fun frameWinner(winner: Int): String = when (winner) {
        1 -> "me"
        2 -> "opponent"
        else -> "none"
    }
}
