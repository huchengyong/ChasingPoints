package cn.dianzaozao.zhuifen.features.home

import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.app.CurrentMatchInfo
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.ServerClock
import cn.dianzaozao.zhuifen.core.session.UserInfo
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueReward
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import cn.dianzaozao.zhuifen.features.ranking.LeaderboardItem
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 首页展示规则，逐条对应小程序 `utils/home-index.js`、`challenge-view.js`、
 * `user-homepage.js` 及 iOS `HomeRules.swift`。
 */
object HomeRules {
    const val NEARBY_RADIUS_METERS: Int = 5000
    const val NEARBY_LIMIT: Int = 3
    const val NEARBY_REFRESH_INTERVAL_MS: Long = 3L * 60L * 1000L

    private val MATCH_MODE_TEXT: Map<String, String> = mapOf(
        "ranked" to "排位",
        "practice" to "练习",
    )

    // MARK: - 问候语

    /** 按本地小时划分时段，对应 `resolveHomeGreeting`。 */
    fun greeting(hour: Int): String = when {
        hour in 0 until 5 -> "夜深了"
        hour in 5 until 11 -> "早上好"
        hour in 11 until 13 -> "中午好"
        hour in 13 until 18 -> "下午好"
        else -> "晚上好"
    }

    // MARK: - 我的对局

    /** 时长文案，对应 `utils/user-homepage.js` 的 `formatDuration`。 */
    fun formatDuration(durationSeconds: Long): String {
        if (durationSeconds <= 0L) return "0分"

        val totalMinutes = durationSeconds / 60L
        if (totalMinutes < 1L) return "${durationSeconds}秒"
        if (totalMinutes < 60L) return "${totalMinutes}分"

        val hours = totalMinutes / 60L
        val remainMinutes = totalMinutes % 60L
        if (hours < 24L) {
            return if (remainMinutes > 0L) "${hours}小时${remainMinutes}分" else "${hours}小时"
        }

        val days = hours / 24L
        val remainHours = hours % 24L
        return if (remainHours > 0L) "${days}天${remainHours}小时" else "${days}天"
    }

    /** 当前对局卡；`null` 表示没有需要继续的对局。 */
    fun ongoingMatchCard(match: CurrentMatchInfo?, currentUser: UserInfo?): HomeMatchCard? {
        if (match == null) return null

        val viewerRole = match.viewerRole ?: "player1"
        val isReferee = viewerRole == "referee"
        val isPending = match.finishState == "pending_confirmation"
        val viewerIndex = if (viewerRole == "player2") 1 else 0
        val players = participants(match, currentUser = currentUser, viewerRole = viewerRole)
        val modeText = match.matchMode?.let { MATCH_MODE_TEXT[it] }.orEmpty()
        val gameTypeName = match.gameTypeName.trim()
        val metaText = listOf(gameTypeName.ifEmpty { "台球" }, modeText)
            .filter { it.isNotEmpty() }
            .joinToString(" · ")

        return HomeMatchCard(
            id = match.id,
            isReferee = isReferee,
            isPending = isPending,
            statusText = when {
                isPending -> "待确认结束"
                isReferee -> "执裁中"
                else -> "进行中"
            },
            metaText = metaText,
            durationText = formatDuration(match.durationSeconds),
            players = players.mapIndexed { index, player ->
                HomeMatchPlayer(
                    id = player.id,
                    name = player.name,
                    avatar = player.avatar,
                    score = player.score,
                    isMe = !isReferee && index == viewerIndex,
                )
            },
            actionLabel = when {
                isPending -> "处理结束确认"
                isReferee -> "进入裁判记分"
                else -> "继续对局"
            },
        )
    }

    private data class RawParticipant(
        val id: Long,
        val name: String,
        val avatar: String,
        val score: Int,
    )

    /** 对应 `resolveMatchParticipants`：玩家顺序固定为 player1 / player2。 */
    private fun participants(
        match: CurrentMatchInfo,
        currentUser: UserInfo?,
        viewerRole: String,
    ): List<RawParticipant> {
        val viewerId = currentUser?.id ?: 0L
        val viewerName = currentUser?.nickname.orEmpty().trim()
        val viewerAvatar = currentUser?.avatar.orEmpty().trim()

        var player1Id = match.player1Id
        var player1Name = match.player1Name.trim()
        var player1Avatar = match.player1Avatar.trim()
        var player2Id = match.player2Id
        var player2Name = match.player2Name.trim()
        var player2Avatar = match.player2Avatar.trim()

        if (player1Name.isEmpty() && viewerRole == "player1") {
            if (player1Id == 0L) player1Id = viewerId
            player1Name = viewerName.ifEmpty { "我" }
            if (player1Avatar.isEmpty()) player1Avatar = viewerAvatar
        }
        if (player2Name.isEmpty() && viewerRole == "player2") {
            if (player2Id == 0L) player2Id = viewerId
            player2Name = viewerName.ifEmpty { "我" }
            if (player2Avatar.isEmpty()) player2Avatar = viewerAvatar
        }
        if (player1Name.isEmpty() && viewerRole == "player2") {
            if (player1Id == 0L) player1Id = match.opponentId ?: 0L
            val opponentName = match.opponentName.trim()
            player1Name = opponentName.ifEmpty { "玩家1" }
            if (player1Avatar.isEmpty()) player1Avatar = match.opponentAvatar.orEmpty().trim()
        }
        if (player2Name.isEmpty() && viewerRole != "player2") {
            if (player2Id == 0L) player2Id = match.opponentId ?: 0L
            val opponentName = match.opponentName.trim()
            player2Name = opponentName.ifEmpty { "玩家2" }
            if (player2Avatar.isEmpty()) player2Avatar = match.opponentAvatar.orEmpty().trim()
        }

        if (player1Name.isEmpty()) player1Name = "玩家1"
        if (player2Name.isEmpty()) player2Name = "玩家2"

        var player1Score = match.myScore
        var player2Score = match.opponentScore
        if (viewerRole == "player2") {
            player1Score = match.opponentScore
            player2Score = match.myScore
        }

        return listOf(
            RawParticipant(player1Id, player1Name, player1Avatar, player1Score),
            RawParticipant(player2Id, player2Name, player2Avatar, player2Score),
        )
    }

    // MARK: - 约球

    /** 约球待办卡；不认识的状态返回 `null`，不展示空卡。 */
    fun challengeQuickCard(
        challenge: ChallengeInfo?,
        userId: Long,
        serverTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): HomeChallengeCard? {
        if (challenge == null) return null
        val status = challenge.status
        val viewerId = max(userId, 0L)
        val waitingUserId = max(challenge.waitingUserId ?: 0L, 0L)
        val isSender = challenge.fromUserId == viewerId

        val title: String
        var needsAction = false
        when (status) {
            6 -> {
                title = "对局进行中"
            }
            1 -> {
                if (waitingUserId == viewerId) {
                    title = "你已进入，等待对方"
                } else if (waitingUserId > 0L) {
                    title = "对方已进入，等你开始"
                    needsAction = true
                } else {
                    title = "已约好，待进入"
                }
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
            challengeSchedule(challenge, serverTime = serverTime, zoneId = zoneId),
        ).filter { it.isNotEmpty() }.joinToString(" · ")

        return HomeChallengeCard(
            challengeId = challenge.id,
            matchId = matchId,
            title = title,
            needsAction = needsAction,
            subText = subText,
            actionLabel = if (matchId > 0L) "继续对局" else "查看",
        )
    }

    /** `今天 16:00—17:00` 或 `昨天 23:00—次日 01:00`；日期按服务端时间换算。 */
    fun challengeSchedule(
        challenge: ChallengeInfo?,
        serverTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val startAt = challenge?.scheduledStartAt?.takeIf { it.isNotEmpty() } ?: return ""
        val start = AppFormat.parseDateTime(startAt, zoneId) ?: return ""
        val now = resolveBaseInstant(serverTime, zoneId)
        val day = challengeDayLabel(start, now = now, zoneId = zoneId)
        val startTime = AppFormat.clock(start, zoneId)

        val endAt = challenge.scheduledEndAt?.takeIf { it.isNotEmpty() } ?: return "$day $startTime"
        val end = AppFormat.parseDateTime(endAt, zoneId) ?: return "$day $startTime"

        val startDay = start.atZone(zoneId).toLocalDate()
        val endDay = end.atZone(zoneId).toLocalDate()
        val spanDays = ChronoUnit.DAYS.between(startDay, endDay)
        if (spanDays == 0L) {
            return "$day $startTime—${AppFormat.clock(end, zoneId)}"
        }
        val endPrefix = if (spanDays == 1L) "次日" else challengeDayLabel(end, now = now, zoneId = zoneId)
        return "$day $startTime—$endPrefix ${AppFormat.clock(end, zoneId)}"
    }

    /** 相对日期文案：今天 / 明天 / 昨天 / M月D日（跨年带年份）。 */
    fun challengeDayLabel(
        scheduledDate: String,
        serverTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val target = AppFormat.parseDateTime(scheduledDate, zoneId) ?: return ""
        val now = resolveBaseInstant(serverTime, zoneId)
        return challengeDayLabel(target, now = now, zoneId = zoneId)
    }

    private fun challengeDayLabel(
        target: Instant,
        now: Instant,
        zoneId: ZoneId,
    ): String {
        val todayDate = now.atZone(zoneId).toLocalDate()
        val targetDate = target.atZone(zoneId).toLocalDate()
        val dayDiff = ChronoUnit.DAYS.between(todayDate, targetDate)
        return when (dayDiff) {
            0L -> "今天"
            1L -> "明天"
            -1L -> "昨天"
            else -> if (targetDate.year == todayDate.year) {
                "${targetDate.monthValue}月${targetDate.dayOfMonth}日"
            } else {
                "${targetDate.year}年${targetDate.monthValue}月${targetDate.dayOfMonth}日"
            }
        }
    }

    private fun resolveBaseInstant(serverTime: String, zoneId: ZoneId): Instant {
        if (serverTime.isNotEmpty()) {
            AppFormat.parseDateTime(serverTime, zoneId)?.let { return it }
        }
        return ServerClock.now()
    }

    // MARK: - 排行榜

    /** 「我」的名次文案，对应 `formatHomeMyRanking` 与 iOS `HomeRules.myRankingText`。 */
    fun myRankingText(ranking: LeaderboardItem?): String {
        if (ranking == null || ranking.rank <= 0) {
            return "暂未上榜，打一场排位赛开始积分"
        }
        val parts = mutableListOf("第 ${ranking.rank} 名")
        if (ranking.rankName.isNotEmpty()) {
            parts.add(ranking.rankName)
        }
        parts.add("${ranking.rankScore} 分")
        return parts.joinToString(" · ")
    }

    // MARK: - 附近球房

    /** 经纬度为 0 视为没有位置信息，不请求附近球房。 */
    fun nearbyVenueParams(coordinate: Coordinate?): HomeNearbyVenueParams? {
        if (coordinate == null || coordinate.latitude == 0.0 || coordinate.longitude == 0.0) return null
        return HomeNearbyVenueParams(
            latitude = coordinate.latitude,
            longitude = coordinate.longitude,
            radius = NEARBY_RADIUS_METERS,
            limit = NEARBY_LIMIT,
        )
    }

    /** 首次进入、超过刷新间隔或用户主动刷新时才重新定位。 */
    fun shouldReloadNearby(force: Boolean, lastAttemptAt: Instant?, now: Instant): Boolean {
        if (force) return true
        if (lastAttemptAt == null) return true
        return Duration.between(lastAttemptAt, now).toMillis() >= NEARBY_REFRESH_INTERVAL_MS
    }

    /** 距离文案，对应 `formatHomeVenueDistance`。 */
    fun venueDistance(meters: Double?): String {
        if (meters == null || meters <= 0.0) return ""
        if (meters < 1000.0) return "${meters.roundToInt()}m"
        return String.format(Locale.US, "%.1fkm", meters / 1000.0)
    }

    /** 附近球房空态；奖励活动是否可领取决定是否引导领取 VIP。 */
    fun venueEmptyAction(rewardStatus: FavoriteVenueRewardStatus?): HomeVenueEmptyAction =
        if (FavoriteVenueReward.isClaimable(rewardStatus)) {
            HomeVenueEmptyAction(
                text = "添加球馆领取VIP",
                desc = "审核通过后 VIP 自动到账",
            )
        } else {
            HomeVenueEmptyAction(
                text = "添加球馆",
                desc = "审核通过后会展示给附近球友",
            )
        }
}
