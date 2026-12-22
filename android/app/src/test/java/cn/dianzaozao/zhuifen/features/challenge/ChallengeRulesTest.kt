package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 约球纯规则单测，1:1 对齐 iOS `ChallengeRulesTests.swift`。 */
class ChallengeRulesTest {
    private fun tzIso(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int = 0,
        zoneId: ZoneId,
    ): String {
        val instant = LocalDateTime.of(year, month, day, hour, minute, 0).atZone(zoneId).toInstant()
        return AppFormat.formatIso8601(instant, zoneId = zoneId)
    }

    @Test
    fun computeScheduledDateShiftsByDayOffsetAcrossTimeZones() {
        val la = ZoneId.of("America/Los_Angeles")
        val base = tzIso(2026, 8, 25, 15, 20, zoneId = la)
        assertEquals("2026-08-25", ChallengeRules.computeScheduledDate(serverTime = base, dayOffset = 0, zoneId = la))
        assertEquals("2026-08-26", ChallengeRules.computeScheduledDate(serverTime = base, dayOffset = 1, zoneId = la))
        assertEquals(
            "2026-09-02",
            ChallengeRules.computeScheduledDate(
                serverTime = tzIso(2026, 8, 31, 23, 0, zoneId = la),
                dayOffset = 2,
                zoneId = la,
            ),
        )
    }

    @Test
    fun availableStartHoursEnforces72hWindowAcrossTimeZones() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val base = tzIso(2026, 8, 25, 15, 20, zoneId = tokyo)
        assertEquals(15, ChallengeRules.availableStartHours(serverTime = base, dayOffset = 0, zoneId = tokyo).first())
        assertEquals(24, ChallengeRules.availableStartHours(serverTime = base, dayOffset = 1, zoneId = tokyo).size)
        assertEquals(15, ChallengeRules.availableStartHours(serverTime = base, dayOffset = 3, zoneId = tokyo).last())
        assertEquals(4, ChallengeRules.dayOptions(serverTime = base, zoneId = tokyo).size)
    }

    @Test
    fun defaultSlotPicksNextFullHourAndRollsToTomorrow() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val s1 = ChallengeRules.defaultSlot(serverTime = tzIso(2026, 8, 25, 15, 20, zoneId = shanghai), zoneId = shanghai)
        assertEquals(0, s1.dayOffset)
        assertEquals(16, s1.startHour)
        assertEquals("2026-08-25", s1.scheduledDate)

        val s2 = ChallengeRules.defaultSlot(serverTime = tzIso(2026, 8, 25, 16, 0, zoneId = shanghai), zoneId = shanghai)
        assertEquals(0, s2.dayOffset)
        assertEquals(16, s2.startHour)

        val s3 = ChallengeRules.defaultSlot(serverTime = tzIso(2026, 8, 25, 23, 20, zoneId = shanghai), zoneId = shanghai)
        assertEquals(1, s3.dayOffset)
        assertEquals(0, s3.startHour)
        assertEquals("2026-08-26", s3.scheduledDate)
    }

    @Test
    fun endDurationOptionsCovers24HoursWithMidnightLabel() {
        val utc = ZoneOffset.UTC
        val options = ChallengeRules.endDurationOptions(
            startAt = tzIso(2026, 8, 25, 23, 0, zoneId = utc),
            zoneId = utc,
        )
        assertEquals(24, options.size)
        assertEquals(1, options.first().durationHours)
        assertEquals("次日 00:00", options.first().label)
        assertEquals("09:00", ChallengeRules.hourLabel(9))
    }

    @Test
    fun dayLabelFollowsLocalDateAcrossMidnightAndYears() {
        val la = ZoneId.of("America/Los_Angeles")
        assertEquals(
            "今天",
            ChallengeRules.dayLabel(tzIso(2026, 8, 25, 16, zoneId = la), tzIso(2026, 8, 25, 21, zoneId = la), la),
        )
        assertEquals(
            "昨天",
            ChallengeRules.dayLabel(tzIso(2026, 8, 25, 23, zoneId = la), tzIso(2026, 8, 26, 0, 30, zoneId = la), la),
        )
        assertEquals(
            "明天",
            ChallengeRules.dayLabel(tzIso(2026, 8, 26, 10, zoneId = la), tzIso(2026, 8, 25, 12, zoneId = la), la),
        )
        assertEquals(
            "8月27日",
            ChallengeRules.dayLabel(tzIso(2026, 8, 27, 10, zoneId = la), tzIso(2026, 8, 25, 12, zoneId = la), la),
        )
        assertEquals(
            "8月25日",
            ChallengeRules.dayLabel(tzIso(2026, 8, 25, 10, zoneId = la), tzIso(2026, 8, 27, 12, zoneId = la), la),
        )
        assertEquals(
            "2025年12月31日",
            ChallengeRules.dayLabel(tzIso(2025, 12, 31, 10, zoneId = la), tzIso(2027, 1, 2, 12, zoneId = la), la),
        )
    }

    @Test
    fun scheduleLineComposesLocalDayAndTimeRange() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val la = ZoneId.of("America/Los_Angeles")
        val today = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(
                scheduledStartAt = "2026-08-25T16:00:00+08:00",
                scheduledEndAt = "2026-08-25T17:00:00+08:00",
            ),
        )
        assertEquals(
            "今天 16:00—17:00",
            ChallengeRules.schedule(today, serverTime = tzIso(2026, 8, 25, 12, zoneId = shanghai), zoneId = shanghai),
        )
        assertEquals(
            "今天 01:00—02:00",
            ChallengeRules.schedule(today, serverTime = tzIso(2026, 8, 25, 12, zoneId = la), zoneId = la),
        )

        val overnight = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(
                scheduledStartAt = tzIso(2026, 8, 25, 23, zoneId = shanghai),
                scheduledEndAt = tzIso(2026, 8, 26, 1, zoneId = shanghai),
            ),
        )
        assertEquals(
            "昨天 23:00—次日 01:00",
            ChallengeRules.schedule(
                overnight,
                serverTime = tzIso(2026, 8, 26, 0, 30, zoneId = shanghai),
                zoneId = shanghai,
            ),
        )
    }

    @Test
    fun expiryCopyFormatsLocalExpiryAndExpiredAfter() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val tomorrow = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(expiresAt = tzIso(2026, 8, 26, 5, zoneId = shanghai)),
        )
        assertEquals(
            "明天 05:00 失效",
            ChallengeRules.expiry(tomorrow, serverTime = tzIso(2026, 8, 25, 21, zoneId = shanghai), zoneId = shanghai),
        )
        assertEquals(
            "今天 05:00 失效",
            ChallengeRules.expiry(tomorrow, serverTime = tzIso(2026, 8, 26, 0, 30, zoneId = shanghai), zoneId = shanghai),
        )
        assertEquals(
            "已失效",
            ChallengeRules.expiry(tomorrow, serverTime = tzIso(2026, 8, 26, 5, zoneId = shanghai), zoneId = shanghai),
        )
        assertTrue(ChallengeRules.isExpired(status = 0, expiresAt = "2026-08-26T05:00:00+08:00", serverTime = "2026-08-25T21:00:00Z"))
        assertFalse(ChallengeRules.isExpired(status = 0, expiresAt = "2026-08-26T05:00:00+08:00", serverTime = "2026-08-25T20:59:59Z"))
    }

    @Test
    fun quickCardFlagsChallengesWaitingOnMe() {
        val tz = AppFormat.currentZoneId
        val serverTime = tzIso(2026, 8, 25, 12, zoneId = tz)
        val opponentEntered = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(
                id = 5L,
                status = 1,
                fromUserId = 7L,
                fromNickname = "阿杰",
                toUserId = 18L,
                waitingUserId = 7L,
                gameType = 3,
                matchMode = "ranked",
                scheduledStartAt = tzIso(2026, 8, 25, 16, zoneId = tz),
                scheduledEndAt = tzIso(2026, 8, 25, 17, zoneId = tz),
            ),
        )
        val opponentCard = ChallengeRules.quickCard(opponentEntered, userId = 18L, serverTime = serverTime, zoneId = tz)!!
        assertEquals("对方已进入，等你开始", opponentCard.title)
        assertTrue(opponentCard.needsAction)
        assertEquals("阿杰 · 中式八球 · 排位 · 今天 16:00—17:00", opponentCard.subText)
        assertEquals("查看", opponentCard.actionLabel)

        val sent = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(
                id = 6L,
                status = 0,
                fromUserId = 18L,
                toNickname = "球友 B",
                gameType = 2,
                matchMode = "practice",
                scheduledStartAt = null,
                scheduledEndAt = null,
            ),
        )
        val sentCard = ChallengeRules.quickCard(sent, userId = 18L, serverTime = serverTime, zoneId = tz)!!
        assertEquals("等待对方回应", sentCard.title)
        assertFalse(sentCard.needsAction)
        assertEquals("球友 B · 九球追分 · 练习", sentCard.subText)

        val received = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(
                id = 7L,
                status = 0,
                fromUserId = 9L,
                fromNickname = "老王",
                scheduledStartAt = null,
                scheduledEndAt = null,
            ),
        )
        val receivedCard = ChallengeRules.quickCard(received, userId = 18L, serverTime = serverTime, zoneId = tz)!!
        assertEquals("收到约球邀请", receivedCard.title)
        assertTrue(receivedCard.needsAction)

        val started = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(
                id = 8L,
                status = 6,
                matchId = 42L,
                fromUserId = 18L,
                scheduledStartAt = null,
                scheduledEndAt = null,
            ),
        )
        val startedCard = ChallengeRules.quickCard(started, userId = 18L, serverTime = serverTime, zoneId = tz)!!
        assertEquals(42L, startedCard.matchId)
        assertEquals(8L, startedCard.challengeId)
        assertEquals("继续对局", startedCard.actionLabel)

        assertNull(ChallengeRules.quickCard(null, userId = 18L, serverTime = serverTime))
        val cancelled = ChallengeFixtures.decodeChallenge(ChallengeFixtures.challengeJson(id = 9L, status = 4))
        assertNull(ChallengeRules.quickCard(cancelled, userId = 18L, serverTime = serverTime))
    }

    @Test
    fun buildPayloadUsesCanonicalTargetUserId() {
        assertEquals(
            ChallengeEntryPayload(toUserId = 88L, gameType = 2, message = "今晚来一局"),
            ChallengeRules.buildPayload(targetUserId = 88L, gameType = 2, message = "今晚来一局"),
        )
        assertEquals(
            ChallengeEntryPayload(toUserId = 0L, gameType = 1, message = ""),
            ChallengeRules.buildPayload(targetUserId = 0L, gameType = 1, message = ""),
        )
    }

    @Test
    fun opponentMapsSentAndReceivedDirections() {
        val sent = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(
                id = 1L,
                fromUserId = 18L,
                fromNickname = "我",
                toUserId = 29L,
                toNickname = "球友A",
                toAvatar = "a.png",
            ),
        )
        assertEquals(
            ChallengeListItemView(
                direction = ChallengeListItemView.Direction.SENT,
                opponentId = 29L,
                nickname = "球友A",
                avatar = "a.png",
            ),
            ChallengeRules.opponent(sent, userId = 18L),
        )

        val received = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(
                id = 2L,
                fromUserId = 41L,
                fromNickname = "球友B",
                fromAvatar = "b.png",
                toUserId = 18L,
                toNickname = "我",
            ),
        )
        assertEquals(
            ChallengeListItemView(
                direction = ChallengeListItemView.Direction.RECEIVED,
                opponentId = 41L,
                nickname = "球友B",
                avatar = "b.png",
            ),
            ChallengeRules.opponent(received, userId = 18L),
        )
    }

    @Test
    fun entryActionsMatchRules() {
        val linked = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(id = 77L, status = 1, matchId = 9001L, toUserId = 29L, gameType = 2),
        )
        assertEquals(
            ChallengeEntryAction(kind = ChallengeEntryAction.Kind.VIEW_MATCH, label = "查看对局", matchId = 9001L),
            ChallengeRules.resolveAction(linked),
        )
        val offline = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(id = 77L, status = 1, matchId = 0L, toUserId = 29L, gameType = 2),
        )
        val opponent = ChallengeListItemView(
            direction = ChallengeListItemView.Direction.SENT,
            opponentId = 29L,
            nickname = "球友A",
            avatar = "a.png",
        )
        assertNull(ChallengeRules.buildStartContext(linked, opponent = opponent))
        assertEquals(
            ChallengeEntryAction(kind = ChallengeEntryAction.Kind.OFFLINE_START, label = "线下扫码开局", matchId = 0L),
            ChallengeRules.resolveAction(offline),
        )
        assertEquals(
            ChallengeStartContext(
                challengeId = 77L,
                opponentId = 29L,
                opponentName = "球友A",
                opponentAvatar = "a.png",
                gameType = 2,
            ),
            ChallengeRules.buildStartContext(offline, opponent = opponent),
        )
    }

    @Test
    fun statusLabelsAndTerminalStates() {
        val pending = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(id = 1L, status = 0, fromUserId = 29L, toUserId = 18L),
        )
        assertEquals("待你回应", ChallengeRules.statusLabel(pending, userId = 18L))
        assertEquals("等待回应", ChallengeRules.statusLabel(pending, userId = 29L))

        val waiting = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(id = 2L, status = 1, waitingUserId = 18L),
        )
        assertEquals("等待对方进入", ChallengeRules.statusLabel(waiting, userId = 18L))
        val opponentWaiting = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(id = 3L, status = 1, waitingUserId = 29L),
        )
        assertEquals("对方已进入", ChallengeRules.statusLabel(opponentWaiting, userId = 18L))

        val terminal = ChallengeFixtures.decodeChallenge(ChallengeFixtures.challengeJson(id = 4L, status = 7))
        assertTrue(ChallengeRules.isTerminal(terminal))
        assertFalse(ChallengeRules.isTerminal(pending))
    }

    @Test
    fun emptyCopyAndMatchModeHintsMatchSpec() {
        assertEquals("还没有人约你", ChallengeRules.emptyText(ChallengeTab.RECEIVED))
        assertEquals("暂无进行中的约球", ChallengeRules.emptyText(ChallengeTab.SENT))
        assertEquals("暂无约球记录", ChallengeRules.emptyText(ChallengeTab.HISTORY))
        assertTrue(ChallengeRules.matchModeHint("practice").contains("双方进入后即可开局"))
        assertEquals(
            "排位赛公开展示并计入段位，双方进入后单方滑动即可结束",
            ChallengeRules.matchModeHint("ranked"),
        )
        assertEquals(
            "排位赛公开展示并计入段位，负场扣 1 点活力（定级赛前 10 场不扣），双方进入后单方滑动即可结束",
            ChallengeRules.matchModeHint("ranked", vitalityGateEnabled = true),
        )
        assertEquals(
            "练习赛不计段位，仅记录战绩，双方进入后即可开局",
            ChallengeRules.matchModeHint("practice", vitalityGateEnabled = true),
        )
    }
}
