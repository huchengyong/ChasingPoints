import SwiftUI

/// 五个主 Tab：首页 / 赛程 / 扫码 / 消息 / 我的；扫码只触发流程，不切换 Tab。
struct MainTabView: View {
    @EnvironmentObject private var session: SessionStore
    @EnvironmentObject private var navigator: AppNavigator
    @EnvironmentObject private var toast: ToastCenter
    @EnvironmentObject private var activity: ActivityStore
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase
    @State private var pendingScanOutcome: ScanOutcome?
    @StateObject private var quickScan: QuickScanFlow

    /// `@StateObject` 初始化时读不到环境里的会话，所以由调用方传入。
    init(session: SessionStore) {
        _quickScan = StateObject(wrappedValue: QuickScanFlow(session: session))
    }

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }

    private var messageBadge: Text? {
        switch activity.messageBadge {
        case .none: nil
        case .dot: Text("")
        case .text(let value): Text(value)
        }
    }

    var body: some View {
        TabView(selection: selectedTabBinding) {
            NavigationStack(path: pathBinding(for: .home)) {
                HomeView(session: session)
                    .navigationDestination(for: AppRoute.self) { AppRouteDestination(route: $0) }
            }
            .tabItem {
                Image(navigator.selectedTab == .home ? "TabHomeSelected" : "TabHome")
                    .renderingMode(.original)
                Text(MainTab.home.title)
            }
            .tag(MainTab.home)

            NavigationStack(path: pathBinding(for: .news)) {
                NewsHomeView(session: session)
                    .navigationDestination(for: AppRoute.self) { AppRouteDestination(route: $0) }
            }
            .tabItem {
                Image(navigator.selectedTab == .news ? "TabNewsSelected" : "TabNews")
                    .renderingMode(.original)
                Text(MainTab.news.title)
            }
            .tag(MainTab.news)

            Color.clear
                .tabItem {
                    Image("TabScan")
                        .renderingMode(.original)
                    Text(MainTab.scan.title)
                }
                .tag(MainTab.scan)

            NavigationStack(path: pathBinding(for: .messages)) {
                MessageCenterView(session: session, activity: activity)
                    .navigationDestination(for: AppRoute.self) { AppRouteDestination(route: $0) }
            }
            .tabItem {
                Image(navigator.selectedTab == .messages ? "TabMessageSelected" : "TabMessage")
                    .renderingMode(.original)
                Text(MainTab.messages.title)
            }
            .badge(messageBadge)
            .tag(MainTab.messages)

            NavigationStack(path: pathBinding(for: .me)) {
                MyPage(session: session)
                    .navigationDestination(for: AppRoute.self) { AppRouteDestination(route: $0) }
            }
            .tabItem {
                Image(navigator.selectedTab == .me ? "TabMeSelected" : "TabMe")
                    .renderingMode(.original)
                Text(MainTab.me.title)
            }
            .tag(MainTab.me)
        }
        // 页面内未指定颜色的按钮会继承 tint，品牌金做字对比度不足 4.5:1，统一用 brandStrong。
        .tint(palette.brandStrong)
        .toolbarBackground(palette.card, for: .tabBar)
        .toolbarBackground(.visible, for: .tabBar)
        .environmentObject(quickScan)
        .background {
            ScanTabInterceptor { navigator.select(.scan, isSignedIn: session.identity != nil) }
        }
        .fullScreenCover(isPresented: $navigator.isScanPresented) {
            QRScannerView(initialManualEntry: navigator.scanStartsManual) { outcome in
                pendingScanOutcome = outcome
                navigator.isScanPresented = false
            }
        }
        .onChange(of: navigator.isScanPresented) { _, isPresented in
            guard !isPresented else { return }
            navigator.scanStartsManual = false
            guard let outcome = pendingScanOutcome else {
                // 取消扫码时丢弃「再来一局」上下文，下一次普通扫码不受影响。
                navigator.pendingRematch = nil
                return
            }
            pendingScanOutcome = nil
            Task { await handleScan(outcome) }
        }
        .alert("登录状态已失效", isPresented: sessionExpiredBinding) {
            Button("重新登录") {
                session.acknowledgeSessionExpired()
                navigator.openLogin()
            }
            Button("暂不登录", role: .cancel) {
                session.acknowledgeSessionExpired()
            }
        } message: {
            Text(session.sessionExpiredNotice ?? "请重新登录")
        }
        .onChange(of: session.identity) { oldValue, newValue in
            // 退出、失效或切号时清空导航栈；从访客变为登录不清栈。
            guard oldValue != nil else { return }
            if newValue == nil || oldValue?.userId != newValue?.userId {
                navigator.reset()
            }
        }
        .toastOverlay(toast)
        .onAppear {
            Task { await activity.refreshIfNeeded() }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                Task { await activity.refreshIfNeeded() }
            }
        }
        .task {
            guard ProcessInfo.processInfo.environment["CHASING_POINTS_AUTH_TEST_HOST"] != "1" else {
                return
            }
            try? await Task.sleep(for: .seconds(3))
            guard !Task.isCancelled else { return }
            await WSTAvatarPrefetcher.shared.runIfNeeded()
        }
    }

    /// 相机回调先落到状态再关页，避免 sheet 关闭与回调时序互相覆盖。
    @MainActor
    private func handleScan(_ outcome: ScanOutcome) async {
        // 「再来一局」的上下文只对这一次扫码有效，取走后清空，避免影响下一次普通扫码。
        let rematch = navigator.pendingRematch
        navigator.pendingRematch = nil
        guard let result = try? await quickScan.start(rematch: rematch, scan: { outcome }) else {
            return
        }
        switch result {
        case .login:
            navigator.openLogin()
        case .confirm:
            navigator.open(.scanConfirm)
        case .error(let message):
            toast.show(message ?? "扫码失败")
        case .mismatch:
            toast.show("请扫描指定对手的匹配码")
        case .spectate(let matchId):
            navigator.open(.liveMatch(matchId: matchId))
        case .busy, .cancelled, .stale:
            break
        }
    }

    private var selectedTabBinding: Binding<MainTab> {
        Binding(
            get: { navigator.selectedTab },
            set: { navigator.select($0, isSignedIn: session.identity != nil) }
        )
    }

    private var sessionExpiredBinding: Binding<Bool> {
        Binding(
            get: { session.sessionExpiredNotice != nil },
            set: { presented in
                if !presented { session.acknowledgeSessionExpired() }
            }
        )
    }

    private func pathBinding(for tab: MainTab) -> Binding<NavigationPath> {
        Binding(
            get: { navigator.path(for: tab) },
            set: { navigator.setPath($0, for: tab) }
        )
    }
}
