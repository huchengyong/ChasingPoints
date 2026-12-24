package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.MatchLastAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/match-scoring-target.test.mjs` 与 iOS `MatchScoringTargetTests.swift`。 */
class MatchScoringTargetTest {

    @Test
    fun matchScoringActorKeepsRefereeFixedAndConvertsBothPlayerPerspectives() {
        assertEquals(1, MatchScoringTarget.resolveMatchApiActor(viewerRole = "referee", isPlayer1 = true, uiActor = 1))
        assertEquals(2, MatchScoringTarget.resolveMatchApiActor(viewerRole = "referee", isPlayer1 = true, uiActor = 2))
        assertEquals(1, MatchScoringTarget.resolveMatchApiActor(viewerRole = "player1", isPlayer1 = true, uiActor = 1))
        assertEquals(2, MatchScoringTarget.resolveMatchApiActor(viewerRole = "player1", isPlayer1 = true, uiActor = 2))
        assertEquals(2, MatchScoringTarget.resolveMatchApiActor(viewerRole = "player2", isPlayer1 = false, uiActor = 1))
        assertEquals(1, MatchScoringTarget.resolveMatchApiActor(viewerRole = "player2", isPlayer1 = false, uiActor = 2))
    }

    @Test
    fun poolOptionsNameOnlyTheWayOfWinningAndTellScreenReadersWhoWinsTheFrame() {
        val eightBall = MatchScoringTarget.buildPoolWinOptions(gameType = 3, viewerRole = "referee", uiActor = 1)
        assertEquals(listOf("normal", "continue_clear", "break_clear"), eightBall.map { it.type })
        assertEquals(listOf(1, 1, 1), eightBall.map { it.score })
        assertEquals(listOf("普胜", "接清", "炸清"), eightBall.map { it.title })
        assertEquals(listOf("", "", ""), eightBall.map { it.desc })
        assertEquals(
            listOf("选手1普胜，赢下本局", "选手1接清，赢下本局", "选手1炸清，赢下本局"),
            eightBall.map { it.accessibilityLabel },
        )

        val nineBall = MatchScoringTarget.buildPoolWinOptions(gameType = 4)
        assertEquals(listOf("normal", "small_gold", "big_gold"), nineBall.map { it.type })
        assertEquals(listOf("普胜", "小金", "大金"), nineBall.map { it.title })
        assertEquals("对手小金，赢下本局", nineBall[1].accessibilityLabel)
    }

    @Test
    fun jiuqiuOptionsKeepTheButtonsShortAndNameTheScorerForScreenReaders() {
        val options = MatchScoringTarget.buildJiuqiuWinOptions(viewerRole = "referee", uiActor = 1)
        assertEquals(listOf("normal", "small_gold", "big_gold"), options.map { it.type })
        assertEquals(listOf(4, 7, 10), options.map { it.score })
        assertEquals(listOf("普胜", "小金", "大金"), options.map { it.title })
        assertEquals(listOf("+4", "+7", "+10"), options.map { it.desc })
        assertEquals(
            listOf("选手1普胜，加 4 分", "选手1小金，加 7 分", "选手1大金，加 10 分"),
            options.map { it.accessibilityLabel },
        )
        assertEquals("对手普胜，加 4 分", MatchScoringTarget.buildJiuqiuWinOptions().first().accessibilityLabel)
        assertEquals(
            "我方",
            MatchScoringTarget.resolveScoringParticipantLabel(viewerRole = "player1", uiActor = 1),
        )
    }

    private fun action(type: String, actor: Int, score: Int, description: String? = null) =
        MatchLastAction(actionType = type, actor = actor, scoreChange = score, description = description)

    @Test
    fun lastJiuqiuScoreSitsUnderWhoeverGotThePointsForBothPlayers() {
        val win = action("win", actor = 1, score = 7)
        assertEquals(
            BoardLastScore(side = 0, text = "小金 +7", isFoul = false),
            MatchScoringTarget.resolveJiuqiuLastScore(win),
        )
        assertEquals(
            BoardLastScore(side = 1, text = "小金 +7", isFoul = false),
            MatchScoringTarget.resolveJiuqiuLastScore(win, isPlayer1 = false),
        )

        // foul 的 actor 是犯规方，得分归另一方。
        val foul = action("foul", actor = 2, score = 1)
        assertEquals(
            BoardLastScore(side = 0, text = "对手犯规 +1", isFoul = true),
            MatchScoringTarget.resolveJiuqiuLastScore(foul),
        )
        assertEquals(
            BoardLastScore(side = 1, text = "我方犯规 +1", isFoul = true),
            MatchScoringTarget.resolveJiuqiuLastScore(foul, isPlayer1 = false),
        )
        assertEquals(
            BoardLastScore(side = 0, text = "选手2犯规 +1", isFoul = true),
            MatchScoringTarget.resolveJiuqiuLastScore(foul, labels = listOf("选手1", "选手2")),
        )
    }

    @Test
    fun lastJiuqiuScoreExplainsARefusedFinishAndIgnoresEverythingElse() {
        assertEquals(
            BoardLastScore(side = -1, text = "对手提出异议", isFoul = false),
            MatchScoringTarget.resolveJiuqiuLastScore(
                action("finish_dispute", actor = 2, score = 0, description = "对手提出异议"),
            ),
        )
        // 未知分值仍显示加了多少分。
        assertEquals(
            BoardLastScore(side = 1, text = "+5", isFoul = false),
            MatchScoringTarget.resolveJiuqiuLastScore(action("win", actor = 2, score = 5)),
        )
        listOf(
            null,
            action("round_start", actor = 1, score = 0, description = "开始第1局"),
            action("finish_request", actor = 1, score = 0, description = "我方发起结束确认"),
            action("win", actor = 0, score = 4),
        ).forEach { assertNull(MatchScoringTarget.resolveJiuqiuLastScore(it)) }
    }

    @Test
    fun theLastPoolFrameSaysHowItWasWonUnderWhoeverWonIt() {
        val special = action("win", actor = 1, score = 1, description = "我方接清，赢下本局")
        assertEquals(
            BoardLastScore(side = 0, text = "接清", isFoul = false),
            MatchScoringTarget.resolvePoolLastWin(gameType = 3, lastAction = special),
        )
        assertEquals(
            BoardLastScore(side = 1, text = "接清", isFoul = false),
            MatchScoringTarget.resolvePoolLastWin(gameType = 3, lastAction = special, isPlayer1 = false),
        )
        assertEquals(
            BoardLastScore(side = 1, text = "普胜", isFoul = false),
            MatchScoringTarget.resolvePoolLastWin(
                gameType = 4,
                lastAction = action("win", actor = 2, score = 1, description = "对手赢下本局"),
            ),
        )
        assertEquals(
            BoardLastScore(side = -1, text = "我方撤回结束请求", isFoul = false),
            MatchScoringTarget.resolvePoolLastWin(
                gameType = 4,
                lastAction = action("finish_withdraw", actor = 1, score = 0, description = "我方撤回结束请求"),
            ),
        )
        listOf(
            null,
            action("round_start", actor = 1, score = 0, description = "开始第1局"),
            action("win", actor = 0, score = 1),
        ).forEach { assertNull(MatchScoringTarget.resolvePoolLastWin(gameType = 3, lastAction = it)) }
    }
}
