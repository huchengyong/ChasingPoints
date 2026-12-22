package cn.dianzaozao.zhuifen.core.domain

import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AppFormatTest {
    @After
    fun tearDown() {
        ServerClock.reset()
    }

    @Test
    fun dateTimeReadsIsoAndSpaceSeparatedTimestamps() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val la = ZoneId.of("America/Los_Angeles")

        assertEquals("2026年11月10日 20:28", AppFormat.dateTime("2026-11-10T20:28:53+08:00", zoneId = shanghai))
        assertEquals("2026年11月10日 04:28", AppFormat.dateTime("2026-11-10T20:28:53+08:00", zoneId = la))
        assertEquals("2026年11月10日 20:28", AppFormat.dateTime("2026-11-10 20:28:53", zoneId = shanghai))
        assertEquals("2026年11月10日 20:28", AppFormat.dateTime("2026-11-10 20:28:53+0800", zoneId = shanghai))
    }

    @Test
    fun dateTimeReturnsEmptyForUnparseableInput() {
        assertEquals("", AppFormat.dateTime("not-a-date"))
        assertEquals("", AppFormat.dateTime(null))
        assertNull(AppFormat.parseDateTime(""))
        assertNull(AppFormat.monthDay("invalid"))
    }

    @Test
    fun relativeTimeCoversAllGranularities() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val now = AppFormat.parseDateTime("2026-11-10T22:28:53+08:00")!!

        assertEquals("刚刚", AppFormat.relativeTime("2026-11-10T22:28:10+08:00", now = now, zoneId = shanghai))
        assertEquals("3分钟前", AppFormat.relativeTime("2026-11-10T22:25:53+08:00", now = now, zoneId = shanghai))
        assertEquals("2小时前", AppFormat.relativeTime("2026-11-10 20:28:53", now = now, zoneId = shanghai))
        assertEquals("5天前", AppFormat.relativeTime("2026-11-05T22:28:53+08:00", now = now, zoneId = shanghai))
        assertEquals("2个月前", AppFormat.relativeTime("2026-09-01T22:28:53+08:00", now = now, zoneId = shanghai))
        assertEquals("1年前", AppFormat.relativeTime("2025-10-01T22:28:53+08:00", now = now, zoneId = shanghai))
        assertEquals("", AppFormat.relativeTime("not-a-date", now = now))
        assertEquals("", AppFormat.relativeTime("", now = now))
    }

    @Test
    fun monthKeyAndFormattingRespectTimeZoneParameterAcrossFourZones() {
        val la = ZoneId.of("America/Los_Angeles")
        val utc = ZoneOffset.UTC
        val shanghai = ZoneId.of("Asia/Shanghai")
        val tokyo = ZoneId.of("Asia/Tokyo")

        // 2026-03-31 16:30:00Z = LA 09:30 (03-31) = UTC 16:30 (03-31) = Shanghai 00:30 (04-01) = Tokyo 01:30 (04-01)
        val boundary = "2026-03-31T16:30:00.123Z"
        assertEquals("2026-03", AppFormat.monthKey(boundary, zoneId = la))
        assertEquals("2026-03", AppFormat.monthKey(boundary, zoneId = utc))
        assertEquals("2026-04", AppFormat.monthKey(boundary, zoneId = shanghai))
        assertEquals("2026-04", AppFormat.monthKey(boundary, zoneId = tokyo))

        assertEquals("2026-03-31 09:30", AppFormat.shortDateTime(boundary, zoneId = la))
        assertEquals("2026-04-01 00:30", AppFormat.shortDateTime(boundary, zoneId = shanghai))
        assertEquals("2026-04-01 01:30", AppFormat.shortDateTime(boundary, zoneId = tokyo))
        assertEquals("2026-04-01 00:30:00", AppFormat.fullDateTime(boundary, zoneId = shanghai))
        assertEquals("2026-04-01", AppFormat.dateOnly(boundary, zoneId = shanghai))
        assertEquals("00:30", AppFormat.clock(boundary, zoneId = shanghai))
        assertEquals("00:30:00", AppFormat.hms(boundary, zoneId = shanghai))

        val instant = AppFormat.parseDateTime(boundary)
        assertNotNull(instant)
        assertEquals("2026-04-01", AppFormat.dayKey(instant!!, zoneId = shanghai))
        assertEquals("2026-03-31", AppFormat.dayKey(instant, zoneId = la))
    }

    @Test
    fun dateOnlyLiteralDoesNotShiftCalendarDay() {
        assertEquals("2026.08.01", AppFormat.dateOnlyLiteral("2026-08-01", separator = "."))
        assertEquals("2026-08-01", AppFormat.dateOnlyLiteral("2026-8-1"))
        assertEquals("2026/08/01", AppFormat.dateOnlyLiteral("2026.8.1", separator = "/"))
        assertEquals("", AppFormat.dateOnlyLiteral("   "))
    }

    @Test
    fun dateFormatDefaultsToChineseDate() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        assertEquals("2026年10月09日", AppFormat.date("2026-10-09T20:30:00+08:00", zoneId = shanghai))
        assertEquals("10月9日", AppFormat.monthDay("2026-10-09T20:30:00+08:00", zoneId = shanghai))
    }

    @Test
    fun serverClockSyncCalibratesOffsetAndResetClearsIt() {
        ServerClock.reset()
        val localNow = AppFormat.parseDateTime("2026-12-14T12:00:00Z")!!
        ServerClock.sync(serverTime = "2026-12-14T12:00:15Z", localNow = localNow)

        val futureLocal = localNow.plusSeconds(5)
        assertEquals(
            "2026-12-14T12:00:20Z",
            AppFormat.formatIso8601(ServerClock.now(localNow = futureLocal), zoneId = ZoneOffset.UTC),
        )

        ServerClock.reset()
        assertEquals(
            "2026-12-14T12:00:05Z",
            AppFormat.formatIso8601(ServerClock.now(localNow = futureLocal), zoneId = ZoneOffset.UTC),
        )
    }
}
