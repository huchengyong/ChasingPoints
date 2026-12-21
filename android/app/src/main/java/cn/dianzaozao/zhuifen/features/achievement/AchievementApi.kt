package cn.dianzaozao.zhuifen.features.achievement

import cn.dianzaozao.zhuifen.app.NotificationInfo
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.serialization.Serializable

/** 成就模块的读取与写入门面，统一经 [SessionStore] 的认证入口；同时供换季提醒弹窗复用通知读写。 */
class AchievementApi(
    private val session: SessionStore,
) {
    suspend fun honorWall(
        userId: Long = 0L,
        gameType: Int,
        historySeasonId: Long,
        historyPage: Int,
        historyPageSize: Int = 20,
    ): HonorWallResponse {
        val path = ApiQuery.path(
            "/api/achievement/honor-wall",
            mapOf(
                "user_id" to userId.takeIf { it > 0L },
                "game_type" to gameType,
                "history_season_id" to historySeasonId.takeIf { it > 0L },
                "history_page" to historyPage,
                "history_page_size" to historyPageSize,
            ),
        )
        return session.authorizedRequest(path)
    }

    suspend fun detail(achievementId: Long): AchievementDetailResponse {
        val path = ApiQuery.path(
            "/api/achievement/detail",
            mapOf("achievement_id" to achievementId),
        )
        return session.authorizedRequest(path)
    }

    suspend fun titles(): UserTitlesResponse =
        session.authorizedRequest("/api/achievement/titles")

    suspend fun equipTitle(titleId: Long, equip: Boolean) {
        session.authorizedPost<EquipTitleRequest, AchievementCommonResponse>(
            path = "/api/achievement/title/equip",
            body = EquipTitleRequest(titleId = titleId, equip = equip),
        )
    }

    /** 荣誉墙换季通知：读取最近 10 条 `season_rollover` 类型通知。 */
    suspend fun latestSeasonRolloverNotifications(): List<NotificationInfo> {
        val path = ApiQuery.path(
            "/api/notification/list",
            mapOf(
                "page" to 1,
                "page_size" to 10,
                "type" to "season_rollover",
            ),
        )
        val response: NotificationListResponse = session.authorizedRequest(path)
        return response.list
    }

    suspend fun markNotificationRead(notificationId: Long) {
        session.authorizedPost<NotificationIdRequest, AchievementCommonResponse>(
            path = "/api/notification/read",
            body = NotificationIdRequest(notificationId = notificationId),
        )
    }

    @Serializable
    private data class EquipTitleRequest(
        val titleId: Long,
        val equip: Boolean,
    )

    @Serializable
    private data class NotificationIdRequest(
        val notificationId: Long,
    )
}
