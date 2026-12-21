package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.MatchLastAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/match-role-view.test.mjs` 与 iOS `MatchRoleViewTests.swift`。 */
class MatchRoleViewTest {

    @Test
    fun resolvePlayingViewerUiKeepsRefereeAsSoleWriter() {
        val ui = MatchRoleView.resolvePlayingViewerUi(
            PlayingViewerUiInput(
                viewerRole = "referee",
                canScore = true,
                canUndo = true,
                canFinish = true,
                refereeName = "助教丙",
            ),
        )

        assertEquals(
            PlayingViewerUi(
                leftIdentity = "选手1",
                rightIdentity = "选手2",
                subtitleSuffix = "左选手1右选手2",
                roleLabel = "裁判视角",
                showActionPanel = true,
                showUndoButton = true,
                showFinishButton = true,
                readonlyHint = "",
            ),
            ui,
        )
    }

    @Test
    fun resolvePlayingViewerUiTurnsPlayersIntoReadonlyViewersAfterRefereeBinding() {
        val ui = MatchRoleView.resolvePlayingViewerUi(
            PlayingViewerUiInput(
                viewerRole = "player1",
                canScore = false,
                canUndo = false,
                canFinish = false,
                refereeName = "助教丙",
            ),
        )

        assertEquals(
            PlayingViewerUi(
                leftIdentity = "我方",
                rightIdentity = "对手",
                subtitleSuffix = "左我右敌",
                roleLabel = "选手视角",
                showActionPanel = false,
                showUndoButton = false,
                showFinishButton = false,
                readonlyHint = "本场由助教丙负责记分",
            ),
            ui,
        )
    }

    @Test
    fun resolvePlayingViewerUiExposesRankedFinishActionsFromServerCapabilities() {
        val lastAction = MatchLastAction(
            actionType = null,
            actor = null,
            scoreChange = null,
            serverRevision = null,
            description = "我方发起结束确认",
        )
        val ui = MatchRoleView.resolvePlayingViewerUi(
            PlayingViewerUiInput(
                viewerRole = "player2",
                canScore = false,
                canUndo = false,
                canFinish = false,
                canConfirmFinish = true,
                canDisputeFinish = true,
                finishState = "pending_confirmation",
                lastAction = lastAction,
            ),
        )

        assertEquals(
            PlayingViewerUi(
                leftIdentity = "我方",
                rightIdentity = "对手",
                subtitleSuffix = "左我右敌",
                roleLabel = "选手视角",
                showActionPanel = false,
                showUndoButton = false,
                showFinishButton = false,
                readonlyHint = "等待对手处理结束确认",
                showFinishRequestButton = false,
                showFinishConfirmButton = true,
                showFinishDisputeButton = true,
                showFinishWithdrawButton = false,
                finishState = "pending_confirmation",
                lastAction = lastAction,
            ),
            ui,
        )
    }

    @Test
    fun resolvePlayingViewerUiShowsSpectatorHintsWithoutFakeRefereeCopy() {
        val plain = MatchRoleView.resolvePlayingViewerUi(
            PlayingViewerUiInput(viewerRole = "spectator", canScore = false, canUndo = false, canFinish = false),
        )
        assertEquals("选手1", plain.leftIdentity)
        assertEquals("选手2", plain.rightIdentity)
        assertEquals("观赛视角", plain.roleLabel)
        assertEquals("比分将随现场实时同步", plain.readonlyHint)

        val withReferee = MatchRoleView.resolvePlayingViewerUi(
            PlayingViewerUiInput(
                viewerRole = "spectator",
                canScore = false,
                canUndo = false,
                canFinish = false,
                refereeName = "助教丙",
            ),
        )
        assertEquals("本场由助教丙负责记分", withReferee.readonlyHint)

        val pending = MatchRoleView.resolvePlayingViewerUi(
            PlayingViewerUiInput(
                viewerRole = "spectator",
                canScore = false,
                canUndo = false,
                canFinish = false,
                finishState = "pending_confirmation",
            ),
        )
        assertEquals("选手正在确认结束对局", pending.readonlyHint)
    }

    @Test
    fun canCancelUnscoredMatchOnlyAllowsInitiatorOnUnscoredRefereeFreeNineBall() {
        assertTrue(
            MatchRoleView.canCancelUnscoredMatch(
                viewerRole = "player1",
                refereeBound = false,
                finishState = "none",
                matchStatus = 1,
                gameType = 2,
                myScore = 0,
                opponentScore = 0,
                canFinish = false,
                canRequestFinish = false,
            ),
        )
        assertFalse(
            MatchRoleView.canCancelUnscoredMatch(
                viewerRole = "player2",
                refereeBound = false,
                finishState = "none",
                matchStatus = 1,
                gameType = 2,
                myScore = 0,
                opponentScore = 0,
                canFinish = false,
                canRequestFinish = false,
            ),
        )
        assertFalse(
            MatchRoleView.canCancelUnscoredMatch(
                viewerRole = "player1",
                refereeBound = true,
                finishState = "none",
                matchStatus = 1,
                gameType = 2,
                myScore = 0,
                opponentScore = 0,
                canFinish = false,
                canRequestFinish = false,
            ),
        )
        assertFalse(
            MatchRoleView.canCancelUnscoredMatch(
                viewerRole = "player1",
                refereeBound = false,
                finishState = "pending_confirmation",
                matchStatus = 1,
                gameType = 2,
                myScore = 0,
                opponentScore = 0,
                canFinish = false,
                canRequestFinish = false,
            ),
        )
        assertFalse(
            MatchRoleView.canCancelUnscoredMatch(
                viewerRole = "player1",
                refereeBound = false,
                finishState = "none",
                matchStatus = 2,
                gameType = 2,
                myScore = 0,
                opponentScore = 0,
                canFinish = false,
                canRequestFinish = false,
            ),
        )
        assertFalse(
            MatchRoleView.canCancelUnscoredMatch(
                viewerRole = "player1",
                refereeBound = false,
                finishState = "none",
                matchStatus = 3,
                gameType = 2,
                myScore = 0,
                opponentScore = 0,
                canFinish = false,
                canRequestFinish = false,
            ),
        )
        assertFalse(
            MatchRoleView.canCancelUnscoredMatch(
                viewerRole = "player1",
                refereeBound = false,
                finishState = "none",
                matchStatus = 1,
                gameType = 3,
                myScore = 0,
                opponentScore = 0,
                canFinish = false,
                canRequestFinish = false,
            ),
        )
        assertFalse(
            MatchRoleView.canCancelUnscoredMatch(
                viewerRole = "player1",
                refereeBound = false,
                finishState = "none",
                matchStatus = 1,
                gameType = 2,
                myScore = 4,
                opponentScore = 0,
                canFinish = false,
                canRequestFinish = false,
            ),
        )
        assertFalse(
            MatchRoleView.canCancelUnscoredMatch(
                viewerRole = "player1",
                refereeBound = false,
                finishState = "none",
                matchStatus = 1,
                gameType = 2,
                myScore = 0,
                opponentScore = 0,
                canFinish = true,
                canRequestFinish = false,
            ),
        )
        assertFalse(
            MatchRoleView.canCancelUnscoredMatch(
                viewerRole = "player1",
                refereeBound = false,
                finishState = "none",
                matchStatus = 1,
                gameType = 2,
                myScore = 0,
                opponentScore = 0,
                canFinish = false,
                canRequestFinish = true,
            ),
        )
    }
}
