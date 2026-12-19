package cn.dianzaozao.zhuifen.app

import cn.dianzaozao.zhuifen.core.domain.ScanRematch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigatorTest {

    @Test
    fun mainTabTitlesMatchSpec() {
        assertEquals(
            listOf("首页", "赛讯", "扫码", "消息", "我的"),
            MainTab.entries.map { it.title },
        )
    }

    @Test
    fun selectScanWhileSignedInOnlyPresentsScannerWithoutSwitchingTab() {
        val navigator = AppNavigator()
        navigator.select(MainTab.NEWS, isSignedIn = true)

        navigator.select(MainTab.SCAN, isSignedIn = true)

        assertEquals(MainTab.NEWS, navigator.selectedTab)
        assertTrue(navigator.isScanPresented)
        assertFalse(navigator.scanStartsManual)
        assertTrue(navigator.path(MainTab.SCAN).isEmpty())
    }

    @Test
    fun selectScanWhileSignedOutOpensLoginInMeTab() {
        val navigator = AppNavigator()

        navigator.select(MainTab.SCAN, isSignedIn = false)

        assertEquals(MainTab.ME, navigator.selectedTab)
        assertEquals(listOf(AppRoute.Login), navigator.path(MainTab.ME))
        assertFalse(navigator.isScanPresented)
    }

    @Test
    fun openPushesOntoCurrentTabOnly() {
        val navigator = AppNavigator()
        navigator.select(MainTab.NEWS, isSignedIn = true)

        navigator.open(AppRoute.Settings)

        assertEquals(MainTab.NEWS, navigator.selectedTab)
        assertEquals(listOf(AppRoute.Settings), navigator.path(MainTab.NEWS))
        assertTrue(navigator.path(MainTab.HOME).isEmpty())
        assertTrue(navigator.path(MainTab.MESSAGES).isEmpty())
        assertTrue(navigator.path(MainTab.ME).isEmpty())
        assertEquals(AppRoute.Settings, navigator.state.value.currentRoute)
        assertTrue(navigator.state.value.canPop)
    }

    @Test
    fun openInTabSwitchesTabClearsItsStackAndPushes() {
        val navigator = AppNavigator()
        navigator.select(MainTab.HOME, isSignedIn = true)
        navigator.open(AppRoute.Settings)
        navigator.open(AppRoute.Feedback(prefill = null))
        assertEquals(2, navigator.path(MainTab.HOME).size)

        navigator.openInTab(AppRoute.Ranking, MainTab.ME)
        assertEquals(MainTab.ME, navigator.selectedTab)
        assertEquals(listOf(AppRoute.Ranking), navigator.path(MainTab.ME))
        assertEquals(2, navigator.path(MainTab.HOME).size)

        navigator.openInTab(AppRoute.Settings, MainTab.HOME)
        assertEquals(MainTab.HOME, navigator.selectedTab)
        assertEquals(listOf(AppRoute.Settings), navigator.path(MainTab.HOME))

        // SCAN 不是页面 Tab，openInTab 应直接忽略。
        navigator.openInTab(AppRoute.Ranking, MainTab.SCAN)
        assertEquals(MainTab.HOME, navigator.selectedTab)
        assertTrue(navigator.path(MainTab.SCAN).isEmpty())
    }

    @Test
    fun selectingAlreadySelectedTabPopsToRoot() {
        val navigator = AppNavigator()
        navigator.select(MainTab.MESSAGES, isSignedIn = true)
        navigator.open(AppRoute.Challenges(ChallengeTab.RECEIVED))
        navigator.open(AppRoute.FriendRequests)
        assertEquals(2, navigator.path(MainTab.MESSAGES).size)

        navigator.select(MainTab.MESSAGES, isSignedIn = true)

        assertEquals(MainTab.MESSAGES, navigator.selectedTab)
        assertTrue(navigator.path(MainTab.MESSAGES).isEmpty())
        assertNull(navigator.state.value.currentRoute)
    }

    @Test
    fun replaceTopReplacesTopRouteAndSafelyPushesWhenEmpty() {
        val navigator = AppNavigator()
        navigator.select(MainTab.HOME, isSignedIn = true)
        navigator.open(AppRoute.Ranking)
        navigator.open(AppRoute.ScanConfirm)
        assertEquals(listOf(AppRoute.Ranking, AppRoute.ScanConfirm), navigator.path(MainTab.HOME))

        navigator.replaceTop(AppRoute.LiveMatch(matchId = 88L))
        assertEquals(
            listOf(AppRoute.Ranking, AppRoute.LiveMatch(matchId = 88L)),
            navigator.path(MainTab.HOME),
        )

        val emptyNav = AppNavigator()
        emptyNav.replaceTop(AppRoute.LiveMatch(matchId = 99L))
        assertEquals(listOf(AppRoute.LiveMatch(matchId = 99L)), emptyNav.path(MainTab.HOME))
    }

    @Test
    fun popRemovesTopRouteAndReturnsFalseWhenEmpty() {
        val navigator = AppNavigator()
        assertFalse(navigator.pop())

        navigator.open(AppRoute.Settings)
        navigator.open(AppRoute.EditProfile)
        assertTrue(navigator.pop())
        assertEquals(listOf(AppRoute.Settings), navigator.path(MainTab.HOME))

        assertTrue(navigator.pop())
        assertTrue(navigator.path(MainTab.HOME).isEmpty())
        assertFalse(navigator.pop())
    }

    @Test
    fun popToRootClearsOnlyTargetTab() {
        val navigator = AppNavigator()
        navigator.open(AppRoute.Settings)
        navigator.select(MainTab.ME, isSignedIn = true)
        navigator.open(AppRoute.MatchHistory)

        navigator.popToRoot(MainTab.HOME)
        assertTrue(navigator.path(MainTab.HOME).isEmpty())
        assertEquals(listOf(AppRoute.MatchHistory), navigator.path(MainTab.ME))

        navigator.popToRoot(MainTab.SCAN)
        assertEquals(listOf(AppRoute.MatchHistory), navigator.path(MainTab.ME))
    }

    @Test
    fun openLoginKeepsSingleLoginEntry() {
        val navigator = AppNavigator()

        navigator.openLogin()
        navigator.openLogin()
        navigator.openLogin()

        assertEquals(MainTab.ME, navigator.selectedTab)
        assertEquals(listOf(AppRoute.Login), navigator.path(MainTab.ME))
    }

    @Test
    fun requestScanAndDismissScanManageManualFlagAndRematch() {
        val navigator = AppNavigator()
        navigator.requestScan(isSignedIn = false, manual = true)
        assertFalse(navigator.isScanPresented)
        assertFalse(navigator.scanStartsManual)
        assertEquals(MainTab.ME, navigator.selectedTab)
        assertEquals(listOf(AppRoute.Login), navigator.path(MainTab.ME))

        val rematch = ScanRematch(opponentId = 42L, gameType = 3, matchMode = "ranked", visibility = "public")
        navigator.pendingRematch = rematch
        navigator.requestScan(isSignedIn = true, manual = true)
        assertTrue(navigator.isScanPresented)
        assertTrue(navigator.scanStartsManual)
        assertEquals(rematch, navigator.pendingRematch)

        navigator.dismissScan(clearRematch = false)
        assertFalse(navigator.isScanPresented)
        assertFalse(navigator.scanStartsManual)
        assertEquals(rematch, navigator.pendingRematch)

        navigator.requestScan(isSignedIn = true, manual = false)
        assertTrue(navigator.isScanPresented)
        assertFalse(navigator.scanStartsManual)

        navigator.dismissScan(clearRematch = true)
        assertFalse(navigator.isScanPresented)
        assertNull(navigator.pendingRematch)
    }

    @Test
    fun resetClearsAllStacksScanAndRematchWhilePreservingSelectedTab() {
        val navigator = AppNavigator()
        navigator.open(AppRoute.Settings)
        navigator.select(MainTab.NEWS, isSignedIn = true)
        navigator.open(AppRoute.VenueList)
        navigator.select(MainTab.ME, isSignedIn = true)
        navigator.open(AppRoute.MatchHistory)
        navigator.pendingRematch = ScanRematch(opponentId = 7L, gameType = 2)
        navigator.requestScan(isSignedIn = true, manual = true)

        navigator.reset()

        for (tab in listOf(MainTab.HOME, MainTab.NEWS, MainTab.MESSAGES, MainTab.ME)) {
            assertTrue("Tab $tab stack should be empty", navigator.path(tab).isEmpty())
        }
        assertFalse(navigator.isScanPresented)
        assertFalse(navigator.scanStartsManual)
        assertNull(navigator.pendingRematch)
        assertEquals(MainTab.ME, navigator.selectedTab)
    }
}
