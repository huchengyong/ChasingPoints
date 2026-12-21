package cn.dianzaozao.zhuifen.features.match.rules

data class ChasingScoreRow(
    val key: String,
    val label: String,
    val left: String,
    val right: String,
)

data class ChasingScoreEventView(
    val seq: Int,
    val kind: String,
    val kindLabel: String,
    /** `"left"` / `"right"`。 */
    val side: String,
    val sideLabel: String,
    val pointsText: String,
    val scoreText: String,
    val timeText: String,
    val desc: String,
)

data class ChasingScoreView(
    val available: Boolean,
    val leftLabel: String,
    val rightLabel: String,
    val leftScore: Int,
    val rightScore: Int,
    val rows: List<ChasingScoreRow>,
    val events: List<ChasingScoreEventView>,
    val eventsTruncated: Boolean,
    val notice: String,
)

/**
 * 逐条对应小程序 `utils/chasing-score.js` 与 iOS `ChasingScore.swift`：九球追分得分构成的展示模型。
 * 数据固定按选手1 / 选手2 下发，这里只负责视角换边与文案。
 */
object ChasingScore {
    private val KIND_LABELS: Map<String, String> = mapOf(
        "normal" to "普胜",
        "small_gold" to "小金",
        "big_gold" to "大金",
        "foul" to "犯规",
        "other" to "其他",
    )

    private val SUMMARY_ROWS: List<Pair<String, String>> = listOf(
        "score" to "总分",
        "normal_wins" to "普胜",
        "small_golds" to "小金",
        "big_golds" to "大金",
        "foul_count" to "犯规",
        "foul_points_given" to "犯规送分",
        "other_points" to "其他得分",
    )

    private val TIME_REGEX = Regex("(\\d{2}:\\d{2}:\\d{2})")

    /** `swap`=查看者是选手2；`neutral`=裁判 / 观战者，固定选手1 / 选手2 且不换边。 */
    fun resolveView(
        breakdown: ChasingScoreBreakdown?,
        swap: Boolean = false,
        neutral: Boolean = false,
    ): ChasingScoreView? {
        if (breakdown == null) return null

        val available = breakdown.available
        val swapSides = swap && !neutral
        val leftLabel = if (neutral) "选手1" else "我"
        val rightLabel = if (neutral) "选手2" else "对手"
        val leftSide = if (swapSides) breakdown.player2 else breakdown.player1
        val rightSide = if (swapSides) breakdown.player1 else breakdown.player2

        val rows = buildList {
            if (available) {
                for ((key, label) in SUMMARY_ROWS) {
                    if (key == "other_points" && breakdown.player1.otherPoints <= 0 && breakdown.player2.otherPoints <= 0) {
                        continue
                    }
                    add(
                        ChasingScoreRow(
                            key = key,
                            label = label,
                            left = valueOf(leftSide, key).toString(),
                            right = valueOf(rightSide, key).toString(),
                        ),
                    )
                }
            } else {
                add(
                    ChasingScoreRow(
                        key = "score",
                        label = "总分",
                        left = leftSide.score.toString(),
                        right = rightSide.score.toString(),
                    ),
                )
            }
        }

        val events = if (available) {
            breakdown.events
                .sortedByDescending { it.seq }
                .map { event ->
                    val kind = event.kind
                    val kindLabel = KIND_LABELS[kind] ?: "其他"
                    // 犯规条目的 scorer 是非犯规方即得分方。
                    val scorer = if (event.scorer == 2) 2 else 1
                    val side = if ((scorer == 1) != swapSides) "left" else "right"
                    val sideLabel = if (side == "left") leftLabel else rightLabel
                    val foulSideLabel = if (side == "left") rightLabel else leftLabel
                    // 事件分数与 rows 的左右一致。
                    val eventLeftScore = if (swapSides) event.player2Score else event.player1Score
                    val eventRightScore = if (swapSides) event.player1Score else event.player2Score
                    val points = event.points.toString()
                    ChasingScoreEventView(
                        seq = event.seq,
                        kind = kind,
                        kindLabel = kindLabel,
                        side = side,
                        sideLabel = sideLabel,
                        // 犯规的分记给对方，写明得分方，避免读成犯规方得分。
                        pointsText = if (kind == "foul") "$sideLabel +$points" else "+$points",
                        scoreText = "${eventLeftScore.toString()} : ${eventRightScore.toString()}",
                        timeText = timeText(event.createdAt),
                        desc = when (kind) {
                            "foul" -> "${foulSideLabel}犯规"
                            "other" -> "$sideLabel 得分"
                            else -> "$sideLabel $kindLabel"
                        },
                    )
                }
        } else {
            emptyList()
        }

        val eventsTruncated = breakdown.eventsTruncated == true
        val notice = when {
            !available -> "记分明细暂不可用，仅显示总分"
            eventsTruncated -> "仅显示最近 200 条记分"
            else -> ""
        }
        return ChasingScoreView(
            available = available,
            leftLabel = leftLabel,
            rightLabel = rightLabel,
            leftScore = leftSide.score,
            rightScore = rightSide.score,
            rows = rows,
            events = events,
            eventsTruncated = eventsTruncated,
            notice = notice,
        )
    }

    private fun valueOf(side: ChasingScoreSide, key: String): Int = when (key) {
        "score" -> side.score
        "normal_wins" -> side.normalWins
        "small_golds" -> side.smallGolds
        "big_golds" -> side.bigGolds
        "foul_count" -> side.foulCount
        "foul_points_given" -> side.foulPointsGiven
        "other_points" -> side.otherPoints
        else -> 0
    }

    /** 服务端时间形如 `2026-11-10 12:34:56`，没有时间时为空串。 */
    private fun timeText(createdAt: String): String =
        TIME_REGEX.find(createdAt)?.groupValues?.getOrNull(1).orEmpty()
}
