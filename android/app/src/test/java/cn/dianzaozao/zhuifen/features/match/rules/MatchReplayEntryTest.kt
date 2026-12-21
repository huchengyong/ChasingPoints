package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/match-replay-entry.test.mjs` 与 iOS `MatchReplayEntryTests.swift`。 */
class MatchReplayEntryTest {

    @Test
    fun replayEntryIsOnlyOfferedToPlayersOfFinishedMatch() {
        assertTrue(MatchReplayEntry.canOpenMatchReplay(status = 2, viewerRole = "player1"))
        assertTrue(MatchReplayEntry.canOpenMatchReplay(status = 2, viewerRole = "player2"))
        assertFalse("裁判没有复盘入口", MatchReplayEntry.canOpenMatchReplay(status = 2, viewerRole = "referee"))
        assertFalse("进行中的对局没有复盘", MatchReplayEntry.canOpenMatchReplay(status = 1, viewerRole = "player1"))
        assertFalse("已取消的对局没有复盘", MatchReplayEntry.canOpenMatchReplay(status = 3, viewerRole = "player1"))
        assertFalse("观战者没有复盘入口", MatchReplayEntry.canOpenMatchReplay(status = 2))
        assertFalse(MatchReplayEntry.canOpenMatchReplay())
    }

    @Test
    fun historyDetailOpenedForLoggedInUserCountsAsTheirOwnMatch() {
        assertTrue(
            MatchReplayEntry.canOpenMatchReplay(
                status = 2,
                source = "history",
                perspectiveUserId = 5L,
                currentUserId = 5L,
            ),
        )
        assertFalse(
            MatchReplayEntry.canOpenMatchReplay(
                status = 2,
                source = "history",
                perspectiveUserId = 6L,
                currentUserId = 5L,
            ),
        )
        assertFalse(
            MatchReplayEntry.canOpenMatchReplay(
                status = 2,
                source = "history",
                perspectiveUserId = 0L,
                currentUserId = 0L,
            ),
        )
        assertFalse(
            MatchReplayEntry.canOpenMatchReplay(
                status = 2,
                source = "",
                perspectiveUserId = 5L,
                currentUserId = 5L,
            ),
        )
    }

    @Test
    fun replayDestinationCarriesMatchId() {
        assertEquals(MatchDestination.Replay(matchId = 88L), MatchReplayEntry.replayDestination(matchId = 88L))
    }
}
