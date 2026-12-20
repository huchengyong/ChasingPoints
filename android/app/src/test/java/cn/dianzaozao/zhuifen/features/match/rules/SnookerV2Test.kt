package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.network.ApiClient
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/snooker-v2.test.mjs` 与 iOS `SnookerV2Tests.swift`。 */
class SnookerV2Test {
    private val json = ApiClient.defaultJson()

    @Test
    fun normalizeSnookerV2StateExposesAuthoritativeVisitAndRefereeState() {
        val state = SnookerV2.normalizeState(
            SnookerV2SnapshotInput(
                snookerRulesVersion = 2,
                bestOfFrames = 7,
                startingActor = 2,
                snookerPhase = "colors",
                snookerBallOn = "blue",
                snookerStriker = 2,
                snookerVisitNo = 6,
                snookerCurrentBreak = 38,
                snookerRedsRemaining = 0,
                snookerFreeBallAvailable = true,
                snookerCueBallInHand = true,
                snookerMissWarningActive = true,
                currentFrameStarted = true,
            ),
        )
        assertTrue(SnookerV2.isRulesV2(SnookerV2SnapshotInput(snookerRulesVersion = 2)))
        assertEquals(7, state.bestOfFrames)
        assertEquals(2, state.startingActor)
        assertEquals(2, state.striker)
        assertEquals(6, state.visitNo)
        assertEquals(38, state.currentBreak)
        assertTrue(state.freeBallAvailable)
        assertTrue(state.missWarningActive)
    }

    @Test
    fun potOptionsFollowRedColorChoiceAndOrderedClearanceBallOn() {
        assertEquals(
            listOf(1),
            SnookerV2.potOptions(
                SnookerV2State(phase = "reds", ballOn = "red", redsRemaining = 15, currentFrameStarted = true, status = 1),
            ).map { it.value },
        )
        assertEquals(
            listOf(2, 3, 4, 5, 6, 7),
            SnookerV2.potOptions(
                SnookerV2State(phase = "color_after_red", ballOn = "color_choice", currentFrameStarted = true, status = 1),
            ).map { it.value },
        )
        assertEquals(
            listOf(6),
            SnookerV2.potOptions(
                SnookerV2State(phase = "colors", ballOn = "pink", currentFrameStarted = true, status = 1),
            ).map { it.value },
        )
        assertEquals(
            emptyList<Int>(),
            SnookerV2.potOptions(
                SnookerV2State(phase = "respotted_black_pending", ballOn = "black", currentFrameStarted = true, status = 1),
            ).map { it.value },
        )
    }

    @Test
    fun redCountPagesNeverExceedCrossPlatformActionSheetLimit() {
        assertEquals(
            listOf(
                listOf(1, 2, 3, 4, 5, 6),
                listOf(7, 8, 9, 10, 11, 12),
                listOf(13, 14, 15),
            ),
            SnookerV2.countPages(minimum = 1, maximum = 15),
        )
        assertEquals(
            listOf(6, 6, 4),
            SnookerV2.countPages(minimum = 0, maximum = 15, pageSize = 20).map { it.size },
        )
    }

    @Test
    fun freeBallOptionsExcludeTrueBallOn() {
        val state = SnookerV2State(ballOn = "blue", freeBallAvailable = true)
        assertEquals(listOf(2, 3, 4, 6, 7), SnookerV2.freeBallOptions(state).map { it.value })
    }

    @Test
    fun strokeBuildersSeparateRealRedsFreeBallAndTrueTarget() {
        val redState = SnookerV2State(ballOn = "red")
        val pot = SnookerV2.potPayload(
            state = redState,
            actor = 1,
            pottedReds = 2,
            freeBallValue = 7,
            freeBallPotted = true,
        )
        assertEquals(
            SnookerV2PotPayload(
                actor = 1,
                ballOnValue = 1,
                pottedReds = 2,
                ballOnPotted = false,
                freeBallValue = 7,
                freeBallPotted = true,
            ),
            pot,
        )
        assertTrue(json.encodeToString(pot).contains("\"outcome\":\"pot\""))

        val colorState = SnookerV2State(ballOn = "color_choice")
        assertEquals(
            6,
            SnookerV2.potPayload(state = colorState, actor = 2, ballOnValue = 6, ballOnPotted = true).ballOnValue,
        )
        val noScore = SnookerV2.noScorePayload(state = SnookerV2State(ballOn = "red"), actor = 2)
        assertEquals(SnookerV2NoScorePayload(actor = 2, ballOnValue = 1, freeBallValue = null), noScore)
        val noScoreJson = json.encodeToString(noScore)
        assertTrue(noScoreJson.contains("\"outcome\":\"no_score\""))
        assertFalse(noScoreJson.contains("free_ball_value"))

        assertEquals(
            SnookerV2NoScorePayload(actor = 2, ballOnValue = 2, freeBallValue = 3),
            SnookerV2.noScorePayload(state = SnookerV2State(ballOn = "yellow"), actor = 2, freeBallValue = 3),
        )
    }

    @Test
    fun foulBuilderKeepsOnlyDecisionsValidForSelectedResolution() {
        val replay = SnookerV2.foulPayload(
            state = SnookerV2State(ballOn = "black"),
            actor = 1,
            penalty = 7,
            redsRemoved = 1,
            resolution = "offender_replays_original",
            freeBallAwarded = true,
            foulAndMiss = true,
            missSequenceEligible = true,
            cueBallInHand = true,
        )
        assertFalse(replay.freeBallAwarded)
        assertTrue(replay.missSequenceEligible)
        assertFalse(replay.cueBallInHand)
        assertTrue(json.encodeToString(replay).contains("\"outcome\":\"foul\""))
        assertEquals(6, SnookerV2.minimumPenalty(SnookerV2State(ballOn = "pink")))
    }

    @Test
    fun phaseAndTargetCopyAreDerivedFromAuthoritativeState() {
        assertEquals("重置黑球决胜", SnookerV2.phaseLabel(SnookerV2State(phase = "respotted_black")))
        assertEquals("自选彩球", SnookerV2.ballOnLabel(SnookerV2State(ballOn = "color_choice")))
    }
}
