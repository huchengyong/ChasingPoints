package cn.dianzaozao.zhuifen.features.profile

import java.time.Instant

/** 常玩球馆奖励的紧凑任务卡。 */
data class FavoriteVenueRewardTaskCard(
    val visible: Boolean,
    val title: String,
    val description: String,
    val actionText: String,
    val statusText: String,
)

/** 1:1 迁移 iOS `FavoriteVenueReward.swift` 与小程序 `favorite-venue-reward.js`。 */
object FavoriteVenueReward {
    private const val SNOOZE_DURATION_MS: Long = 3L * 24L * 60L * 60L * 1000L

    /** 奖励时长文案：整月用「N 个月VIP」，否则「N 天VIP」。 */
    fun formatDuration(rewardDays: Int): String =
        if (rewardDays % 30 == 0) {
            "${rewardDays / 30} 个月VIP"
        } else {
            "$rewardDays 天VIP"
        }

    /** 活动开启且本人尚未获得奖励时，才能对外承诺审核通过后发放VIP。 */
    fun isClaimable(status: FavoriteVenueRewardStatus?): Boolean =
        status?.enabled == true && status.status != "reward_granted"

    /** `status` 为 null 等同 JS 传入 `{}`（`reward_days` 缺省或为 0 按 30）。 */
    fun taskCard(status: FavoriteVenueRewardStatus?): FavoriteVenueRewardTaskCard {
        val rewardText = formatDuration(rewardDays = rewardDays(status))
        val claimable = isClaimable(status)
        val rawStatus = status?.status.orEmpty().trim()
        val state = rawStatus.ifEmpty { "not_started" }
        val submittedVenueName = status?.submittedVenueName.orEmpty().trim()
        val rejectReason = status?.rejectReason.orEmpty().trim()

        if (status?.enabled != true && state == "not_started") {
            return FavoriteVenueRewardTaskCard(
                visible = false,
                title = "",
                description = "",
                actionText = "",
                statusText = "",
            )
        }

        if (state == "pending_review") {
            val outcome = if (claimable) "通过后自动发放 VIP" else "通过后展示给附近球友"
            val description = if (submittedVenueName.isEmpty()) {
                outcome
            } else {
                "$submittedVenueName · $outcome"
            }
            return FavoriteVenueRewardTaskCard(
                visible = true,
                title = "常玩球馆",
                description = description,
                actionText = "",
                statusText = "审核中",
            )
        }

        if (state == "reward_granted") {
            return FavoriteVenueRewardTaskCard(
                visible = false,
                title = "",
                description = "",
                actionText = "",
                statusText = "",
            )
        }

        if (state == "rejected") {
            val fallback = if (claimable) {
                "补充完整后，审核通过仍可领取 VIP"
            } else {
                "补充完整后可重新提交"
            }
            return FavoriteVenueRewardTaskCard(
                visible = true,
                title = "常玩球馆未通过",
                description = if (rejectReason.isEmpty()) fallback else "原因：$rejectReason",
                actionText = "重新提交",
                statusText = "未通过",
            )
        }

        return FavoriteVenueRewardTaskCard(
            visible = true,
            title = "添加常玩球馆，送 $rewardText",
            description = "首次有效添加并审核通过后，VIP会自动到账。",
            actionText = "去领取",
            statusText = "常玩球馆奖励",
        )
    }

    fun floatSnoozeKey(userId: Long, status: String): String =
        "favorite-venue-reward-float-snoozed-until:$userId:${status.ifEmpty { "not_started" }}"

    fun snoozeUntil(from: Instant): Instant = from.plusMillis(SNOOZE_DURATION_MS)

    fun isSnoozed(until: Instant?, now: Instant): Boolean =
        until != null && now.isBefore(until)

    /** JS `reward_days || 30`：缺省与 0 都按 30 天。 */
    fun rewardDays(status: FavoriteVenueRewardStatus?): Int {
        val days = status?.rewardDays ?: 0
        return if (days == 0) 30 else days
    }
}
