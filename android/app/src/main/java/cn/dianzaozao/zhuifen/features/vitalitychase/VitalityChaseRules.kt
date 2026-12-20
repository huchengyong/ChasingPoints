package cn.dianzaozao.zhuifen.features.vitalitychase

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlin.math.max

data class VitalityGatePrompt(
    val kind: Kind,
    val title: String,
    val message: String,
    val hasReviveCard: Boolean,
    val availableReviveCards: Int,
    val isMember: Boolean,
    val confirmText: String,
    val cancelText: String,
) {
    enum class Kind {
        SELF_EMPTY,
        OPPONENT_EMPTY,
    }
}

data class VitalityChaseRuleSection(
    val key: String,
    val title: String,
    val items: List<String>,
)

data class ReviveCardActionState(
    val title: String,
    val disabled: Boolean,
)

/**
 * 活力值与追分值业务文案、倒计时与门槛提示规则，1:1 复刻 `iOS/iOS/Features/VitalityChase/VitalityChaseRules.swift`。
 */
object VitalityChaseRules {
    val chaseReasonText: Map<String, String> = mapOf(
        "in_placement" to "你仍在定级赛中，定级完成后开始累计追分值",
        "opponent_in_placement" to "对手仍在定级赛中，双方定级完成后才产生追分值",
        "not_new_high" to "未刷新本赛季该球种最高排位分",
        "not_rated" to "本场未计入有效排位（如练习赛、平局或同对手当日第6场起）",
        "legacy_rules" to "旧规则对局不产生追分值",
        "frozen" to "追分值账户已冻结，本次未发放",
        "feature_off" to "追分值功能未开启或对局早于上线时间",
    )

    val chaseStatusText: Map<String, String> = mapOf(
        "none" to "未产生",
        "pending_voucher" to "待上传凭证",
        "pending_review" to "审核中",
        "approved" to "已入账",
        "rejected" to "已驳回",
        "expired" to "超时作废",
        "voided" to "已冲正作废",
    )

    val vitalityReasonText: Map<String, String> = mapOf(
        "winner" to "胜方不消耗活力值",
        "match_loss" to "排位负场消耗 1 点活力值",
        "placement_protected" to "定级保护未扣减活力值",
        "not_rated" to "非有效排位未扣减活力值",
        "feature_off" to "活力值门槛未开启",
    )

    val chaseBizTypeText: Map<String, String> = mapOf(
        "match_pending" to "对局刷新最高（待核验）",
        "voucher_approve" to "凭证核验通过",
        "voucher_reject" to "凭证驳回作废",
        "voucher_expire" to "凭证超时未传作废",
        "season_qualified" to "赛季达标奖励",
        "season_rank" to "赛季名次奖励",
        "redeem_member" to "兑换会员天数",
        "admin_adjust" to "平台手工调整",
        "match_void_clawback" to "无效对局扣回",
        "voucher_resubmit" to "重新提交开台凭证",
    )

    val vitalityBizTypeText: Map<String, String> = mapOf(
        "match_loss" to "排位负场消耗",
        "revive_card" to "使用复活卡回满",
        "match_void_refund" to "无效对局返还",
    )

    val reviveCardTypeText: Map<String, String> = mapOf(
        "member_daily" to "会员每日复活卡",
        "checkin" to "连续签到复活卡",
    )

    val ruleSections: List<VitalityChaseRuleSection> = listOf(
        VitalityChaseRuleSection(
            key = "concepts",
            title = "三个核心概念（互不混淆）",
            items = listOf(
                "排位分（V2）：只衡量个人实力、段位与榜单名次，赢加输扣，不可消费或兑换。",
                "活力值：参加排位赛的每日资格，全局各球种共用，输一场有效排位扣 1 点，每日自动回满；会员“成长值”仅用于VIP等级展示，与活力值完全独立。",
                "追分值（积分）：可兑换平台会员天数；仅当双方都完成定级后，你的排位分刷新本赛季最高时发放超出部分。",
            ),
        ),
        VitalityChaseRuleSection(
            key = "vitality",
            title = "活力值与复活卡规则",
            items = listOf(
                "定级赛保护：某球种 V2 已计分不足 10 场时，输球不扣活力值，保障新人完成定级。",
                "开局门槛：仅排位赛要求双方活力值 ≥ 1；练习赛不受活力值限制。",
                "复活卡补充：活力值为 0 时可用复活卡回满（会员每日可领 1 张当日有效卡；连续签到达到指定天数也可领 1 张限时卡，具体天数见活力中心）。",
            ),
        ),
        VitalityChaseRuleSection(
            key = "chase_points",
            title = "追分值核验与隔离底线",
            items = listOf(
                "追分线按“用户 × 球种 × 赛季”独立记录，只升不降；掉分后再打回未超出部分不重复发放。",
                "对局产生的追分值先进入“待核验”，需在 48 小时内上传真实球馆付费开台订单截图，核验通过后转为可用。",
                "无论核验是否通过或超时作废，追分线均照常抬升；输方永远不扣追分值，活力值与追分值之间无任何换算或购买通道。",
            ),
        ),
    )

    fun chaseReasonLabel(reasonCode: String?): String {
        if (reasonCode.isNullOrEmpty()) return ""
        return chaseReasonText[reasonCode] ?: "未产生追分值"
    }

    fun chaseStatusLabel(status: String?): String {
        if (status.isNullOrEmpty()) return "未知状态"
        return chaseStatusText[status] ?: status
    }

    fun vitalityReasonLabel(reason: String?, change: Int = 0): String {
        if (change < 0) return "排位负场 −1 活力值"
        if (!reason.isNullOrEmpty()) {
            vitalityReasonText[reason]?.let { return it }
        }
        return "活力值无变化"
    }

    fun chaseBizTypeLabel(bizType: String): String =
        chaseBizTypeText[bizType] ?: if (bizType.isEmpty()) "追分值变动" else bizType

    fun vitalityBizTypeLabel(bizType: String): String =
        vitalityBizTypeText[bizType] ?: if (bizType.isEmpty()) "活力值变动" else bizType

    fun reviveCardTypeLabel(cardType: String?): String =
        if (cardType == null) "复活卡" else reviveCardTypeText[cardType] ?: "复活卡"

    fun formatVoucherCountdown(
        deadlineIso: String?,
        now: Instant = Instant.now(),
    ): String {
        val deadline = AppFormat.parseDateTime(deadlineIso) ?: return ""
        val diffSeconds = Duration.between(now, deadline).seconds
        if (diffSeconds <= 0L) return "已超过上传期限"
        val totalMinutes = diffSeconds / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return "剩余 ${hours.toString()} 小时 ${minutes.toString()} 分钟"
    }

    fun canUploadVoucher(
        status: String?,
        deadlineIso: String?,
        now: Instant = Instant.now(),
    ): Boolean {
        if (status != "pending_voucher" && status != "rejected") return false
        if (deadlineIso.isNullOrEmpty()) return true
        val deadline = AppFormat.parseDateTime(deadlineIso) ?: return true
        return deadline.isAfter(now)
    }

    fun reviveCardActionState(currentVitality: Int, maxVitality: Int): ReviveCardActionState = when {
        currentVitality >= maxVitality -> ReviveCardActionState(title = "已满", disabled = true)
        currentVitality > 0 -> ReviveCardActionState(title = "未耗尽", disabled = true)
        else -> ReviveCardActionState(title = "立即使用", disabled = false)
    }

    fun formatChaseGapHint(enabled: Boolean?, chaseLine: Int?, chaseGap: Int?): String {
        if (enabled != true || chaseLine == null || chaseLine <= 0) return ""
        val gap = max(0, chaseGap ?: 0)
        return if (gap == 0) {
            "本季追分线 ${chaseLine.toString()} 分 · 下场赢球即可刷新最高赚追分值"
        } else {
            "本季追分线 ${chaseLine.toString()} 分 · 再追 ${gap.toString()} 分刷新最高"
        }
    }

    fun resolveGatePrompt(
        blockReason: String?,
        message: String?,
        hasReviveCard: Boolean? = null,
        availableReviveCards: Int? = null,
        isMember: Boolean? = null,
    ): VitalityGatePrompt? {
        if (blockReason != "self_vitality_empty" && blockReason != "opponent_vitality_empty") {
            return null
        }
        if (blockReason == "opponent_vitality_empty") {
            return VitalityGatePrompt(
                kind = VitalityGatePrompt.Kind.OPPONENT_EMPTY,
                title = "无法开始排位",
                message = if (!message.isNullOrEmpty()) message else "对方活力值不足，可改打练习赛。",
                hasReviveCard = false,
                availableReviveCards = 0,
                isMember = false,
                confirmText = "知道了",
                cancelText = "",
            )
        }
        val hasCard = hasReviveCard == true
        val member = isMember == true
        val defaultMsg = if (hasCard) {
            "今日活力值已耗尽，可使用复活卡回满，或改打练习赛（不受限制）。"
        } else {
            "今日活力值已耗尽，次日自动回满，练习赛不受限制。"
        }
        val confirmTitle = when {
            hasCard -> "去用复活卡"
            member -> "前往活力中心"
            else -> "去签到领卡"
        }
        return VitalityGatePrompt(
            kind = VitalityGatePrompt.Kind.SELF_EMPTY,
            title = "活力值不足",
            message = if (!message.isNullOrEmpty()) message else defaultMsg,
            hasReviveCard = hasCard,
            availableReviveCards = availableReviveCards ?: 0,
            isMember = member,
            confirmText = confirmTitle,
            cancelText = "改打练习赛",
        )
    }

    fun buildRedeemRequestNo(
        tierCode: String,
        now: Instant = Instant.now(),
    ): String {
        val code = tierCode.ifEmpty { "vip" }
        val millis = now.toEpochMilli()
        val suffix = UUID.randomUUID().toString().take(8).lowercase()
        return "redeem_${code}_${millis.toString()}_$suffix"
    }

    fun shortTime(
        iso: String?,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        if (iso.isNullOrEmpty()) return "--"
        val formatted = AppFormat.shortDateTime(iso, zoneId = zoneId)
        return formatted.ifEmpty { "--" }
    }
}
