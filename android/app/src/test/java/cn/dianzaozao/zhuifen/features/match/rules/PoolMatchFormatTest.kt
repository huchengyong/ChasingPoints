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
        assertEquals("抢 65", PoolMatchFormat.label("race_to", targetWins = 65))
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
    fun aWinSettlesTheMatchAtOnceOnlyWhenItReachesTheEndAndNobodyHasToConfirm() {
        fun settles(
            format: String = "race_to",
            targetWins: Int = 7,
            my: Int = 6,
            opponent: Int = 6,
            uiActor: Int = 2,
            matchMode: String = "practice",
            viewerRole: String = "player1",
        ): Boolean = PoolMatchFormat.willPoolWinSettleMatch(
            format = format,
            targetWins = targetWins,
            myScore = my,
            opponentScore = opponent,
            uiActor = uiActor,
            matchMode = matchMode,
            viewerRole = viewerRole,
        )
        assertTrue(settles())
        assertFalse(settles(opponent = 5))
        assertTrue(settles(opponent = 5, uiActor = 1))
        assertFalse("对手还有 30 秒可以提出异议", settles(matchMode = "ranked"))
        assertTrue(settles(matchMode = "ranked", viewerRole = "referee"))
        assertTrue("第 129 局是最后一局", settles(format = "free", targetWins = 0, my = 64, opponent = 64))
        assertFalse(settles(format = "free", targetWins = 0, my = 63, opponent = 64))
        assertFalse(settles(format = "legacy"))
    }

    @Test
    fun givingUpKeepsTheFramesAlreadyWonAndFillsTheOtherSideToTheTarget() {
        assertEquals(3 to 7, PoolMatchFormat.concededScore(targetWins = 7, myScore = 3, opponentScore = 4, uiActor = 1))
        assertEquals(7 to 4, PoolMatchFormat.concededScore(targetWins = 7, myScore = 3, opponentScore = 4, uiActor = 2))
        assertEquals(0 to 5, PoolMatchFormat.concededScore(targetWins = 5, myScore = 0, opponentScore = 0, uiActor = 1))
    }

    @Test
    fun poolMatchFormatAppliesOnlyToChineseEightAndAmericanNineBall() {
        assertTrue(PoolMatchFormat.isPoolMatchFormatGameType(3))
        assertTrue(PoolMatchFormat.isPoolMatchFormatGameType(4))
        assertFalse(PoolMatchFormat.isPoolMatchFormatGameType(2))
    }
}
