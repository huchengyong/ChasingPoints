package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.MatchLastAction

/** 记分动作选项：type 为 `normal` / `break_clear` / `continue_clear` / `small_gold` / `big_gold`。 */
data class ScoringActionOption(
    val type: String,
    val score: Int,
    val title: String,
    /** 按钮第二行的分值；中式八球与美式九球每局只记一胜，不带分值。 */
    val desc: String = "",
    /** 按钮文字不带得分方，读屏文案单独给出。 */
    val accessibilityLabel: String,
)

/** 记分牌比分下方的最近一次得分或上一局胜法；side：0 左、1 右、-1 居中的文字说明。 */
data class BoardLastScore(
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

    /** 中式八球与美式九球每局只记一胜，三种胜法只说明这一局怎么赢的，服务端按同一组胜法校验。 */
    private fun poolWins(gameType: Int): List<Pair<String, String>> = when (gameType) {
        3 -> listOf("normal" to "普胜", "continue_clear" to "接清", "break_clear" to "炸清")
        4 -> listOf("normal" to "普胜", "small_gold" to "小金", "big_gold" to "大金")
        else -> emptyList()
    }

    fun buildPoolWinOptions(
        gameType: Int,
        viewerRole: String = "player1",
        uiActor: Int = 2,
    ): List<ScoringActionOption> {
        val label = resolveScoringParticipantLabel(viewerRole = viewerRole, uiActor = uiActor)
        return poolWins(gameType).map { (type, title) ->
            ScoringActionOption(
                type = type,
                score = 1,
                title = title,
                accessibilityLabel = "$label$title，赢下本局",
            )
        }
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

    private fun finishNote(action: MatchLastAction): BoardLastScore? {
        val text = action.description.orEmpty()
        if (action.actionType !in finishResultActions || text.isEmpty()) return null
        return BoardLastScore(side = -1, text = text, isFoul = false)
    }

    /** 服务端的 actor 固定为选手 1 / 2：win 的 actor 是得分方；foul 的 actor 是犯规方，得分归另一方。 */
    fun resolveJiuqiuLastScore(
        lastAction: MatchLastAction?,
        isPlayer1: Boolean = true,
        labels: List<String> = listOf("我方", "对手"),
    ): BoardLastScore? {
        val type = lastAction?.actionType ?: return null
        finishNote(lastAction)?.let { return it }
        val actor = lastAction.actor ?: return null
        val score = lastAction.scoreChange ?: return null
        if (actor !in 1..2 || score <= 0) return null
        val actorSide = if (actor == (if (isPlayer1) 1 else 2)) 0 else 1
        return when (type) {
            "win" -> {
                val title = jiuqiuWins.firstOrNull { it.second == score }?.third
                BoardLastScore(
                    side = actorSide,
                    text = if (title == null) "+$score" else "$title +$score",
                    isFoul = false,
                )
            }
            "foul" -> BoardLastScore(side = 1 - actorSide, text = "${labels[actorSide]}犯规 +$score", isFoul = true)
            else -> null
        }
    }

    /** 中式八球与美式九球比分下方的上一局胜法；服务端只在描述里给出特殊胜法。 */
    fun resolvePoolLastWin(
        gameType: Int,
        lastAction: MatchLastAction?,
        isPlayer1: Boolean = true,
    ): BoardLastScore? {
        if (lastAction == null) return null
        val actor = lastAction.actor
        if (lastAction.actionType != "win" || actor == null || actor !in 1..2) return finishNote(lastAction)
        val wins = poolWins(gameType)
        val description = lastAction.description.orEmpty()
        val win = wins.firstOrNull { (type, title) -> type != "normal" && title in description }
            ?: wins.firstOrNull()
            ?: return null
        return BoardLastScore(
            side = if (actor == (if (isPlayer1) 1 else 2)) 0 else 1,
            text = win.second,
            isFoul = false,
        )
    }
}
