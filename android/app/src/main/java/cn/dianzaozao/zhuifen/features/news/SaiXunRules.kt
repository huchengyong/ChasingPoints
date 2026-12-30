package cn.dianzaozao.zhuifen.features.news

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.min

/** 跟随设备当前时区展示时间；`shanghaiZoneId` 保留给固定北京时区测试或显式需要北京日历的场景。 */
object SaiXunCalendar {
    val localZoneId: ZoneId
        get() = AppFormat.currentZoneId

    val shanghaiZoneId: ZoneId = ZoneId.of("Asia/Shanghai")
}

/**
 * 封面 / 头像来源：CDN 或接口返回的 http(s) 地址保留为 `Remote(url)`；
 * 小程序本地占位图保留为标记，不拼出一个不存在的 URL。
 */
sealed interface SaiXunImageSource {
    data class Remote(val url: String) : SaiXunImageSource
    /** `/static/images/wst-player-placeholder.png` */
    data object OfficialPlayerPlaceholder : SaiXunImageSource
    /** `/static/images/default-avatars/ball-01.png` */
    data object DefaultAvatar : SaiXunImageSource
}

data class SaiXunFlag(
    val type: Kind,
    val value: String,
) {
    enum class Kind(val rawValue: String) {
        IMAGE("image"),
        EMOJI("emoji"),
        NONE("none"),
    }
}

enum class SaiXunStatusTone(val rawValue: String) {
    UPCOMING("upcoming"),
    LIVE("live"),
    ENDED("ended"),
    CANCELED("canceled");

    companion object {
        fun fromRawValue(raw: String?): SaiXunStatusTone? =
            entries.firstOrNull { it.rawValue == raw }
    }
}

data class SaiXunCardHighlight(
    val type: Kind,
    val label: String,
    val primary: String,
    val secondary: String,
) {
    enum class Kind(val rawValue: String) {
        CHAMPION("champion"),
        LIVE("live"),
        UPCOMING("upcoming"),
    }
}

data class SaiXunCard(
    val item: EventNewsItem,
    val title: String,
    val originalTitle: String,
    val summary: String,
    val statusText: String,
    val statusTone: SaiXunStatusTone,
    val statusLabel: String,
    val isFeatured: Boolean,
    val gameTypeText: String,
    val dateText: String,
    val timeText: String,
    val showTime: Boolean,
    val locationText: String,
    val regionText: String,
    val metaText: String,
    val currentRoundText: String,
    val resultText: String,
    val highlight: SaiXunCardHighlight?,
    val matchCount: Int,
    val matchCountText: String,
    val sourceText: String,
    val hasCustomCover: Boolean,
    val hasCover: Boolean,
    val coverImage: SaiXunImageSource,
) {
    val id: Long
        get() = item.id
}

data class SaiXunListSection(
    val key: String,
    val groupKey: String,
    val title: String,
    val caption: String,
    val items: List<EventNewsItem>,
)

data class SaiXunDisplaySection(
    val key: String,
    val groupKey: String,
    val title: String,
    val caption: String,
    val items: List<EventNewsItem>,
    val showHeader: Boolean,
    val displayCaption: String,
    val showCanceledCardBadge: Boolean,
)

data class SaiXunHeroStats(
    val totalCount: Int,
    val liveCount: Int,
    val upcomingCount: Int,
)

data class SaiXunMatch(
    val id: Long,
    val roundName: String,
    val roundOrder: Int,
    val matchOrder: Int,
    val status: Int,
    val statusText: String,
    val isLive: Boolean,
    val startAt: Instant?,
    val startTimeText: String,
    val clockText: String,
    val dayKey: String,
    val dayLabel: String,
    val homePlayerName: String,
    val homePlayerSubName: String,
    val homePlayerFirstName: String,
    val homePlayerLastName: String,
    val homePlayerFlagEmoji: String,
    val homePlayerCountryCode: String,
    val homePlayerFlag: SaiXunFlag,
    val homePlayerAvatar: SaiXunImageSource,
    val homeResultText: String,
    val awayPlayerName: String,
    val awayPlayerSubName: String,
    val awayPlayerFirstName: String,
    val awayPlayerLastName: String,
    val awayPlayerFlagEmoji: String,
    val awayPlayerCountryCode: String,
    val awayPlayerFlag: SaiXunFlag,
    val awayPlayerAvatar: SaiXunImageSource,
    val awayResultText: String,
    val showScore: Boolean,
    val homeScore: Int,
    val awayScore: Int,
    val scoreText: String,
    val winnerSide: Int,
    val metaText: String,
    val isPlaceholder: Boolean,
)

data class SaiXunRound(
    val key: String,
    val roundName: String,
    val roundOrder: Int,
    val matches: List<SaiXunMatch>,
)

data class SaiXunScheduleTab(
    val key: String,
    val label: String,
    val matches: List<SaiXunMatch>,
)

data class SaiXunScheduleDay(
    val key: String,
    val label: String,
    val matches: List<SaiXunMatch>,
)

data class SaiXunChampion(
    val name: String,
    val subName: String,
    val avatar: SaiXunImageSource,
    val flag: SaiXunFlag,
    val opponentName: String,
    val scoreText: String,
)

/** 赛讯展示规则，逐条对应小程序 `utils/saixun.js` 与 iOS `SaiXunRules.swift`。 */
object SaiXunRules {
    /** 小程序主包里的默认封面已迁到 CDN，与 `DEFAULT_EVENT_COVER` 一致。 */
    val defaultEventCover: String =
        CdnAsset.urlFor("/static/images/default-event-cover.png")!!

    /** 官方（WST）赛事没有专属封面时（常见于资格赛），沿用 WST 官网自己的默认封面。 */
    val officialDefaultEventCover: String =
        CdnAsset.urlFor("/static/images/wst-default-event-cover.png")!!

    val defaultPlayerAvatar: SaiXunImageSource = SaiXunImageSource.DefaultAvatar

    /** 官方赛讯球员无头像时的中性占位图（WST 官方风格剪影），不用平台自定义台球头像。 */
    val officialPlayerPlaceholder: SaiXunImageSource = SaiXunImageSource.OfficialPlayerPlaceholder

    const val SCHEDULE_PAGE_SIZE: Int = 30
    val schedulePageSize: Int
        get() = SCHEDULE_PAGE_SIZE

    private const val MATCH_LIVE_FALLBACK_WINDOW_SECONDS: Long = 12L * 60L * 60L
    private const val DEFAULT_STATUS_FALLBACK = "赛讯更新中"

    // 本地化转发方法（与 iOS `extension SaiXunRules` 一致）

    fun localizeTournamentTitle(value: String?): String =
        SaiXunLocalization.localizeTournamentTitle(value)

    fun standardizeRoundText(value: String?): String =
        SaiXunLocalization.standardizeRoundText(value)

    fun localizeMatchPlayerName(value: String?): String =
        SaiXunLocalization.localizeMatchPlayerName(value)

    fun localizeCountryName(value: String?): String =
        SaiXunLocalization.localizeCountryName(value)

    fun sanitizeFlagEmoji(value: String?): String =
        SaiXunLocalization.sanitizeFlagEmoji(value)

    fun resolvePlayerFlag(flagEmoji: String?, countryCode: String?): SaiXunFlag =
        SaiXunLocalization.resolvePlayerFlag(flagEmoji, countryCode)

    // 列表卡片

    fun normalizeSaiXunCard(
        item: EventNewsItem,
        now: Instant = Instant.now(),
        zoneId: ZoneId = SaiXunCalendar.localZoneId,
    ): SaiXunCard {
        val status = item.status
        val currentRoundText = standardizeRoundText(item.currentRoundText)
        val matchCount = item.matchCount

        val timeText = formatEventTimeRange(item.startTime, item.endTime, now = now, zoneId = zoneId)
        val rawTitle = when {
            item.tournamentName.isNotEmpty() -> item.tournamentName
            item.title.isNotEmpty() -> item.title
            else -> "赛事情报"
        }
        val localizedTitle = localizeTournamentTitle(rawTitle)
        val title = localizedTitle.ifEmpty { rawTitle }
        val dateText = formatEventDateRange(item.startDate, item.endDate, zoneId = zoneId)
        val regionText = buildEventRegionText(item)

        val coverUrl = resolveEventCover(item)
        val hasCustomCover = SaiXunText.trimmed(item.coverImage).isNotEmpty()
        val hasCover = hasCustomCover || item.sourceType == "official"
        val coverImage = SaiXunImageSource.Remote(coverUrl ?: defaultEventCover)

        val statusText = eventNewsStatusText(status, fallback = DEFAULT_STATUS_FALLBACK)
        val summary = when {
            item.summary.isNotEmpty() -> item.summary
            item.latestResultText.isNotEmpty() -> item.latestResultText
            else -> "官方赛讯持续更新中"
        }

        return SaiXunCard(
            item = item,
            title = title,
            originalTitle = if (title == rawTitle) "" else rawTitle,
            summary = summary,
            statusText = statusText,
            statusTone = statusTone(status),
            statusLabel = if (status == 0) {
                formatEventCountdownText(item.startDate, now = now, zoneId = zoneId, startTime = item.startTime)
            } else {
                statusText
            },
            isFeatured = status == 0 || status == 1,
            gameTypeText = GameTypeCatalog.label(gameType = item.gameType, fallback = "台球"),
            dateText = dateText,
            timeText = timeText,
            showTime = timeText.isNotEmpty(),
            locationText = buildEventLocationText(item),
            regionText = regionText,
            metaText = listOf(dateText, regionText).filter { it.isNotEmpty() }.joinToString(" · "),
            currentRoundText = currentRoundText.ifEmpty { "轮次待更新" },
            resultText = item.latestResultText,
            highlight = buildCardHighlight(
                status = status,
                roundText = currentRoundText,
                latestResultText = item.latestResultText,
            ),
            matchCount = matchCount,
            matchCountText = if (matchCount > 0) "$matchCount 场比赛" else "比赛待更新",
            sourceText = SaiXunText.trimmed(item.sourceName),
            hasCustomCover = hasCustomCover,
            hasCover = hasCover,
            coverImage = coverImage,
        )
    }

    fun listCardMetaText(
        card: SaiXunCard,
        showGameType: Boolean = false,
        includeMatchCount: Boolean = false,
    ): String {
        val parts = mutableListOf<String>()
        val gameTypeText = SaiXunText.trimmed(card.gameTypeText)
        if (showGameType && gameTypeText.isNotEmpty() && !card.title.contains(gameTypeText)) {
            parts.add(gameTypeText)
        }
        if (card.metaText.isNotEmpty()) {
            parts.add(card.metaText)
        }
        if (includeMatchCount && card.highlight == null && card.matchCount > 0) {
            parts.add("${card.matchCount} 场")
        }
        return parts.filter { it.isNotEmpty() }.joinToString(" · ")
    }

    /** 列表按后端顺序（进行中 → 即将开始 → 已结束按时间倒序）切分分组，只合并相邻同组项。 */
    fun buildSaiXunListSections(
        list: List<EventNewsItem>,
        zoneId: ZoneId = SaiXunCalendar.localZoneId,
    ): List<SaiXunListSection> {
        val sections = mutableListOf<SaiXunListSection>()
        for (item in list) {
            val section = resolveListSection(item, zoneId)
            val last = sections.lastOrNull()
            if (last != null && last.groupKey == section.key) {
                sections[sections.lastIndex] = last.copy(items = last.items + item)
                continue
            }
            sections.add(
                SaiXunListSection(
                    key = "${section.key}-${sections.size}",
                    groupKey = section.key,
                    title = section.title,
                    caption = section.caption,
                    items = listOf(item),
                ),
            )
        }
        return sections
    }

    fun resolveDisplaySections(
        sections: List<SaiXunListSection>,
        statusFilter: Int,
    ): List<SaiXunDisplaySection> {
        var shownEndedMonthCaption = false
        return sections.map { section ->
            val groupKey = section.groupKey
            val hideHeader = (statusFilter == 1 && groupKey == "live") ||
                (statusFilter == 0 && groupKey == "upcoming") ||
                (statusFilter == 2 && groupKey == "ended")

            var displayCaption = section.caption
            if (groupKey.startsWith("ended-")) {
                if (statusFilter == -1 && !shownEndedMonthCaption) {
                    shownEndedMonthCaption = true
                } else {
                    displayCaption = ""
                }
            }

            SaiXunDisplaySection(
                key = section.key,
                groupKey = section.groupKey,
                title = section.title,
                caption = section.caption,
                items = section.items,
                showHeader = !hideHeader,
                displayCaption = displayCaption,
                showCanceledCardBadge = groupKey != "canceled",
            )
        }
    }

    fun buildSaiXunHeroStats(list: List<EventNewsItem>): SaiXunHeroStats = SaiXunHeroStats(
        totalCount = list.size,
        liveCount = list.count { it.status == 1 },
        upcomingCount = list.count { it.status == 0 },
    )

    // 赛事详情

    /** 按轮次先后（含 round_order 相同的保留赛）返回全部轮次；全部为占位对阵的轮次没有可看信息，不展示。 */
    fun buildSaiXunDetailRounds(
        matches: List<EventNewsMatchInfo>,
        now: Instant,
        zoneId: ZoneId = SaiXunCalendar.localZoneId,
    ): List<SaiXunRound> {
        val builders = mutableListOf<RoundBuilder>()

        for (item in matches) {
            val normalized = normalizeMatch(item, now = now, zoneId = zoneId)
            val key = "${normalized.roundOrder}-${normalized.roundName}"
            val existing = builders.firstOrNull { it.key == key }
            if (existing != null) {
                existing.matches.add(normalized)
            } else {
                builders.add(
                    RoundBuilder(
                        key = key,
                        roundName = normalized.roundName,
                        roundOrder = normalized.roundOrder,
                        matches = mutableListOf(normalized),
                    ),
                )
            }
        }

        val rounds = builders.mapNotNull { builder ->
            if (builder.matches.none { !it.isPlaceholder }) return@mapNotNull null
            SaiXunRound(
                key = builder.key,
                roundName = builder.roundName,
                roundOrder = builder.roundOrder,
                matches = builder.matches.sortedWith(MATCH_COMPARATOR),
            )
        }
        return rounds.sortedWith(ROUND_COMPARATOR)
    }

    /** 赛程按状态分两栏，每场自带轮次名：进行中的场次还没打完，与未开始的一起放在「赛程」并按时间正序；「赛果」按时间倒序，最近结束的在前。 */
    fun buildSaiXunScheduleTabs(rounds: List<SaiXunRound>): List<SaiXunScheduleTab> {
        val matches = rounds.flatMap { it.matches }
        return listOf(
            SaiXunScheduleTab(
                key = "ended",
                label = "赛果",
                matches = matches.filter { isEndedMatch(it) }.sortedWith(ENDED_MATCH_COMPARATOR),
            ),
            SaiXunScheduleTab(
                key = "upcoming",
                label = "赛程",
                matches = matches.filter { !isEndedMatch(it) }.sortedWith(MATCH_COMPARATOR),
            ),
        )
    }

    /** 尊重用户手动选择；没选过时有待进行的场次就看「赛程」，否则看「赛果」。 */
    fun resolveSaiXunScheduleTabKey(
        tabs: List<SaiXunScheduleTab>,
        selectedKey: String = "",
    ): String {
        if (tabs.any { it.key == selectedKey }) return selectedKey
        val upcomingTab = tabs.firstOrNull { it.key == "upcoming" }
        return if (upcomingTab != null && upcomingTab.matches.isNotEmpty()) "upcoming" else "ended"
    }

    fun shouldShowScheduleTabs(tabs: List<SaiXunScheduleTab>): Boolean =
        tabs.count { it.matches.isNotEmpty() } >= 2

    fun resolveEffectiveScheduleTab(
        tabs: List<SaiXunScheduleTab>,
        selectedKey: String = "",
    ): SaiXunScheduleTab {
        if (shouldShowScheduleTabs(tabs)) {
            val key = resolveSaiXunScheduleTabKey(tabs, selectedKey = selectedKey)
            return tabs.firstOrNull { it.key == key }
                ?: SaiXunScheduleTab(key = key, label = "", matches = emptyList())
        }
        return tabs.firstOrNull { it.matches.isNotEmpty() }
            ?: tabs.firstOrNull()
            ?: SaiXunScheduleTab(key = "ended", label = "赛果", matches = emptyList())
    }

    /** 大型赛事一栏可达数百场，按 limit 分批渲染，避免一次渲染过大。 */
    fun buildSaiXunScheduleDays(
        matches: List<SaiXunMatch>,
        limit: Int = SCHEDULE_PAGE_SIZE,
    ): List<SaiXunScheduleDay> {
        val days = mutableListOf<SaiXunScheduleDay>()
        for (match in matches.take(max(0, limit))) {
            val last = days.lastOrNull()
            if (last != null && last.key == match.dayKey) {
                days[days.lastIndex] = last.copy(matches = last.matches + match)
                continue
            }
            days.add(SaiXunScheduleDay(key = match.dayKey, label = match.dayLabel, matches = listOf(match)))
        }
        return days
    }

    fun resolveSaiXunChampion(rounds: List<SaiXunRound>): SaiXunChampion? {
        val finalRound = rounds.firstOrNull { it.roundName == "决赛" } ?: return null
        val finalMatch = finalRound.matches.firstOrNull {
            it.status == 2 && (it.winnerSide == 1 || it.winnerSide == 2)
        } ?: return null

        val homeWon = finalMatch.winnerSide == 1
        return SaiXunChampion(
            name = if (homeWon) finalMatch.homePlayerName else finalMatch.awayPlayerName,
            subName = if (homeWon) finalMatch.homePlayerSubName else finalMatch.awayPlayerSubName,
            avatar = if (homeWon) finalMatch.homePlayerAvatar else finalMatch.awayPlayerAvatar,
            flag = if (homeWon) finalMatch.homePlayerFlag else finalMatch.awayPlayerFlag,
            opponentName = if (homeWon) finalMatch.awayPlayerName else finalMatch.homePlayerName,
            scoreText = "${max(finalMatch.homeScore, finalMatch.awayScore)} : ${min(finalMatch.homeScore, finalMatch.awayScore)}",
        )
    }

    // 时间与地点

    fun formatEventDateRange(
        startDate: String?,
        endDate: String?,
        zoneId: ZoneId = SaiXunCalendar.localZoneId,
    ): String {
        val start = parseDateOnly(startDate, zoneId)
        val end = parseDateOnly(endDate ?: startDate, zoneId)

        return when {
            start == null && end == null -> "日期待定"
            start != null && end != null && start == end -> formatMonthDay(start, zoneId)
            start == null && end != null -> formatMonthDay(end, zoneId)
            start != null && end == null -> formatMonthDay(start, zoneId)
            else -> "${formatMonthDay(start!!, zoneId)} - ${formatMonthDay(end!!, zoneId)}"
        }
    }

    fun formatEventTimeRange(
        startTime: String?,
        endTime: String?,
        now: Instant,
        zoneId: ZoneId = SaiXunCalendar.localZoneId,
    ): String {
        val start = parseDateTime(startTime, zoneId)
        val end = parseDateTime(endTime, zoneId)

        if (start == null && end == null) return ""
        if (start != null && end != null) {
            return "${formatEventNewsTime(start, now = now, zoneId = zoneId)} - ${formatEventNewsTime(end, now = now, zoneId = zoneId)}"
        }
        return formatEventNewsTime(start ?: end!!, now = now, zoneId = zoneId)
    }

    fun formatEventCountdownText(
        startDate: String?,
        now: Instant,
        zoneId: ZoneId = SaiXunCalendar.localZoneId,
        startTime: String? = null,
    ): String {
        val resolvedStart = parseDateTime(startTime, zoneId) ?: parseDateOnly(startDate, zoneId)
            ?: return "即将开始"

        val diffDays = diffLocalDays(resolvedStart, now = now, zoneId = zoneId)
        return when {
            diffDays < 0 -> "即将开始"
            diffDays == 0 -> "今天开赛"
            diffDays == 1 -> "明天开赛"
            diffDays <= 30 -> "${diffDays}天后开赛"
            else -> "${formatMonthDay(resolvedStart, zoneId)}开赛"
        }
    }

    fun buildEventLocationText(item: EventNewsItem): String {
        val city = SaiXunText.trimmed(item.city)
        val venue = SaiXunText.trimmed(item.venue)
        if (city.isNotEmpty() && venue.isNotEmpty()) return "$city · $venue"
        return city.ifEmpty { venue }
    }

    fun buildEventRegionText(item: EventNewsItem): String {
        val parts = mutableListOf<String>()
        for (value in listOf(localizeCountryName(item.country), item.city, item.venue)) {
            val text = SaiXunText.trimmed(value)
            if (text.isEmpty() || text in parts) continue
            parts.add(text)
        }
        return parts.joinToString(" · ")
    }

    fun formatBestOfText(bestOf: Int?): String {
        val frames = bestOf ?: 0
        if (frames <= 0) return ""
        return if (frames % 2 == 0) "共${frames}局" else "${frames}局${(frames + 1) / 2}胜"
    }

    // 私有规则

    private data class SectionDescriptor(
        val key: String,
        val title: String,
        val caption: String,
    )

    private data class RoundBuilder(
        val key: String,
        val roundName: String,
        val roundOrder: Int,
        val matches: MutableList<SaiXunMatch>,
    )

    private data class MatchSummary(
        val home: String,
        val away: String,
        val homeScore: Int?,
        val awayScore: Int?,
    )

    private data class ResolvedPlayerNames(
        val name: String,
        val subName: String,
    )

    private data class PlayerTextParts(
        val firstName: String,
        val lastName: String,
    )

    private fun eventNewsStatusText(status: Int, fallback: String): String = when (status) {
        0 -> "即将开始"
        1 -> "进行中"
        2 -> "已结束"
        3 -> "已取消"
        else -> fallback
    }

    private fun statusTone(status: Int): SaiXunStatusTone =
        SaiXunStatusTone.fromRawValue(SaiXunTables.statusTones[status]) ?: SaiXunStatusTone.ENDED

    private fun resolveEventCover(item: EventNewsItem): String? {
        val cover = SaiXunText.trimmed(item.coverImage)
        if (cover.isNotEmpty()) return CdnAsset.urlFor(cover)
        return if (item.sourceType == "official") officialDefaultEventCover else null
    }

    private fun resolveListSection(
        item: EventNewsItem,
        zoneId: ZoneId,
    ): SectionDescriptor {
        when (item.status) {
            1 -> return SectionDescriptor("live", "进行中", "")
            0 -> return SectionDescriptor("upcoming", "即将开始", "")
            3 -> return SectionDescriptor("canceled", "已取消", "")
        }

        val start = parseDateOnly(item.startDate, zoneId)
            ?: return SectionDescriptor("ended", "已结束", "")
        val zdt = start.atZone(zoneId)
        val month = zdt.monthValue
        return SectionDescriptor(
            key = "ended-${zdt.year}-$month",
            title = "${month}月",
            caption = "已结束",
        )
    }

    private fun parseMatchSummaryText(value: String?): MatchSummary? {
        val text = SaiXunText.trimmed(value)
        SaiXunText.captures("""^(.+?)\s+(\d+)\s+-\s+(\d+)\s+(.+)$""", text, ignoreCase = false)?.let { groups ->
            return MatchSummary(
                home = localizeMatchPlayerName(groups[1]),
                away = localizeMatchPlayerName(groups[4]),
                homeScore = groups[2].toIntOrNull(),
                awayScore = groups[3].toIntOrNull(),
            )
        }
        SaiXunText.captures("""^(.+?)\s+-\s+(.+)$""", text, ignoreCase = false)?.let { groups ->
            return MatchSummary(
                home = localizeMatchPlayerName(groups[1]),
                away = localizeMatchPlayerName(groups[2]),
                homeScore = null,
                awayScore = null,
            )
        }
        return null
    }

    private fun buildCardHighlight(
        status: Int,
        roundText: String,
        latestResultText: String,
    ): SaiXunCardHighlight? {
        val summary = parseMatchSummaryText(latestResultText) ?: return null

        if (status == 2) {
            val homeScore = summary.homeScore ?: return null
            val awayScore = summary.awayScore ?: return null
            if (roundText != "决赛" || homeScore == awayScore) return null
            val homeWon = homeScore > awayScore
            val winner = if (homeWon) summary.home else summary.away
            val loser = if (homeWon) summary.away else summary.home
            return SaiXunCardHighlight(
                type = SaiXunCardHighlight.Kind.CHAMPION,
                label = "冠军",
                primary = winner,
                secondary = "${max(homeScore, awayScore)} : ${min(homeScore, awayScore)} $loser",
            )
        }

        if (status != 0 && status != 1) return null
        val primary = if (summary.homeScore != null && summary.awayScore != null) {
            "${summary.home} ${summary.homeScore} : ${summary.awayScore} ${summary.away}"
        } else {
            "${summary.home} vs ${summary.away}"
        }
        return SaiXunCardHighlight(
            type = if (status == 1) SaiXunCardHighlight.Kind.LIVE else SaiXunCardHighlight.Kind.UPCOMING,
            label = roundText,
            primary = primary,
            secondary = "",
        )
    }

    private fun formatMonthDay(instant: Instant, zoneId: ZoneId): String {
        val zdt = instant.atZone(zoneId)
        return "${zdt.monthValue}月${zdt.dayOfMonth}日"
    }

    private fun formatEventNewsTime(instant: Instant, now: Instant, zoneId: ZoneId): String {
        val zdt = instant.atZone(zoneId)
        val clock = "${SaiXunText.pad2(zdt.hour)}:${SaiXunText.pad2(zdt.minute)}"

        return when (diffLocalDays(instant, now = now, zoneId = zoneId)) {
            0 -> "今天 $clock"
            1 -> "明天 $clock"
            2 -> "后天 $clock"
            else -> "${zdt.monthValue}月${zdt.dayOfMonth}日 $clock"
        }
    }

    private fun diffLocalDays(target: Instant, now: Instant, zoneId: ZoneId): Int {
        val targetDate = target.atZone(zoneId).toLocalDate()
        val today = now.atZone(zoneId).toLocalDate()
        return ChronoUnit.DAYS.between(today, targetDate).toInt()
    }

    /** 按给定日历的零点解析 `YYYY-MM-DD`，避免纯日期在西半球设备往前偏移一天。 */
    private fun parseDateOnly(value: String?, zoneId: ZoneId): Instant? {
        if (value.isNullOrEmpty()) return null
        val groups = SaiXunText.captures("""^(\d{4})-(\d{1,2})-(\d{1,2})$""", value, ignoreCase = false)
            ?: return null
        val year = groups[1].toIntOrNull() ?: return null
        val month = groups[2].toIntOrNull() ?: return null
        val day = groups[3].toIntOrNull() ?: return null
        return runCatching {
            LocalDate.of(year, month, day).atStartOfDay(zoneId).toInstant()
        }.getOrNull()
    }

    /** 统一委托 `AppFormat.parseDateTime` 解析 RFC3339（含小数秒、Z 或偏移）及无偏移时间。 */
    private fun parseDateTime(value: String?, zoneId: ZoneId): Instant? =
        AppFormat.parseDateTime(value, zoneId = zoneId)

    private fun normalizeMatch(
        match: EventNewsMatchInfo,
        now: Instant,
        zoneId: ZoneId,
    ): SaiXunMatch {
        val startAt = parseDateTime(match.startTime, zoneId)
        val effectiveStatus = effectiveMatchStatus(match, startAt = startAt, now = now)

        val homeLocalizedName = localizeMatchPlayerName(match.homePlayerName)
        val awayLocalizedName = localizeMatchPlayerName(match.awayPlayerName)
        val homeEnglishName = homeLocalizedName.ifEmpty { "待定" }
        val awayEnglishName = awayLocalizedName.ifEmpty { "待定" }
        val homeNames = resolveMatchPlayerNames(match.homePlayerNameZh, englishName = homeEnglishName)
        val awayNames = resolveMatchPlayerNames(match.awayPlayerNameZh, englishName = awayEnglishName)
        val homeParts = resolvePlayerTextParts(
            firstName = match.homePlayerFirstName,
            lastName = match.homePlayerLastName,
            fullName = homeEnglishName,
        )
        val awayParts = resolvePlayerTextParts(
            firstName = match.awayPlayerFirstName,
            lastName = match.awayPlayerLastName,
            fullName = awayEnglishName,
        )

        val homeFlagEmoji = sanitizeFlagEmoji(match.homePlayerFlagEmoji)
        val awayFlagEmoji = sanitizeFlagEmoji(match.awayPlayerFlagEmoji)
        val homeCountryCode = SaiXunText.trimmed(match.homePlayerCountryCode).lowercase()
        val awayCountryCode = SaiXunText.trimmed(match.awayPlayerCountryCode).lowercase()
        val official = match.sourceType == "official"

        val showScore = isMatchScoreReady(match)
        val startZdt = startAt?.atZone(zoneId)
        val roundName = standardizeRoundText(match.roundName)

        return SaiXunMatch(
            id = match.id,
            roundName = roundName.ifEmpty { "轮次待更新" },
            roundOrder = match.roundOrder,
            matchOrder = match.matchOrder,
            status = effectiveStatus,
            statusText = eventNewsStatusText(effectiveStatus, fallback = "待更新"),
            isLive = effectiveStatus == 1,
            startAt = startAt,
            startTimeText = startAt?.let { formatEventNewsTime(it, now = now, zoneId = zoneId) } ?: "时间待定",
            clockText = startZdt?.let { "${SaiXunText.pad2(it.hour)}:${SaiXunText.pad2(it.minute)}" } ?: "时间待定",
            dayKey = startZdt?.let { "${it.year}-${SaiXunText.pad2(it.monthValue)}-${SaiXunText.pad2(it.dayOfMonth)}" }
                ?: "unscheduled",
            dayLabel = startAt?.let { formatMatchDayLabel(it, now = now, zoneId = zoneId) } ?: "时间待定",
            homePlayerName = homeNames.name,
            homePlayerSubName = homeNames.subName,
            homePlayerFirstName = homeParts.firstName,
            homePlayerLastName = homeParts.lastName,
            homePlayerFlagEmoji = homeFlagEmoji,
            homePlayerCountryCode = homeCountryCode,
            homePlayerFlag = resolvePlayerFlag(homeFlagEmoji, homeCountryCode),
            homePlayerAvatar = resolvePlayerAvatar(match.homePlayerAvatar, official = official),
            homeResultText = buildPlayerResultText(match.winnerSide, side = 1),
            awayPlayerName = awayNames.name,
            awayPlayerSubName = awayNames.subName,
            awayPlayerFirstName = awayParts.firstName,
            awayPlayerLastName = awayParts.lastName,
            awayPlayerFlagEmoji = awayFlagEmoji,
            awayPlayerCountryCode = awayCountryCode,
            awayPlayerFlag = resolvePlayerFlag(awayFlagEmoji, awayCountryCode),
            awayPlayerAvatar = resolvePlayerAvatar(match.awayPlayerAvatar, official = official),
            awayResultText = buildPlayerResultText(match.winnerSide, side = 2),
            showScore = showScore,
            homeScore = match.homeScore,
            awayScore = match.awayScore,
            scoreText = if (showScore) "${match.homeScore} : ${match.awayScore}" else "-",
            winnerSide = match.winnerSide,
            metaText = formatBestOfText(match.bestOf),
            isPlaceholder = match.isPlaceholder,
        )
    }

    private fun effectiveMatchStatus(
        match: EventNewsMatchInfo,
        startAt: Instant?,
        now: Instant,
    ): Int {
        if (match.status != 0) return match.status

        val hasWinner = match.winnerSide > 0
        val hasScore = match.homeScore > 0 || match.awayScore > 0
        if (hasWinner && hasScore) return 2
        if (startAt == null || startAt.isAfter(now)) return 0
        val elapsedSeconds = Duration.between(startAt, now).seconds
        return if (elapsedSeconds <= MATCH_LIVE_FALLBACK_WINDOW_SECONDS) 1 else 2
    }

    /** 只按源数据状态判断比分是否可信，按开赛时间推断出的进行中不展示 0:0。 */
    private fun isMatchScoreReady(match: EventNewsMatchInfo): Boolean =
        match.status == 1 || match.status == 2 || match.homeScore > 0 || match.awayScore > 0

    private fun buildPlayerResultText(winnerSide: Int, side: Int): String {
        if (winnerSide != 1 && winnerSide != 2) return ""
        if (side != 1 && side != 2) return ""
        return if (winnerSide == side) "胜" else "败"
    }

    /** 有后台维护的中文名时主名用中文、英文名作为副名；没有中文名时只显示英文名（占位名已在上一步译成中文）。 */
    private fun resolveMatchPlayerNames(
        nameZh: String?,
        englishName: String,
    ): ResolvedPlayerNames {
        val zh = SaiXunText.trimmed(nameZh)
        if (zh.isEmpty() || zh == englishName) return ResolvedPlayerNames(englishName, "")
        return ResolvedPlayerNames(zh, englishName)
    }

    private fun splitDisplayName(name: String?): PlayerTextParts {
        val text = SaiXunText.trimmed(name)
        if (text.isEmpty() || text == "待定") {
            return PlayerTextParts("", text.ifEmpty { "待定" })
        }
        val parts = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.size <= 1) return PlayerTextParts("", text)
        return PlayerTextParts(
            firstName = parts.dropLast(1).joinToString(" "),
            lastName = parts.last(),
        )
    }

    private fun resolvePlayerTextParts(
        firstName: String?,
        lastName: String?,
        fullName: String,
    ): PlayerTextParts {
        val normalizedFirstName = SaiXunText.trimmed(firstName)
        val normalizedLastName = SaiXunText.trimmed(lastName)
        if (normalizedFirstName.isNotEmpty() || normalizedLastName.isNotEmpty()) {
            return PlayerTextParts(
                firstName = normalizedFirstName,
                lastName = normalizedLastName.ifEmpty { fullName.ifEmpty { "待定" } },
            )
        }
        return splitDisplayName(fullName)
    }

    private fun resolvePlayerAvatar(raw: String?, official: Boolean): SaiXunImageSource {
        val url = CdnAsset.urlFor(SaiXunText.trimmed(raw))
        if (url != null) return SaiXunImageSource.Remote(url)
        return if (official) officialPlayerPlaceholder else defaultPlayerAvatar
    }

    private fun formatMatchDayLabel(instant: Instant, now: Instant, zoneId: ZoneId): String {
        val zdt = instant.atZone(zoneId)
        val weekdayIndex = zdt.dayOfWeek.value % 7
        val weekday = SaiXunTables.weekdayLabels.getOrElse(weekdayIndex) { "" }
        val base = "${zdt.monthValue}月${zdt.dayOfMonth}日 $weekday"

        return when (diffLocalDays(instant, now = now, zoneId = zoneId)) {
            0 -> "$base · 今天"
            1 -> "$base · 明天"
            -1 -> "$base · 昨天"
            else -> base
        }
    }

    private fun matchStartMillis(match: SaiXunMatch): Long =
        match.startAt?.toEpochMilli() ?: Long.MAX_VALUE

    private val MATCH_COMPARATOR = Comparator<SaiXunMatch> { left, right ->
        val leftTime = matchStartMillis(left)
        val rightTime = matchStartMillis(right)
        if (leftTime != rightTime) return@Comparator leftTime.compareTo(rightTime)
        if (left.matchOrder != right.matchOrder) return@Comparator left.matchOrder.compareTo(right.matchOrder)
        left.id.compareTo(right.id)
    }

    /** 按开赛时间倒序（最近结束的在前）；没有开赛时间的仍排在最后。 */
    private val ENDED_MATCH_COMPARATOR = Comparator<SaiXunMatch> { left, right ->
        val leftTime = matchStartMillis(left)
        val rightTime = matchStartMillis(right)
        if (leftTime != rightTime) {
            if (leftTime == Long.MAX_VALUE) return@Comparator 1
            if (rightTime == Long.MAX_VALUE) return@Comparator -1
            return@Comparator rightTime.compareTo(leftTime)
        }
        MATCH_COMPARATOR.compare(right, left)
    }

    private val ROUND_COMPARATOR = Comparator<SaiXunRound> { left, right ->
        if (left.roundOrder != right.roundOrder) return@Comparator left.roundOrder.compareTo(right.roundOrder)
        val leftTime = left.matches.firstOrNull()?.let { matchStartMillis(it) } ?: Long.MAX_VALUE
        val rightTime = right.matches.firstOrNull()?.let { matchStartMillis(it) } ?: Long.MAX_VALUE
        leftTime.compareTo(rightTime)
    }

    /** 已取消的场次不会再打，与已结束放在一起。 */
    private fun isEndedMatch(match: SaiXunMatch): Boolean =
        match.status == 2 || match.status == 3
}
