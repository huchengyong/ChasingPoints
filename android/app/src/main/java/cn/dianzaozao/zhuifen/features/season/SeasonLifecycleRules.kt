package cn.dianzaozao.zhuifen.features.season

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** 1:1 迁移自 iOS `SeasonLifecycleRules.swift` 与小程序 `utils/season-lifecycle.js`：赛季剩余天数与进度。 */
object SeasonLifecycleRules {
    data class Timeline(
        val remainDays: Int,
        val progressPercent: Double,
    )

    private const val DAY_MS: Double = 24.0 * 60.0 * 60.0 * 1000.0
    /** 业务日期按服务端配置的东八区零点解析。 */
    private val BUSINESS_ZONE: ZoneOffset = ZoneOffset.ofHours(8)

    fun resolveTimeline(season: SeasonInfo?, now: Instant = Instant.now()): Timeline {
        if (season == null) return Timeline(remainDays = 0, progressPercent = 0.0)

        val start = parseInstantMs(season.startAt) ?: businessDateMs(season.startDate)
        val endExclusive = parseInstantMs(season.endAtExclusive)
            ?: businessDateMs(season.endDate, addDays = 1)
        val current = now.toEpochMilli().toDouble()

        if (start == null || endExclusive == null || endExclusive <= start) {
            return Timeline(remainDays = 0, progressPercent = 0.0)
        }

        val remainDays = max(0, ceil((endExclusive - current) / DAY_MS).toInt())
        val progressPercent = min(100.0, max(0.0, ((current - start) / (endExclusive - start)) * 100.0))
        return Timeline(remainDays = remainDays, progressPercent = progressPercent)
    }

    private fun parseInstantMs(value: String): Double? {
        if (value.isEmpty()) return null
        return runCatching {
            OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                .toInstant()
                .toEpochMilli()
                .toDouble()
        }.getOrNull()
    }

    private fun businessDateMs(value: String, addDays: Int = 0): Double? {
        val parts = value.split('-')
        if (parts.size != 3 ||
            parts[0].length != 4 ||
            parts[1].length != 2 ||
            parts[2].length != 2
        ) {
            return null
        }
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val day = parts[2].toIntOrNull() ?: return null
        val date = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return null
        return date.plusDays(addDays.toLong())
            .atStartOfDay(BUSINESS_ZONE)
            .toInstant()
            .toEpochMilli()
            .toDouble()
    }
}
