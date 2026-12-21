package cn.dianzaozao.zhuifen.features.messages

import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import java.net.URLDecoder
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

enum class NotificationReloadDecision {
    LOAD,
    WAIT,
    REUSE,
}

data class MessageEntry(
    val id: String,
    val title: String,
    val route: AppRoute,
    val countText: String,
    val accessibilityLabel: String,
)

/**
 * 消息 Tab 的纯逻辑：通知列表何时回源、顶部入口条目、友好时间戳，以及通知到原生路由的映射。
 * 1:1 对齐 iOS `MessageCenterRules.swift` 与小程序 `pages/message/index.vue`。
 */
object MessageCenterRules {
    /**
     * `LOAD`：需要重新加载首屏；`WAIT`：该身份的加载已在进行；`REUSE`：沿用已加载的列表。
     */
    fun resolveNotificationReload(
        identityKey: String,
        loadedIdentityKey: String,
        requestedIdentityKey: String,
        loadedScopeVersion: Int,
        scopeVersion: Int,
    ): NotificationReloadDecision {
        if (loadedIdentityKey != identityKey) {
            return if (requestedIdentityKey == identityKey) {
                NotificationReloadDecision.WAIT
            } else {
                NotificationReloadDecision.LOAD
            }
        }
        return if (loadedScopeVersion == scopeVersion) {
            NotificationReloadDecision.REUSE
        } else {
            NotificationReloadDecision.LOAD
        }
    }

    fun formatEntryCount(value: Int): String {
        val count = maxOf(0, value)
        if (count == 0) return ""
        return if (count > 99) "99+" else count.toString()
    }

    /**
     * 通知列表友好时间戳：当天显示 `HH:mm`，昨天显示「昨天 HH:mm」，同年更早显示 `MM-DD`，跨年显示 `YYYY-MM-DD`。
     */
    fun formatNotificationTime(
        createdAt: String,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        if (createdAt.isEmpty()) return ""
        val instant = AppFormat.parseDateTime(createdAt, zoneId) ?: return createdAt
        val dateZdt = instant.atZone(zoneId)
        val nowZdt = now.atZone(zoneId)
        val hhmm = String.format(Locale.US, "%02d:%02d", dateZdt.hour, dateZdt.minute)

        val dateLocal = dateZdt.toLocalDate()
        val nowLocal = nowZdt.toLocalDate()
        if (dateLocal == nowLocal) {
            return hhmm
        }
        if (dateLocal == nowLocal.minusDays(1)) {
            return "昨天 $hhmm"
        }
        if (dateLocal.year == nowLocal.year) {
            return String.format(Locale.US, "%02d-%02d", dateLocal.monthValue, dateLocal.dayOfMonth)
        }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            dateLocal.year,
            dateLocal.monthValue,
            dateLocal.dayOfMonth,
        )
    }

    fun buildMessageEntries(
        friendRequestCount: Int = 0,
        challengeCount: Int = 0,
    ): List<MessageEntry> {
        val friendsText = formatEntryCount(maxOf(0, friendRequestCount))
        val invitesText = formatEntryCount(maxOf(0, challengeCount))
        return listOf(
            MessageEntry(
                id = "friend-requests",
                title = "好友申请",
                route = AppRoute.FriendRequests,
                countText = friendsText,
                accessibilityLabel = if (friendsText.isEmpty()) {
                    "好友申请"
                } else {
                    "好友申请，$friendsText 条待处理"
                },
            ),
            MessageEntry(
                id = "challenge-invites",
                title = "约球邀请",
                route = AppRoute.Challenges(tab = ChallengeTab.RECEIVED),
                countText = invitesText,
                accessibilityLabel = if (invitesText.isEmpty()) {
                    "约球邀请"
                } else {
                    "约球邀请，$invitesText 条待回应"
                },
            ),
        )
    }

    /**
     * 通知点击后的跳转，逐条对应 `pages/message/index.vue` 的 `navigateByNotification`。
     * `data` 解析失败时返回 null（不跳转）。
     */
    fun notificationRoute(type: String, data: String): AppRoute? {
        val parsed = parseNotificationData(data) ?: return null
        val target = stringValue(parsed["target"]) ?: stringValue(parsed["url"]) ?: ""
        val matchId = longValue(parsed["match_id"])
        val challengeId = longValue(parsed["challenge_id"])

        if (target.isNotEmpty()) {
            val path = target.substringBefore('?')
            return when (path) {
                "/subPages/match/matchResult" -> {
                    if (matchId > 0L) AppRoute.MatchReport(matchId = matchId) else null
                }
                "/subPages/match/playing" -> {
                    if (matchId > 0L) AppRoute.LiveMatch(matchId = matchId) else null
                }
                "/subPages/social/friendRequests" -> AppRoute.FriendRequests
                "/subPages/social/friendList" -> AppRoute.FriendList
                "/subPages/social/challenges" -> AppRoute.Challenges(tab = ChallengeTab.RECEIVED)
                "/subPages/achievement/index" -> {
                    AppRoute.AchievementWall(gameType = queryInt(target, "game_type") ?: 0)
                }
                "/subPages/season/report" -> {
                    // 与 report.vue 的 onLoad 一致：id 为赛季 ID，game_type 缺省按 0。
                    val seasonId = queryInt(target, "id") ?: 0
                    if (seasonId <= 0) {
                        AppRoute.SeasonIndex
                    } else {
                        AppRoute.SeasonReport(
                            seasonId = seasonId.toLong(),
                            gameType = queryInt(target, "game_type") ?: 0,
                        )
                    }
                }
                else -> null
            }
        }

        // 约球通知：只打开权威详情，不替用户进入或开局。
        if (type == "challenge" && challengeId > 0L) {
            return AppRoute.ChallengeWaiting(challengeId = challengeId)
        }
        if (type == "friend_request") {
            return AppRoute.FriendRequests
        }
        return null
    }

    /** 与小程序一致：空数据视为 `{}`，非空但解析失败返回 null。 */
    private fun parseNotificationData(raw: String): JsonObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return JsonObject(emptyMap())
        val element = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull() ?: return null
        return element as? JsonObject
    }

    private fun stringValue(element: JsonElement?): String? {
        val primitive = element as? JsonPrimitive ?: return null
        return if (primitive.isString) primitive.content else null
    }

    private fun longValue(element: JsonElement?): Long {
        val primitive = element as? JsonPrimitive ?: return 0L
        if (primitive.isString) {
            return primitive.content.toLongOrNull() ?: 0L
        }
        return primitive.longOrNull ?: primitive.doubleOrNull?.toLong() ?: 0L
    }

    private fun queryInt(target: String, key: String): Int? {
        val queryStart = target.indexOf('?')
        if (queryStart < 0) return null
        val query = target.substring(queryStart + 1).substringBefore('#')
        if (query.isEmpty()) return null
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val eqIndex = pair.indexOf('=')
            val rawName = if (eqIndex >= 0) pair.substring(0, eqIndex) else pair
            val name = decodeQueryComponent(rawName)
            if (name == key) {
                val rawValue = if (eqIndex >= 0) pair.substring(eqIndex + 1) else ""
                return decodeQueryComponent(rawValue).toIntOrNull()
            }
        }
        return null
    }

    private fun decodeQueryComponent(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}
