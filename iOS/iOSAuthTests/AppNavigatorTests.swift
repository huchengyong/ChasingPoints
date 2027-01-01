import XCTest
@testable import iOS

@MainActor
final class AppNavigatorTests: XCTestCase {
    func testMainTabTitlesMatchSpec() {
        XCTAssertEqual(MainTab.allCases.map(\.title), ["首页", "赛程", "扫码", "消息", "我的"])
    }

    func testSelectScanWhileSignedInOnlyPresentsScanner() {
        let navigator = AppNavigator()

        navigator.select(.scan, isSignedIn: true)

        XCTAssertEqual(navigator.selectedTab, .home)
        XCTAssertTrue(navigator.isScanPresented)
    }

    func testSelectScanWhileSignedOutOpensLoginInMeTab() {
        let navigator = AppNavigator()

        navigator.select(.scan, isSignedIn: false)

        XCTAssertEqual(navigator.selectedTab, .me)
        XCTAssertEqual(navigator.path(for: .me).count, 1)
        XCTAssertFalse(navigator.isScanPresented)
    }

    func testOpenPushesOntoCurrentTabOnly() {
        let navigator = AppNavigator()
        navigator.select(.news, isSignedIn: true)

        navigator.open(.settings)

        XCTAssertEqual(navigator.selectedTab, .news)
        XCTAssertEqual(navigator.path(for: .news).count, 1)
        XCTAssertEqual(navigator.path(for: .home).count, 0)
        XCTAssertEqual(navigator.path(for: .me).count, 0)
    }

    func testOpenInTabSwitchesTabClearsItsStackAndPushes() {
        let navigator = AppNavigator()
        navigator.select(.home, isSignedIn: true)
        navigator.open(.settings)
        navigator.open(.feedback(prefill: nil))
        XCTAssertEqual(navigator.path(for: .home).count, 2)

        navigator.open(.ranking, in: .me)

        XCTAssertEqual(navigator.selectedTab, .me)
        XCTAssertEqual(navigator.path(for: .me).count, 1)

        navigator.open(.settings, in: .home)
        XCTAssertEqual(navigator.selectedTab, .home)
        XCTAssertEqual(navigator.path(for: .home).count, 1, "跨 Tab 打开应清掉该 Tab 原有栈")
    }

    func testSelectingSelectedTabPopsToRoot() {
        let navigator = AppNavigator()
        navigator.select(.messages, isSignedIn: true)
        navigator.open(.challenges(tab: .received))
        XCTAssertEqual(navigator.path(for: .messages).count, 1)

        navigator.select(.messages, isSignedIn: true)

        XCTAssertEqual(navigator.selectedTab, .messages)
        XCTAssertEqual(navigator.path(for: .messages).count, 0)
    }

    func testResetClearsAllStacksAndScan() {
        let navigator = AppNavigator()
        navigator.open(.settings)
        navigator.select(.me, isSignedIn: true)
        navigator.open(.matchHistory)
        navigator.requestScan(isSignedIn: true, manual: true)
        XCTAssertTrue(navigator.isScanPresented)
        XCTAssertTrue(navigator.scanStartsManual)

        navigator.reset()

        for tab in [MainTab.home, .news, .messages, .me] {
            XCTAssertEqual(navigator.path(for: tab).count, 0)
        }
        XCTAssertFalse(navigator.isScanPresented)
        XCTAssertFalse(navigator.scanStartsManual)
        XCTAssertEqual(navigator.selectedTab, .me)
    }

    func testRequestScanControlsManualEntryFlagAndLoginGuard() {
        let navigator = AppNavigator()
        navigator.requestScan(isSignedIn: false, manual: true)
        XCTAssertFalse(navigator.isScanPresented)
        XCTAssertFalse(navigator.scanStartsManual)
        XCTAssertEqual(navigator.selectedTab, .me)
        XCTAssertEqual(navigator.path(for: .me).count, 1)

        navigator.requestScan(isSignedIn: true, manual: true)
        XCTAssertTrue(navigator.isScanPresented)
        XCTAssertTrue(navigator.scanStartsManual)

        navigator.requestScan(isSignedIn: true)
        XCTAssertTrue(navigator.isScanPresented)
        XCTAssertFalse(navigator.scanStartsManual)
    }

    func testOpenLoginKeepsSingleLoginEntry() {
        let navigator = AppNavigator()

        navigator.openLogin()
        navigator.openLogin()
        navigator.openLogin()

        XCTAssertEqual(navigator.selectedTab, .me)
        XCTAssertEqual(navigator.path(for: .me).count, 1)
    }

    func testReplaceTopReplacesScanConfirmWithoutLeavingIntermediateRoute() {
        let navigator = AppNavigator()
        navigator.select(.home, isSignedIn: true)
        navigator.open(.scanConfirm)
        XCTAssertEqual(navigator.path(for: .home).count, 1)

        navigator.replaceTop(with: .liveMatch(matchId: 88))
        XCTAssertEqual(navigator.path(for: .home).count, 1, "从扫码确认进入直播页应替换栈顶，避免返回时退回确认页")

        // 空栈调用 replaceTop 也应安全压入。
        let emptyNav = AppNavigator()
        emptyNav.replaceTop(with: .liveMatch(matchId: 99))
        XCTAssertEqual(emptyNav.path(for: .home).count, 1)
    }
}
