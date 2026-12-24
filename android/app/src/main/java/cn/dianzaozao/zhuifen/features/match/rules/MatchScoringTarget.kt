package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.MatchLastAction

/** 记分动作选项：type 为 `normal` / `break_clear` / `continue_clear` / `small_gold` / `big_gold`。 */
data class ScoringActionOption(
    val type: String,
    val score: Int,
    val title: String,
    val desc: String,
    /** 按钮文字不带得分方时的读屏文案；空串表示直接读按钮文字。 */
    val accessibilityLabel: String = "",
)

/** 九球追分比分下方的最近一次得分；side：0 左、1 右、-1 居中的文字说明。 */
data class JiuqiuLastScore(
    val side: Int,
    val text: String,
    val isFoul: Boolean,
)

/** 逐条对应小程序 `utils/match-scoring-target.js` 与 iOS `MatchScoringTarget.swift`：界面上的 1 / 2 号位与接口的选手 1 / 2 之间的换算和文案。 */
object MatchScoringTarget {
    /** UI 的 1 / 2 号位只有 1 和 2，其他值一律当 2。 */
    private fun normalizedActor(actor: Int): Int = if (actor == 1) 1 else 2

    /** 选手视角的 2 号位是接口的选手 1；裁判视角不换边。 */
    fun resolveMatchApiActor(
        viewerRole: String = "player1",
        isPlayer1: Boolean = true,
        uiActor: Int = 2,
    ): Int {
        val actor = normalizedActor(uiActor)
        if (viewerRole == "referee" || isPlayer1) return actor
        return if (actor == 1) 2 else 1
    }

    fun resolveScoringParticipantLabel(
        viewerRole: String = "player1",
        uiActor: Int = 2,
    ): String {
        val actor = normalizedActor(uiActor)
        if (viewerRole == "referee") {
            return if (actor == 1) "选手1" else "选手2"
        }
        return if (actor == 1) "我方" else "对手"
    }

    fun buildRoundWinActionOptions(
        gameType: Int,
        viewerRole: String = "player1",
        uiActor: Int = 2,
    ): List<ScoringActionOption> {
        val label = resolveScoringParticipantLabel(viewerRole = viewerRole, uiActor = uiActor)
        if (gameType == 4) {
            return listOf(
                ScoringActionOption(type = "normal", score = 1, title = "${label}普胜", desc = "本局计给$label"),
                ScoringActionOption(type = "small_gold", score = 1, title = "${label}小金", desc = "${label}金球直接制胜"),
                ScoringActionOption(type = "big_gold", score = 1, title = "${label}大金", desc = "${label}开球直接制胜"),
            )
        }
        return listOf(
            ScoringActionOption(type = "normal", score = 1, title = "${label}普胜", desc = "本局计给$label"),
            ScoringActionOption(type = "break_clear", score = 1, title = "${label}炸清", desc = "${label}直接清台获胜"),
            ScoringActionOption(type = "continue_clear", score = 1, title = "${label}接清", desc = "${label}连续清台获胜"),
        )
    }

    /** 九球追分的赢法与分值，服务端按同一张表校验。 */
    private val jiuqiuWins = listOf(
        Triple("normal", 4, "普胜"),
        Triple("small_gold", 7, "小金"),
        Triple("big_gold", 10, "大金"),
    )

    fun buildJiuqiuWinOptions(
        viewerRole: String = "player1",
        uiActor: Int = 2,
    ): List<ScoringActionOption> {
        val label = resolveScoringParticipantLabel(viewerRole = viewerRole, uiActor = uiActor)
        return jiuqiuWins.map { (type, score, title) ->
            ScoringActionOption(
                type = type,
                score = score,
                title = title,
                desc = "+$score",
                accessibilityLabel = "$label$title，加 $score 分",
            )
        }
    }

    /** 结束确认的处理结果不改变比分，只能用服务端的文字说明。 */
    private val finishResultActions = setOf("finish_dispute", "finish_withdraw", "finish_expired")

    /** 服务端的 actor 固定为选手 1 / 2：win 的 actor 是得分方；foul 的 actor 是犯规方，得分归另一方。 */
    fun resolveJiuqiuLastScore(
        lastAction: MatchLastAction?,
        isPlayer1: Boolean = true,
        labels: List<String> = listOf("我方", "对手"),
    ): JiuqiuLastScore? {
        val type = lastAction?.actionType ?: return null
        if (type in finishResultActions) {
            val text = lastAction.description.orEmpty()
            return if (text.isEmpty()) null else JiuqiuLastScore(side = -1, text = text, isFoul = false)
        }
        val actor = lastAction.actor ?: return null
        val score = lastAction.scoreChange ?: return null
        if (actor !in 1..2 || score <= 0) return null
        val actorSide = if (actor == (if (isPlayer1) 1 else 2)) 0 else 1
        return when (type) {
            "win" -> {
                val title = jiuqiuWins.firstOrNull { it.second == score }?.third
                JiuqiuLastScore(
                    side = actorSide,
                    text = if (title == null) "+$score" else "$title +$score",
                    isFoul = false,
                )
            }
            "foul" -> JiuqiuLastScore(side = 1 - actorSide, text = "${labels[actorSide]}犯规 +$score", isFoul = true)
            else -> null
        }
    }
}
