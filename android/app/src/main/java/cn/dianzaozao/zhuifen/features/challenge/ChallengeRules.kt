package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.ServerClock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * 约球规则：与后端 `challenge_time.go`、小程序 `utils/challenge-time.js` 及 iOS `ChallengeRules.swift` 保持一致。
 * 起止时刻与过期判定使用服务端绝对时刻，显示与选时跟随设备当前本地时区。
 */
object ChallengeRules {
    data class DayOption(
        val value: Int,
        val label: String,
        val date: String,
    ) {
        val id: Int
            get() = value
    }

    data class EndDurationOption(
        val durationHours: Int,
        val endAt: String,
        val label: String,
    ) {
        val id: Int
            get() = durationHours
    }

    data class Slot(
        val dayOffset: Int,
        val startHour: Int,
        val durationHours: Int,
        val scheduledDate: String,
        val scheduledStartAt: String,
        val scheduledEndAt: String,
    )

    private const val HOUR_SECONDS: Long = 3_600L
    private const val DAY_SECONDS: Long = 24L * HOUR_SECONDS
    private const val MAX_ADVANCE_SECONDS: Long = 72L * HOUR_SECONDS
    private const val MIN_DURATION_HOURS: Int = 1
    private const val MAX_DURATION_HOURS: Int = 24

    // region 时间

    private fun resolveBaseInstant(serverTime: String, zoneId: ZoneId): Instant {
        if (serverTime.isNotEmpty()) {
            AppFormat.parseDateTime(serverTime, zoneId = zoneId)?.let { return it }
        }
        return ServerClock.now()
    }

    private fun localDateForOffset(nowInstant: Instant, dayOffset: Int, zoneId: ZoneId): LocalDate =
        nowInstant.atZone(zoneId).toLocalDate().plusDays(dayOffset.toLong())

    private fun isValidStartHour(
        nowInstant: Instant,
        dayOffset: Int,
        hour: Int,
        zoneId: ZoneId,
    ): Boolean {
        val localDate = localDateForOffset(nowInstant, dayOffset, zoneId)
        val start = localDate.atTime(hour, 0).atZone(zoneId).toInstant()
        val endMin = start.plusSeconds(HOUR_SECONDS)
        return endMin.isAfter(nowInstant) &&
            !start.isBefore(nowInstant.minusSeconds(DAY_SECONDS)) &&
            !start.isAfter(nowInstant.plusSeconds(MAX_ADVANCE_SECONDS))
    }

    /** 按服务端当前绝对时刻在目标本地时区下的相对天数计算 `YYYY-MM-DD`。 */
    fun computeScheduledDate(
        serverTime: String,
        dayOffset: Int,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val nowInstant = resolveBaseInstant(serverTime, zoneId)
        val targetDate = localDateForOffset(nowInstant, dayOffset, zoneId)
        return AppFormat.dayKey(targetDate.atStartOfDay(zoneId).toInstant(), zoneId = zoneId)
    }

    /** 指定本地日期可选择的整点小时列表，满足 `endMin > now` 且 `start <= now + 72h`。 */
    fun availableStartHours(
        serverTime: String,
        dayOffset: Int,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): List<Int> {
        val nowInstant = resolveBaseInstant(serverTime, zoneId)
        return (0..23).filter { hour -> isValidStartHour(nowInstant, dayOffset, hour, zoneId) }
    }

    /** 构造带本地偏移的 RFC3339 起止时间窗口。 */
    fun buildWindow(
        localDate: String,
        startHour: Int,
        durationHours: Int = 1,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): Pair<String, String> {
        val parts = localDate.trim().split("-")
        if (parts.size != 3 || startHour !in 0..23) return "" to ""
        val year = parts[0].toIntOrNull() ?: return "" to ""
        val month = parts[1].toIntOrNull() ?: return "" to ""
        val day = parts[2].toIntOrNull() ?: return "" to ""
        val start = runCatching {
            LocalDate.of(year, month, day).atTime(startHour, 0).atZone(zoneId).toInstant()
        }.getOrNull() ?: return "" to ""
        val clampedDuration = min(max(durationHours, MIN_DURATION_HOURS), MAX_DURATION_HOURS)
        val end = start.plusSeconds(clampedDuration.toLong() * HOUR_SECONDS)
        return AppFormat.formatIso8601(start, zoneId = zoneId) to AppFormat.formatIso8601(end, zoneId = zoneId)
    }

    /** 默认选择下一个可用本地整点及 1 小时区间（返回 RFC3339 起止时刻）。 */
    fun defaultSlot(
        serverTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): Slot {
        val nowInstant = resolveBaseInstant(serverTime, zoneId)
        for (dayOffset in 0..3) {
            val hours = availableStartHours(serverTime = serverTime, dayOffset = dayOffset, zoneId = zoneId)
            if (hours.isEmpty()) continue
            val targetDate = localDateForOffset(nowInstant, dayOffset, zoneId)
            val preferred = hours.filter { hour ->
                val start = targetDate.atTime(hour, 0).atZone(zoneId).toInstant()
                !start.isBefore(nowInstant)
            }
            if (dayOffset == 0 && preferred.isEmpty()) continue
            val startHour = if (preferred.isEmpty()) hours.first() else preferred.first()
            val scheduledDate = computeScheduledDate(serverTime = serverTime, dayOffset = dayOffset, zoneId = zoneId)
            val (startAt, endAt) = buildWindow(
                localDate = scheduledDate,
                startHour = startHour,
                durationHours = 1,
                zoneId = zoneId,
            )
            return Slot(
                dayOffset = dayOffset,
                startHour = startHour,
                durationHours = 1,
                scheduledDate = scheduledDate,
                scheduledStartAt = startAt,
                scheduledEndAt = endAt,
            )
        }
        val scheduledDate = computeScheduledDate(serverTime = serverTime, dayOffset = 1, zoneId = zoneId)
        val (startAt, endAt) = buildWindow(
            localDate = scheduledDate,
            startHour = 0,
            durationHours = 1,
            zoneId = zoneId,
        )
        return Slot(
            dayOffset = 1,
            startHour = 0,
            durationHours = 1,
            scheduledDate = scheduledDate,
            scheduledStartAt = startAt,
            scheduledEndAt = endAt,
        )
    }

    /** 目标时刻相对当前本地自然日的天数差。 */
    fun dayOffsetOfDateTime(
        serverTime: String,
        targetDateTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): Int? {
        val target = AppFormat.parseDateTime(targetDateTime, zoneId = zoneId) ?: return null
        val nowInstant = resolveBaseInstant(serverTime, zoneId)
        val today = nowInstant.atZone(zoneId).toLocalDate()
        val targetDay = target.atZone(zoneId).toLocalDate()
        return ChronoUnit.DAYS.between(today, targetDay).toInt()
    }

    /** 结束时间选项（时长 1~24 小时，跨当地午夜附「次日 HH:mm」）。 */
    fun endDurationOptions(
        startAt: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): List<EndDurationOption> {
        val start = AppFormat.parseDateTime(startAt, zoneId = zoneId) ?: return emptyList()
        val startDayKey = AppFormat.dayKey(start, zoneId = zoneId)
        return (MIN_DURATION_HOURS..MAX_DURATION_HOURS).map { hours ->
            val end = start.plusSeconds(hours.toLong() * HOUR_SECONDS)
            val endDayKey = AppFormat.dayKey(end, zoneId = zoneId)
            val timeText = AppFormat.clock(end, zoneId = zoneId)
            val label = if (endDayKey == startDayKey) timeText else "次日 $timeText"
            EndDurationOption(
                durationHours = hours,
                endAt = AppFormat.formatIso8601(end, zoneId = zoneId),
                label = label,
            )
        }
    }

    fun hourLabel(hour: Int): String = String.format(Locale.US, "%02d:00", hour)

    /** 服务端时间缺失时的本地兜底 RFC3339 串。 */
    fun localServerTime(
        now: Instant,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String = AppFormat.formatIso8601(now, zoneId = zoneId)

    /** 发起页可选日期（72 小时窗口覆盖今天到第 3 天）。 */
    fun dayOptions(
        serverTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): List<DayOption> {
        val nowInstant = resolveBaseInstant(serverTime, zoneId)
        return (0..3).mapNotNull { offset ->
            val hours = availableStartHours(serverTime = serverTime, dayOffset = offset, zoneId = zoneId)
            if (hours.isEmpty()) return@mapNotNull null
            val targetDate = localDateForOffset(nowInstant, offset, zoneId)
            val label = when (offset) {
                0 -> "今天"
                1 -> "明天"
                2 -> "后天"
                else -> "${targetDate.monthValue}月${targetDate.dayOfMonth}日"
            }
            DayOption(
                value = offset,
                label = label,
                date = AppFormat.dayKey(targetDate.atStartOfDay(zoneId).toInstant(), zoneId = zoneId),
            )
        }
    }

    // endregion

    // region 展示

    /** 相对日期文案：今天 / 明天 / 昨天 / M月D日（跨年带年份）。 */
    fun dayLabel(
        targetDateTime: String,
        serverTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val target = AppFormat.parseDateTime(targetDateTime, zoneId = zoneId) ?: return ""
        val nowInstant = resolveBaseInstant(serverTime, zoneId)
        return dayLabel(target = target, now = nowInstant, zoneId = zoneId)
    }

    fun dayLabel(
        target: Instant,
        now: Instant,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val nowDate = now.atZone(zoneId).toLocalDate()
        val targetDate = target.atZone(zoneId).toLocalDate()
        val dayDiff = ChronoUnit.DAYS.between(nowDate, targetDate).toInt()
        if (dayDiff == 0) return "今天"
        if (dayDiff == 1) return "明天"
        if (dayDiff == -1) return "昨天"
        if (targetDate.year == nowDate.year) {
            return "${targetDate.monthValue}月${targetDate.dayOfMonth}日"
        }
        return "${targetDate.year}年${targetDate.monthValue}月${targetDate.dayOfMonth}日"
    }

    /** 卡片/详情的本地预约时间行：`今天 16:00—17:00` 或 `今天 23:00—次日 01:00`。 */
    fun schedule(
        challenge: ChallengeInfo?,
        serverTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val startAt = challenge?.scheduledStartAt?.takeIf { it.isNotEmpty() } ?: return ""
        val start = AppFormat.parseDateTime(startAt, zoneId = zoneId) ?: return ""
        val nowInstant = resolveBaseInstant(serverTime, zoneId)
        val day = dayLabel(target = start, now = nowInstant, zoneId = zoneId)
        val startTime = AppFormat.clock(start, zoneId = zoneId)
        val endAt = challenge.scheduledEndAt?.takeIf { it.isNotEmpty() }
            ?: return "$day $startTime"
        val end = AppFormat.parseDateTime(endAt, zoneId = zoneId)
            ?: return "$day $startTime"
        val spanDays = ChronoUnit.DAYS.between(
            start.atZone(zoneId).toLocalDate(),
            end.atZone(zoneId).toLocalDate(),
        ).toInt()
        if (spanDays == 0) {
            return "$day $startTime—${AppFormat.clock(end, zoneId = zoneId)}"
        }
        val endPrefix = if (spanDays == 1) "次日" else dayLabel(target = end, now = nowInstant, zoneId = zoneId)
        return "$day $startTime—$endPrefix ${AppFormat.clock(end, zoneId = zoneId)}"
    }

    /** 失效提示：未过期按设备本地时区展示「明天 HH:mm 失效」，已过期展示「已失效」。 */
    fun expiry(
        challenge: ChallengeInfo?,
        serverTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val expiresAt = challenge?.expiresAt?.takeIf { it.isNotEmpty() } ?: return ""
        val expiry = AppFormat.parseDateTime(expiresAt, zoneId = zoneId) ?: return "已失效"
        val nowInstant = resolveBaseInstant(serverTime, zoneId)
        if (!nowInstant.isBefore(expiry)) return "已失效"
        return "${dayLabel(target = expiry, now = nowInstant, zoneId = zoneId)} ${AppFormat.clock(expiry, zoneId = zoneId)} 失效"
    }

    /** 首页/活动卡及等待页使用的绝对时刻过期判定。 */
    fun isExpired(
        status: Int,
        expiresAt: String?,
        serverTime: String,
    ): Boolean {
        if (status == 3) return true
        if (status != 0 && status != 1) return false
        val expiryText = expiresAt?.takeIf { it.isNotEmpty() } ?: return false
        val expiry = AppFormat.parseDateTime(expiryText) ?: return false
        val nowInstant = if (serverTime.isNotEmpty()) {
            AppFormat.parseDateTime(serverTime) ?: ServerClock.now()
        } else {
            ServerClock.now()
        }
        return !nowInstant.isBefore(expiry)
    }

    /** 约球待办卡；不认识的状态返回 null。 */
    fun quickCard(
        challenge: ChallengeInfo?,
        userId: Long,
        serverTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): ChallengeQuickCard? {
        if (challenge == null) return null
        val status = challenge.status
        val viewerId = max(userId, 0L)
        val waitingUserId = max(challenge.waitingUserId ?: 0L, 0L)
        val isSender = challenge.fromUserId == viewerId

        val title: String
        var needsAction = false
        when (status) {
            6 -> title = "对局进行中"
            1 -> when {
                waitingUserId == viewerId -> title = "你已进入，等待对方"
                waitingUserId > 0L -> {
                    title = "对方已进入，等你开始"
                    needsAction = true
                }
                else -> title = "已约好，待进入"
            }
            0 -> {
                title = if (isSender) "等待对方回应" else "收到约球邀请"
                needsAction = !isSender
            }
            else -> return null
        }

        val matchId = if (status == 6) max(challenge.matchId ?: 0L, 0L) else 0L
        val opponentName = (if (isSender) challenge.toNickname else challenge.fromNickname).trim()
        val modeText = if (challenge.matchMode == "practice") "练习" else "排位"
        val subText = listOf(
            opponentName.ifEmpty { "球友" },
            GameTypeCatalog.label(challenge.gameType),
            modeText,
            schedule(challenge, serverTime = serverTime, zoneId = zoneId),
        ).filter { it.isNotEmpty() }.joinToString(" · ")

        return ChallengeQuickCard(
            challengeId = challenge.id,
            matchId = matchId,
            title = title,
            needsAction = needsAction,
            subText = subText,
            actionLabel = if (matchId > 0L) "继续对局" else "查看",
        )
    }

    fun opponent(item: ChallengeInfo, userId: Long): ChallengeListItemView {
        val isSent = userId > 0L && item.fromUserId == userId
        return if (isSent) {
            ChallengeListItemView(
                direction = ChallengeListItemView.Direction.SENT,
                opponentId = item.toUserId,
                nickname = item.toNickname,
                avatar = item.toAvatar,
            )
        } else {
            ChallengeListItemView(
                direction = ChallengeListItemView.Direction.RECEIVED,
                opponentId = item.fromUserId,
                nickname = item.fromNickname,
                avatar = item.fromAvatar,
            )
        }
    }

    fun isMineReceivedPending(item: ChallengeInfo, userId: Long): Boolean =
        item.toUserId == userId && item.status == 0

    fun isMineSentPending(item: ChallengeInfo, userId: Long): Boolean =
        item.fromUserId == userId && item.status == 0

    fun isTerminal(item: ChallengeInfo): Boolean =
        item.status in setOf(2, 3, 4, 5, 7, 8)

    fun statusLabel(item: ChallengeInfo, userId: Long): String = when (item.status) {
        0 -> if (item.fromUserId == userId) "等待回应" else "待你回应"
        1 -> {
            val waitingUserId = max(item.waitingUserId ?: 0L, 0L)
            when {
                waitingUserId == userId -> "等待对方进入"
                waitingUserId > 0L -> "对方已进入"
                else -> "已接受"
            }
        }
        6 -> "对局进行中"
        2 -> "已拒绝"
        3 -> "已失效"
        4 -> "已取消"
        5 -> "已放弃"
        7 -> "已完成"
        8 -> "对局已取消"
        else -> ""
    }

    fun emptyText(tab: ChallengeTab): String = when (tab) {
        ChallengeTab.RECEIVED -> "还没有人约你"
        ChallengeTab.SENT -> "暂无进行中的约球"
        ChallengeTab.HISTORY -> "暂无约球记录"
    }

    fun matchModeLabel(value: String?): String =
        if (value == "practice") "练习" else "排位"

    /** 昵称为空时显示「球友」。 */
    fun displayName(value: String): String =
        value.trim().ifEmpty { "球友" }

    fun matchModeHint(value: String, vitalityGateEnabled: Boolean = false): String {
        if (value == "ranked") {
            return if (vitalityGateEnabled) {
                "排位赛公开展示并计入段位，负场扣 1 点活力（定级赛前 10 场不扣），双方进入后单方滑动即可结束"
            } else {
                "排位赛公开展示并计入段位，双方进入后单方滑动即可结束"
            }
        }
        return "练习赛不计段位，仅记录战绩，双方进入后即可开局"
    }

    // endregion

    // region 入口

    fun buildPayload(
        targetUserId: Long,
        recordId: Long = 0L,
        gameType: Int,
        message: String,
    ): ChallengeEntryPayload {
        val resolved = when {
            targetUserId > 0L -> targetUserId
            recordId > 0L -> recordId
            else -> 0L
        }
        return ChallengeEntryPayload(toUserId = resolved, gameType = gameType, message = message)
    }

    fun resolveAction(item: ChallengeInfo): ChallengeEntryAction {
        val matchId = max(item.matchId ?: 0L, 0L)
        if (item.status == 1 && matchId > 0L) {
            return ChallengeEntryAction(
                kind = ChallengeEntryAction.Kind.VIEW_MATCH,
                label = "查看对局",
                matchId = matchId,
            )
        }
        if (item.status == 1 && matchId == 0L) {
            return ChallengeEntryAction(
                kind = ChallengeEntryAction.Kind.OFFLINE_START,
                label = "线下扫码开局",
                matchId = 0L,
            )
        }
        return ChallengeEntryAction(
            kind = ChallengeEntryAction.Kind.REPORT,
            label = "查看PK报表",
            matchId = matchId,
        )
    }

    fun buildStartContext(
        item: ChallengeInfo,
        opponent: ChallengeListItemView,
    ): ChallengeStartContext? {
        if (resolveAction(item).kind != ChallengeEntryAction.Kind.OFFLINE_START) return null
        val name = opponent.nickname.trim()
        val gameType = item.gameType
        return ChallengeStartContext(
            challengeId = item.id,
            opponentId = opponent.opponentId,
            opponentName = name.ifEmpty { "球友" },
            opponentAvatar = opponent.avatar,
            gameType = if (gameType > 0) gameType else 3,
        )
    }

    // endregion
}
