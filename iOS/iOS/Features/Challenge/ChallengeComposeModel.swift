import Combine
import Foundation

/// 发起约球，对应小程序 `challengeCompose.vue`。时间基准始终来自服务端，缺失时用本地时钟兜底。
@MainActor
final class ChallengeComposeModel: ObservableObject {
    static let maxMessageLength = 200

    enum SubmitOutcome: Equatable {
        case success(challengeId: Int64)
        /// 已有待回应邀请；能拿到原约球 ID 时页面提供「查看并取消」。
        case pendingConflict(message: String, challengeId: Int64?)
        case vitalityBlocked(VitalityGatePrompt)
        case failure(String)
        /// 身份或页面已变化，迟到的结果不弹提示、不导航。
        case discarded
    }

    @Published private(set) var opponent: ChallengeComposeTarget?
    @Published var gameType: Int
    @Published var matchMode: String
    @Published var message: String = "" {
        didSet {
            if message.count > Self.maxMessageLength {
                message = String(message.prefix(Self.maxMessageLength))
            }
            validationMessage = nil
        }
    }
    @Published private(set) var scheduledStartAt = ""
    @Published private(set) var scheduledEndAt = ""
    @Published private(set) var serverTime = ""
    @Published private(set) var vitalityGateEnabled = false
    @Published private(set) var isSubmitting = false
    @Published private(set) var validationMessage: String?

    private let session: SessionStore
    private let activity: ActivityStore
    private let api: ChallengeAPI
    private let now: () -> Date
    private var requestToken = 0
    private var submitToken = 0
    private var slotInitialized = false

    init(
        session: SessionStore,
        activity: ActivityStore,
        target: ChallengeComposeTarget? = nil,
        api: ChallengeAPI? = nil,
        now: @escaping () -> Date = Date.init
    ) {
        self.session = session
        self.activity = activity
        self.api = api ?? ChallengeAPI(session: session)
        self.now = now
        opponent = target
        gameType = target?.gameType ?? 3
        matchMode = target?.matchMode == "practice" ? "practice" : "ranked"
    }

    var opponentName: String {
        let name = (opponent?.nickname ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return name.isEmpty ? "球友" : name
    }

    var opponentAvatar: String { opponent?.avatar ?? "" }

    var scheduledDate: String {
        AppFormat.dateOnly(scheduledStartAt, timeZone: timeZone)
    }

    var startHour: Int {
        guard let date = AppFormat.parseDateTime(scheduledStartAt, timeZone: timeZone) else { return 16 }
        return AppFormat.calendar(in: timeZone).component(.hour, from: date)
    }

    var dayOptions: [ChallengeRules.DayOption] {
        ChallengeRules.dayOptions(serverTime: serverTime, timeZone: timeZone)
    }

    var activeDayOffset: Int {
        max(ChallengeRules.dayOffsetOfDateTime(serverTime: serverTime, targetDateTime: scheduledStartAt, timeZone: timeZone) ?? 0, 0)
    }

    var startHourChoices: [Int] {
        ChallengeRules.availableStartHours(serverTime: serverTime, dayOffset: activeDayOffset, timeZone: timeZone)
    }

    var endChoices: [ChallengeRules.EndDurationOption] {
        ChallengeRules.endDurationOptions(startAt: scheduledStartAt, timeZone: timeZone)
    }

    var endDisplayLabel: String {
        if let endDate = AppFormat.parseDateTime(scheduledEndAt, timeZone: timeZone),
           let matched = endChoices.first(where: {
               guard let candidate = AppFormat.parseDateTime($0.endAt, timeZone: timeZone) else { return false }
               return abs(candidate.timeIntervalSince(endDate)) < 1
           }) {
            return matched.label
        }
        let clock = AppFormat.clock(scheduledEndAt, timeZone: timeZone)
        return clock.isEmpty ? "17:00" : clock
    }

    var matchModeHint: String {
        ChallengeRules.matchModeHint(matchMode, vitalityGateEnabled: vitalityGateEnabled)
    }

    var canSubmit: Bool {
        !isSubmitting && (opponent?.userId ?? 0) > 0
    }

    private var timeZone: TimeZone { AppFormat.currentTimeZone }

    private var currentDurationHours: Int {
        guard let start = AppFormat.parseDateTime(scheduledStartAt, timeZone: timeZone),
              let end = AppFormat.parseDateTime(scheduledEndAt, timeZone: timeZone) else {
            return 1
        }
        let hours = Int((end.timeIntervalSince(start) / 3600).rounded())
        return min(max(hours, 1), 24)
    }

    func onAppear() async {
        guard session.identity != nil else {
            resetForSignedOut()
            return
        }
        await loadServerTime()
    }

    func chooseDay(_ dayOffset: Int) {
        let date = ChallengeRules.computeScheduledDate(serverTime: serverTime, dayOffset: dayOffset, timeZone: timeZone)
        let hours = ChallengeRules.availableStartHours(serverTime: serverTime, dayOffset: dayOffset, timeZone: timeZone)
        let hour = hours.first ?? 0
        let window = ChallengeRules.buildWindow(localDate: date, startHour: hour, durationHours: currentDurationHours, timeZone: timeZone)
        if !window.scheduledStartAt.isEmpty {
            scheduledStartAt = window.scheduledStartAt
            scheduledEndAt = window.scheduledEndAt
        }
        validationMessage = nil
    }

    func setStartHour(_ hour: Int) {
        let baseDate = scheduledDate.isEmpty
            ? ChallengeRules.computeScheduledDate(serverTime: serverTime, dayOffset: activeDayOffset, timeZone: timeZone)
            : scheduledDate
        let window = ChallengeRules.buildWindow(localDate: baseDate, startHour: hour, durationHours: currentDurationHours, timeZone: timeZone)
        if !window.scheduledStartAt.isEmpty {
            scheduledStartAt = window.scheduledStartAt
            scheduledEndAt = window.scheduledEndAt
        }
    }

    func setEndAt(_ endAt: String) {
        if !endAt.isEmpty {
            scheduledEndAt = endAt
        }
    }

    /// 更换对手只替换目标，保留已选的球种、赛制、时间与附言。
    func replaceOpponent(_ target: ChallengeComposeTarget) {
        opponent = target
        validationMessage = nil
    }

    func submit() async -> SubmitOutcome {
        guard !isSubmitting else { return .discarded }
        guard let opponent, opponent.userId > 0 else {
            validationMessage = "请先选择球友"
            return .failure("请先选择球友")
        }
        guard !scheduledStartAt.isEmpty, !scheduledEndAt.isEmpty else {
            validationMessage = "时间选择无效，请重试"
            return .failure("时间选择无效，请重试")
        }
        guard let identity = session.identity else { return .discarded }

        isSubmitting = true
        submitToken += 1
        let token = submitToken
        validationMessage = nil
        do {
            let response = try await api.send(
                SendChallengeBody(
                    toUserId: opponent.userId,
                    gameType: gameType,
                    matchMode: matchMode,
                    message: message,
                    scheduledStartAt: scheduledStartAt,
                    scheduledEndAt: scheduledEndAt
                )
            )
            guard isCurrent(identity, token) else { return .discarded }
            isSubmitting = false
            guard response.success else {
                if let gatePrompt = VitalityChaseRules.resolveGatePrompt(
                    blockReason: response.blockReason,
                    message: response.message,
                    hasReviveCard: response.hasReviveCard,
                    availableReviveCards: response.availableReviveCards,
                    isMember: response.isMember
                ) {
                    return .vitalityBlocked(gatePrompt)
                }
                let banTip = (response.banUntil?.isEmpty == false)
                    ? "（\(AppFormat.shortDateTime(response.banUntil)) 解禁）"
                    : ""
                return .failure("\(response.message ?? "发送失败")\(banTip)")
            }
            activity.markDirty()
            await activity.refreshIfDirty()
            return .success(challengeId: response.challengeId)
        } catch {
            guard isCurrent(identity, token) else { return .discarded }
            isSubmitting = false
            let apiError = error as? APIError
            let apiMessage = apiError?.message ?? ""
            let details = apiError?.decodeBody(ChallengeFailureDetails.self)
            if let details,
               let gatePrompt = VitalityChaseRules.resolveGatePrompt(
                   blockReason: details.blockReason,
                   message: apiMessage,
                   hasReviveCard: details.hasReviveCard,
                   availableReviveCards: details.availableReviveCards,
                   isMember: details.isMember
               ) {
                return .vitalityBlocked(gatePrompt)
            }
            if let pendingId = details?.pendingChallengeId,
               pendingId > 0 {
                return .pendingConflict(message: apiMessage, challengeId: pendingId)
            }
            let banTip = (details?.banUntil?.isEmpty == false)
                ? "（\(AppFormat.shortDateTime(details?.banUntil)) 解禁）"
                : ""
            let base = apiMessage.isEmpty ? "发送失败" : apiMessage
            return .failure("\(base)\(banTip)")
        }
    }

    // MARK: - 私有

    private func loadServerTime() async {
        requestToken += 1
        let token = requestToken
        let identity = session.identity
        do {
            let response = try await api.summary()
            guard token == requestToken, session.identity == identity else { return }
            if response.success {
                if !response.serverTime.isEmpty {
                    serverTime = response.serverTime
                    ServerClock.sync(serverTime: response.serverTime)
                }
                vitalityGateEnabled = response.vitalityGateEnabled ?? false
            }
        } catch {
            // 保留旧基准；提交时由服务端校验兜底。
        }
        guard token == requestToken, session.identity == identity else { return }
        if serverTime.isEmpty {
            serverTime = ChallengeRules.localServerTime(now: now(), timeZone: timeZone)
        }
        guard !slotInitialized else { return }
        slotInitialized = true
        applyDefaultSlot()
    }

    private func applyDefaultSlot() {
        let slot = ChallengeRules.defaultSlot(serverTime: serverTime, timeZone: timeZone)
        if scheduledStartAt.isEmpty {
            scheduledStartAt = slot.scheduledStartAt
        }
        if scheduledEndAt.isEmpty {
            scheduledEndAt = slot.scheduledEndAt
        }
    }

    private func isCurrent(_ identity: SessionIdentity?, _ token: Int) -> Bool {
        token == submitToken && session.identity == identity
    }

    private func resetForSignedOut() {
        requestToken += 1
        submitToken += 1
        opponent = nil
        scheduledStartAt = ""
        scheduledEndAt = ""
        serverTime = ""
        vitalityGateEnabled = false
        isSubmitting = false
        validationMessage = nil
        slotInitialized = false
    }
}
