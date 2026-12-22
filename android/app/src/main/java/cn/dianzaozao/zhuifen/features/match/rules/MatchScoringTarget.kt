package cn.dianzaozao.zhuifen.features.match.rules

/** 记分动作选项：type 为 `normal` / `break_clear` / `continue_clear` / `small_gold` / `big_gold`。 */
data class ScoringActionOption(
    val type: String,
    val score: Int,
    val title: String,
    val desc: String,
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

    fun buildJiuqiuWinOptions(
        viewerRole: String = "player1",
        uiActor: Int = 2,
    ): List<ScoringActionOption> {
        val label = resolveScoringParticipantLabel(viewerRole = viewerRole, uiActor = uiActor)
        return listOf(
            ScoringActionOption(type = "normal", score = 4, title = "${label}普胜", desc = "$label +4 分"),
            ScoringActionOption(type = "small_gold", score = 7, title = "${label}小金", desc = "$label +7 分"),
            ScoringActionOption(type = "big_gold", score = 10, title = "${label}大金", desc = "$label +10 分"),
        )
    }

    fun resolveScoreFeedback(
        viewerRole: String = "player1",
        uiActor: Int = 2,
        score: Int = 0,
    ): String = "已给${resolveScoringParticipantLabel(viewerRole = viewerRole, uiActor = uiActor)} +${score.toString()} 分"

    fun resolveWinFeedback(
        viewerRole: String = "player1",
        uiActor: Int = 2,
    ): String = "已判给${resolveScoringParticipantLabel(viewerRole = viewerRole, uiActor = uiActor)}"

    fun resolveFoulFeedback(
        viewerRole: String = "player1",
        foulingActor: Int = 2,
        score: Int = 1,
    ): String {
        val foulActor = normalizedActor(foulingActor)
        val scoringActor = if (foulActor == 1) 2 else 1
        val foulLabel = resolveScoringParticipantLabel(viewerRole = viewerRole, uiActor = foulActor)
        val scoringLabel = resolveScoringParticipantLabel(viewerRole = viewerRole, uiActor = scoringActor)
        return "${foulLabel}犯规，$scoringLabel +${score.toString()} 分"
    }
}
