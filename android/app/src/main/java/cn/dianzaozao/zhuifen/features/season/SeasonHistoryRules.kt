package cn.dianzaozao.zhuifen.features.season

import kotlin.math.max
import kotlin.math.roundToInt

// 1:1 迁移自 iOS `SeasonHistoryRules.swift` 与小程序 `utils/season-history.js`。

data class SeasonHistoryRow(
    val id: Long,
    val name: String,
    val dateRange: String,
    val hasRecord: Boolean,
    val rankText: String,
    val matches: Int,
    val wins: Int,
    val winRate: Int,
    /** 有本人记录时才给出报告目标；无记录不可进入报告。 */
    val reportUrl: String,
)

object SeasonHistoryRules {
    const val pageSize: Int = 10
    const val reportPath: String = "/subPages/season/report"

    fun reportUrl(seasonId: Long, gameType: Int): String =
        "$reportPath?id=$seasonId&game_type=$gameType"

    fun row(item: SeasonHistoryItem, gameType: Int): SeasonHistoryRow? {
        val season = item.season ?: return null
        if (season.id <= 0L) return null
        val record = item.record
        val matches = max(0, record?.matchesPlayed ?: 0)
        val wins = max(0, record?.wins ?: 0)
        val finalRank = max(0, record?.finalRank ?: 0)
        val hasThreshold = season.qualifyMinMatches > 0

        val rankText = when {
            finalRank > 0 -> "第 $finalRank 名"
            hasThreshold && record?.qualified == false -> "未达标"
            else -> "未排名"
        }

        val name = season.name.ifEmpty { "赛季 ${season.id}" }
        val dateRange = if (season.startDate.isNotEmpty() && season.endDate.isNotEmpty()) {
            "${season.startDate} ~ ${season.endDate}"
        } else {
            ""
        }

        return SeasonHistoryRow(
            id = season.id,
            name = name,
            dateRange = dateRange,
            hasRecord = record != null,
            rankText = rankText,
            matches = matches,
            wins = wins,
            winRate = if (matches > 0) ((wins.toDouble() / matches.toDouble()) * 100.0).roundToInt() else 0,
            reportUrl = if (record == null) "" else reportUrl(seasonId = season.id, gameType = gameType),
        )
    }

    /** 空页立即停止分页，避免数据收缩时无限加载。 */
    fun hasMore(loaded: Int = 0, total: Long = 0L, lastPageCount: Int = 0): Boolean =
        lastPageCount > 0 && loaded.toLong() < total
}
