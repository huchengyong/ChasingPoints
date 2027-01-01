import Combine
import Foundation

/// 好友主页：一次读取目标好友的战绩列表，概览与战斗卡都从同一份数据推导。
@MainActor
final class FriendHomepageModel: ObservableObject {
    let target: FriendHomepageTarget
    let loader: ResourceLoader<FriendHomepageData>

    @Published private(set) var isBlocking = false

    private let session: SessionStore
    private let api: FriendAPI
    private let now: () -> Date
    private var cancellables = Set<AnyCancellable>()

    init(
        session: SessionStore,
        target: FriendHomepageTarget,
        api: FriendAPI? = nil,
        now: @escaping () -> Date = Date.init
    ) {
        self.session = session
        self.target = target
        self.now = now
        let api = api ?? FriendAPI(session: session)
        self.api = api
        loader = ResourceLoader(session: session, now: now) {
            try await api.homepage(userId: target.userId)
        }

        // 子状态机不是本对象的 @Published 属性，需要把变更转给页面。
        loader.objectWillChange
            .sink { [weak self] in self?.objectWillChange.send() }
            .store(in: &cancellables)
    }

    var data: FriendHomepageData? { loader.value }

    var subjectName: String {
        target.name.isEmpty ? "TA" : target.name
    }

    var summary: FriendHomepageSummary {
        FriendHomepageRules.summary(
            totalMatches: hidden ? 0 : (data?.totalMatches ?? 0),
            totalWins: hidden ? 0 : (data?.totalWins ?? 0),
            lastMatchAt: hidden ? "" : (data?.lastMatchAt ?? ""),
            hidden: hidden,
            now: now()
        )
    }

    var cards: [OpponentCard] {
        OpponentRecordRules.cards(
            opponents: data?.opponents ?? [],
            subjectName: subjectName,
            currentUserId: session.user?.id ?? 0,
            showWinRateLabel: true
        )
    }

    var hidden: Bool { data?.hidden ?? false }

    func onAppear() async {
        await loader.loadIfNeeded()
    }

    func identityChanged() async {
        loader.syncIdentity()
        await loader.loadIfNeeded()
    }

    func retry() async {
        await loader.retry()
    }

    func refresh() async {
        await loader.refresh()
    }

    /// 将当前主页用户加入黑名单；成功返回 nil，失败返回可展示的错误信息。
    func addToBlacklist() async -> String? {
        guard !isBlocking, target.userId > 0, let identity = session.identity else { return nil }
        isBlocking = true
        defer { isBlocking = false }
        do {
            let response = try await api.addToBlacklist(friendUserId: target.userId)
            guard session.identity == identity else { return nil }
            if response.success {
                return nil
            }
            let message = (response.message ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return message.isEmpty ? "拉黑失败，请重试" : message
        } catch {
            guard session.identity == identity else { return nil }
            let message = error.localizedDescription.trimmingCharacters(in: .whitespacesAndNewlines)
            return message.isEmpty ? "拉黑失败，请重试" : message
        }
    }
}
