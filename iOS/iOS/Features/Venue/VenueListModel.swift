import Combine
import Foundation

/// 附近 / 全部球馆列表状态。定位失败时降级到全部球馆并给出提示。
@MainActor
final class VenueListModel: ObservableObject {
    enum Mode: CaseIterable, Equatable {
        case nearby
        case list

        var title: String {
            switch self {
            case .nearby: "附近"
            case .list: "全部"
            }
        }
    }

    enum LocationStatus: Equatable {
        case idle
        case located
        case denied
        case unavailable
    }

    enum Phase: Equatable {
        case idle
        case loading
        case loaded
        case empty
        case failed(LoadFailure)
    }

    @Published private(set) var mode: Mode = .nearby
    @Published private(set) var items: [VenueInfo] = []
    @Published private(set) var phase: Phase = .idle
    @Published private(set) var locationStatus: LocationStatus = .idle
    @Published private(set) var isRefreshing = false
    @Published private(set) var isLoadingMore = false
    @Published private(set) var refreshError: String?
    @Published private(set) var loadMoreError: String?
    @Published private(set) var hasMore = false
    /// 需要以轻提示告知用户的定位结果。
    @Published private(set) var notice: String?

    private enum FetchKind {
        case first
        case refresh
        case more
    }

    private let session: SessionStore
    private let location: LocationProviding
    private let api: VenueAPI
    private var coordinate: Coordinate?
    var currentCoordinate: Coordinate? { coordinate }
    private var page = 1
    private var total = 0
    private var owner: SessionIdentity?
    private var requestToken = 0
    private var isLocating = false

    init(session: SessionStore, location: LocationProviding? = nil, api: VenueAPI? = nil) {
        self.session = session
        self.location = location ?? SystemLocationProvider()
        self.api = api ?? VenueAPI(session: session)
    }

    var locationTitle: String {
        switch locationStatus {
        case .idle:
            return "定位中…"
        case .denied:
            return "定位未开启"
        case .unavailable:
            return "定位失败"
        case .located:
            if let district = items.first?.district, !district.isEmpty {
                return "\(district)附近"
            }
            return "当前位置"
        }
    }

    var locationDetail: String {
        switch locationStatus {
        case .idle:
            return "正在获取位置"
        case .denied, .unavailable:
            return "已展示全部球馆"
        case .located:
            switch mode {
            case .nearby:
                if phase == .loaded, !items.isEmpty {
                    return "10 公里内 · \(String(items.count)) 家"
                }
                return "10 公里内"
            case .list:
                return "全部球馆 · 按距离排序"
            }
        }
    }

    var locationBanner: (text: String, actionTitle: String)? {
        guard mode == .list else { return nil }
        switch locationStatus {
        case .denied:
            return ("定位未开启，已为你展示全部球馆", "去开启")
        case .unavailable:
            return ("定位失败，已为你展示全部球馆", "重试")
        case .idle, .located:
            return nil
        }
    }

    var emptyTitle: String {
        mode == .nearby ? "10 公里内暂无球馆" : "暂无球馆数据"
    }

    var emptyDetail: String {
        mode == .nearby
            ? "看看全部球馆，或把你常去的球馆加进来"
            : "你可以提交常去球馆，审核通过后会展示给附近球友。"
    }

    /// 身份变化时清空列表；定位结果与访问者无关，保留。
    func syncIdentity() {
        let current = session.identity
        guard current != owner else { return }
        owner = current
        requestToken += 1
        items = []
        total = 0
        page = 1
        hasMore = false
        phase = .idle
        isRefreshing = false
        isLoadingMore = false
        refreshError = nil
        loadMoreError = nil
    }

    func loadIfNeeded() async {
        syncIdentity()
        guard phase == .idle else { return }
        await fetch(.refresh)
    }

    func refresh() async {
        syncIdentity()
        guard !isBusy else { return }
        await fetch(.refresh)
    }

    func retry() async {
        syncIdentity()
        guard !isBusy else { return }
        await fetch(.refresh)
    }

    func loadMore() async {
        syncIdentity()
        guard mode == .list, hasMore, !isBusy else { return }
        await fetch(.more)
    }

    func switchMode(_ newMode: Mode) async {
        guard mode != newMode else { return }
        mode = newMode
        requestToken += 1
        items = []
        total = 0
        page = 1
        hasMore = false
        phase = .idle
        isRefreshing = false
        isLoadingMore = false
        refreshError = nil
        loadMoreError = nil
        await fetch(.refresh)
    }

    /// 点击定位栏：重新取位置并更新文案；若从无定位变为已定位且当前处于全部列表，切回附近。
    func requestCurrentLocation() async {
        let wasLocated = locationStatus == .located
        await resolveLocation()
        if !wasLocated, locationStatus == .located, mode == .list {
            await switchMode(.nearby)
        }
    }

    /// 从系统设置返回前台后静默复查定位权限，恢复后自动切回附近球馆。
    func handleForegroundReturn() async {
        guard locationStatus == .denied else { return }
        await resolveLocation(notify: false)
        if locationStatus == .located, mode == .list {
            await switchMode(.nearby)
        }
    }

    func clearNotice() {
        notice = nil
    }

    private var isBusy: Bool {
        phase == .loading || isRefreshing || isLoadingMore
    }

    private func fetch(_ kind: FetchKind) async {
        requestToken += 1
        let token = requestToken
        let requestOwner = session.identity
        let requestedPage = kind == .more ? page + 1 : 1

        switch kind {
        case .first, .refresh:
            if items.isEmpty {
                phase = .loading
            } else {
                isRefreshing = true
            }
        case .more:
            isLoadingMore = true
        }
        refreshError = nil
        loadMoreError = nil

        do {
            if mode == .nearby, coordinate == nil {
                await resolveLocation()
                guard token == requestToken else { return }
            }

            let result: VenuePage
            if mode == .nearby, let coordinate {
                result = try await api.nearby(coordinate)
            } else {
                result = try await api.list(page: requestedPage, coordinate: coordinate)
            }
            guard token == requestToken, session.identity == requestOwner else { return }

            switch kind {
            case .first, .refresh:
                items = result.items
            case .more:
                items += result.items
            }
            page = requestedPage
            total = result.total
            // 附近接口一次返回全部结果，不再分页。
            hasMore = mode == .list && items.count < total
            phase = items.isEmpty ? .empty : .loaded
            isRefreshing = false
            isLoadingMore = false
        } catch {
            guard token == requestToken, session.identity == requestOwner else { return }
            isRefreshing = false
            isLoadingMore = false
            if let apiError = error as? APIError, apiError.kind == .canceled {
                if kind != .more, items.isEmpty { phase = .idle }
                return
            }
            switch kind {
            case .first, .refresh:
                if items.isEmpty {
                    phase = .failed(LoadFailure(error))
                } else {
                    refreshError = error.localizedDescription
                }
            case .more:
                loadMoreError = error.localizedDescription
            }
        }
    }

    /// 取当前位置；失败时切换为全部球馆并提示，与小程序 getLocation 一致。
    private func resolveLocation(notify: Bool = true) async {
        guard !isLocating else { return }
        isLocating = true
        defer { isLocating = false }

        do {
            coordinate = try await location.currentLocation()
            locationStatus = .located
        } catch {
            let denied = (error as? LocationError) == .denied
            locationStatus = denied ? .denied : .unavailable
            if notify {
                notice = denied ? "定位权限未开启，将仅展示全部球馆" : "定位失败，将仅展示全部球馆"
            }
            if mode == .nearby {
                mode = .list
            }
        }
    }
}
