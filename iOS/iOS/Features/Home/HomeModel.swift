import Combine
import Foundation

/// 首页读取与展示状态：各区块独立读取，单个失败只影响自己。
///
/// - 公开数据按 60 秒新鲜度重读；附近球房另有 3 分钟定位节流。
/// - 所有结果绑定发起时的身份，只采纳最新一次请求。
@MainActor
final class HomeModel: ObservableObject {
    /// 与小程序公共读取 TTL 一致。
    static let freshness: TimeInterval = 60

    @Published private(set) var leaderboardPhase: HomeSectionPhase = .idle
    @Published private(set) var leaderboardTopThree: [LeaderboardItem] = []
    @Published private(set) var myRanking: LeaderboardItem?

    @Published private(set) var eventPhase: HomeSectionPhase = .idle
    @Published private(set) var topEventNewsInfo: EventNewsInfo?
    var topEventNews: SaiXunCard? {
        topEventNewsInfo.map { SaiXunRules.normalizeSaiXunCard($0, now: now()) }
    }

    @Published private(set) var livePhase: HomeSectionPhase = .idle
    @Published private(set) var liveMatches: [SpectatorMatch] = []

    @Published private(set) var nearbyPhase: HomeSectionPhase = .idle
    @Published private(set) var nearbyVenues: [VenueInfo] = []
    @Published private(set) var nearbyLocationIssue: HomeLocationIssue?
    @Published private(set) var nearbyCoordinate: Coordinate?
    @Published private(set) var isNearbyActivated = false

    @Published private(set) var isRefreshing = false
    /// 已登录时的常玩球馆奖励状态；读取失败或未登录保持 nil（按不可领取处理）。
    @Published private(set) var favoriteVenueReward: FavoriteVenueRewardStatus?

    private let session: SessionStore
    private let location: LocationProviding
    private let api: HomeAPI
    private let profileAPI: ProfileAPI
    private let now: () -> Date

    private nonisolated final class CancellationFlag: @unchecked Sendable {
        private let lock = NSLock()
        private var cancelled = false

        var isCancelled: Bool {
            lock.lock()
            defer { lock.unlock() }
            return cancelled
        }

        func markCancelled() {
            lock.lock()
            cancelled = true
            lock.unlock()
        }
    }

    private struct IdentityReloadPlan {
        let event: Bool
        let live: Bool
        let nearby: Bool
    }

    private var owner: SessionIdentity?
    private var leaderboardToken = 0
    private var eventToken = 0
    private var liveToken = 0
    private var nearbyToken = 0
    private var rewardToken = 0

    private var leaderboardCancelFlag: CancellationFlag?
    private var eventCancelFlag: CancellationFlag?
    private var liveCancelFlag: CancellationFlag?
    private var nearbyCancelFlag: CancellationFlag?

    private var leaderboardLoadedAt: Date?
    private var eventLoadedAt: Date?
    private var liveLoadedAt: Date?
    private var nearbyAttemptAt: Date?
    private var observedUserDataRevision: Int?

    init(
        session: SessionStore,
        location: LocationProviding? = nil,
        now: @escaping () -> Date = Date.init
    ) {
        self.session = session
        self.location = location ?? SystemLocationProvider()
        self.api = HomeAPI(session: session)
        self.profileAPI = ProfileAPI(session: session)
        self.now = now
        self.owner = session.identity
    }

    // MARK: - 生命周期

    /// 页面出现：按新鲜度重读公开数据；失败过的区块也在这里重试。
    /// 若用户数据版本前进（对局结算或实时更新），作废 60 秒榜单与进行中列表缓存并立即重读。
    func onAppear(userDataRevision: Int? = nil) async {
        _ = resetForIdentityChange()
        applyUserDataRevisionIfNeeded(userDataRevision)
        async let leaderboard: Void = loadLeaderboard(force: false)
        async let event: Void = loadEventNews(force: false)
        async let live: Void = loadLiveMatches(force: false)
        async let nearby: Void = reloadIfNeeded(isNearbyActivated) { await loadNearby(force: false) }
        async let reward: Void = loadFavoriteVenueReward()
        _ = await (leaderboard, event, live, nearby, reward)
    }

    /// 实时推送或对局结算推进用户数据版本：先作废榜单与进行中列表缓存，页面可见时立即重读。
    func handleUserDataRevisionChanged(_ revision: Int, isVisible: Bool) async {
        guard applyUserDataRevisionIfNeeded(revision), isVisible else { return }
        let pending = resetForIdentityChange()
        async let leaderboard: Void = loadLeaderboard(force: true)
        async let live: Void = loadLiveMatches(force: true)
        async let reward: Void = loadFavoriteVenueReward()
        async let event: Void = reloadIfNeeded(pending?.event == true) { await loadEventNews(force: true) }
        async let nearby: Void = reloadIfNeeded(pending?.nearby == true) { await loadNearby(force: true) }
        _ = await (leaderboard, live, reward, event, nearby)
    }

    /// 下拉刷新：全部强制重读。
    func refresh() async {
        _ = resetForIdentityChange()
        guard !isRefreshing else { return }
        isRefreshing = true
        async let leaderboard: Void = loadLeaderboard(force: true)
        async let event: Void = loadEventNews(force: true)
        async let live: Void = loadLiveMatches(force: true)
        async let nearby: Void = reloadIfNeeded(isNearbyActivated) { await loadNearby(force: true) }
        async let reward: Void = loadFavoriteVenueReward()
        _ = await (leaderboard, event, live, nearby, reward)
        isRefreshing = false
    }

    /// 登录 / 退出 / 切号后重读与身份相关的区块，并重启仍在初始加载中的公开区块请求。
    func onIdentityChanged() async {
        guard let pending = resetForIdentityChange() else { return }
        async let leaderboard: Void = loadLeaderboard(force: true)
        async let reward: Void = loadFavoriteVenueReward()
        async let event: Void = reloadIfNeeded(pending.event) { await loadEventNews(force: true) }
        async let live: Void = reloadIfNeeded(pending.live) { await loadLiveMatches(force: true) }
        async let nearby: Void = reloadIfNeeded(pending.nearby) { await loadNearby(force: true) }
        _ = await (leaderboard, reward, event, live, nearby)
    }

    func retryLeaderboard() async { await loadLeaderboard(force: true) }
    func retryEventNews() async { await loadEventNews(force: true) }
    func retryLiveMatches() async { await loadLiveMatches(force: true) }
    func retryNearby() async {
        isNearbyActivated = true
        await loadNearby(force: true)
    }

    /// 附近球房区块进入可视区域后才开始定位与读取，避免刚打开首页就触发系统定位提示。
    func activateNearby() async {
        guard !isNearbyActivated else { return }
        isNearbyActivated = true
        await loadNearby(force: false)
    }

    // MARK: - 推导状态

    var isPageLoading: Bool {
        leaderboardPhase.isInitialLoading
            || eventPhase.isInitialLoading
            || livePhase.isInitialLoading
    }

    /// 整页错误只由排行榜与赛事共同决定，与小程序的全页状态一致。
    var pageFailure: LoadFailure.Feedback? {
        guard case .failed(let failure) = leaderboardPhase,
              eventPhase.isFailed else { return nil }
        return failure.feedback(resource: "首页内容")
    }

    var hasPublicContent: Bool {
        !leaderboardTopThree.isEmpty || topEventNews != nil || !liveMatches.isEmpty || !nearbyVenues.isEmpty
    }

    /// 附近球房的失败提示，对应模板 nearbyVenueFeedback。
    var nearbyFeedback: LoadFailure.Feedback? {
        switch nearbyLocationIssue {
        case .denied:
            return LoadFailure.Feedback(
                title: "未开启定位权限",
                description: "开启定位权限后可查看附近球房",
                actionText: "重试",
                retryable: true
            )
        case .unavailable:
            return LoadFailure.Feedback(
                title: "暂时无法获取位置",
                description: "请检查定位服务后重试",
                actionText: "重试",
                retryable: true
            )
        case nil:
            guard case .failed(let failure) = nearbyPhase else { return nil }
            return failure.feedback(resource: "附近球房")
        }
    }

    var venueEmptyAction: HomeVenueEmptyAction {
        HomeRules.venueEmptyAction(favoriteVenueReward)
    }

    // MARK: - 读取

    @discardableResult
    private func resetForIdentityChange() -> IdentityReloadPlan? {
        guard session.identity != owner else { return nil }
        owner = session.identity
        observedUserDataRevision = nil

        leaderboardToken += 1
        leaderboardPhase = .idle
        leaderboardTopThree = []
        myRanking = nil
        leaderboardLoadedAt = nil
        leaderboardCancelFlag = nil

        rewardToken += 1
        favoriteVenueReward = nil

        let shouldReloadEvent = eventToken > 0 && eventPhase.isInitialLoading
        if shouldReloadEvent {
            eventToken += 1
            eventPhase = .idle
            eventCancelFlag = nil
        }

        let shouldReloadLive = liveToken > 0 && livePhase.isInitialLoading
        if shouldReloadLive {
            liveToken += 1
            livePhase = .idle
            liveCancelFlag = nil
        }

        let shouldReloadNearby = nearbyToken > 0 && nearbyPhase.isInitialLoading
        if shouldReloadNearby {
            nearbyToken += 1
            nearbyPhase = .idle
            nearbyCancelFlag = nil
            nearbyAttemptAt = nil
        }

        return IdentityReloadPlan(
            event: shouldReloadEvent,
            live: shouldReloadLive,
            nearby: shouldReloadNearby
        )
    }

    private func reloadIfNeeded(_ shouldReload: Bool, operation: () async -> Void) async {
        guard shouldReload else { return }
        await operation()
    }

    @discardableResult
    private func applyUserDataRevisionIfNeeded(_ revision: Int?) -> Bool {
        guard let revision else { return false }
        guard let previous = observedUserDataRevision else {
            observedUserDataRevision = revision
            return false
        }
        guard revision != previous else { return false }
        observedUserDataRevision = revision
        leaderboardLoadedAt = nil
        liveLoadedAt = nil
        return true
    }

    private func loadLeaderboard(force: Bool) async {
        if !force {
            if leaderboardPhase == .loading, leaderboardCancelFlag?.isCancelled != true { return }
            if leaderboardPhase == .loaded, !isExpired(leaderboardLoadedAt, maxAge: Self.freshness) { return }
        }
        leaderboardToken += 1
        let token = leaderboardToken
        let requestOwner = session.identity
        let cancelFlag = CancellationFlag()
        leaderboardCancelFlag = cancelFlag
        if leaderboardPhase != .loaded { leaderboardPhase = .loading }

        do {
            let summary = try await withTaskCancellationHandler {
                try await api.leaderboardSummary()
            } onCancel: {
                cancelFlag.markCancelled()
            }
            guard token == leaderboardToken else { return }
            leaderboardCancelFlag = nil
            guard session.identity == requestOwner else {
                if leaderboardPhase == .loading { leaderboardPhase = .idle }
                return
            }
            leaderboardTopThree = Array(summary.topThree.prefix(3))
            myRanking = summary.myRanking
            leaderboardPhase = .loaded
            leaderboardLoadedAt = now()
        } catch {
            guard token == leaderboardToken else { return }
            leaderboardCancelFlag = nil
            guard session.identity == requestOwner else {
                if leaderboardPhase == .loading { leaderboardPhase = .idle }
                return
            }
            if isCancellation(error) {
                if leaderboardPhase == .loading { leaderboardPhase = .idle }
                return
            }
            leaderboardPhase = .failed(LoadFailure(error))
        }
    }

    private func loadEventNews(force: Bool) async {
        if !force {
            if eventPhase == .loading, eventCancelFlag?.isCancelled != true { return }
            if eventPhase == .loaded, !isExpired(eventLoadedAt, maxAge: Self.freshness) { return }
        }
        eventToken += 1
        let token = eventToken
        let requestOwner = session.identity
        let cancelFlag = CancellationFlag()
        eventCancelFlag = cancelFlag
        if eventPhase != .loaded { eventPhase = .loading }

        do {
            let item = try await withTaskCancellationHandler {
                try await api.topEventNews()
            } onCancel: {
                cancelFlag.markCancelled()
            }
            guard token == eventToken else { return }
            eventCancelFlag = nil
            guard session.identity == requestOwner else {
                if eventPhase == .loading { eventPhase = .idle }
                return
            }
            topEventNewsInfo = item
            eventPhase = .loaded
            eventLoadedAt = now()
        } catch {
            guard token == eventToken else { return }
            eventCancelFlag = nil
            guard session.identity == requestOwner else {
                if eventPhase == .loading { eventPhase = .idle }
                return
            }
            if isCancellation(error) {
                if eventPhase == .loading { eventPhase = .idle }
                return
            }
            eventPhase = .failed(LoadFailure(error))
        }
    }

    private func loadLiveMatches(force: Bool) async {
        if !force {
            if livePhase == .loading, liveCancelFlag?.isCancelled != true { return }
            if livePhase == .loaded, !isExpired(liveLoadedAt, maxAge: Self.freshness) { return }
        }
        liveToken += 1
        let token = liveToken
        let requestOwner = session.identity
        let cancelFlag = CancellationFlag()
        liveCancelFlag = cancelFlag
        if livePhase != .loaded { livePhase = .loading }

        do {
            let items = try await withTaskCancellationHandler {
                try await api.livePreview()
            } onCancel: {
                cancelFlag.markCancelled()
            }
            guard token == liveToken else { return }
            liveCancelFlag = nil
            guard session.identity == requestOwner else {
                if livePhase == .loading { livePhase = .idle }
                return
            }
            liveMatches = items
            livePhase = .loaded
            liveLoadedAt = now()
        } catch {
            guard token == liveToken else { return }
            liveCancelFlag = nil
            guard session.identity == requestOwner else {
                if livePhase == .loading { livePhase = .idle }
                return
            }
            if isCancellation(error) {
                if livePhase == .loading { livePhase = .idle }
                return
            }
            // 失败时保留上一次的列表，只在区块内提示。
            livePhase = .failed(LoadFailure(error))
        }
    }

    /// 常玩球馆奖励独立读取：只影响空态文案，失败不改变其它区块。
    private func loadFavoriteVenueReward() async {
        guard session.identity != nil else {
            rewardToken += 1
            favoriteVenueReward = nil
            return
        }
        rewardToken += 1
        let token = rewardToken
        let requestOwner = session.identity

        do {
            let overview = try await profileAPI.overview()
            guard token == rewardToken, session.identity == requestOwner else { return }
            favoriteVenueReward = overview.availableFavoriteVenueReward
        } catch {
            guard token == rewardToken, session.identity == requestOwner else { return }
            favoriteVenueReward = nil
        }
    }

    private func loadNearby(force: Bool) async {
        if !force {
            let isCancelledInFlight = nearbyPhase == .loading && nearbyCancelFlag?.isCancelled == true
            if nearbyPhase == .loading, !isCancelledInFlight { return }
            if !isCancelledInFlight {
                guard HomeRules.shouldReloadNearby(force: false, lastAttemptAt: nearbyAttemptAt, now: now()) else {
                    return
                }
            }
        }
        nearbyAttemptAt = now()
        nearbyToken += 1
        let token = nearbyToken
        let requestOwner = session.identity
        let cancelFlag = CancellationFlag()
        nearbyCancelFlag = cancelFlag
        nearbyPhase = .loading
        nearbyLocationIssue = nil

        do {
            let coordinate = try await withTaskCancellationHandler {
                try await location.currentLocation()
            } onCancel: {
                cancelFlag.markCancelled()
            }
            guard token == nearbyToken else { return }
            guard session.identity == requestOwner else {
                nearbyCancelFlag = nil
                if nearbyPhase == .loading { nearbyPhase = .idle }
                if nearbyVenues.isEmpty { nearbyAttemptAt = nil }
                return
            }
            guard let params = HomeRules.nearbyVenueParams(coordinate) else {
                nearbyCancelFlag = nil
                nearbyCoordinate = nil
                nearbyLocationIssue = .unavailable
                nearbyPhase = .loaded
                return
            }
            nearbyCoordinate = coordinate
            let venues = try await withTaskCancellationHandler {
                try await api.nearbyVenues(params)
            } onCancel: {
                cancelFlag.markCancelled()
            }
            guard token == nearbyToken else { return }
            nearbyCancelFlag = nil
            guard session.identity == requestOwner else {
                if nearbyPhase == .loading { nearbyPhase = .idle }
                if nearbyVenues.isEmpty { nearbyAttemptAt = nil }
                return
            }
            nearbyVenues = venues
            nearbyPhase = .loaded
        } catch {
            guard token == nearbyToken else { return }
            nearbyCancelFlag = nil
            guard session.identity == requestOwner else {
                if nearbyPhase == .loading { nearbyPhase = .idle }
                if nearbyVenues.isEmpty { nearbyAttemptAt = nil }
                return
            }
            if let locationError = error as? LocationError {
                nearbyLocationIssue = locationError == .denied ? .denied : .unavailable
                nearbyPhase = .loaded
                return
            }
            if isCancellation(error) {
                nearbyPhase = nearbyVenues.isEmpty ? .idle : .loaded
                if nearbyVenues.isEmpty { nearbyAttemptAt = nil }
                return
            }
            nearbyPhase = .failed(LoadFailure(error))
        }
    }

    private func isExpired(_ loadedAt: Date?, maxAge: TimeInterval) -> Bool {
        guard let loadedAt else { return true }
        return now().timeIntervalSince(loadedAt) >= maxAge
    }

    private func isCancellation(_ error: Error) -> Bool {
        if let apiError = error as? APIError, apiError.kind == .canceled { return true }
        return error is CancellationError
    }
}

private extension HomeSectionPhase {
    var isFailed: Bool {
        if case .failed = self { return true }
        return false
    }
}
