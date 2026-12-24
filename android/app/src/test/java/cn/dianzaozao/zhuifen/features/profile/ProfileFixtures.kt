package cn.dianzaozao.zhuifen.features.profile

import java.time.Instant
import java.time.OffsetDateTime
import org.json.JSONArray
import org.json.JSONObject

/**
 * 「我的」页接口与规则的虚构夹具，字段与 `backend/chasing_points.api` 及 iOS `ProfileFixtures.swift` 一致。
 */
internal object ProfileFixtures {
    const val MEMBER_EXPIRES_AT = "2026-08-01 12:00:00"

    fun time(iso: String): Instant = OffsetDateTime.parse(iso).toInstant()

    // 接口响应 JSON（snake_case）

    fun userStatsJson(
        success: Boolean = true,
        totalMatches: Int = 86,
        wins: Int = 51,
        losses: Int = 35,
        winRate: Double = 59.3,
        maxWinStreak: Int = 7,
    ): JSONObject = JSONObject()
        .put("success", success)
        .put("total_matches", totalMatches)
        .put("wins", wins)
        .put("losses", losses)
        .put("win_rate", winRate)
        .put("max_win_streak", maxWinStreak)

    fun reputationJson(
        success: Boolean = true,
        score: Int = 100,
        status: String = "good",
        statusText: String = "良好",
        banUntil: String? = null,
    ): JSONObject = JSONObject()
        .put("success", success)
        .put("score", score)
        .put("status", status)
        .put("status_text", statusText)
        .apply {
            if (banUntil != null) put("ban_until", banUntil)
        }

    fun memberStatusJson(
        success: Boolean = true,
        isActive: Boolean = true,
        currentTime: String = "2026-07-20 12:00:00",
        planCode: String? = "monthly",
        planName: String? = "月卡",
        memberExpiresAt: String? = MEMBER_EXPIRES_AT,
        growthLevel: Int? = null,
        growthPoints: Int? = null,
        todayGrowthCount: Int? = null,
        growthDailyCap: Int? = null,
        growthFrozen: Boolean? = null,
        nextGrowthLevel: Int? = null,
        nextGrowthLevelPoints: Int? = null,
        remainingGrowthPoints: Int? = null,
    ): JSONObject = JSONObject()
        .put("success", success)
        .put("is_active", isActive)
        .put("current_time", currentTime)
        .apply {
            if (planCode != null) put("plan_code", planCode)
            if (planName != null) put("plan_name", planName)
            if (memberExpiresAt != null) put("member_expires_at", memberExpiresAt)
            if (growthLevel != null) put("growth_level", growthLevel)
            if (growthPoints != null) put("growth_points", growthPoints)
            if (todayGrowthCount != null) put("today_growth_count", todayGrowthCount)
            if (growthDailyCap != null) put("growth_daily_cap", growthDailyCap)
            if (growthFrozen != null) put("growth_frozen", growthFrozen)
            if (nextGrowthLevel != null) put("next_growth_level", nextGrowthLevel)
            if (nextGrowthLevelPoints != null) put("next_growth_level_points", nextGrowthLevelPoints)
            if (remainingGrowthPoints != null) put("remaining_growth_points", remainingGrowthPoints)
        }

    fun favoriteVenueRewardJson(
        success: Boolean = true,
        enabled: Boolean = true,
        popupEnabled: Boolean = true,
        rewardDays: Int = 30,
        newUserWindowDays: Int = 7,
        status: String = "not_started",
        memberExpiresAt: String? = null,
        submittedVenueId: Long? = null,
        submittedVenueName: String? = null,
        rejectReason: String? = null,
    ): JSONObject = JSONObject()
        .put("success", success)
        .put("enabled", enabled)
        .put("popup_enabled", popupEnabled)
        .put("reward_days", rewardDays)
        .put("new_user_window_days", newUserWindowDays)
        .put("status", status)
        .apply {
            if (memberExpiresAt != null) put("member_expires_at", memberExpiresAt)
            if (submittedVenueId != null) put("submitted_venue_id", submittedVenueId)
            if (submittedVenueName != null) put("submitted_venue_name", submittedVenueName)
            if (rejectReason != null) put("reject_reason", rejectReason)
        }

    fun vitalityJson(
        gateEnabled: Boolean = true,
        currentVitality: Int = 8,
        maxVitality: Int = 10,
        hasAvailableReviveCard: Boolean = false,
        availableReviveCards: Int = 0,
        checkinTodayDone: Boolean = true,
        checkinStreakDays: Int = 3,
        checkinTargetDays: Int = 7,
        nextRefillAt: String? = null,
    ): JSONObject = JSONObject()
        .put("gate_enabled", gateEnabled)
        .put("current_vitality", currentVitality)
        .put("max_vitality", maxVitality)
        .put("has_available_revive_card", hasAvailableReviveCard)
        .put("available_revive_cards", availableReviveCards)
        .put("checkin_today_done", checkinTodayDone)
        .put("checkin_streak_days", checkinStreakDays)
        .put("checkin_target_days", checkinTargetDays)
        .apply {
            if (nextRefillAt != null) put("next_refill_at", nextRefillAt)
        }

    fun chasePointsJson(
        enabled: Boolean = true,
        availablePoints: Int = 1280,
        pendingPoints: Int = 50,
        frozen: Boolean = false,
        frozenReason: String? = null,
    ): JSONObject = JSONObject()
        .put("enabled", enabled)
        .put("available_points", availablePoints)
        .put("pending_points", pendingPoints)
        .put("frozen", frozen)
        .apply {
            if (frozenReason != null) put("frozen_reason", frozenReason)
        }

    fun overviewJson(
        stats: Any? = JSONObject.NULL,
        reputation: Any? = JSONObject.NULL,
        memberStatus: Any? = JSONObject.NULL,
        favoriteVenueReward: Any? = JSONObject.NULL,
        vitality: Any? = null,
        chasePoints: Any? = null,
    ): String = JSONObject()
        .put("success", true)
        .put("stats", stats ?: JSONObject.NULL)
        .put("reputation", reputation ?: JSONObject.NULL)
        .put("member_status", memberStatus ?: JSONObject.NULL)
        .put("favorite_venue_reward", favoriteVenueReward ?: JSONObject.NULL)
        .apply {
            if (vitality != null) put("vitality", vitality)
            if (chasePoints != null) put("chase_points", chasePoints)
        }
        .toString()

    fun rankInfoJson(
        level: Int = 3,
        name: String = "黄金",
        icon: String = "/static/images/ranks/rank_gold.png",
        rankScore: Int = 1000,
        totalWins: Int = 0,
        totalLosses: Int = 0,
        maxStreak: Int = 0,
        nextLevel: Int = 4,
        nextName: String = "铂金",
        nextScore: Int = 1500,
        progress: Int = 0,
        placementRemaining: Int? = null,
    ): JSONObject = JSONObject()
        .put("level", level)
        .put("name", name)
        .put("icon", icon)
        .put("rank_score", rankScore)
        .put("total_wins", totalWins)
        .put("total_losses", totalLosses)
        .put("max_streak", maxStreak)
        .put("next_level", nextLevel)
        .put("next_name", nextName)
        .put("next_score", nextScore)
        .put("progress", progress)
        .apply {
            if (placementRemaining != null) put("placement_remaining", placementRemaining)
        }

    fun rankInfoItemJson(gameType: Int, rankInfo: JSONObject?): JSONObject = JSONObject()
        .put("game_type", gameType)
        .put("rank_info", rankInfo ?: JSONObject.NULL)

    fun rankInfosJson(items: List<JSONObject>): String = JSONObject()
        .put("success", true)
        .put("rank_infos", JSONArray(items))
        .toString()

    fun matchQrCodeJson(
        qrcodeData: String = "https://zhuifen.cn/invite?code=ABC123",
        expiresInSeconds: Long? = 300L,
        inviteId: String = "invite-1",
    ): String = JSONObject()
        .put("success", true)
        .put("qrcode_data", qrcodeData)
        .put("invite_id", inviteId)
        .put("invite_token", "fixture-invite-token")
        .apply {
            if (expiresInSeconds != null) put("expires_in_seconds", expiresInSeconds)
        }
        .toString()

    // 规则测试模型

    fun statsModel(
        totalMatches: Int = 0,
        wins: Int = 0,
        losses: Int = 0,
        winRate: Double = 0.0,
        maxWinStreak: Int = 0,
    ): UserStats = UserStats(
        success = true,
        totalMatches = totalMatches,
        wins = wins,
        losses = losses,
        winRate = winRate,
        maxWinStreak = maxWinStreak,
    )

    fun reputationModel(
        status: String = "good",
        statusText: String = "良好",
    ): ReputationStatus = ReputationStatus(
        success = true,
        score = 100,
        status = status,
        statusText = statusText,
        banUntil = null,
    )

    fun memberStatusModel(
        isActive: Boolean = false,
        memberExpiresAt: String? = MEMBER_EXPIRES_AT,
        growthLevel: Int? = null,
        growthPoints: Int? = null,
        todayGrowthCount: Int? = null,
        growthDailyCap: Int? = null,
        growthFrozen: Boolean? = null,
        nextGrowthLevel: Int? = null,
        nextGrowthLevelPoints: Int? = null,
        remainingGrowthPoints: Int? = null,
    ): MemberStatus = MemberStatus(
        success = true,
        isActive = isActive,
        currentTime = "2026-07-20 12:00:00",
        planCode = null,
        planName = null,
        memberExpiresAt = memberExpiresAt,
        growthLevel = growthLevel,
        growthPoints = growthPoints,
        todayGrowthCount = todayGrowthCount,
        growthDailyCap = growthDailyCap,
        growthFrozen = growthFrozen,
        nextGrowthLevel = nextGrowthLevel,
        nextGrowthLevelPoints = nextGrowthLevelPoints,
        remainingGrowthPoints = remainingGrowthPoints,
    )

    fun favoriteVenueRewardModel(
        enabled: Boolean = true,
        rewardDays: Int = 30,
        status: String = "not_started",
        submittedVenueName: String? = null,
        rejectReason: String? = null,
    ): FavoriteVenueRewardStatus = FavoriteVenueRewardStatus(
        success = true,
        enabled = enabled,
        popupEnabled = true,
        rewardDays = rewardDays,
        newUserWindowDays = 7,
        status = status,
        memberExpiresAt = null,
        submittedVenueId = null,
        submittedVenueName = submittedVenueName,
        rejectReason = rejectReason,
    )

    fun rankInfoModel(
        level: Int = 1,
        name: String = "青铜",
        icon: String = "",
        rankScore: Int = 1000,
        totalWins: Int = 0,
        totalLosses: Int = 0,
        maxStreak: Int = 0,
        nextLevel: Int = 2,
        nextName: String = "",
        nextScore: Int = 0,
        progress: Int = 0,
        placementRemaining: Int? = null,
    ): RankInfo = RankInfo(
        level = level,
        name = name,
        icon = icon,
        rankScore = rankScore,
        totalWins = totalWins,
        totalLosses = totalLosses,
        maxStreak = maxStreak,
        nextLevel = nextLevel,
        nextName = nextName,
        nextScore = nextScore,
        progress = progress,
        placementRemaining = placementRemaining,
    )
}
