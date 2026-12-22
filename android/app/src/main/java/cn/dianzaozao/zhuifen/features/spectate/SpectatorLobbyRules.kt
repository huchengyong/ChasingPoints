package cn.dianzaozao.zhuifen.features.spectate

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import java.time.Instant
import kotlin.math.max

/**
 * 观赛列表标签：「好友」看好友与自己的对局（含进行中和已结束），「进行中/已结束」看公开大厅。
 */
enum class SpectatorLobbyTab(
    val rawValue: String,
    val label: String,
) {
    FRIENDS("friends", "好友"),
    LIVE("live", "进行中"),
    FINISHED("finished", "已结束");

    val id: String
        get() = rawValue

    val scope: String
        get() = if (this == FRIENDS) "friends" else "hall"

    /** 仅大厅使用；好友标签混合两种状态。 */
    val status: Int
        get() = when (this) {
            FRIENDS -> 0
            LIVE -> 1
            FINISHED -> 2
        }

    val requiresLogin: Boolean
        get() = this == FRIENDS

    companion object {
        fun fromRawValue(value: String): SpectatorLobbyTab? =
            entries.firstOrNull { it.rawValue == value }
    }
}

data class SpectatorLobbyQuery(
    val scope: String,
    val status: Int,
)

data class SpectatorLobbyEmptyState(
    val title: String,
    val subtitle: String,
)

data class SpectatorLobbySection(
    val key: String,
    val title: String,
    val items: List<SpectatorMatchCard>,
)

data class SpectatorGameTypeFilter(
    val value: Int,
    val label: String,
) {
    val id: Int
        get() = value
}

/** 对局卡片点击后的目的地；由页面映射成具体路由。 */
enum class SpectatorMatchDestination {
    REPORT,
    PUBLIC_DETAIL,
    LIVE,
}

object SpectatorLobbyRules {
    const val PAGE_SIZE: Int = 20
    const val HOME_LIVE_MATCH_LIMIT: Int = 3

    private val MATCH_MODE_TEXT = mapOf(
        "ranked" to "排位",
        "practice" to "练习",
    )

    val gameTypeOptions: List<SpectatorGameTypeFilter> =
        listOf(SpectatorGameTypeFilter(value = 0, label = "全部球种")) +
            GameTypeCatalog.ordered.map { SpectatorGameTypeFilter(value = it.value, label = it.label) }

    fun tabs(isLoggedIn: Boolean): List<SpectatorLobbyTab> =
        SpectatorLobbyTab.entries.filter { isLoggedIn || !it.requiresLogin }

    fun query(tabValue: String): SpectatorLobbyQuery {
        val tab = SpectatorLobbyTab.fromRawValue(tabValue) ?: SpectatorLobbyTab.LIVE
        return SpectatorLobbyQuery(scope = tab.scope, status = tab.status)
    }

    fun listParams(
        scope: String = "hall",
        status: Int = 1,
        gameType: Int = 0,
        page: Int = 1,
        pageSize: Int = PAGE_SIZE,
    ): Map<String, String> {
        val resolvedScope = if (scope == "friends") "friends" else "hall"
        val params = linkedMapOf(
            "scope" to resolvedScope,
            "page" to page.toString(),
            "page_size" to pageSize.toString(),
        )
        if (resolvedScope == "hall") {
            params["status"] = if (status == 2) "2" else "1"
        }
        if (gameType > 0) {
            params["game_type"] = gameType.toString()
        }
        return params
    }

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

    fun statusText(status: Int, durationSeconds: Long): String {
        if (status == 2) return "已结束"
        return "进行中 ${formatDuration(durationSeconds)}"
    }

    /** 列表卡片：双方各占一行；已结束时按比分标记胜负，平局与进行中不标记。 */
    fun normalize(
        match: SpectatorMatch,
        userId: Long = 0L,
        now: Instant = Instant.now(),
    ): SpectatorMatchCard {
        val viewerId = max(userId, 0L)
        val isLive = match.status != 2
        val scores = listOf(match.player1Score, match.player2Score)

        val players = listOf(1, 2).map { side ->
            val id = if (side == 1) match.player1Id else match.player2Id
            val name = if (side == 1) match.player1Name else match.player2Name
            val avatar = if (side == 1) match.player1Avatar else match.player2Avatar
            val index = side - 1
            val score = scores[index]
            val otherScore = scores[1 - index]
            val outcome = if (!isLive && score != otherScore) {
                if (score > otherScore) SpectatorPlayer.Outcome.WINNER else SpectatorPlayer.Outcome.LOSER
            } else {
                null
            }
            SpectatorPlayer(
                id = id,
                name = name.ifEmpty { "选手$side" },
                avatar = avatar,
                score = score,
                isMe = viewerId > 0L && id == viewerId,
                outcome = outcome,
            )
        }

        val endedAgo = if (!isLive) AppFormat.relativeTime(match.endTime, now = now) else ""
        val gameTypeName = match.gameTypeName.ifEmpty { GameTypeCatalog.label(match.gameType) }
        val modeLabel = match.matchMode?.let { MATCH_MODE_TEXT[it] }.orEmpty()
        val metaText = listOf(gameTypeName, modeLabel)
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
        val resolvedStatus = if (match.status == 0) 1 else match.status

        return SpectatorMatchCard(
            id = match.id,
            rawStatus = match.status,
            isLive = isLive,
            isMine = players.any { it.isMe },
            metaText = metaText,
            statusText = if (endedAgo.isEmpty()) {
                statusText(status = resolvedStatus, durationSeconds = match.durationSeconds)
            } else {
                "${endedAgo}结束"
            },
            players = players,
        )
    }

    /** 首页「正在进行」：去掉本人的当前对局（已在开局卡展示）再取前 3 场，卡片形态与观赛列表一致。 */
    fun buildHomeLiveMatches(
        list: List<SpectatorMatch>?,
        userId: Long = 0L,
        currentMatchId: Long = 0L,
        now: Instant = Instant.now(),
    ): List<SpectatorMatchCard> {
        val currentId = max(currentMatchId, 0L)
        return list.orEmpty()
            .filter { currentId == 0L || it.id != currentId }
            .take(HOME_LIVE_MATCH_LIMIT)
            .map { normalize(it, userId = userId, now = now) }
    }

    /** 好友标签混合两种状态，按「进行中 / 已结束」分组；大厅标签只有一种状态，不加分组标题。 */
    fun sections(
        list: List<SpectatorMatchCard>,
        tabValue: String,
    ): List<SpectatorLobbySection> {
        if (tabValue != SpectatorLobbyTab.FRIENDS.rawValue) {
            return if (list.isEmpty()) {
                emptyList()
            } else {
                listOf(SpectatorLobbySection(key = tabValue, title = "", items = list))
            }
        }
        return listOf(
            SpectatorLobbySection(key = "live", title = "进行中", items = list.filter { it.isLive }),
            SpectatorLobbySection(key = "finished", title = "已结束", items = list.filter { !it.isLive }),
        ).filter { it.items.isNotEmpty() }
    }

    fun emptyState(
        scope: String = "hall",
        status: Int = 1,
        gameType: Int = 0,
    ): SpectatorLobbyEmptyState {
        val gameTypeLabel = GameTypeCatalog.ordered.firstOrNull { it.value == gameType }?.label.orEmpty()
        if (gameTypeLabel.isNotEmpty()) {
            val scopeSuffix = if (scope == "friends") "好友" else ""
            return SpectatorLobbyEmptyState(
                title = "暂无${gameTypeLabel}${scopeSuffix}对局",
                subtitle = "",
            )
        }
        if (scope == "friends") {
            return SpectatorLobbyEmptyState(title = "暂无好友对局", subtitle = "")
        }
        if (status == 2) {
            return SpectatorLobbyEmptyState(title = "暂无已结束对局", subtitle = "")
        }
        return SpectatorLobbyEmptyState(title = "暂无正在进行的对局", subtitle = "")
    }

    fun shouldOpenPlaying(
        card: SpectatorMatchCard,
        userId: Long,
        isLoggedIn: Boolean,
    ): Boolean {
        if (!isLoggedIn || userId <= 0L || card.rawStatus != 1) return false
        return card.players.any { it.id == userId }
    }

    /** 与小程序、iOS 一致：已结束先看本人战报，否则公开详情；未结束进入对局。 */
    fun destination(
        card: SpectatorMatchCard,
        userId: Long,
        isLoggedIn: Boolean,
    ): SpectatorMatchDestination? {
        if (card.rawStatus == 2) {
            if (card.id <= 0L) return null
            if (userId > 0L && card.players.any { it.id == userId }) {
                return SpectatorMatchDestination.REPORT
            }
            return SpectatorMatchDestination.PUBLIC_DETAIL
        }
        return SpectatorMatchDestination.LIVE
    }
}
