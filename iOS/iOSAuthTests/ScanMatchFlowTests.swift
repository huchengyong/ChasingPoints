import Combine
import SwiftUI
import UIKit
import XCTest
@testable import iOS

/// 把真实的 Tab 与导航栈放进窗口里跑：底部「扫码」不能弄乱当前 Tab，离开对局页后不能留下旧页面。
@MainActor
final class ScanMatchFlowTests: XCTestCase {
    private var window: UIWindow!
    /// 放行前，对局页停在加载中。
    private let matchLoadGate = DispatchSemaphore(value: 0)

    override func tearDown() async throws {
        window?.rootViewController?.dismiss(animated: false)
        window?.isHidden = true
        window?.rootViewController = nil
        window = nil
        try await super.tearDown()
    }

    // MARK: - 底部「扫码」

    func testScanTabOpensScannerWithoutLeavingCurrentTab() async throws {
        let navigator = try await showMainTabs()
        let home = try XCTUnwrap(navigationController)

        try tapTab(.scan, navigator)

        XCTAssertEqual(tabBarController?.selectedIndex, MainTab.home.rawValue, "系统不能切到空白的扫码 Tab")
        XCTAssertNotNil(home.viewIfLoaded?.window)
        XCTAssertTrue(navigator.isScanPresented)
        await waitUntil { self.scanner != nil }
        XCTAssertEqual(tabBarController?.selectedIndex, MainTab.home.rawValue)
    }

    /// iOS 18 上切走又切回会让首页的导航控制器停在「已消失」：之后打开的页面都顶到状态栏下，返回也不再出栈。
    func testPagesKeepSafeAreaAfterScanIsCancelled() async throws {
        let navigator = try await showMainTabs()
        try await openScanner(navigator)

        navigator.isScanPresented = false
        await waitUntil { self.scanner == nil }
        navigator.open(.matchHistory)

        try await assertOnTop("对局记录", navigator)
        let list = try XCTUnwrap(views(UISegmentedControl.self, in: navigationController?.topViewController?.view).first)
        XCTAssertGreaterThanOrEqual(
            list.convert(list.bounds, to: nil).minY,
            try XCTUnwrap(navigationController).navigationBar.frame.maxY,
            "参赛 / 执裁切换条不能被导航栏盖住"
        )
        await assertBackReturnsToRoot(navigator)
    }

    func testScannedMatchLeavesForHistoryAndBackReturnsHome() async throws {
        let navigator = try await showMainTabs()
        try await openScanner(navigator)

        try submitInviteCode("ABCDEFGH1234")
        try await assertOnTop("确认对局", navigator)

        // 对局已被取消，对局页加载完就会离开；先等它把 Tab 栏藏好，才能查出离开后有没有恢复。
        navigator.replaceTop(with: .liveMatch(matchId: 88))
        await waitUntil { !self.isTabBarTappable }
        try await Task.sleep(for: .milliseconds(600))
        matchLoadGate.signal()

        try await assertOnTop("对局记录", navigator)
        await assertBackReturnsToRoot(navigator)

        // 回到首页后再开别的页面，不能错位，也不能接在旧页面后面。
        navigator.open(.rulesIndex)
        try await assertOnTop("规则百科", navigator)
        await assertBackReturnsToRoot(navigator)
    }

    func testGuestScanTabOpensLoginInMeTab() async throws {
        let navigator = try await showMainTabs(signedIn: false)

        try tapTab(.scan, navigator)

        await waitUntil { self.tabBarController?.selectedIndex == MainTab.me.rawValue }
        XCTAssertEqual(navigator.selectedTab, .me)
        XCTAssertEqual(navigator.path(for: .me).count, 1)
        XCTAssertFalse(navigator.isScanPresented)
    }

    /// 只拦扫码：其他 Tab 照常切换，再点一次已选中的 Tab 仍回到根页面。
    func testOtherTabsStillSwitchAndReselectPopsToRoot() async throws {
        let navigator = try await showMainTabs()

        try tapTab(.me, navigator)
        await waitUntil { self.tabBarController?.selectedIndex == MainTab.me.rawValue }
        XCTAssertEqual(navigator.selectedTab, .me)

        navigator.open(.matchHistory)
        try await assertOnTop("对局记录", navigator)
        try tapTab(.me, navigator)

        await waitUntil { navigator.path(for: .me).count == 0 && self.navigationController?.viewControllers.count == 1 }
    }

    // MARK: - 离开对局页

    /// 一次换掉对局页：中途不能先退回上一页，否则目的地会丢失或叠在旧对局上。
    func testLeavingMatchReplacesLivePageInOneStep() async throws {
        let ended: [String: Any] = ["server_revision": 6, "status": 2, "player1_score": 2, "player2_score": 1]
        let cancelled: [String: Any] = ["match_id": 88, "server_revision": 6, "status": 3]
        try await assertLeaving(as: "player1", type: WSMessageType.matchEnd, message: ended, opens: .matchReport(matchId: 88))
        try await assertLeaving(as: "spectator", type: WSMessageType.matchEnd, message: ended, opens: .publicMatchDetail(matchId: 88))
        try await assertLeaving(as: "player1", type: WSMessageType.sync, message: cancelled, opens: .matchHistory)
    }

    /// 对局一结束犯规面板就会自动收起；换页赶在它收起途中也不能丢，否则裁判会停在已结束的对局页。
    func testMatchEndingWhileRefereeFoulSheetIsOpenStillLeaves() async throws {
        let ended: [String: Any] = ["server_revision": 6, "status": 2, "player1_score": 2, "player2_score": 1]
        let snooker: [String: Any] = [
            "game_type": 1, "referee_bound": true, "can_score": true, "snooker_rules_version": 2,
            "snooker_phase": "reds", "snooker_ball_on": "red", "snooker_striker": 1, "snooker_reds_remaining": 9,
        ]
        try await assertLeaving(
            as: "referee", type: WSMessageType.matchEnd, message: ended, opens: .matchReport(matchId: 88), extra: snooker
        ) { model in
            model.toggleSnookerFoulEditor()
            await waitUntil { self.window.rootViewController?.presentedViewController != nil }
            // 等面板升起动画结束。
            try await Task.sleep(for: .milliseconds(700))
        }
        await waitUntil { self.window.rootViewController?.presentedViewController == nil }
    }

    private func assertLeaving(
        as role: String,
        type: String,
        message: [String: Any],
        opens expected: AppRoute,
        extra: [String: Any] = [:],
        line: UInt = #line,
        prepare: (LiveMatchModel) async throws -> Void = { _ in }
    ) async throws {
        let server = MockHTTPServer()
        let session = await makeRestoredAccountSession(server)
        let match = matchJSON(role: role).merging(extra) { $1 }
        server.stub("GET", "/api/match/detail", .json(["success": true, "match": match]))
        server.stub("GET", "/api/match/current", .json(["success": true, "match": ["id": 88]]))
        let channel = PushChannel()
        let model = LiveMatchModel(session: session, matchId: 88, channel: channel)
        let navigator = AppNavigator()
        let opened = OpenedRoutes()
        try show(
            LivePageHost(navigator: navigator, session: session, model: model, opened: opened)
                .environmentObject(session)
                .environmentObject(ActivityStore(session: session))
                .environmentObject(navigator)
                .environmentObject(ToastCenter())
        )
        navigator.open(.liveMatch(matchId: 88))
        await waitUntil { model.phase == .ready && self.navigationController?.viewControllers.count == 2 }
        try await prepare(model)

        var depths: [Int] = []
        let observation = navigator.objectWillChange.sink { depths.append(navigator.path(for: .home).count) }
        defer { observation.cancel() }
        channel.push(type, message)

        await waitUntil(line: line) { opened.last == expected }
        XCTAssertEqual(navigator.path(for: .home).count, 1, line: line)
        XCTAssertFalse(depths.contains(0), "不能先退回上一页再压入", line: line)
        await waitUntil(line: line) { self.navigationController?.viewControllers.count == 2 }
    }

    // MARK: - 搭台

    private func showMainTabs(signedIn: Bool = true) async throws -> AppNavigator {
        let server = MockHTTPServer()
        let session = signedIn
            ? await makeRestoredAccountSession(server)
            : makeSessionStore(server, credentialStore: InMemoryCredentialStore())
        server.stub("POST", "/api/match/invite/resolve", .json([
            "success": true,
            "invite_token": "secret.token",
            "preview": ["opponent_id": 9, "opponent_name": "对手乙", "opponent_avatar": ""],
        ]))
        let detail = MockHTTPServer.Stub.json(["success": true, "match": matchJSON(role: "player1")])
        let gate = matchLoadGate
        server.stub("GET", "/api/match/detail") { _ in
            _ = gate.wait(timeout: .now() + 5)
            return detail
        }
        server.stub("GET", "/api/match/current", .json(["success": true, "match": NSNull()]))
        server.stub("GET", "/api/match/list", .json(MatchHistoryFixtures.participantPage(
            items: (1...12).map { MatchHistoryFixtures.participantItem(id: $0) },
            total: 12
        )))
        let navigator = AppNavigator()
        try show(
            MainTabView(session: session)
                .environmentObject(session)
                .environmentObject(ActivityStore(session: session))
                .environmentObject(GearStore(session: session))
                .environmentObject(navigator)
                .environmentObject(ToastCenter())
        )
        await waitUntil { self.navigationController?.topViewController?.viewIfLoaded?.window != nil }
        // 等首帧的出现回调走完，之后的点按才与用户操作一致。
        try await Task.sleep(for: .milliseconds(300))
        return navigator
    }

    private func show(_ content: some View) throws {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        guard let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first else {
            throw XCTSkip("找不到可用的 UIWindowScene")
        }
        window?.isHidden = true
        window = UIWindow(windowScene: scene)
        window.rootViewController = UIHostingController(rootView: content)
        window.makeKeyAndVisible()
    }

    private func matchJSON(role: String) -> [String: Any] {
        [
            "id": 88, "game_type": 3, "match_mode": "practice", "status": 1, "server_revision": 5,
            "viewer_role": role, "is_player1": role == "player1", "can_score": role == "player1",
            "my_score": 0, "opponent_score": 0, "current_round": 1, "current_frame_started": true,
            "match_format": "free", "my_name": "测试用户", "opponent_name": "对手乙",
        ]
    }

    // MARK: - 操作与核对

    private func openScanner(_ navigator: AppNavigator) async throws {
        try tapTab(.scan, navigator)
        await waitUntil { self.scanner != nil }
        // 等弹出动画结束。
        try await Task.sleep(for: .milliseconds(700))
    }

    /// 走系统处理点按的完整路径；直接改选中项或调用代理都复现不了切换时序的问题。
    private func tapTab(_ tab: MainTab, _ navigator: AppNavigator) throws {
        let tabBar = try XCTUnwrap(tabBarController).tabBar
        let buttons = tabBar.subviews.compactMap { $0 as? UIControl }
            .sorted { $0.convert($0.bounds, to: nil).minX < $1.convert($1.bounds, to: nil).minX }
        try XCTSkipUnless(buttons.count == MainTab.allCases.count, "当前系统的 Tab 栏不是独立按钮，无法模拟点按")
        buttons[tab.rawValue].sendActions(for: .touchUpInside)
        // 直接进手动输入，避免扫码页弹出系统的相机授权框。
        navigator.scanStartsManual = navigator.isScanPresented
    }

    private func submitInviteCode(_ code: String) throws {
        let field = try XCTUnwrap(views(UITextField.self, in: scanner?.view).first, "找不到匹配码输入框")
        field.becomeFirstResponder()
        field.insertText(code)
        _ = field.delegate?.textFieldShouldReturn?(field)
        field.sendActions(for: .editingDidEndOnExit)
    }

    /// 栈里只有根页面和 `title`，且内容让开了状态栏与导航栏。
    private func assertOnTop(_ title: String, _ navigator: AppNavigator, line: UInt = #line) async throws {
        await waitUntil(timeout: 5, line: line) { self.navigationController?.topViewController?.navigationItem.title == title }
        // 等转场结束，安全区才是最终值。
        try await Task.sleep(for: .milliseconds(600))
        let navigation = try XCTUnwrap(navigationController, line: line)
        let top = try XCTUnwrap(navigation.topViewController, line: line)
        XCTAssertEqual(navigator.path(for: navigator.selectedTab).count, 1, line: line)
        XCTAssertEqual(navigation.viewControllers.count, 2, "不能留下中间页面", line: line)
        XCTAssertGreaterThan(top.view.safeAreaInsets.top, window.safeAreaInsets.top, "内容顶到了导航栏下面", line: line)
        XCTAssertGreaterThan(top.view.safeAreaInsets.bottom, 0, line: line)
    }

    private func assertBackReturnsToRoot(_ navigator: AppNavigator, line: UInt = #line) async {
        navigationController?.popViewController(animated: true)
        await waitUntil(line: line) {
            navigator.path(for: navigator.selectedTab).count == 0 && self.navigationController?.viewControllers.count == 1
        }
        // 对局页会藏起 Tab 栏，回到根页面必须恢复。
        await waitUntil(line: line) { self.isTabBarTappable }
    }

    /// Tab 栏在屏幕上，并且点得到。
    private var isTabBarTappable: Bool {
        guard let tabBar = tabBarController?.tabBar else { return false }
        let center = tabBar.convert(CGPoint(x: tabBar.bounds.midX, y: tabBar.bounds.midY), to: nil)
        return window.hitTest(center, with: nil)?.isDescendant(of: tabBar) ?? false
    }

    private var tabBarController: UITabBarController? {
        controllers(window.rootViewController).lazy.compactMap { $0 as? UITabBarController }.first
    }

    /// 当前显示的导航控制器。
    private var navigationController: UINavigationController? {
        controllers(window.rootViewController).lazy
            .compactMap { $0 as? UINavigationController }
            .first { $0.viewIfLoaded?.window != nil }
    }

    private var scanner: UIViewController? { window.rootViewController?.presentedViewController }

    private func controllers(_ root: UIViewController?) -> [UIViewController] {
        guard let root else { return [] }
        return [root] + root.children.flatMap(controllers)
    }

    private func views<T: UIView>(_ type: T.Type, in root: UIView?) -> [T] {
        guard let root else { return [] }
        return [root as? T].compactMap { $0 } + root.subviews.flatMap { views(type, in: $0) }
    }
}

/// 只允许测试推送消息，不连网。
private final class PushChannel: LiveMatchChannel {
    var isConnected = true
    private var handler: ((RealtimeMessage) -> Void)?

    func openLive(matchId: Int64, allowAnonymous: Bool) async throws {}
    func requestLiveSync() async {}
    func setLiveActive(_ active: Bool) {}
    func closeLive() {}

    func observeLive(_ handler: @escaping (RealtimeMessage) -> Void) -> UUID {
        self.handler = handler
        return UUID()
    }

    func stopObservingLive(_ token: UUID) { handler = nil }

    func push(_ type: String, _ object: [String: Any]) {
        let payload = (try? JSONSerialization.data(withJSONObject: object)) ?? Data()
        handler?(RealtimeMessage(type: type, payload: payload))
    }
}

@MainActor
private final class OpenedRoutes {
    var last: AppRoute?
}

/// 只承载对局页；离开后的目的地用占位页记录，避免读取其他接口。
private struct LivePageHost: View {
    @ObservedObject var navigator: AppNavigator
    let session: SessionStore
    let model: LiveMatchModel
    let opened: OpenedRoutes

    var body: some View {
        NavigationStack(path: Binding(
            get: { navigator.path(for: .home) },
            set: { navigator.setPath($0, for: .home) }
        )) {
            Text("首页")
                .navigationDestination(for: AppRoute.self) { route in
                    if case .liveMatch(let matchId) = route {
                        LiveMatchView(session: session, matchId: matchId, model: model)
                    } else {
                        Text("目的地").onAppear { opened.last = route }
                    }
                }
        }
    }
}
