package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/snooker-frame.test.mjs` 与 iOS `SnookerFrameTests.swift`。 */
class SnookerFrameTest {

    @Test
    fun resolveSnookerNextFrameActionStartsNextFrameDirectlyWhenCurrentFrameIsAlreadyClosed() {
        assertEquals(
            SnookerFrameAction(action = "start_next_round", winner = null, message = null),
            SnookerFrame.nextFrameAction(
                SnookerFrameSettleInput(currentFrameStarted = false, myFrameScore = 0, opponentFrameScore = 0),
            ),
        )
    }

    @Test
    fun resolveSnookerNextFrameActionAutoAwardsCurrentFrameToHigherScore() {
        assertEquals(
            SnookerFrameAction(action = "settle_and_start_next_round", winner = 1, message = null),
            SnookerFrame.nextFrameAction(
                SnookerFrameSettleInput(currentFrameStarted = true, myFrameScore = 67, opponentFrameScore = 42),
            ),
        )
        assertEquals(
            SnookerFrameAction(action = "settle_and_start_next_round", winner = 2, message = null),
            SnookerFrame.nextFrameAction(
                SnookerFrameSettleInput(currentFrameStarted = true, myFrameScore = 18, opponentFrameScore = 39),
            ),
        )
    }

    @Test
    fun resolveSnookerNextFrameActionBlocksAutoSettlementWhenFrameScoresAreTied() {
        assertEquals(
            SnookerFrameAction(
                action = "blocked",
                winner = null,
                message = "当前局比分相同，无法自动判定胜负，请继续记分或结束本场对局",
            ),
            SnookerFrame.nextFrameAction(
                SnookerFrameSettleInput(currentFrameStarted = true, myFrameScore = 35, opponentFrameScore = 35),
            ),
        )
    }

    @Test
    fun resolveSnookerFinishMatchActionAutoSettlesCurrentFrameBeforeFinishingMatch() {
        assertEquals(
            SnookerFrameAction(action = "settle_and_finish_match", winner = 1, message = null),
            SnookerFrame.finishMatchAction(
                SnookerFrameSettleInput(currentFrameStarted = true, myFrameScore = 52, opponentFrameScore = 37),
            ),
        )
    }

    @Test
    fun resolveSnookerFinishMatchActionAllowsFinishingWhenCurrentFrameIsEmptyOrClosed() {
        assertEquals(
            SnookerFrameAction(action = "finish_match", winner = null, message = null),
            SnookerFrame.finishMatchAction(
                SnookerFrameSettleInput(currentFrameStarted = false, myFrameScore = 0, opponentFrameScore = 0),
            ),
        )
        assertEquals(
            SnookerFrameAction(action = "finish_match", winner = null, message = null),
            SnookerFrame.finishMatchAction(
                SnookerFrameSettleInput(currentFrameStarted = true, myFrameScore = 0, opponentFrameScore = 0),
            ),
        )
    }

    @Test
    fun resolveSnookerFinishMatchActionBlocksFinishingWhenNonZeroFrameScoresAreTied() {
        assertEquals(
            SnookerFrameAction(
                action = "blocked",
                winner = null,
                message = "当前局比分相同，无法自动判定胜负，请继续记分后再结束本场对局",
            ),
            SnookerFrame.finishMatchAction(
                SnookerFrameSettleInput(currentFrameStarted = true, myFrameScore = 41, opponentFrameScore = 41),
            ),
        )
    }
}
