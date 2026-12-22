package cn.dianzaozao.zhuifen.features.opponents

import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.features.h2h.AdvantageLevel
import cn.dianzaozao.zhuifen.features.h2h.H2HRules
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** 迁移自 `uniapp/utils/opponent-record.js` 的纯规则。 */
data class OpponentRecordViewModel(
    val isTargetMode: Boolean,
    val subjectName: String,
    val navigationTitle: String,
    val loginHint: String,
    val searchPlaceholder: String,
    val emptyText: String,
    val emptyHint: String,
)

enum class OpponentTone {
    LEAD,
    TRAIL,
    BALANCED,
    WAITING,
}

data class OpponentCard(
    val opponent: OpponentRecord,
    val totalMatches: Int,
    val isMeOpponent: Boolean,
    val winRateText: String,
    val recordText: String,
    /** 供好友主页复用；过往对手页主列表按紧凑两标签展示。 */
    val sampleText: String,
    val lastMatchText: String,
    val relationshipText: String,
    val relationshipBadge: String,
    val tone: OpponentTone,
) {
    val id: Long
        get() = opponent.id
}

object OpponentRecordRules {
    /** 查询参数与 JS / iOS 一致：`keyword` 始终携带（可为空），`target_user_id` 仅在目标模式追加。 */
    fun requestParams(
        page: Int,
        pageSize: Int = 20,
        keyword: String,
        targetUserId: Long,
    ): Map<String, Any?> {
        val params = linkedMapOf<String, Any?>(
            "page" to page,
            "page_size" to pageSize,
            "keyword" to keyword,
        )
        if (targetUserId > 0L) {
            params["target_user_id"] = targetUserId
        }
        return params
    }

    fun viewModel(targetName: String, targetUserId: Long): OpponentRecordViewModel {
        if (targetUserId <= 0L) {
            return OpponentRecordViewModel(
                isTargetMode = false,
                subjectName = "你",
                navigationTitle = "过往对手",
                loginHint = "请登录后查看过往对手",
                searchPlaceholder = "搜索对手",
                emptyText = "暂无过往对手",
                emptyHint = "快去发起一场 PK 吧",
            )
        }

        val resolvedName = targetName.ifEmpty { "这位球友" }
        return OpponentRecordViewModel(
            isTargetMode = true,
            subjectName = resolvedName,
            navigationTitle = "对方战绩",
            loginHint = "请登录后查看对方战绩",
            searchPlaceholder = "搜索 TA 的对手",
            emptyText = "暂无过往对手",
            emptyHint = "",
        )
    }

    fun statDisplayText(value: Int?, isFailed: Boolean = false): String {
        if (isFailed || value == null) return "—"
        return value.toString()
    }

    fun cards(
        opponents: List<OpponentRecord>,
        subjectName: String,
        currentUserId: Long = 0L,
        showWinRateLabel: Boolean = false,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): List<OpponentCard> = opponents.map { opponent ->
        card(
            opponent = opponent,
            subjectName = subjectName,
            currentUserId = currentUserId,
            showWinRateLabel = showWinRateLabel,
            now = now,
            zoneId = zoneId,
        )
    }

    fun card(
        opponent: OpponentRecord,
        subjectName: String,
        currentUserId: Long = 0L,
        showWinRateLabel: Boolean = false,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): OpponentCard {
        val wins = opponent.wins
        val losses = opponent.losses
        val totalMatches = if (opponent.totalMatches > 0) opponent.totalMatches else wins + losses
        val isMeOpponent = currentUserId > 0L && opponent.id == currentUserId
        val level = H2HRules.advantageLevel(
            totalMatches = totalMatches,
            myWins = wins,
            opponentWins = losses,
        )
        val winRate = if (opponent.winRate.isFinite()) opponent.winRate.roundToInt() else 0
        val winRateText = if (totalMatches > 0) {
            "$winRate%${if (showWinRateLabel) " 胜率" else ""}"
        } else {
            "—"
        }

        return OpponentCard(
            opponent = opponent,
            totalMatches = totalMatches,
            isMeOpponent = isMeOpponent,
            winRateText = winRateText,
            recordText = "$wins 胜 $losses 负",
            sampleText = if (totalMatches > 0) "$totalMatches 场交锋" else "等待首场交锋",
            lastMatchText = if (opponent.lastMatchAt.isEmpty()) {
                "还没交过手"
            } else {
                AppFormat.relativeTime(opponent.lastMatchAt, now = now, zoneId = zoneId)
            },
            relationshipText = relationshipText(level = level, subjectName = subjectName),
            relationshipBadge = relationshipBadge(level = level),
            tone = tone(level = level),
        )
    }

    /** 直接返回结构化路由，不进行二次 URL 解码，避免破坏含 `%` 的昵称。 */
    fun h2hRoute(
        opponent: OpponentRecord,
        targetUserId: Long,
        targetName: String,
        targetAvatar: String,
    ): AppRoute.H2hRecord {
        val isTargetMode = targetUserId > 0L
        return AppRoute.H2hRecord(
            opponentId = if (opponent.id > 0L) opponent.id else 0L,
            targetUserId = if (isTargetMode) targetUserId else 0L,
            targetName = if (isTargetMode) targetName.ifEmpty { "球友" } else "",
            targetAvatar = if (isTargetMode) targetAvatar else "",
            opponentName = opponent.name.ifEmpty { "对手" },
        )
    }

    private fun relationshipText(level: AdvantageLevel, subjectName: String): String = when (level) {
        AdvantageLevel.NO_SAMPLE -> "${subjectName}和他还没形成样本"
        AdvantageLevel.BALANCED -> "${subjectName}和他势均力敌"
        AdvantageLevel.SLIGHT_LEAD -> "${subjectName}略占上风"
        AdvantageLevel.SLIGHT_TRAIL -> "${subjectName}暂时落后"
        AdvantageLevel.CLEAR_LEAD -> "${subjectName}明显占优"
        AdvantageLevel.CLEAR_TRAIL -> "${subjectName}最近被压制"
    }

    private fun relationshipBadge(level: AdvantageLevel): String = when (level) {
        AdvantageLevel.NO_SAMPLE -> "待交锋"
        AdvantageLevel.BALANCED -> "均势"
        AdvantageLevel.SLIGHT_LEAD -> "领先"
        AdvantageLevel.SLIGHT_TRAIL -> "落后"
        AdvantageLevel.CLEAR_LEAD -> "压制"
        AdvantageLevel.CLEAR_TRAIL -> "被压制"
    }

    private fun tone(level: AdvantageLevel): OpponentTone = when (level) {
        AdvantageLevel.SLIGHT_LEAD, AdvantageLevel.CLEAR_LEAD -> OpponentTone.LEAD
        AdvantageLevel.SLIGHT_TRAIL, AdvantageLevel.CLEAR_TRAIL -> OpponentTone.TRAIL
        AdvantageLevel.BALANCED -> OpponentTone.BALANCED
        AdvantageLevel.NO_SAMPLE -> OpponentTone.WAITING
    }
}
