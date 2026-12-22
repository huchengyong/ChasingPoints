package cn.dianzaozao.zhuifen.features.news

import kotlinx.serialization.Serializable

/**
 * 赛讯 Tab 与赛事详情的数据模型，字段与 `backend/chasing_points.api` 及 iOS `EventNewsModels.swift` 对齐。
 * 所有 `optional` 字段均为可空且带 `= null` 默认值，解码统一走 `JsonNamingStrategy.SnakeCase`。
 */
@Serializable
data class EventNewsItem(
    val id: Long,
    val title: String = "",
    val sourceType: String = "",
    val sourceName: String = "",
    val sourceUrl: String = "",
    val coverImage: String = "",
    val summary: String = "",
    val content: String = "",
    val description: String = "",
    val tournamentId: Long = 0L,
    val tournamentName: String = "",
    val gameType: Int = 0,
    val country: String = "",
    val city: String = "",
    val venue: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val startTime: String? = null,
    val endTime: String? = null,
    /** 0 即将开始 / 1 进行中 / 2 已结束 / 3 已取消。 */
    val status: Int = 0,
    val currentRoundText: String = "",
    val latestResultText: String = "",
    val matchCount: Int = 0,
    val sortTime: String = "",
    val published: Boolean = true,
    val publishedAt: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
)

/** 与 iOS `EventNewsInfo` 同名别名，方便跨端对照。 */
typealias EventNewsInfo = EventNewsItem

/** 赛讯分页结果。 */
data class EventNewsPage(
    val items: List<EventNewsItem>,
    val total: Int,
)

@Serializable
data class EventNewsMatchInfo(
    val id: Long,
    val eventId: Long = 0L,
    val tournamentId: Long = 0L,
    val sourceType: String = "",
    val sourceMatchId: String = "",
    val roundName: String = "",
    val roundOrder: Int = 0,
    val matchOrder: Int = 0,
    val startTime: String = "",
    val status: Int = 0,
    val bestOf: Int = 0,
    val homePlayerId: Long = 0L,
    val homePlayerName: String = "",
    /** 管理后台维护的中文名，未维护时为空。 */
    val homePlayerNameZh: String? = null,
    val homePlayerFirstName: String? = null,
    val homePlayerLastName: String? = null,
    val homePlayerFlagEmoji: String? = null,
    val homePlayerCountryCode: String? = null,
    val homePlayerAvatar: String? = null,
    val awayPlayerId: Long = 0L,
    val awayPlayerName: String = "",
    val awayPlayerNameZh: String? = null,
    val awayPlayerFirstName: String? = null,
    val awayPlayerLastName: String? = null,
    val awayPlayerFlagEmoji: String? = null,
    val awayPlayerCountryCode: String? = null,
    val awayPlayerAvatar: String? = null,
    val homeScore: Int = 0,
    val awayScore: Int = 0,
    val winnerSide: Int = 0,
    val isPlaceholder: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class TournamentInfo(
    val id: Long,
    val creatorId: Long = 0L,
    val creatorName: String = "",
    val name: String = "",
    val description: String = "",
    val coverImage: String = "",
    val gameType: Int = 0,
    val format: Int = 0,
    val maxPlayers: Int = 0,
    val currentPlayers: Int = 0,
    val status: Int = 0,
    val country: String = "",
    val city: String = "",
    val venueName: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val startTime: String? = null,
    val endTime: String? = null,
    val createdAt: String = "",
)

/** `GET /api/event-news/view` 的三段内容。 */
@Serializable
data class EventNewsView(
    val eventNews: EventNewsItem? = null,
    val tournament: TournamentInfo? = null,
    val matches: List<EventNewsMatchInfo> = emptyList(),
) {
    /** 对应小程序 `pickEventNewsViewPayload`：缺少 `event_news` 时整体视为无内容。 */
    val pickedPayload: EventNewsView?
        get() = if (eventNews == null) null else this
}
