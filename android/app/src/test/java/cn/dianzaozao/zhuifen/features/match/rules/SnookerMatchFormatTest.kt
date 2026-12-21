package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/snooker-match-format.test.mjs` 与 iOS `SnookerMatchFormatTests.swift`。 */
class SnookerMatchFormatTest {

    @Test
    fun snookerFormatNormalizesFreeAndClampsRaceToTargets() {
        assertEquals(
            SnookerMatchFormatState(format = SnookerMatchFormat.FREE, targetWins = 0),
            SnookerMatchFormat.normalize(),
        )
        assertEquals(
            SnookerMatchFormatState(format = SnookerMatchFormat.RACE_TO, targetWins = 10),
            SnookerMatchFormat.normalize(SnookerMatchFormatInput(snookerFormat = "race_to", snookerTargetWins = 10)),
        )
        assertEquals(
            SnookerMatchFormatState(format = SnookerMatchFormat.RACE_TO, targetWins = 25),
            SnookerMatchFormat.normalize(SnookerMatchFormatInput(snookerFormat = "race_to", snookerTargetWins = 99)),
        )
        assertEquals(25, SnookerMatchFormat.targetOptions.size)
    }

    @Test
    fun snookerFormatCopyDescribesFreeAndRaceToLimits() {
        assertEquals("自由局数", SnookerMatchFormat.label("free"))
        assertEquals("抢10局制", SnookerMatchFormat.label("race_to", targetWins = 10))
        assertEquals("不预设胜局，最多进行49局", SnookerMatchFormat.hint("free"))
        assertEquals("先达到10胜，最多可能进行19局", SnookerMatchFormat.hint("race_to", targetWins = 10))
    }

    @Test
    fun freeFormatCanEndOnlyAfterCompletedFrameAndStopsAt49Frames() {
        assertTrue(
            SnookerMatchFormat.canFinishFreeSnookerMatch(
                format = "free",
                currentFrameStarted = false,
                myScore = 1,
                opponentScore = 1,
            ),
        )
        assertFalse(
            SnookerMatchFormat.canFinishFreeSnookerMatch(
                format = "free",
                currentFrameStarted = true,
                myScore = 1,
                opponentScore = 0,
            ),
        )
        assertFalse(
            SnookerMatchFormat.canFinishFreeSnookerMatch(
                format = "free",
                currentFrameStarted = false,
                myScore = 0,
                opponentScore = 0,
            ),
        )
        assertTrue(
            SnookerMatchFormat.canStartNextSnookerFrame(
                format = "free",
                myScore = 24,
                opponentScore = 24,
            ),
        )
        assertFalse(
            SnookerMatchFormat.canStartNextSnookerFrame(
                format = "free",
                myScore = 25,
                opponentScore = 24,
            ),
        )
    }

    @Test
    fun raceToFormatStopsWhenEitherPlayerReachesTarget() {
        assertTrue(
            SnookerMatchFormat.canStartNextSnookerFrame(
                format = "race_to",
                targetWins = 10,
                myScore = 9,
                opponentScore = 9,
            ),
        )
        assertFalse(
            SnookerMatchFormat.canStartNextSnookerFrame(
                format = "race_to",
                targetWins = 10,
                myScore = 10,
                opponentScore = 9,
            ),
        )
    }
}
