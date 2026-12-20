package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/match-navigation.test.mjs` 与 iOS `MatchNavigationTests.swift`。 */
class MatchNavigationTest {

    @Test
    fun shouldLeavePlayingPageReturnsTrueWhenMatchDetailStatusIsCompleted() {
        assertTrue(MatchNavigation.shouldLeavePlayingPage(pageMatchId = 42L, detailStatus = 2))
    }

    @Test
    fun shouldLeavePlayingPageReturnsTrueWhenCurrentActiveMatchNoLongerMatchesPageMatch() {
        assertTrue(MatchNavigation.shouldLeavePlayingPage(pageMatchId = 42L, detailStatus = 1, currentMatchId = 99L))
    }

    @Test
    fun shouldLeavePlayingPageReturnsTrueWhenThereIsNoCurrentActiveMatchForThisPageMatch() {
        assertTrue(MatchNavigation.shouldLeavePlayingPage(pageMatchId = 42L, detailStatus = 1, currentMatchId = 0L))
    }

    @Test
    fun shouldLeavePlayingPageReturnsFalseWhenCurrentActiveMatchIsStillThisMatch() {
        assertFalse(MatchNavigation.shouldLeavePlayingPage(pageMatchId = 42L, detailStatus = 1, currentMatchId = 42L))
    }

    @Test
    fun shouldLeavePlayingPageReturnsFalseWhenCurrentActiveMatchIsTemporarilyUnknown() {
        assertFalse(MatchNavigation.shouldLeavePlayingPage(pageMatchId = 42L, detailStatus = 1))
    }

    @Test
    fun matchHistoryNavigationRoutesPointToUserCenterAndMatchHistoryPage() {
        assertEquals(MatchDestination.UserCenter, MatchNavigation.historyTab)
        assertEquals(MatchDestination.MatchHistory, MatchNavigation.historyPage)
    }

    @Test
    fun consumeResultNavigationGuardOnlyAllowsFirstResultPageNavigation() {
        val guard = ResultNavigationGuard()
        assertTrue(MatchNavigation.consumeResultNavigationGuard(guard))
        assertFalse(MatchNavigation.consumeResultNavigationGuard(guard))
    }
}
