import Combine
import Foundation

@MainActor
final class ChasePointsModel: ObservableObject {
    @Published private(set) var account: ChasePointsAccountResponse?
    @Published private(set) var tiers: [ChaseRedeemTierItem] = []
    @Published private(set) var logs: [ChasePointLogItem] = []
    @Published private(set) var logsTotal: Int64 = 0
    @Published private(set) var redemptions: [ChaseRedemptionItem] = []
    @Published private(set) var redemptionsTotal: Int64 = 0
    @Published private(set) var isLoading = false
    @Published private(set) var isLoadingRecords = false
    @Published private(set) var isRedeeming = false
    @Published private(set) var errorMessage: String?
    @Published var toastMessage: String?

    private let session: SessionStore
    private let api: VitalityChaseAPI
    private var owner: SessionIdentity?
    private var requestToken = 0
    private var logsPage = 1
    private var redemptionsPage = 1

    init(session: SessionStore, api: VitalityChaseAPI? = nil) {
        self.session = session
        self.api = api ?? VitalityChaseAPI(session: session)
    }

    var hasMoreLogs: Bool { Int64(logs.count) < logsTotal }
    var hasMoreRedemptions: Bool { Int64(redemptions.count) < redemptionsTotal }

    func canRedeem(_ tier: ChaseRedeemTierItem) -> Bool {
        guard let account, tier.enabled, !account.frozen else { return false }
        return account.availablePoints >= tier.pointsCost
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
        isLoading = account == nil
        isLoadingRecords = true
        errorMessage = nil

        do {
            async let accReq = api.fetchChasePointsAccount()
            async let tiersReq = api.fetchRedeemTiers()
            async let logsReq = api.fetchChasePointsLogs(page: 1, pageSize: 20)
            async let redReq = api.fetchRedemptions(page: 1, pageSize: 20)

            let (nextAcc, nextTiers, nextLogs, nextRed) = try await (accReq, tiersReq, logsReq, redReq)
            guard token == requestToken, session.identity == identity else { return }
            account = nextAcc
            tiers = nextTiers.tiers
            logs = nextLogs.list
            logsTotal = nextLogs.total
            logsPage = 1
            redemptions = nextRed.list
            redemptionsTotal = nextRed.total
            redemptionsPage = 1
        } catch {
            guard token == requestToken, session.identity == identity else { return }
            if let apiError = error as? APIError, apiError.kind == .canceled { return }
            errorMessage = (error as? APIError)?.message ?? "加载追分值失败"
        }
        if token == requestToken {
            isLoading = false
            isLoadingRecords = false
        }
    }

    func loadMoreLogs() async {
        guard hasMoreLogs, let identity = session.identity else { return }
        let nextPage = logsPage + 1
        let token = requestToken
        do {
            let resp = try await api.fetchChasePointsLogs(page: nextPage, pageSize: 20)
            guard token == requestToken, session.identity == identity else { return }
            logs.append(contentsOf: resp.list)
            logsTotal = resp.total
            logsPage = nextPage
        } catch {
            guard token == requestToken, session.identity == identity else { return }
            toastMessage = (error as? APIError)?.message ?? "加载明细失败"
        }
    }

    func loadMoreRedemptions() async {
        guard hasMoreRedemptions, let identity = session.identity else { return }
        let nextPage = redemptionsPage + 1
        let token = requestToken
        do {
            let resp = try await api.fetchRedemptions(page: nextPage, pageSize: 20)
            guard token == requestToken, session.identity == identity else { return }
            redemptions.append(contentsOf: resp.list)
            redemptionsTotal = resp.total
            redemptionsPage = nextPage
        } catch {
            guard token == requestToken, session.identity == identity else { return }
            toastMessage = (error as? APIError)?.message ?? "加载记录失败"
        }
    }

    func redeem(_ tier: ChaseRedeemTierItem) async -> Bool {
        guard !isRedeeming, let identity = session.identity else { return false }
        isRedeeming = true
        defer { isRedeeming = false }
        do {
            let resp = try await api.redeemChasePoints(
                RedeemChasePointsRequest(
                    tierCode: tier.code,
                    requestNo: VitalityChaseRules.buildRedeemRequestNo(tierCode: tier.code)
                )
            )
            guard session.identity == identity else { return false }
            toastMessage = resp.message
            if resp.success {
                await refresh()
            }
            return resp.success
        } catch {
            guard session.identity == identity else { return false }
            toastMessage = (error as? APIError)?.message ?? "兑换失败"
            return false
        }
    }

    private func resetForSignedOut() {
        requestToken += 1
        resetState(owner: nil)
    }

    private func resetState(owner: SessionIdentity?) {
        self.owner = owner
        account = nil
        tiers = []
        logs = []
        logsTotal = 0
        redemptions = []
        redemptionsTotal = 0
        logsPage = 1
        redemptionsPage = 1
        isLoading = false
        isLoadingRecords = false
        isRedeeming = false
        errorMessage = nil
    }
}
