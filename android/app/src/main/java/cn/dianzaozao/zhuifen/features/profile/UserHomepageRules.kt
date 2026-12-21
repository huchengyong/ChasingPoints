package cn.dianzaozao.zhuifen.features.profile

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.GameTypeOption
import cn.dianzaozao.zhuifen.core.domain.MemberIdentity
import java.time.Instant
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

data class CoreMetric(
    /** total / wins / win-rate / max-streak。 */
    val key: String,
    val label: String,
    /** 加载中为 "—"。 */
    val value: String,
) {
    val id: String
        get() = key
}

data class RankCardView(
    val ranked: Boolean,
    val name: String,
    val iconUrl: String?,
    val score: Int,
    /** 0..100。 */
    val progress: Int,
    val hint: String,
)

data class RankGameTypeView(
    val primaryGameType: Int,
    val primaryLabel: String,
    /** 不足两个时为空。 */
    val tabs: List<GameTypeOption>,
    val needsPick: Boolean,
)

data class ReputationChip(
    val text: String,
    val restricted: Boolean,
)

data class MemberEntry(
    /** none / active / expired。 */
    val state: String,
    val text: String,
)

data class CompactRewardEntry(
    val visible: Boolean,
    val floatable: Boolean,
    val inline: Boolean,
    val state: String,
    val title: String,
    val description: String,
    val statusText: String,
    /** "favorite-venue" 或 ""。 */
    val action: String,
    val actionText: String,
)

/** 「我的」页的展示规则，逐条对应 iOS `UserHomepageRules.swift` 与小程序 `utils/user-homepage.js`。 */
object UserHomepageRules {
    private const val DEFAULT_RANK_ICON = "/static/images/ranks/rank_bronze.png"
    private const val LOADING_VALUE = "—"

    /** 生涯数据统计全部球种；段位分随球种切换，只放在段位卡里。 */
    fun coreMetrics(stats: UserStats?, isLoading: Boolean): List<CoreMetric> {
        val winRate = stats?.winRate ?: 0.0
        return listOf(
            CoreMetric(
                key = "total",
                label = "场次",
                value = if (isLoading) LOADING_VALUE else (stats?.totalMatches ?: 0).toString(),
            ),
            CoreMetric(
                key = "wins",
                label = "胜场",
                value = if (isLoading) LOADING_VALUE else (stats?.wins ?: 0).toString(),
            ),
            CoreMetric(
                key = "win-rate",
                label = "胜率",
                value = if (isLoading) LOADING_VALUE else "${jsNumber(winRate)}%",
            ),
            CoreMetric(
                key = "max-streak",
                label = "最高连胜",
                value = if (isLoading) LOADING_VALUE else (stats?.maxWinStreak ?: 0).toString(),
            ),
        )
    }

    /** 段位卡：`next_score` 是下一段位的起始分；6 级（王者）为最高段位。 */
    fun rankCard(rankInfo: RankInfo?): RankCardView {
        if (rankInfo == null) {
            return RankCardView(
                ranked = false,
                name = "未定级",
                iconUrl = CdnAsset.urlFor(DEFAULT_RANK_ICON),
                score = 0,
                progress = 0,
                hint = "完成首场排位赛后开始定级",
            )
        }

        val isMaxLevel = rankInfo.level >= 6
        val score = rankInfo.rankScore
        val nextScore = rankInfo.nextScore
        val progress = if (isMaxLevel) 100 else rankInfo.progress.coerceIn(0, 100)
        val hint = when {
            isMaxLevel -> "已达到最高段位"
            nextScore > 0 -> {
                val nextName = rankInfo.nextName.trim().ifEmpty { "下一段位" }
                "距${nextName}还差 ${max(0, nextScore - score)} 分"
            }
            else -> ""
        }

        val trimmedIcon = rankInfo.icon.trim()
        return RankCardView(
            ranked = true,
            name = rankInfo.name.trim().ifEmpty { "未定级" },
            iconUrl = CdnAsset.urlFor(trimmedIcon.ifEmpty { DEFAULT_RANK_ICON }),
            score = score,
            progress = progress,
            hint = hint,
        )
    }

    /**
     * 段位卡球种：优先用户设的常用球种；没设时取排位场次最多的球种，同场次比排位分，再按球种固定顺序。
     * 只在常用球种与打过排位的球种之间切换，不足两个时不显示切换。
     */
    fun rankGameTypeView(
        preferredGameType: Int,
        rankInfoMap: RankInfoMap,
    ): RankGameTypeView {
        fun rankedMatches(option: GameTypeOption): Int {
            val info = rankInfoMap[option.value] ?: return 0
            return info.totalWins + info.totalLosses
        }

        val played = GameTypeCatalog.ordered.filter { rankedMatches(it) > 0 }
        val preferred = GameTypeCatalog.ordered.firstOrNull { it.value == preferredGameType }
        var mostPlayed: GameTypeOption? = null
        for (item in played) {
            val best = mostPlayed
            if (best == null) {
                mostPlayed = item
                continue
            }
            val matchDiff = rankedMatches(item) - rankedMatches(best)
            if (matchDiff != 0) {
                mostPlayed = if (matchDiff > 0) item else best
            } else if ((rankInfoMap[item.value]?.rankScore ?: 0) > (rankInfoMap[best.value]?.rankScore ?: 0)) {
                mostPlayed = item
            }
        }

        val primary = preferred ?: mostPlayed ?: GameTypeCatalog.ordered.first()
        val tabs = GameTypeCatalog.ordered.filter { it == primary || it in played }
        return RankGameTypeView(
            primaryGameType = primary.value,
            primaryLabel = primary.label,
            tabs = if (tabs.size > 1) tabs else emptyList(),
            needsPick = preferred == null && played.isEmpty(),
        )
    }

    fun reputationChip(reputation: ReputationStatus?, isLoading: Boolean): ReputationChip {
        val statusText = reputation?.statusText.orEmpty().trim()
        if (statusText.isEmpty()) {
            return ReputationChip(
                text = if (isLoading) "信誉同步中" else "信誉暂不可用",
                restricted = false,
            )
        }
        val restricted = reputation?.status == "restricted"
        return ReputationChip(
            text = if (restricted) statusText else "信誉$statusText",
            restricted = restricted,
        )
    }

    /** 本人「我的」页的会员身份：会员有效且读到真实段位才显示头像框，段位加载中不沿用旧数据。 */
    fun selfMemberIdentity(
        isLoggedIn: Boolean,
        memberStatus: MemberStatus?,
        rankInfo: RankInfo?,
        rankLoading: Boolean,
        now: Instant = Instant.now(),
    ): MemberIdentity {
        if (!isLoggedIn) return MemberIdentity.resolve(vipLevel = 0, rankLevel = 0)

        val expiresAt = AppFormat.parseDateTime(memberStatus?.memberExpiresAt)
        val active = memberStatus?.isActive == true && (expiresAt != null && expiresAt.isAfter(now))
        val rankLevel = if (rankLoading) 0 else (rankInfo?.level ?: 0)
        return MemberIdentity.resolve(
            vipLevel = if (active) MemberGrowthCard.resolve(memberStatus, now).level else 0,
            rankLevel = rankLevel,
        )
    }

    /** 会员中心入口的右侧状态：从未开通时不提示，避免把入口做成推销位。 */
    fun memberEntry(memberStatus: MemberStatus?, now: Instant = Instant.now()): MemberEntry {
        val expiresAtText = memberStatus?.memberExpiresAt.orEmpty().trim()
        if (expiresAtText.isEmpty()) return MemberEntry(state = "none", text = "")

        val expiresAt = AppFormat.parseDateTime(expiresAtText)
        val isActive = memberStatus?.isActive == true && (expiresAt?.isAfter(now) ?: true)
        val displayDate = AppFormat.dateOnly(expiresAtText)
        return if (isActive) {
            MemberEntry(
                state = "active",
                text = "${displayDate.ifEmpty { expiresAtText.take(10) }} 到期",
            )
        } else {
            MemberEntry(state = "expired", text = "已到期")
        }
    }

    fun compactRewardEntry(rewardStatus: FavoriteVenueRewardStatus?): CompactRewardEntry {
        val card = FavoriteVenueReward.taskCard(rewardStatus)
        val rawStatus = rewardStatus?.status.orEmpty().trim()
        val state = rawStatus.ifEmpty { "not_started" }
        val floatable = card.visible && (state == "not_started" || state == "rejected")
        val inline = card.visible && state == "pending_review"

        var title = card.title
        var description = card.description
        if (state == "not_started") {
            val duration = FavoriteVenueReward.formatDuration(
                rewardDays = FavoriteVenueReward.rewardDays(rewardStatus),
            )
            title = "送 $duration"
            description = "添加常玩球馆，审核通过后自动到账"
        }

        return CompactRewardEntry(
            visible = card.visible,
            floatable = floatable,
            inline = inline,
            state = state,
            title = title,
            description = description,
            statusText = card.statusText,
            action = if (floatable) "favorite-venue" else "",
            actionText = if (floatable) card.actionText else "",
        )
    }

    /** 资料头部等级标签：对应页面里的 `profileLevelText`。 */
    fun profileLevelText(
        memberStatus: MemberStatus?,
        identity: MemberIdentity,
        isLoading: Boolean,
        now: Instant = Instant.now(),
    ): String {
        if (memberStatus == null && isLoading) return "等级同步中"
        if (identity.showBadge) return "${identity.badgeText} · ${identity.tierLabel}"
        return MemberGrowthCard.resolve(memberStatus, now).levelLabel
    }

    /** JS 数字转字符串：整数不带小数点（50 → "50"），小数保留有效数字（66.7 → "66.7"）。 */
    private fun jsNumber(value: Double): String {
        if (!value.isFinite()) return "0"
        if (floor(value) == value && abs(value) < 1e15) {
            return value.toLong().toString()
        }
        return value.toString()
    }
}
