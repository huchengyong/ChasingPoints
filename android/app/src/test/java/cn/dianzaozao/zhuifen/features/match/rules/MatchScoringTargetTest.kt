package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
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
    fun refereeOptionsUseFixedParticipantLabelsForBothRoundWinGameTypes() {
        val chineseEightBall = MatchScoringTarget.buildRoundWinActionOptions(gameType = 3, viewerRole = "referee", uiActor = 1)
        val americanNineBall = MatchScoringTarget.buildRoundWinActionOptions(gameType = 4, viewerRole = "referee", uiActor = 2)

        assertEquals(listOf("选手1普胜", "选手1炸清", "选手1接清"), chineseEightBall.map { it.title })
        assertEquals(listOf("选手2普胜", "选手2小金", "选手2大金"), americanNineBall.map { it.title })
    }

    @Test
    fun jiuqiuOptionsAndScoreFeedbackDescribeSelectedParticipant() {
        assertEquals(
            listOf("选手1 +4 分", "选手1 +7 分", "选手1 +10 分"),
            MatchScoringTarget.buildJiuqiuWinOptions(viewerRole = "referee", uiActor = 1).map { it.desc },
        )
        assertEquals(
            "已给选手2 +7 分",
            MatchScoringTarget.resolveScoreFeedback(viewerRole = "referee", uiActor = 2, score = 7),
        )
        assertEquals(
            "已判给选手1",
            MatchScoringTarget.resolveWinFeedback(viewerRole = "referee", uiActor = 1),
        )
    }

    @Test
    fun foulFeedbackDistinguishesFoulingParticipantFromScoringParticipant() {
        assertEquals(
            "选手1犯规，选手2 +4 分",
            MatchScoringTarget.resolveFoulFeedback(viewerRole = "referee", foulingActor = 1, score = 4),
        )
        assertEquals(
            "选手2犯规，选手1 +7 分",
            MatchScoringTarget.resolveFoulFeedback(viewerRole = "referee", foulingActor = 2, score = 7),
        )
        assertEquals(
            "对手犯规，我方 +1 分",
            MatchScoringTarget.resolveFoulFeedback(viewerRole = "player2", foulingActor = 2, score = 1),
        )
        assertEquals(
            "我方",
            MatchScoringTarget.resolveScoringParticipantLabel(viewerRole = "player1", uiActor = 1),
        )
    }
}
