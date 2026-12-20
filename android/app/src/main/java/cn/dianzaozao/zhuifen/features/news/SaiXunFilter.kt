package cn.dianzaozao.zhuifen.features.news

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

/** 赛讯列表筛选条件，对应小程序页面的 `filter` 对象与 iOS `EventNewsFilter`。 */
data class EventNewsFilter(
    val year: Int? = null,
    val from: String = "",
    val to: String = "",
    val gameType: Int = 0,
    val status: Int? = null,
    val city: String = "",
)

data class YearDateRange(
    val from: String,
    val to: String,
)

data class CurrentYearFilter(
    val year: Int,
    val from: String,
    val to: String,
    val preset: String,
)

/** 赛讯筛选规则，逐条对应小程序 `utils/saixun-filter.js` 与 iOS `SaiXunFilter.swift`。 */
object SaiXunFilter {
    private const val DEFAULT_PRESET = "full_year"
    private const val MIN_YEAR = 2023

    fun buildYearDateRange(year: Int?): YearDateRange {
        if (year == null || year <= 0) return YearDateRange(from = "", to = "")
        return YearDateRange(
            from = buildDateText(year, month = 1, day = 1),
            to = buildDateText(year, month = 12, day = 31),
        )
    }

    fun buildCurrentYearFilter(
        now: Instant,
        zoneId: ZoneId = SaiXunCalendar.localZoneId,
    ): CurrentYearFilter {
        val year = now.atZone(zoneId).year
        val range = buildYearDateRange(year)
        return CurrentYearFilter(
            year = year,
            from = range.from,
            to = range.to,
            preset = DEFAULT_PRESET,
        )
    }

    /** 显式起止日期优先；否则按自然年。参数与 `buildEventNewsListParams` 一致（page / page_size 总会带上）。 */
    fun buildEventNewsListParams(
        filter: EventNewsFilter,
        page: Int = 1,
        pageSize: Int = 10,
    ): Map<String, Any?> {
        val params = linkedMapOf<String, Any?>(
            "page" to page,
            "page_size" to pageSize,
        )

        val year = filter.year ?: 0
        val from = filter.from.trim()
        val to = filter.to.trim()

        if (from.isNotEmpty() && to.isNotEmpty()) {
            params["from"] = from
            params["to"] = to
        } else if (year > 0) {
            params["year"] = year
        }

        if (filter.gameType > 0) params["game_type"] = filter.gameType
        val status = filter.status
        if (status != null && status >= 0) params["status"] = status

        // 小程序筛选条暂未提供城市输入，接口本身支持该参数。
        val city = filter.city.trim()
        if (city.isNotEmpty()) params["city"] = city

        return params
    }

    fun buildYearOptions(
        centerYear: Int?,
        span: Int = 2,
        now: Instant,
        zoneId: ZoneId = SaiXunCalendar.localZoneId,
    ): List<Int> {
        if (centerYear == null || centerYear <= 0) return emptyList()

        val currentYear = now.atZone(zoneId).year
        val maxYear = min(centerYear + span, currentYear)
        val minYearBound = max(centerYear - span, MIN_YEAR)
        if (minYearBound > maxYear) return emptyList()
        return (minYearBound..maxYear).toList()
    }

    fun buildYearBoundaryDate(year: Int?, month: Int?, dayHint: Int?): String {
        if (year == null || month == null) return ""

        val maxDay = lastDayOfMonth(year = year, month = month)
        val normalizedDay = min(max(dayHint ?: 0, 1), maxDay)
        return buildDateText(year, month = month, day = normalizedDay)
    }

    private fun buildDateText(year: Int, month: Int, day: Int): String =
        "$year-${pad2(month)}-${pad2(day)}"

    private fun pad2(value: Int): String =
        if (value < 10) "0$value" else value.toString()

    private fun lastDayOfMonth(year: Int, month: Int): Int =
        runCatching { YearMonth.of(year, month).lengthOfMonth() }.getOrDefault(31)
}
