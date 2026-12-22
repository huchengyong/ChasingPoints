package cn.dianzaozao.zhuifen.features.news

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/saixun-filter.test.mjs` 与 iOS `SaiXunFilterTests.swift`。 */
class SaiXunFilterTest {
    private fun time(iso: String): Instant = EventNewsTestFixtures.time(iso)

    private fun params(
        filter: EventNewsFilter,
        page: Int = 1,
        pageSize: Int = 10,
    ): Map<String, String> = SaiXunFilter.buildEventNewsListParams(filter, page = page, pageSize = pageSize)
        .mapNotNull { (key, value) -> value?.let { key to it.toString() } }
        .toMap()

    @Test
    fun buildCurrentYearFilterDefaultsToCurrentNaturalYearFullRange() {
        val filter = SaiXunFilter.buildCurrentYearFilter(
            now = time("2026-04-07T10:00:00+08:00"),
            zoneId = SaiXunCalendar.shanghaiZoneId,
        )

        assertEquals(
            CurrentYearFilter(year = 2026, from = "2026-01-01", to = "2026-12-31", preset = "full_year"),
            filter,
        )
    }

    @Test
    fun buildYearDateRangeReturnsFullYearBoundaries() {
        assertEquals(
            YearDateRange(from = "2025-01-01", to = "2025-12-31"),
            SaiXunFilter.buildYearDateRange(2025),
        )
    }

    @Test
    fun buildEventNewsListParamsPrefersExplicitFromToOverYear() {
        assertEquals(
            mapOf("page" to "2", "page_size" to "20", "from" to "2026-01-01", "to" to "2026-04-30"),
            params(EventNewsFilter(year = 2026, from = "2026-01-01", to = "2026-04-30"), page = 2, pageSize = 20),
        )
        assertEquals(
            mapOf("page" to "1", "page_size" to "10", "year" to "2025"),
            params(EventNewsFilter(year = 2025)),
        )
    }

    @Test
    fun buildEventNewsListParamsMergesOptionalGameTypeAndStatusFilters() {
        assertEquals(
            mapOf("page" to "1", "page_size" to "10", "year" to "2026", "game_type" to "1", "status" to "2"),
            params(EventNewsFilter(year = 2026, gameType = 1, status = 2)),
        )
        assertEquals(
            mapOf("page" to "1", "page_size" to "10", "year" to "2026"),
            params(EventNewsFilter(year = 2026, gameType = 0, status = -1)),
        )
        assertEquals(
            mapOf("page" to "1", "page_size" to "10", "year" to "2026", "status" to "0"),
            params(EventNewsFilter(year = 2026, status = 0)),
        )
    }

    @Test
    fun buildYearOptionsExposesBoundedYearChoices() {
        val now = time("2026-06-01T00:00:00Z")
        assertEquals(listOf(2025, 2026), SaiXunFilter.buildYearOptions(2026, span = 1, now = now))
        assertEquals(listOf(2023, 2024, 2025, 2026), SaiXunFilter.buildYearOptions(2024, span = 2, now = now))
        assertEquals(listOf(2023, 2024, 2025), SaiXunFilter.buildYearOptions(2023, span = 2, now = now))
        assertEquals(listOf(2023), SaiXunFilter.buildYearOptions(2021, span = 2, now = now))
    }

    @Test
    fun buildYearBoundaryDateClampsDayIntoMonth() {
        assertEquals("2026-02-28", SaiXunFilter.buildYearBoundaryDate(year = 2026, month = 2, dayHint = 31))
    }
}
