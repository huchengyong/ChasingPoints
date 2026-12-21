package cn.dianzaozao.zhuifen.features.match.share

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.MemberIdentity
import cn.dianzaozao.zhuifen.features.match.rules.EntryLink
import cn.dianzaozao.zhuifen.features.match.rules.EntryLinkTarget
import cn.dianzaozao.zhuifen.features.match.rules.MatchSummaryItem
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

data class SharePosterBadge(
    val text: String,
    val tier: String,
)

data class SharePosterCard(
    val label: String,
    val value: String,
    val desc: String?,
    val tone: String?,
)

data class SharePosterQrTarget(
    val url: String,
    val caption: String,
)

data class SharePosterPayload(
    val gameTypeName: String,
    val resultText: String,
    val rankChangeLabel: String,
    val myName: String,
    val opponentName: String,
    val myScore: Int,
    val opponentScore: Int,
    val matchTime: String,
    val highlights: List<SharePosterCard>,
    val stats: List<SharePosterCard>,
    val myIdentity: MemberIdentity,
    val myAvatar: String,
    val opponentAvatar: String,
    val opponentBadge: SharePosterBadge?,
    val qrURL: String,
    val qrCaption: String,
) {
    val isMember: Boolean
        get() = myIdentity.showBadge

    val headerExtra: Float
        get() = if (isMember) ShareResultRules.MEMBER_HEADER_EXTRA else 0f

    val statsTop: Float
        get() = ShareResultRules.statsTop(highlightCount = highlights.size, headerExtra = headerExtra)

    val height: Float
        get() = ShareResultRules.posterHeight(
            highlightCount = highlights.size,
            statCount = stats.size,
            headerExtra = headerExtra,
        )
}

/**
 * 战绩海报的布局与文案规则，逐条对应 `uniapp/utils/posterGenerator.js` 的 `drawMatchPoster`
 * 与 iOS `ShareResultRules.swift`。
 */
object ShareResultRules {
    const val CANVAS_WIDTH: Int = 750

    /** 会员模板在头部多出的高度，卡片下方所有内容整体下移。 */
    const val MEMBER_HEADER_EXTRA: Float = 124f

    /** 分享者头像半径；对应 `POSTER_AVATAR_RADIUS`。 */
    const val MEMBER_AVATAR_RADIUS: Float = 44f

    const val HEADER_TITLE: String = "追分 · 对局战报"
    const val DEFAULT_RESULT: String = "已完赛"
    const val PRACTICE_LABEL: String = "练习赛"
    const val MY_SCORE_LABEL: String = "我的得分"
    const val OPPONENT_SCORE_LABEL: String = "对手得分"
    const val SUMMARY_NOTE: String = "总结口径与战报页一致"
    const val HIGHLIGHTS_TITLE: String = "本场亮点"
    const val STATS_TITLE: String = "本场数据"
    const val STATS_SUBTITLE: String = "海报展示项与对局总结页保持同一统计口径"
    const val EMPTY_HIGHLIGHTS: String = "当前模式暂无可展示亮点，但战绩已完成记录"
    const val QR_HINT: String = "微信扫一扫进入小程序"
    const val BRAND: String = "追分"
    const val FOOTNOTE: String = "真实对局数据生成，仅供复盘与分享"
    const val MATCH_QR_CAPTION: String = "微信扫码查看这场比赛"
    const val HOME_QR_CAPTION: String = "微信扫码打开追分"

    private val FALLBACK_DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy/M/d", Locale.SIMPLIFIED_CHINESE)

    fun highlightsSubtitle(gameTypeName: String): String =
        "按${gameTypeName}模式提炼这场最值得记住的表现"

    fun matchTimeText(
        matchTime: String,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        if (matchTime.isEmpty()) return "对局时间 --"
        val formatted = AppFormat.shortDateTime(matchTime, zoneId = zoneId)
        return "对局时间 ${if (formatted.isEmpty()) matchTime else formatted}"
    }

    fun rankChangeLabel(matchMode: String?, rankChange: Int): String = when {
        matchMode == "practice" -> PRACTICE_LABEL
        rankChange > 0 -> "排位 +${rankChange.toString()}"
        rankChange < 0 -> "排位 ${rankChange.toString()}"
        else -> "排位 ±0"
    }

    /** 文案里拼数字前直接 `.toString()`，避免系统区域给 Int 加千分位。 */
    fun scoreText(score: Int): String = score.toString()

    fun displayName(name: String, fallback: String): String {
        val value = name.ifEmpty { fallback }
        val count = value.codePointCount(0, value.length)
        if (count <= 7) return value
        val endOffset = value.offsetByCodePoints(0, 6)
        return "${value.substring(0, endOffset)}…"
    }

    /** 公开对局指向对局入口，私密或缺失（按私密处理）指向首页。 */
    fun resolvePosterQrTarget(visibility: String?, matchId: Long): SharePosterQrTarget {
        if (visibility == "public" && matchId > 0L) {
            return SharePosterQrTarget(
                url = EntryLink.buildLink(EntryLinkTarget.Match(matchId = matchId)),
                caption = MATCH_QR_CAPTION,
            )
        }
        return SharePosterQrTarget(
            url = EntryLink.buildLink(EntryLinkTarget.Home),
            caption = HOME_QR_CAPTION,
        )
    }

    fun payload(from: ShareResultData): SharePosterPayload {
        val gameTypeName = from.gameTypeName.ifEmpty { GameTypeCatalog.label(from.gameType) }
        val myIdentity = MemberIdentity.resolve(
            vipLevel = from.myVipLevel ?: 0,
            rankLevel = from.myRankLevel ?: 0,
        )
        val opponent = MemberIdentity.resolve(
            vipLevel = from.opponentVipLevel ?: 0,
            rankLevel = from.opponentRankLevel ?: 0,
        )
        val qr = resolvePosterQrTarget(visibility = from.visibility, matchId = from.matchId)
        return SharePosterPayload(
            gameTypeName = gameTypeName,
            resultText = from.result.ifEmpty { DEFAULT_RESULT },
            rankChangeLabel = rankChangeLabel(matchMode = from.matchMode, rankChange = from.rankChange),
            myName = displayName(from.myName, fallback = "我"),
            opponentName = displayName(from.opponentName, fallback = "对手"),
            myScore = from.myScore,
            opponentScore = from.opponentScore,
            matchTime = from.matchTime,
            highlights = cards(from = from.summaryHighlights, limit = 4),
            stats = cards(from = from.summaryStats, limit = 6),
            myIdentity = myIdentity,
            myAvatar = from.myAvatar,
            opponentAvatar = from.opponentAvatar,
            opponentBadge = if (opponent.showBadge) {
                SharePosterBadge(text = opponent.badgeText, tier = opponent.tier)
            } else {
                null
            },
            qrURL = qr.url,
            qrCaption = qr.caption,
        )
    }

    /** 数据读取或解码失败时按小程序走降级海报，不把失败页展示给用户。 */
    fun fallbackPayload(
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): SharePosterPayload = SharePosterPayload(
        gameTypeName = "中式八球",
        resultText = DEFAULT_RESULT,
        rankChangeLabel = rankChangeLabel(matchMode = null, rankChange = 0),
        myName = "我",
        opponentName = "对手",
        myScore = 0,
        opponentScore = 0,
        matchTime = FALLBACK_DATE_FORMATTER.format(now.atZone(zoneId)),
        highlights = emptyList(),
        stats = emptyList(),
        myIdentity = MemberIdentity.resolve(vipLevel = 0, rankLevel = 0),
        myAvatar = "",
        opponentAvatar = "",
        opponentBadge = null,
        qrURL = EntryLink.buildLink(EntryLinkTarget.Home),
        qrCaption = HOME_QR_CAPTION,
    )

    fun statsTop(highlightCount: Int, headerExtra: Float = 0f): Float {
        val rows = max((highlightCount + 1) / 2, 1)
        return 572f + headerExtra + 56f + (rows * 170).toFloat() + 20f
    }

    fun posterHeight(highlightCount: Int, statCount: Int, headerExtra: Float = 0f): Float {
        val statRows = (statCount + 1) / 2
        val statsEnd = statsTop(highlightCount = highlightCount, headerExtra = headerExtra) +
            56f +
            (statRows * 170).toFloat()
        return max(1320f + headerExtra, statsEnd + 240f)
    }

    private fun cards(from: List<MatchSummaryItem>?, limit: Int): List<SharePosterCard> =
        from.orEmpty().take(limit).map { item ->
            SharePosterCard(
                label = item.label.ifEmpty { "--" },
                value = item.value.ifEmpty { "--" },
                desc = item.desc?.takeIf { it.isNotEmpty() },
                tone = item.tone,
            )
        }
}
