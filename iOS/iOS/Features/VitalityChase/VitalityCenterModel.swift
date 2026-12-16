import Combine
import Foundation

@MainActor
final class VitalityCenterModel: ObservableObject {
    @Published private(set) var status: VitalityStatusResponse?
    @Published private(set) var logs: [VitalityLogItem] = []
    @Published private(set) var logsTotal: Int64 = 0
    @Published private(set) var hasMoreLogs = false
    @Published private(set) var isLoading = false
    @Published private(set) var isLoadingLogs = false
    @Published private(set) var isLoadingMore = false
    @Published private(set) var isActing = false
    @Published private(set) var errorMessage: String?
    @Published var toastMessage: String?

    private let session: SessionStore
    private let api: VitalityChaseAPI
    private var owner: SessionIdentity?
    private var requestToken = 0
    private var currentPage = 1

    init(session: SessionStore, api: VitalityChaseAPI? = nil) {
        self.session = session
        self.api = api ?? VitalityChaseAPI(session: session)
    }

    var availableCards: [ReviveCardItem] {
        (status?.cards ?? []).filter { $0.status == "available" }
    }

    func syncIdentityAndLoad() async {
        guard let identity = session.identity else {
            resetForSignedOut()
            return
        }
        if owner != identity {
            resetState(owner: identity)
        }
        await refresh()
    }

    func refresh() async {
        guard let identity = session.identity else {
            resetForSignedOut()
            return
        }
        if owner != identity {
            resetState(owner: identity)
        }
        requestToken += 1
        let token = requestToken
        isLoading = status == nil
        isLoadingLogs = true
        errorMessage = nil

        do {
            async let statusReq = api.fetchVitalityStatus()
            async let logsReq = api.fetchVitalityLogs(page: 1, pageSize: 20)
            let (nextStatus, nextLogs) = try await (statusReq, logsReq)
            guard token == requestToken, session.identity == identity else { return }
            status = nextStatus
            logs = nextLogs.list
            logsTotal = nextLogs.total
            currentPage = 1
            hasMoreLogs = Int64(logs.count) < logsTotal
        } catch {
            guard token == requestToken, session.identity == identity else { return }
            if let apiError = error as? APIError, apiError.kind == .canceled { return }
            errorMessage = (error as? APIError)?.message ?? "加载活力信息失败"
        }
        if token == requestToken {
            isLoading = false
            isLoadingLogs = false
        }
    }

    func loadMoreLogs() async {
        guard hasMoreLogs, !isLoadingMore, let identity = session.identity else { return }
        let nextPage = currentPage + 1
        let token = requestToken
        isLoadingMore = true
        defer { isLoadingMore = false }
        do {
            let resp = try await api.fetchVitalityLogs(page: nextPage, pageSize: 20)
            guard token == requestToken, session.identity == identity else { return }
            logs.append(contentsOf: resp.list)
            logsTotal = resp.total
            currentPage = nextPage
            hasMoreLogs = Int64(logs.count) < logsTotal
        } catch {
            guard token == requestToken, session.identity == identity else { return }
            toastMessage = (error as? APIError)?.message ?? "加载更多失败"
        }
    }

    func claimMemberCard() async {
        guard !isActing, let identity = session.identity else { return }
        isActing = true
        defer { isActing = false }
        do {
            let resp = try await api.claimMemberReviveCard()
            guard session.identity == identity else { return }
            toastMessage = resp.message
            await refresh()
        } catch {
            guard session.identity == identity else { return }
            toastMessage = (error as? APIError)?.message ?? "领取失败"
        }
    }

    func dailyCheckin() async {
        guard !isActing, let identity = session.identity else { return }
        isActing = true
        defer { isActing = false }
        do {
            let resp = try await api.dailyCheckin()
            guard session.identity == identity else { return }
            toastMessage = resp.message
            await refresh()
        } catch {
            guard session.identity == identity else { return }
            toastMessage = (error as? APIError)?.message ?? "签到失败"
        }
    }

    func useReviveCard(_ card: ReviveCardItem) async {
        guard !isActing, let identity = session.identity else { return }
        if (status?.currentVitality ?? 0) > 0 {
            toastMessage = "当前活力值未耗尽，无需使用复活卡"
            return
        }
        isActing = true
        defer { isActing = false }
        do {
            let resp = try await api.useReviveCard(cardId: card.id)
            guard session.identity == identity else { return }
            toastMessage = resp.message
            await refresh()
        } catch {
            guard session.identity == identity else { return }
            toastMessage = (error as? APIError)?.message ?? "使用复活卡失败"
        }
    }

    private func resetForSignedOut() {
        requestToken += 1
        resetState(owner: nil)
    }

    private func resetState(owner: SessionIdentity?) {
        self.owner = owner
        status = nil
        logs = []
        logsTotal = 0
        hasMoreLogs = false
        currentPage = 1
        isLoading = false
        isLoadingLogs = false
        isLoadingMore = false
        isActing = false
        errorMessage = nil
    }
}
