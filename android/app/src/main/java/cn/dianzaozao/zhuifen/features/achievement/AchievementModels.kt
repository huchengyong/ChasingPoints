package cn.dianzaozao.zhuifen.features.achievement

import cn.dianzaozao.zhuifen.app.NotificationInfo
import kotlinx.serialization.Serializable

/**
 * 成就模块的数据模型，字段与 `backend/chasing_points.api` 及 iOS `AchievementModels.swift` 一一对应。
 * `optional` / `omitempty` 字段统一使用可空类型并带 `= null` 默认值，避免后端省略字段时触发反序列化异常。
 */
@Serializable
data class AchievementDef(
    val id: Long,
    val key: String = "",
    val name: String = "",
    val description: String = "",
    val icon: String = "",
    val category: String = "",
    val gameType: Int = 0,
    val rewardTitleName: String? = null,
    val threshold: Int = 0,
    val progress: Int = 0,
    val unlocked: Boolean = false,
    val unlockedAt: String? = null,
)

@Serializable
data class HonorWallProfile(
    val userId: Long,
    val nickname: String = "",
    val avatar: String = "",
)

@Serializable
data class HonorWallSummary(
    val careerUnlocked: Int = 0,
    val careerTotal: Int = 0,
    val universalUnlocked: Int = 0,
    val universalTotal: Int = 0,
    val specialtyGameType: Int = 3,
    val specialtyUnlocked: Int = 0,
    val specialtyTotal: Int = 0,
    val seasonHonors: Int = 0,
    val tournamentHonors: Int = 0,
)

@Serializable
data class HonorItem(
    val id: Long,
    val type: String = "",
    val name: String = "",
    val description: String? = null,
    val icon: String? = null,
    val sourceType: String = "",
    val sourceRefId: Long? = null,
    val sourceRefName: String? = null,
    val rewardTitleName: String? = null,
    val earnedAt: String = "",
)

@Serializable
data class SeasonChallengeInfo(
    val key: String,
    val name: String = "",
    val description: String = "",
    val threshold: Int = 0,
    val progress: Int = 0,
    val completed: Boolean = false,
) {
    val id: String
        get() = key
}

@Serializable
data class HonorWallSeasonInfo(
    val seasonId: Long,
    val seasonName: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val status: Int = 0,
    val gameType: Int = 3,
    val challenges: List<SeasonChallengeInfo> = emptyList(),
)

@Serializable
data class HonorWallHistory(
    val total: Long = 0L,
    val honors: List<HonorItem> = emptyList(),
    val challengeSeason: HonorWallSeasonInfo? = null,
    val challengeRecords: List<SeasonChallengeInfo> = emptyList(),
)

@Serializable
data class TitleInfo(
    val id: Long,
    val titleName: String = "",
    val source: String = "",
    val sourceType: String? = null,
    val sourceRefId: Long? = null,
    val sourceRefName: String? = null,
    val equipped: Boolean = false,
    val grantedAt: String? = null,
    val createdAt: String = "",
)

@Serializable
data class HonorWallResponse(
    val success: Boolean = true,
    val seasonState: String = "",
    val viewerScope: String = "self",
    val profile: HonorWallProfile,
    val equippedTitle: TitleInfo? = null,
    val summary: HonorWallSummary = HonorWallSummary(),
    val recentHonors: List<HonorItem> = emptyList(),
    val careerAchievements: List<AchievementDef> = emptyList(),
    val currentSeason: HonorWallSeasonInfo? = null,
    val history: HonorWallHistory = HonorWallHistory(),
)

@Serializable
data class AchievementDetailResponse(
    val success: Boolean = true,
    val achievement: AchievementDef? = null,
)

@Serializable
data class UserTitlesResponse(
    val success: Boolean = true,
    val list: List<TitleInfo> = emptyList(),
)

@Serializable
data class AchievementCommonResponse(
    val success: Boolean = true,
    val message: String = "",
)

/** `GET /api/notification/list` 响应，供荣誉墙与换季提醒弹窗复用。 */
@Serializable
data class NotificationListResponse(
    val success: Boolean = true,
    val total: Long = 0L,
    val unreadCount: Int = 0,
    val list: List<NotificationInfo> = emptyList(),
)
