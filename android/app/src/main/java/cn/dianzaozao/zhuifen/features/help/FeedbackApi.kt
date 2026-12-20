package cn.dianzaozao.zhuifen.features.help

import cn.dianzaozao.zhuifen.core.network.HttpMethod
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.serialization.Serializable

/** `CreateFeedbackTicketResp`。 */
@Serializable
data class CreateFeedbackTicketResponse(
    val success: Boolean = false,
    val message: String? = null,
    val ticketId: Long? = null,
)

/** 反馈提交入口：已登录走用户接口，访客走公开接口。 */
class FeedbackApi(
    private val session: SessionStore,
) {
    suspend fun create(payload: FeedbackTicketPayload): CreateFeedbackTicketResponse {
        val body = session.api.json
            .encodeToString(FeedbackTicketPayload.serializer(), payload)
            .encodeToByteArray()
        return if (session.currentIdentity != null) {
            session.authorizedRequest(
                path = "/api/user/feedback/create",
                method = HttpMethod.POST,
                body = body,
            )
        } else {
            session.optionalAuthRequest(
                path = "/api/feedback/create",
                method = HttpMethod.POST,
                body = body,
            )
        }
    }
}
