import Foundation

/// 全端统一的时间解析与格式化工具：
/// 1. 服务端外部协议统一传输 RFC3339 绝对时刻（UTC Z 或带偏移）；
/// 2. 客户端展示与用户日历维度计算统一跟随设备当前本地时区（`TimeZone.autoupdatingCurrent`）。
enum AppFormat {
    static var currentTimeZone: TimeZone { .autoupdatingCurrent }

    /// 使用设备当前本地时区的公历，支持传入指定 `timeZone` 便于跨时区单元测试。
    static func calendar(in timeZone: TimeZone = currentTimeZone) -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        calendar.locale = Locale(identifier: "en_US_POSIX")
        return calendar
    }

    /// 兼容历史引用：现已指向设备本地时区日历（不再写死 `Asia/Shanghai`）。
    static var beijingCalendar: Calendar { calendar() }

    /// 解析 RFC3339（Z 或 ±HH:MM，含可选小数秒）及历史无偏移时间串。
    static func parseDateTime(_ text: String?, timeZone: TimeZone = currentTimeZone) -> Date? {
        guard let text else { return nil }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }

        let hasExplicitOffset = trimmed.hasSuffix("Z")
            || trimmed.hasSuffix("z")
            || trimmed.range(of: #"[+-]\d{2}:?\d{2}$"#, options: .regularExpression) != nil
        if trimmed.contains("T") || hasExplicitOffset {
            let normalized: String
            if let spaceRange = trimmed.range(of: " ") {
                var copy = trimmed
                copy.replaceSubrange(spaceRange, with: "T")
                normalized = copy
            } else {
                normalized = trimmed
            }
            let formatter = ISO8601DateFormatter()
            formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            if let date = formatter.date(from: normalized) { return date }
            formatter.formatOptions = [.withInternetDateTime]
            if let date = formatter.date(from: normalized) { return date }
        }

        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = timeZone
        for pattern in ["yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd"] {
            formatter.dateFormat = pattern
            if let date = formatter.date(from: trimmed) { return date }
        }
        return nil
    }

    /// 格式化为带指定时区偏移（默认设备本地时区）的 RFC3339 字符串。
    static func formatISO8601(_ date: Date, timeZone: TimeZone = currentTimeZone) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.timeZone = timeZone
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.string(from: date)
    }

    /// 相对时间：一分钟内「刚刚」，之后逐级放大到年。
    static func relativeTime(_ text: String?, now: Date = Date(), timeZone: TimeZone = currentTimeZone) -> String {
        guard let date = parseDateTime(text, timeZone: timeZone) else { return "" }
        let seconds = Int(now.timeIntervalSince(date).rounded(.down))
        if seconds < 60 { return "刚刚" }

        let minutes = seconds / 60
        if minutes < 60 { return "\(String(minutes))分钟前" }

        let hours = minutes / 60
        if hours < 24 { return "\(String(hours))小时前" }

        let days = hours / 24
        if days < 30 { return "\(String(days))天前" }

        let months = days / 30
        return months < 12 ? "\(String(months))个月前" : "\(String(days / 365))年前"
    }

    /// 格式化日期：`YYYY年MM月DD日`。
    static func date(_ text: String?, format: String = "YYYY年MM月DD日", timeZone: TimeZone = currentTimeZone) -> String {
        guard let date = parseDateTime(text, timeZone: timeZone) else { return "" }
        return string(from: date, format: format, timeZone: timeZone)
    }

    static func date(_ date: Date, format: String = "YYYY年MM月DD日", timeZone: TimeZone = currentTimeZone) -> String {
        string(from: date, format: format, timeZone: timeZone)
    }

    /// `YYYY年MM月DD日 HH:mm`。
    static func dateTime(_ text: String?, timeZone: TimeZone = currentTimeZone) -> String {
        date(text, format: "YYYY年MM月DD日 HH:mm", timeZone: timeZone)
    }

    /// `YYYY-MM-DD HH:mm`。
    static func shortDateTime(_ text: String?, timeZone: TimeZone = currentTimeZone) -> String {
        date(text, format: "YYYY-MM-DD HH:mm", timeZone: timeZone)
    }

    /// `YYYY-MM-DD HH:mm:ss`。
    static func fullDateTime(_ text: String?, timeZone: TimeZone = currentTimeZone) -> String {
        date(text, format: "YYYY-MM-DD HH:mm:ss", timeZone: timeZone)
    }

    /// `YYYY-MM-DD`。
    static func dateOnly(_ text: String?, timeZone: TimeZone = currentTimeZone) -> String {
        date(text, format: "YYYY-MM-DD", timeZone: timeZone)
    }

    /// `HH:mm`。
    static func clock(_ text: String?, timeZone: TimeZone = currentTimeZone) -> String {
        date(text, format: "HH:mm", timeZone: timeZone)
    }

    static func clock(_ date: Date, timeZone: TimeZone = currentTimeZone) -> String {
        string(from: date, format: "HH:mm", timeZone: timeZone)
    }

    /// `HH:mm:ss`。
    static func hms(_ text: String?, timeZone: TimeZone = currentTimeZone) -> String {
        date(text, format: "HH:mm:ss", timeZone: timeZone)
    }

    static func hms(_ date: Date, timeZone: TimeZone = currentTimeZone) -> String {
        string(from: date, format: "HH:mm:ss", timeZone: timeZone)
    }

    /// 格式化纯日历日期字面量（如赛季起止 `start_date`/`end_date`、`biz_date`），不做跨时区换算。
    static func dateOnlyLiteral(_ text: String?, separator: String = "-") -> String {
        guard let text else { return "" }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "" }
        let pattern = #"^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})$"#
        if let regex = try? NSRegularExpression(pattern: pattern),
           let match = regex.firstMatch(in: trimmed, range: NSRange(trimmed.startIndex..., in: trimmed)),
           match.numberOfRanges == 4,
           let yRange = Range(match.range(at: 1), in: trimmed),
           let mRange = Range(match.range(at: 2), in: trimmed),
           let dRange = Range(match.range(at: 3), in: trimmed),
           let month = Int(trimmed[mRange]),
           let day = Int(trimmed[dRange]) {
            let mm = String(format: "%02d", month)
            let dd = String(format: "%02d", day)
            return "\(trimmed[yRange])\(separator)\(mm)\(separator)\(dd)"
        }
        return date(trimmed, format: "YYYY\(separator)MM\(separator)DD")
    }

    /// 与 JS `String.replace` 相同：每个占位符只替换第一次出现。
    private static func string(from date: Date, format: String, timeZone: TimeZone) -> String {
        let parts = calendar(in: timeZone).dateComponents([.year, .month, .day, .hour, .minute, .second], from: date)
        let replacements = [
            ("YYYY", String(format: "%04d", parts.year ?? 0)),
            ("MM", String(format: "%02d", parts.month ?? 0)),
            ("DD", String(format: "%02d", parts.day ?? 0)),
            ("HH", String(format: "%02d", parts.hour ?? 0)),
            ("mm", String(format: "%02d", parts.minute ?? 0)),
            ("ss", String(format: "%02d", parts.second ?? 0)),
        ]
        var result = format
        for (token, value) in replacements {
            if let range = result.range(of: token) {
                result.replaceSubrange(range, with: value)
            }
        }
        return result
    }

    /// 指定时区（默认设备本地）的 `YYYY-MM` 月份键。
    static func monthKey(_ date: Date, timeZone: TimeZone = currentTimeZone) -> String {
        let parts = calendar(in: timeZone).dateComponents([.year, .month], from: date)
        return String(format: "%04d-%02d", parts.year ?? 0, parts.month ?? 0)
    }

    /// 字符串输入先解析再取目标时区月份；无法解析返回空串。
    static func monthKey(_ text: String?, timeZone: TimeZone = currentTimeZone) -> String {
        guard let date = parseDateTime(text, timeZone: timeZone) else { return "" }
        return monthKey(date, timeZone: timeZone)
    }

    /// `M月D日`，用于交锋列表的日期前缀。
    static func monthDay(_ text: String?, timeZone: TimeZone = currentTimeZone) -> String? {
        guard let date = parseDateTime(text, timeZone: timeZone) else { return nil }
        let parts = calendar(in: timeZone).dateComponents([.month, .day], from: date)
        return "\(String(parts.month ?? 0))月\(String(parts.day ?? 0))日"
    }

    static func dayKey(_ date: Date, timeZone: TimeZone = currentTimeZone) -> String {
        let parts = calendar(in: timeZone).dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", parts.year ?? 0, parts.month ?? 0, parts.day ?? 0)
    }
}

/// 服务端时钟偏移校准：基于服务端下发的 RFC3339 绝对时刻消除手机本地时间快慢偏差。
enum ServerClock {
    private static let lock = NSLock()
    private static var offsetSeconds: TimeInterval = 0

    static func sync(serverTime: String?, localNow: Date = Date()) {
        guard let serverDate = AppFormat.parseDateTime(serverTime) else { return }
        lock.lock()
        offsetSeconds = serverDate.timeIntervalSince(localNow)
        lock.unlock()
    }

    static func now(localNow: Date = Date()) -> Date {
        lock.lock()
        let delta = offsetSeconds
        lock.unlock()
        return localNow.addingTimeInterval(delta)
    }

    static func reset() {
        lock.lock()
        offsetSeconds = 0
        lock.unlock()
    }
}
