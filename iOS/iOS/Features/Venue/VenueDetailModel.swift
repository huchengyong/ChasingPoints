import Combine
import Foundation

/// 球馆详情：公开读取（可选携带定位与登录态）+ 需登录的签到。
@MainActor
final class VenueDetailModel: ObservableObject {
    enum CheckinResult: Equatable {
        case success
        case failed
        case requiresLogin
        case ignored
    }

    let venueId: Int64
    let coordinate: Coordinate?
    let loader: ResourceLoader<VenueDetailPayload>

    @Published private(set) var localCheckedIn = false
    @Published private(set) var isCheckingIn = false
    @Published private(set) var notice: String?
    @Published private(set) var showsLocationPermissionAlert = false

    private let session: SessionStore
    private let api: VenueAPI
    private let location: LocationProviding
    private var owner: SessionIdentity?
    private var cancellables = Set<AnyCancellable>()

    init(
        session: SessionStore,
        venueId: Int64,
        coordinate: Coordinate? = nil,
        api: VenueAPI? = nil,
        location: LocationProviding? = nil
    ) {
        self.venueId = venueId
        self.coordinate = coordinate
        let api = api ?? VenueAPI(session: session)
        self.api = api
        self.session = session
        self.location = location ?? SystemLocationProvider()
        loader = ResourceLoader(session: session, access: .anyone) {
            try await api.detail(id: venueId, coordinate: coordinate)
        }

        // 子状态机不是本对象的 @Published 属性，需要把变更转给页面。
        loader.objectWillChange
            .sink { [weak self] in self?.objectWillChange.send() }
            .store(in: &cancellables)
    }

    var venue: VenueInfo? { loader.value?.venue }
    var recentCheckins: [VenueRecentCheckin] { loader.value?.recentCheckins ?? [] }
    var hasCheckedIn: Bool { localCheckedIn || (loader.value?.hasCheckedIn ?? false) }

    func loadIfNeeded() async {
        syncIdentity()
        await loader.loadIfNeeded()
    }

    func refresh() async {
        syncIdentity()
        await loader.refresh()
    }

    func retry() async {
        await loader.retry()
    }

    /// 退出或切号后丢弃签到状态。
    func syncIdentity() {
        let current = session.identity
        guard current != owner else { return }
        owner = current
        localCheckedIn = false
        loader.syncIdentity()
    }

    func checkin() async -> CheckinResult {
        guard !isCheckingIn else { return .ignored }
        guard session.identity != nil else { return .requiresLogin }
        if hasCheckedIn {
            notice = "今日已签到"
            return .ignored
        }

        let requestOwner = session.identity
        isCheckingIn = true
        defer { isCheckingIn = false }

        var checkinCoordinate: Coordinate?
        // 球馆未录入坐标时无法核对距离，不索取位置。
        if venue.map(VenueDetailRules.hasValidCoordinate) ?? false {
            do {
                let fix = try await location.preciseLocation()
                guard session.identity == requestOwner else { return .ignored }
                checkinCoordinate = fix.coordinate
            } catch LocationError.denied {
                guard session.identity == requestOwner else { return .ignored }
                showsLocationPermissionAlert = true
                return .failed
            } catch {
                guard session.identity == requestOwner else { return .ignored }
                notice = "定位失败，请检查手机定位是否开启"
                return .failed
            }
        }

        do {
            _ = try await api.checkin(venueId: venueId, coordinate: checkinCoordinate)
            guard session.identity == requestOwner else { return .ignored }
            localCheckedIn = true
            notice = "签到成功！"
            await loader.refresh()
            return .success
        } catch {
            guard session.identity == requestOwner else { return .ignored }
            if let apiError = error as? APIError, apiError.kind == .business, !apiError.message.isEmpty {
                notice = apiError.message
            } else {
                notice = "签到失败"
            }
            return .failed
        }
    }

    func dismissLocationPermissionAlert() {
        showsLocationPermissionAlert = false
    }

    func clearNotice() {
        notice = nil
    }
}
