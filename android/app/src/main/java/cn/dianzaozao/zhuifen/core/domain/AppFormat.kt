package cn.dianzaozao.zhuifen.core.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 全端统一的时间解析与格式化工具：
 * 1. 服务端外部协议统一传输 RFC3339 绝对时刻（UTC Z 或带偏移）；
 * 2. 客户端展示与用户日历维度计算统一跟随设备当前本地时区（`ZoneId.systemDefault()`）。
 */
object AppFormat {
    val currentZoneId: ZoneId
        get() = ZoneId.systemDefault()

    private val EXPLICIT_OFFSET_REGEX = Regex("[+-]\\d{2}:?\\d{2}$")
    private val DATE_ONLY_LITERAL_REGEX = Regex("^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})$")

    private val OFFSET_NO_COLON_FORMATTER: DateTimeFormatter = DateTimeFormatterBuilder()
        .append(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
        .appendOffset("+HHmm", "Z")
        .toFormatter(Locale.US)

    private val LOCAL_DATE_TIME_SECONDS: DateTimeFormatter = DateTimeFormatter
        .ofPattern("uuuu-MM-dd HH:mm:ss", Locale.US)
        .withResolverStyle(ResolverStyle.STRICT)

    private val LOCAL_DATE_TIME_MINUTES: DateTimeFormatter = DateTimeFormatter
        .ofPattern("uuuu-MM-dd HH:mm", Locale.US)
        .withResolverStyle(ResolverStyle.STRICT)

    private val LOCAL_DATE_ONLY: DateTimeFormatter = DateTimeFormatter
        .ofPattern("uuuu-MM-dd", Locale.US)
        .withResolverStyle(ResolverStyle.STRICT)

    /** 解析 RFC3339（Z 或 ±HH:MM / ±HHMM，含可选小数秒）及历史无偏移时间串。 */
    fun parseDateTime(text: String?, zoneId: ZoneId = currentZoneId): Instant? {
        val trimmed = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null

        val hasExplicitOffset = trimmed.endsWith("Z", ignoreCase = true) ||
            EXPLICIT_OFFSET_REGEX.containsMatchIn(trimmed)
        if (trimmed.contains('T') || hasExplicitOffset) {
            var normalized = trimmed.replaceFirst(' ', 'T')
            if (normalized.endsWith('z')) {
                normalized = normalized.dropLast(1) + 'Z'
            }
            runCatching { OffsetDateTime.parse(normalized, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant() }
                .getOrNull()
                ?.let { return it }
            runCatching { OffsetDateTime.parse(normalized, OFFSET_NO_COLON_FORMATTER).toInstant() }
                .getOrNull()
                ?.let { return it }
        }

        runCatching { LocalDateTime.parse(trimmed, LOCAL_DATE_TIME_SECONDS).atZone(zoneId).toInstant() }
            .getOrNull()
            ?.let { return it }
        runCatching { LocalDateTime.parse(trimmed, LOCAL_DATE_TIME_MINUTES).atZone(zoneId).toInstant() }
            .getOrNull()
            ?.let { return it }
        runCatching { LocalDate.parse(trimmed, LOCAL_DATE_ONLY).atStartOfDay(zoneId).toInstant() }
            .getOrNull()
            ?.let { return it }
        return null
    }

    /** 格式化为带指定时区偏移（默认设备本地时区）的 RFC3339 字符串。 */
    fun formatIso8601(instant: Instant, zoneId: ZoneId = currentZoneId): String {
        val zdt = instant.truncatedTo(ChronoUnit.SECONDS).atZone(zoneId)
        return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(zdt)
    }

    /** 相对时间：一分钟内「刚刚」，之后逐级放大到年。 */
    fun relativeTime(
        text: String?,
        now: Instant = Instant.now(),
        zoneId: ZoneId = currentZoneId,
    ): String {
        val date = parseDateTime(text, zoneId) ?: return ""
        val seconds = Duration.between(date, now).seconds
        if (seconds < 60) return "刚刚"

        val minutes = seconds / 60
        if (minutes < 60) return "${minutes}分钟前"

        val hours = minutes / 60
        if (hours < 24) return "${hours}小时前"

        val days = hours / 24
        if (days < 30) return "${days}天前"

        val months = days / 30
        return if (months < 12) "${months}个月前" else "${days / 365}年前"
    }

    /** 格式化日期：`YYYY年MM月DD日`。 */
    fun date(
        text: String?,
        format: String = "YYYY年MM月DD日",
        zoneId: ZoneId = currentZoneId,
    ): String {
        val instant = parseDateTime(text, zoneId) ?: return ""
        return formatTokens(instant, format, zoneId)
    }

    fun date(
        instant: Instant,
        format: String = "YYYY年MM月DD日",
        zoneId: ZoneId = currentZoneId,
    ): String = formatTokens(instant, format, zoneId)

    /** `YYYY年MM月DD日 HH:mm`。 */
    fun dateTime(text: String?, zoneId: ZoneId = currentZoneId): String =
        date(text, format = "YYYY年MM月DD日 HH:mm", zoneId = zoneId)

    /** `YYYY-MM-DD HH:mm`。 */
    fun shortDateTime(text: String?, zoneId: ZoneId = currentZoneId): String =
        date(text, format = "YYYY-MM-DD HH:mm", zoneId = zoneId)

    /** `YYYY-MM-DD HH:mm:ss`。 */
    fun fullDateTime(text: String?, zoneId: ZoneId = currentZoneId): String =
        date(text, format = "YYYY-MM-DD HH:mm:ss", zoneId = zoneId)

    /** `YYYY-MM-DD`。 */
    fun dateOnly(text: String?, zoneId: ZoneId = currentZoneId): String =
        date(text, format = "YYYY-MM-DD", zoneId = zoneId)

    /** `HH:mm`。 */
    fun clock(text: String?, zoneId: ZoneId = currentZoneId): String =
        date(text, format = "HH:mm", zoneId = zoneId)

    fun clock(instant: Instant, zoneId: ZoneId = currentZoneId): String =
        formatTokens(instant, format = "HH:mm", zoneId = zoneId)

    /** `HH:mm:ss`。 */
    fun hms(text: String?, zoneId: ZoneId = currentZoneId): String =
        date(text, format = "HH:mm:ss", zoneId = zoneId)

    fun hms(instant: Instant, zoneId: ZoneId = currentZoneId): String =
        formatTokens(instant, format = "HH:mm:ss", zoneId = zoneId)

    /** 格式化纯日历日期字面量（如赛季起止 `start_date`/`end_date`、`biz_date`），不做跨时区换算。 */
    fun dateOnlyLiteral(text: String?, separator: String = "-"): String {
        val trimmed = text?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        val match = DATE_ONLY_LITERAL_REGEX.matchEntire(trimmed)
        if (match != null) {
            val year = match.groupValues[1]
            val month = match.groupValues[2].toIntOrNull()
            val day = match.groupValues[3].toIntOrNull()
            if (month != null && day != null) {
                val mm = String.format(Locale.US, "%02d", month)
                val dd = String.format(Locale.US, "%02d", day)
                return "$year$separator$mm$separator$dd"
            }
        }
        return date(trimmed, format = "YYYY${separator}MM${separator}DD")
    }

    /** 指定时区（默认设备本地）的 `YYYY-MM` 月份键。 */
    fun monthKey(instant: Instant, zoneId: ZoneId = currentZoneId): String {
        val zdt = instant.atZone(zoneId)
        return String.format(Locale.US, "%04d-%02d", zdt.year, zdt.monthValue)
    }

    /** 字符串输入先解析再取目标时区月份；无法解析返回空串。 */
    fun monthKey(text: String?, zoneId: ZoneId = currentZoneId): String {
        val instant = parseDateTime(text, zoneId) ?: return ""
        return monthKey(instant, zoneId)
    }

    /** `M月D日`，用于交锋列表的日期前缀。 */
    fun monthDay(text: String?, zoneId: ZoneId = currentZoneId): String? {
        val instant = parseDateTime(text, zoneId) ?: return null
        val zdt = instant.atZone(zoneId)
        return "${zdt.monthValue}月${zdt.dayOfMonth}日"
    }

    fun dayKey(instant: Instant, zoneId: ZoneId = currentZoneId): String {
        val zdt = instant.atZone(zoneId)
        return String.format(Locale.US, "%04d-%02d-%02d", zdt.year, zdt.monthValue, zdt.dayOfMonth)
    }

    /** 与 JS `String.replace` 及 iOS `AppFormat` 相同：每个占位符只替换第一次出现。 */
    private fun formatTokens(instant: Instant, format: String, zoneId: ZoneId): String {
        val zdt = instant.atZone(zoneId)
        val replacements = listOf(
            "YYYY" to String.format(Locale.US, "%04d", zdt.year),
            "MM" to String.format(Locale.US, "%02d", zdt.monthValue),
            "DD" to String.format(Locale.US, "%02d", zdt.dayOfMonth),
            "HH" to String.format(Locale.US, "%02d", zdt.hour),
            "mm" to String.format(Locale.US, "%02d", zdt.minute),
            "ss" to String.format(Locale.US, "%02d", zdt.second),
        )
        var result = format
        for ((token, value) in replacements) {
            result = result.replaceFirst(token, value)
        }
        return result
    }
}

/** 服务端时钟偏移校准：基于服务端下发的 RFC3339 绝对时刻消除手机本地时间快慢偏差。 */
object ServerClock {
    private val lock = Any()
    private var offsetMillis: Long = 0L

    fun sync(serverTime: String?, localNow: Instant = Instant.now()) {
        val serverInstant = AppFormat.parseDateTime(serverTime) ?: return
        synchronized(lock) {
            offsetMillis = Duration.between(localNow, serverInstant).toMillis()
        }
    }

    fun now(localNow: Instant = Instant.now()): Instant {
        val delta = synchronized(lock) { offsetMillis }
        return localNow.plusMillis(delta)
    }

    fun reset() {
        synchronized(lock) {
            offsetMillis = 0L
        }
    }
}
