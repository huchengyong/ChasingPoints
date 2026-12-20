package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/pool-match-format.test.mjs` 与 iOS `PoolMatchFormatTests.swift`。 */
class PoolMatchFormatTest {

    @Test
    fun poolMatchFormatNormalizesLegacyFreeAndRaceToTargets() {
        assertEquals(
            PoolMatchFormatState(format = PoolMatchFormat.FREE, targetWins = 0),
            PoolMatchFormat.normalize(),
        )
        assertEquals(
            PoolMatchFormatState(format = PoolMatchFormat.LEGACY, targetWins = 0),
            PoolMatchFormat.normalize(PoolMatchFormatInput(matchFormat = "legacy")),
        )
        assertEquals(
            PoolMatchFormatState(format = PoolMatchFormat.RACE_TO, targetWins = 65),
            PoolMatchFormat.normalize(PoolMatchFormatInput(matchFormat = "race_to", targetWins = 65)),
        )
        assertEquals(
            PoolMatchFormatState(format = PoolMatchFormat.RACE_TO, targetWins = 65),
            PoolMatchFormat.normalize(PoolMatchFormatInput(matchFormat = "race_to", targetWins = 99)),
        )
        assertEquals(65, PoolMatchFormat.targetOptions.size)
    }

    @Test
    fun poolMatchFormatCopyDescribesFreeDrawAndRaceToLimits() {
        assertEquals("自由局数", PoolMatchFormat.label("free"))
        assertEquals("抢65局制", PoolMatchFormat.label("race_to", targetWins = 65))
        assertEquals("不预设胜局，最多进行129局，允许平局", PoolMatchFormat.hint("free"))
        assertEquals("先达到65胜，最多可能进行129局", PoolMatchFormat.hint("race_to", targetWins = 65))
    }

    @Test
    fun poolFinishAndContinuationRulesMirrorServerLimits() {
        assertFalse(PoolMatchFormat.canFinishFreePoolMatch(format = "free", myScore = 0, opponentScore = 0))
        assertTrue(PoolMatchFormat.canFinishFreePoolMatch(format = "free", myScore = 1, opponentScore = 0))
        assertTrue(PoolMatchFormat.canFinishFreePoolMatch(format = "free", myScore = 64, opponentScore = 64))
        assertTrue(PoolMatchFormat.canContinuePoolMatch(format = "free", myScore = 64, opponentScore = 64))
        assertFalse(PoolMatchFormat.canContinuePoolMatch(format = "free", myScore = 65, opponentScore = 64))
        assertTrue(
            PoolMatchFormat.canContinuePoolMatch(
                format = "race_to",
                targetWins = 65,
                myScore = 64,
                opponentScore = 64,
            ),
        )
        assertFalse(
            PoolMatchFormat.canContinuePoolMatch(
                format = "race_to",
                targetWins = 65,
                myScore = 65,
                opponentScore = 64,
            ),
        )
    }

    @Test
    fun poolMatchFormatAppliesOnlyToChineseEightAndAmericanNineBall() {
        assertTrue(PoolMatchFormat.isPoolMatchFormatGameType(3))
        assertTrue(PoolMatchFormat.isPoolMatchFormatGameType(4))
        assertFalse(PoolMatchFormat.isPoolMatchFormatGameType(2))
    }
}
