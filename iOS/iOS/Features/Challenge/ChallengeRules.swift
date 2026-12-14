import Foundation

/// 约球规则：与后端 `challenge_time.go` 及小程序 `utils/challenge-time.js`/`challenge-view.js` 保持一致。
/// 起止时刻与过期判定使用服务端绝对时刻，显示与选时跟随设备当前本地时区。
enum ChallengeRules {
    // MARK: - 类型

    struct DayOption: Equatable, Identifiable {
        let value: Int
        let label: String
        let date: String

        var id: Int { value }
    }

    struct EndDurationOption: Equatable, Identifiable {
        let durationHours: Int
        let endAt: String
        let label: String

        var id: Int { durationHours }
    }

    struct Slot: Equatable {
        let dayOffset: Int
        let startHour: Int
        let durationHours: Int
        let scheduledDate: String
        let scheduledStartAt: String
        let scheduledEndAt: String
    }

    private static let hourSeconds: TimeInterval = 3600
    private static let daySeconds: TimeInterval = 24 * hourSeconds
    private static let maxAdvanceSeconds: TimeInterval = 72 * hourSeconds
    private static let minDurationHours = 1
    private static let maxDurationHours = 24

    // MARK: - 时间

    private static func resolveBaseDate(_ serverTime: String, timeZone: TimeZone = AppFormat.currentTimeZone) -> Date {
        if !serverTime.isEmpty, let parsed = AppFormat.parseDateTime(serverTime, timeZone: timeZone) {
            return parsed
        }
        return ServerClock.now()
    }

    private static func localDayStart(_ date: Date, dayOffset: Int, calendar: Calendar) -> Date {
        let startOfDay = calendar.startOfDay(for: date)
        return calendar.date(byAdding: .day, value: dayOffset, to: startOfDay) ?? startOfDay
    }

    private static func isValidStartHour(nowDate: Date, dayOffset: Int, hour: Int, calendar: Calendar) -> Bool {
        let dayStart = localDayStart(nowDate, dayOffset: dayOffset, calendar: calendar)
        guard let start = calendar.date(bySettingHour: hour, minute: 0, second: 0, of: dayStart) else {
            return false
        }
        let endMin = start.addingTimeInterval(hourSeconds)
        return endMin > nowDate
            && start >= nowDate.addingTimeInterval(-daySeconds)
            && start <= nowDate.addingTimeInterval(maxAdvanceSeconds)
    }

    /// 按服务端当前绝对时刻在目标本地时区下的相对天数计算 `YYYY-MM-DD`。
    static func computeScheduledDate(
        serverTime: String,
        dayOffset: Int,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> String {
        let cal = AppFormat.calendar(in: timeZone)
        let nowDate = resolveBaseDate(serverTime, timeZone: timeZone)
        let targetDay = localDayStart(nowDate, dayOffset: dayOffset, calendar: cal)
        return AppFormat.dayKey(targetDay, timeZone: timeZone)
    }

    /// 指定本地日期可选择的整点小时列表，满足 `endMin > now` 且 `start <= now + 72h`。
    static func availableStartHours(
        serverTime: String,
        dayOffset: Int,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> [Int] {
        let cal = AppFormat.calendar(in: timeZone)
        let nowDate = resolveBaseDate(serverTime, timeZone: timeZone)
        return (0...23).filter { isValidStartHour(nowDate: nowDate, dayOffset: dayOffset, hour: $0, calendar: cal) }
    }

    /// 构造带本地偏移的 RFC3339 起止时间窗口。
    static func buildWindow(
        localDate: String,
        startHour: Int,
        durationHours: Int = 1,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> (scheduledStartAt: String, scheduledEndAt: String) {
        let parts = localDate.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: "-")
        guard parts.count == 3,
              let year = Int(parts[0]),
              let month = Int(parts[1]),
              let day = Int(parts[2]),
              (0...23).contains(startHour) else {
            return ("", "")
        }
        let cal = AppFormat.calendar(in: timeZone)
        var components = DateComponents()
        components.year = year
        components.month = month
        components.day = day
        components.hour = startHour
        components.minute = 0
        components.second = 0
        guard let start = cal.date(from: components) else { return ("", "") }
        let clampedDuration = min(max(durationHours, minDurationHours), maxDurationHours)
        let end = start.addingTimeInterval(TimeInterval(clampedDuration) * hourSeconds)
        return (
            AppFormat.formatISO8601(start, timeZone: timeZone),
            AppFormat.formatISO8601(end, timeZone: timeZone)
        )
    }

    /// 默认选择下一个可用本地整点及 1 小时区间（返回 RFC3339 起止时刻）。
    static func defaultSlot(
        serverTime: String,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> Slot {
        let cal = AppFormat.calendar(in: timeZone)
        let nowDate = resolveBaseDate(serverTime, timeZone: timeZone)
        for dayOffset in 0...3 {
            let hours = availableStartHours(serverTime: serverTime, dayOffset: dayOffset, timeZone: timeZone)
            if hours.isEmpty { continue }
            let dayStart = localDayStart(nowDate, dayOffset: dayOffset, calendar: cal)
            let preferred = hours.filter { hour in
                guard let start = cal.date(bySettingHour: hour, minute: 0, second: 0, of: dayStart) else { return false }
                return start >= nowDate
            }
            if dayOffset == 0 && preferred.isEmpty { continue }
            let startHour = (preferred.isEmpty ? hours : preferred)[0]
            let scheduledDate = computeScheduledDate(serverTime: serverTime, dayOffset: dayOffset, timeZone: timeZone)
            let window = buildWindow(localDate: scheduledDate, startHour: startHour, durationHours: 1, timeZone: timeZone)
            return Slot(
                dayOffset: dayOffset,
                startHour: startHour,
                durationHours: 1,
                scheduledDate: scheduledDate,
                scheduledStartAt: window.scheduledStartAt,
                scheduledEndAt: window.scheduledEndAt
            )
        }
        let scheduledDate = computeScheduledDate(serverTime: serverTime, dayOffset: 1, timeZone: timeZone)
        let window = buildWindow(localDate: scheduledDate, startHour: 0, durationHours: 1, timeZone: timeZone)
        return Slot(
            dayOffset: 1,
            startHour: 0,
            durationHours: 1,
            scheduledDate: scheduledDate,
            scheduledStartAt: window.scheduledStartAt,
            scheduledEndAt: window.scheduledEndAt
        )
    }

    /// 目标时刻相对当前本地自然日的天数差。
    static func dayOffsetOfDateTime(
        serverTime: String,
        targetDateTime: String,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> Int? {
        guard let target = AppFormat.parseDateTime(targetDateTime, timeZone: timeZone) else { return nil }
        let cal = AppFormat.calendar(in: timeZone)
        let nowDate = resolveBaseDate(serverTime, timeZone: timeZone)
        let todayStart = cal.startOfDay(for: nowDate)
        let targetStart = cal.startOfDay(for: target)
        return cal.dateComponents([.day], from: todayStart, to: targetStart).day
    }

    /// 结束时间选项（时长 1~24 小时，跨当地午夜附「次日 HH:mm」）。
    static func endDurationOptions(
        startAt: String,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> [EndDurationOption] {
        guard let start = AppFormat.parseDateTime(startAt, timeZone: timeZone) else { return [] }
        let startDayKey = AppFormat.dayKey(start, timeZone: timeZone)
        return (minDurationHours...maxDurationHours).map { hours in
            let end = start.addingTimeInterval(TimeInterval(hours) * hourSeconds)
            let endDayKey = AppFormat.dayKey(end, timeZone: timeZone)
            let timeText = AppFormat.clock(end, timeZone: timeZone)
            let label = endDayKey == startDayKey ? timeText : "次日 \(timeText)"
            return EndDurationOption(
                durationHours: hours,
                endAt: AppFormat.formatISO8601(end, timeZone: timeZone),
                label: label
            )
        }
    }

    static func hourLabel(_ hour: Int) -> String {
        String(format: "%02d:00", hour)
    }

    /// 服务端时间缺失时的本地兜底 RFC3339 串。
    static func localServerTime(now: Date, timeZone: TimeZone = AppFormat.currentTimeZone) -> String {
        AppFormat.formatISO8601(now, timeZone: timeZone)
    }

    /// 发起页可选日期（72 小时窗口覆盖今天到第 3 天）。
    static func dayOptions(
        serverTime: String,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> [DayOption] {
        let cal = AppFormat.calendar(in: timeZone)
        let nowDate = resolveBaseDate(serverTime, timeZone: timeZone)
        return (0...3).compactMap { offset in
            let hours = availableStartHours(serverTime: serverTime, dayOffset: offset, timeZone: timeZone)
            guard !hours.isEmpty else { return nil }
            let targetDay = localDayStart(nowDate, dayOffset: offset, calendar: cal)
            let parts = cal.dateComponents([.month, .day], from: targetDay)
            let label: String
            switch offset {
            case 0: label = "今天"
            case 1: label = "明天"
            case 2: label = "后天"
            default: label = "\(String(parts.month ?? 0))月\(String(parts.day ?? 0))日"
            }
            return DayOption(
                value: offset,
                label: label,
                date: AppFormat.dayKey(targetDay, timeZone: timeZone)
            )
        }
    }

    // MARK: - 展示

    /// 相对日期文案：今天 / 明天 / 昨天 / M月D日（跨年带年份）。
    static func dayLabel(
        _ targetDateTime: String,
        serverTime: String,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> String {
        guard let target = AppFormat.parseDateTime(targetDateTime, timeZone: timeZone) else { return "" }
        let now = resolveBaseDate(serverTime, timeZone: timeZone)
        return dayLabel(target, now: now, timeZone: timeZone)
    }

    static func dayLabel(
        _ target: Date,
        now: Date,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> String {
        let cal = AppFormat.calendar(in: timeZone)
        let todayStart = cal.startOfDay(for: now)
        let targetStart = cal.startOfDay(for: target)
        let dayDiff = cal.dateComponents([.day], from: todayStart, to: targetStart).day ?? 0
        if dayDiff == 0 { return "今天" }
        if dayDiff == 1 { return "明天" }
        if dayDiff == -1 { return "昨天" }
        let targetParts = cal.dateComponents([.year, .month, .day], from: target)
        let nowYear = cal.component(.year, from: now)
        if targetParts.year == nowYear {
            return "\(String(targetParts.month ?? 0))月\(String(targetParts.day ?? 0))日"
        }
        return "\(String(targetParts.year ?? 0))年\(String(targetParts.month ?? 0))月\(String(targetParts.day ?? 0))日"
    }

    /// 卡片/详情的本地预约时间行：`今天 16:00—17:00` 或 `今天 23:00—次日 01:00`。
    static func schedule(
        _ challenge: ChallengeInfo?,
        serverTime: String,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> String {
        guard let challenge,
              let startAt = challenge.scheduledStartAt,
              !startAt.isEmpty,
              let start = AppFormat.parseDateTime(startAt, timeZone: timeZone) else {
            return ""
        }
        let now = resolveBaseDate(serverTime, timeZone: timeZone)
        let day = dayLabel(start, now: now, timeZone: timeZone)
        let startTime = AppFormat.clock(start, timeZone: timeZone)
        guard let endAt = challenge.scheduledEndAt,
              !endAt.isEmpty,
              let end = AppFormat.parseDateTime(endAt, timeZone: timeZone) else {
            return "\(day) \(startTime)"
        }
        let cal = AppFormat.calendar(in: timeZone)
        let startDay = cal.startOfDay(for: start)
        let endDay = cal.startOfDay(for: end)
        let spanDays = cal.dateComponents([.day], from: startDay, to: endDay).day ?? 0
        if spanDays == 0 {
            return "\(day) \(startTime)—\(AppFormat.clock(end, timeZone: timeZone))"
        }
        let endPrefix = spanDays == 1 ? "次日" : dayLabel(end, now: now, timeZone: timeZone)
        return "\(day) \(startTime)—\(endPrefix) \(AppFormat.clock(end, timeZone: timeZone))"
    }

    /// 失效提示：未过期按设备本地时区展示「明天 HH:mm 失效」，已过期展示「已失效」。
    static func expiry(
        _ challenge: ChallengeInfo?,
        serverTime: String,
        timeZone: TimeZone = AppFormat.currentTimeZone
    ) -> String {
        guard let challenge, let expiresAt = challenge.expiresAt, !expiresAt.isEmpty else { return "" }
        guard let expiry = AppFormat.parseDateTime(expiresAt, timeZone: timeZone) else { return "已失效" }
        let now = resolveBaseDate(serverTime, timeZone: timeZone)
        if now >= expiry { return "已失效" }
        return "\(dayLabel(expiry, now: now, timeZone: timeZone)) \(AppFormat.clock(expiry, timeZone: timeZone)) 失效"
    }

    /// 首页/活动卡及等待页使用的绝对时刻过期判定（不再做原始字符串大小写/字符比较）。
    static func isExpired(status: Int, expiresAt: String?, serverTime: String) -> Bool {
        if status == 3 { return true }
        guard status == 0 || status == 1 else { return false }
        guard let expiresAt, !expiresAt.isEmpty,
              let expiry = AppFormat.parseDateTime(expiresAt) else { return false }
        let now = !serverTime.isEmpty
            ? (AppFormat.parseDateTime(serverTime) ?? ServerClock.now())
            : ServerClock.now()
        return now >= expiry
    }

    /// 约球待办卡；不认识的状态返回 nil。
    static func quickCard(_ challenge: ChallengeInfo?, userId: Int64, serverTime: String) -> ChallengeQuickCard? {
        guard let challenge else { return nil }
        let status = challenge.status
        let viewerId = max(userId, 0)
        let waitingUserId = max(challenge.waitingUserId ?? 0, 0)
        let isSender = challenge.fromUserId == viewerId

        let title: String
        var needsAction = false
        switch status {
        case 6:
            title = "对局进行中"
        case 1:
            if waitingUserId == viewerId {
                title = "你已进入，等待对方"
            } else if waitingUserId > 0 {
                title = "对方已进入，等你开始"
                needsAction = true
            } else {
                title = "已约好，待进入"
            }
        case 0:
            title = isSender ? "等待对方回应" : "收到约球邀请"
            needsAction = !isSender
        default:
            return nil
        }

        let matchId = status == 6 ? max(challenge.matchId ?? 0, 0) : 0
        let opponentName = trimmed(isSender ? challenge.toNickname : challenge.fromNickname)
        let modeText = challenge.matchMode == "practice" ? "练习" : "排位"
        let subText = [
            opponentName.isEmpty ? "球友" : opponentName,
            GameTypeCatalog.label(for: challenge.gameType),
            modeText,
            schedule(challenge, serverTime: serverTime),
        ]
        .filter { !$0.isEmpty }
        .joined(separator: " · ")

        return ChallengeQuickCard(
            challengeId: challenge.id,
            matchId: matchId,
            title: title,
            needsAction: needsAction,
            subText: subText,
            actionLabel: matchId > 0 ? "继续比赛" : "进入"
        )
    }

    static func opponent(_ item: ChallengeInfo, userId: Int64) -> ChallengeListItemView {
        let isSent = userId > 0 ? item.fromUserId == userId : false
        return isSent
            ? ChallengeListItemView(
                direction: .sent,
                opponentId: item.toUserId,
                nickname: item.toNickname,
                avatar: item.toAvatar
            )
            : ChallengeListItemView(
                direction: .received,
                opponentId: item.fromUserId,
                nickname: item.fromNickname,
                avatar: item.fromAvatar
            )
    }

    static func isMineReceivedPending(_ item: ChallengeInfo, userId: Int64) -> Bool {
        item.toUserId == userId && item.status == 0
    }

    static func isMineSentPending(_ item: ChallengeInfo, userId: Int64) -> Bool {
        item.fromUserId == userId && item.status == 0
    }

    static func isTerminal(_ item: ChallengeInfo) -> Bool {
        [2, 3, 4, 5, 7, 8].contains(item.status)
    }

    static func statusLabel(_ item: ChallengeInfo, userId: Int64) -> String {
        switch item.status {
        case 0:
            return item.fromUserId == userId ? "等待回应" : "待你回应"
        case 1:
            let waitingUserId = max(item.waitingUserId ?? 0, 0)
            if waitingUserId == userId { return "等待对方进入" }
            if waitingUserId > 0 { return "对方已进入" }
            return "已接受"
        case 6:
            return "对局进行中"
        case 2: return "已拒绝"
        case 3: return "已失效"
        case 4: return "已取消"
        case 5: return "已放弃"
        case 7: return "已完成"
        case 8: return "对局已取消"
        default: return ""
        }
    }

    static func emptyText(tab: ChallengeTab) -> String {
        switch tab {
        case .received: return "还没有人约你"
        case .sent: return "暂无进行中的约球"
        case .history: return "暂无约球记录"
        }
    }

    static func emptyDetail(tab: ChallengeTab) -> String {
        switch tab {
        case .received: return "球友向你发起约球后，会出现在这里等你回应"
        case .sent: return "你发出且还没结束的约球会显示在这里"
        case .history: return "完成、取消或过期的约球都会归档在这里"
        }
    }

    static func matchModeLabel(_ value: String?) -> String {
        value == "practice" ? "练习" : "排位"
    }

    /// 昵称为空时显示「球友」。
    static func displayName(_ value: String) -> String {
        let name = trimmed(value)
        return name.isEmpty ? "球友" : name
    }

    static func matchModeHint(_ value: String) -> String {
        value == "ranked"
            ? "排位赛公开展示并计入段位，双方进入后单方滑动即可结束"
            : "练习赛不计段位，仅记录战绩"
    }

    // MARK: - 入口

    static func buildPayload(
        targetUserId: Int64,
        recordId: Int64 = 0,
        gameType: Int,
        message: String
    ) -> ChallengeEntryPayload {
        let resolved = targetUserId > 0 ? targetUserId : (recordId > 0 ? recordId : 0)
        return ChallengeEntryPayload(toUserId: resolved, gameType: gameType, message: message)
    }

    static func resolveAction(_ item: ChallengeInfo) -> ChallengeEntryAction {
        let matchId = max(item.matchId ?? 0, 0)
        if item.status == 1 && matchId > 0 {
            return ChallengeEntryAction(kind: .viewMatch, label: "查看对局", matchId: matchId)
        }
        if item.status == 1 && matchId == 0 {
            return ChallengeEntryAction(kind: .offlineStart, label: "线下扫码开局", matchId: 0)
        }
        return ChallengeEntryAction(kind: .report, label: "查看PK报表", matchId: matchId)
    }

    static func buildStartContext(_ item: ChallengeInfo, opponent: ChallengeListItemView) -> ChallengeStartContext? {
        guard resolveAction(item).kind == .offlineStart else { return nil }
        let name = trimmed(opponent.nickname)
        let gameType = item.gameType
        return ChallengeStartContext(
            challengeId: item.id,
            opponentId: opponent.opponentId,
            opponentName: name.isEmpty ? "球友" : name,
            opponentAvatar: opponent.avatar,
            gameType: gameType > 0 ? gameType : 3
        )
    }

    // MARK: - 私有

    private static let utcCalendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0) ?? .current
        return calendar
    }()

    private static func utcDate(year: Int, month: Int, day: Int) -> Date? {
        utcCalendar.date(from: DateComponents(year: year, month: month, day: day))
    }

    private static func dateKey(_ date: Date) -> String {
        let parts = utcCalendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", parts.year ?? 0, parts.month ?? 0, parts.day ?? 0)
    }

    /// 返回正则的捕获组；整串必须匹配。
    private static func groups(pattern: String, in value: String) -> [String]? {
        let text = value.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return nil }
        let range = NSRange(text.startIndex..<text.endIndex, in: text)
        guard let match = regex.firstMatch(in: text, range: range), match.range == range else { return nil }
        return (1..<match.numberOfRanges).compactMap { index in
            Range(match.range(at: index), in: text).map { String(text[$0]) }
        }
    }

    private static func trimmed(_ value: String) -> String {
        value.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
