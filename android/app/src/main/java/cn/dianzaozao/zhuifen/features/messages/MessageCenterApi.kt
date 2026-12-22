package cn.dianzaozao.zhuifen.features.messages

import cn.dianzaozao.zhuifen.app.NotificationInfo
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.serialization.Serializable

/**
 * 通知接口门面，路径与字段以 `backend/chasing_points.api` 的通知模块为准，
 * 1:1 对齐 iOS `MessageCenterAPI.swift`。
 */
class MessageCenterApi(
    private val session: SessionStore,
) {
    suspend fun list(page: Int): NotificationListResponse {
        val path = ApiQuery.path(
            "/api/notification/list",
            mapOf(
                "page" to page.toString(),
                "page_size" to PAGE_SIZE.toString(),
            ),
        )
        val raw: NotificationListWireResponse = session.authorizedRequest(path)
        return NotificationListResponse(
            success = raw.success,
            total = raw.total,
            unreadCount = raw.unreadCount,
            list = raw.list.orEmpty(),
        )
    }

    suspend fun markRead(id: Long) {
        session.authorizedPost<NotificationIdRequest, CommonResponse>(
            "/api/notification/read",
            NotificationIdRequest(notificationId = id),
        )
    }

    suspend fun markAllRead() {
        session.authorizedPost<EmptyRequest, CommonResponse>(
            "/api/notification/read-all",
            EmptyRequest(),
        )
    }

    suspend fun delete(id: Long) {
        session.authorizedPost<NotificationIdRequest, CommonResponse>(
            "/api/notification/delete",
            NotificationIdRequest(notificationId = id),
        )
    }

    @Serializable
    private data class NotificationListWireResponse(
        val success: Boolean = true,
        val total: Long = 0L,
        val unreadCount: Int = 0,
        val list: List<NotificationInfo>? = null,
    )

    @Serializable
    private data class NotificationIdRequest(
        val notificationId: Long,
    )

    @Serializable
    private class EmptyRequest

    @Serializable
    private data class CommonResponse(
        val success: Boolean = true,
    )

    companion object {
        const val PAGE_SIZE: Int = 20
    }
}

data class NotificationListResponse(
    val success: Boolean,
    val total: Long,
    val unreadCount: Int,
    val list: List<NotificationInfo>,
)
