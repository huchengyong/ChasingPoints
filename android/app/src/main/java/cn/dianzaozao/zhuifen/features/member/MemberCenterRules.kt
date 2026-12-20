package cn.dianzaozao.zhuifen.features.member

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.MemberIdentity
import cn.dianzaozao.zhuifen.features.profile.MemberGrowthCard
import cn.dianzaozao.zhuifen.features.profile.MemberStatus
import java.time.Instant
import java.util.Locale

/**
 * VIP 中心文案规则，迁移小程序 `utils/member-center.js` 与 iOS `MemberCenterRules.swift` 的非支付部分。
 * 支付、下单与订单轮询不进原生端；由 `AppFlags.canShowPaidMembershipEntry` 关闭入口。
 */
data class MemberCenterSummary(
    val statusText: String,
    val title: String,
    val description: String,
    val primaryActionText: String,
)

data class MemberEntryCard(
    val visible: Boolean,
    val eyebrow: String,
    val statusText: String,
    val title: String,
    val description: String,
    val actionText: String,
    val priceText: String,
)

data class MemberTierPreview(
    val tier: String,
    val label: String,
    val levelText: String,
    val sampleLevel: Int,
    val badgeText: String,
    val current: Boolean,
    val reached: Boolean,
) {
    val id: String
        get() = tier
}

data class MemberIdentityPreview(
    val active: Boolean,
    val frozen: Boolean,
    val level: Int,
    val identity: MemberIdentity,
    val hint: String,
    val tiers: List<MemberTierPreview>,
)

/** 套餐只保留卡片选择规则；原生端当前不展示订阅区块。 */
data class MemberPlan(
    val planCode: String,
    val planName: String,
)

data class MemberPlanCard(
    val planCode: String,
    val planName: String,
    val selected: Boolean,
) {
    val id: String
        get() = planCode
}

object MemberCenterRules {
    private data class TierDef(
        val tier: String,
        val label: String,
        val levelText: String,
        val minLevel: Int,
        val maxLevel: Int,
    )

    private val TIERS = listOf(
        TierDef("standard", "标准", "Lv1–Lv2", 1, 2),
        TierDef("advanced", "进阶", "Lv3–Lv4", 3, 4),
        TierDef("premium", "尊享", "Lv5", 5, 5),
    )

    fun resolveEntryCard(
        memberStatus: MemberStatus?,
        now: Instant,
        complianceMode: Boolean,
    ): MemberEntryCard {
        val expiresAtText = formattedExpiresAt(memberStatus?.memberExpiresAt)
        val active = isActive(memberStatus, now = now)

        if (complianceMode) {
            if (active) {
                return MemberEntryCard(
                    visible = true,
                    eyebrow = "VIP权益",
                    statusText = "VIP权益中",
                    title = "VIP权益已生效",
                    description = "查看当前权益明细和有效期。",
                    actionText = "查看权益",
                    priceText = "",
                )
            }
            if (expiresAtText.isNotEmpty()) {
                return MemberEntryCard(
                    visible = true,
                    eyebrow = "VIP权益",
                    statusText = "已结束",
                    title = "获赠VIP已结束",
                    description = "上次获赠VIP有效期到 $expiresAtText，新的权益到账后会继续展示。",
                    actionText = "查看权益",
                    priceText = "",
                )
            }
            return MemberEntryCard(
                visible = false,
                eyebrow = "",
                statusText = "",
                title = "",
                description = "",
                actionText = "",
                priceText = "",
            )
        }

        if (active) {
            return MemberEntryCard(
                visible = true,
                eyebrow = "VIP中心",
                statusText = "VIP中",
                title = "VIP有效期至 $expiresAtText",
                description = "当前VIP已生效，可随时续费顺延时长。",
                actionText = "立即续费",
                priceText = "月卡 ¥19",
            )
        }
        if (expiresAtText.isNotEmpty()) {
            return MemberEntryCard(
                visible = true,
                eyebrow = "VIP中心",
                statusText = "已到期",
                title = "VIP已到期",
                description = "上次VIP有效期到 $expiresAtText，现在可以继续续费。",
                actionText = "立即续费",
                priceText = "月卡 ¥19",
            )
        }
        return MemberEntryCard(
            visible = true,
            eyebrow = "VIP中心",
            statusText = "未开通",
            title = "月卡VIP",
            description = "开通后即可在这里查看VIP状态，并随时继续订阅。",
            actionText = "立即开通",
            priceText = "月卡 ¥19",
        )
    }

    fun resolveSummary(
        memberStatus: MemberStatus?,
        now: Instant,
        complianceMode: Boolean,
    ): MemberCenterSummary {
        val expiresAtText = formattedExpiresAt(memberStatus?.memberExpiresAt)
        val active = isActive(memberStatus, now = now)
        val growth = MemberGrowthCard.resolve(memberStatus, now = now)
        val tierLabel = tierLabel(level = growth.level)

        if (complianceMode) {
            if (active) {
                return MemberCenterSummary(
                    statusText = "VIP权益中",
                    title = "获赠VIP权益已生效",
                    description = "当前有效期至 $expiresAtText",
                    primaryActionText = "查看权益",
                )
            }
            if (expiresAtText.isNotEmpty()) {
                return MemberCenterSummary(
                    statusText = "已结束",
                    title = "获赠VIP权益已结束",
                    description = "上次获赠VIP有效期到 $expiresAtText",
                    primaryActionText = "查看权益",
                )
            }
            return MemberCenterSummary(
                statusText = "暂无权益",
                title = "暂未获得VIP权益",
                // 发放方式由下方「权益说明」交代，顶部只写状态。
                description = "",
                primaryActionText = "查看权益",
            )
        }

        if (active) {
            val growthStatus = "Lv${growth.level}，今日已计入 ${growth.todayGrowthCount}/${growth.dailyCap}"
            return MemberCenterSummary(
                statusText = "VIP中",
                title = "月卡VIP生效中",
                description = "当前有效期至 $expiresAtText，VIP成长 $growthStatus，展示「$tierLabel」外观。",
                primaryActionText = "立即续费",
            )
        }
        if (expiresAtText.isNotEmpty()) {
            val hasGrowthProgress =
                growth.growthPoints > 0 || growth.level > 1 || memberStatus?.growthFrozen == true
            val description = if (hasGrowthProgress) {
                "上次VIP有效期到 $expiresAtText，当前成长 Lv${growth.level} 已冻结，续开后恢复继续成长和「$tierLabel」外观。"
            } else {
                "上次VIP有效期到 $expiresAtText，续费后会从当前时间重新开始计算。"
            }
            return MemberCenterSummary(
                statusText = "已到期",
                title = "VIP已到期",
                description = description,
                primaryActionText = "立即续费",
            )
        }
        return MemberCenterSummary(
            statusText = "未开通",
            title = "开通月卡VIP",
            description = "目前先开放月卡订阅，开通后完成真实对局可累计VIP成长，成长等级解锁更高阶外观。",
            primaryActionText = "立即开通",
        )
    }

    fun resolveIdentityPreview(
        memberStatus: MemberStatus?,
        now: Instant,
        rankLevel: Int,
        complianceMode: Boolean,
    ): MemberIdentityPreview {
        val expiresAtText = memberStatus?.memberExpiresAt.orEmpty().trim()
        val active = isActive(memberStatus, now = now)
        val growth = MemberGrowthCard.resolve(memberStatus, now = now)
        val level = growth.level
        val frozen = !active && expiresAtText.isNotEmpty()
        val identity = MemberIdentity.resolve(vipLevel = if (active) level else 0, rankLevel = rankLevel)
        val tierLabel = tierLabel(level = level)

        val hint = when {
            active -> "当前展示「${identity.tierLabel}」外观：别人会在排行榜、对局和好友列表里看到你的头像框与 ${identity.badgeText}。"
            frozen -> "VIP已到期，外观已隐藏；${if (complianceMode) "权益恢复" else "续开"}后会恢复「$tierLabel」外观。"
            complianceMode -> "获得VIP权益后，别人会在排行榜、对局和好友列表里看到你的头像框与 VIP 标识。"
            else -> "开通VIP后，别人会在排行榜、对局和好友列表里看到你的头像框与 VIP 标识。"
        }

        return MemberIdentityPreview(
            active = active,
            frozen = frozen,
            level = level,
            identity = identity,
            hint = hint,
            tiers = TIERS.map { spec ->
                MemberTierPreview(
                    tier = spec.tier,
                    label = spec.label,
                    levelText = spec.levelText,
                    sampleLevel = spec.minLevel,
                    badgeText = "VIP${spec.minLevel}",
                    current = active && spec.tier == identity.tier,
                    reached = level >= spec.minLevel,
                )
            },
        )
    }

    fun resolvePlanCards(
        plans: List<MemberPlan>,
        selectedPlanCode: String,
    ): List<MemberPlanCard> = plans.map { plan ->
        MemberPlanCard(
            planCode = plan.planCode,
            planName = plan.planName,
            selected = plan.planCode == selectedPlanCode,
        )
    }

    fun formatPrice(priceFen: Int = 1900): String =
        String.format(Locale.US, "¥%.2f", priceFen / 100.0)

    private fun formattedExpiresAt(value: String?): String {
        val raw = value.orEmpty().trim()
        if (raw.isEmpty()) return ""
        val formatted = AppFormat.fullDateTime(raw)
        return formatted.ifEmpty { raw }
    }

    private fun isActive(memberStatus: MemberStatus?, now: Instant): Boolean {
        if (memberStatus?.isActive != true) return false
        val expiresAt = AppFormat.parseDateTime(memberStatus.memberExpiresAt) ?: return false
        return expiresAt.isAfter(now)
    }

    private fun tierLabel(level: Int): String =
        TIERS.firstOrNull { level in it.minLevel..it.maxLevel }?.label ?: TIERS.last().label
}
