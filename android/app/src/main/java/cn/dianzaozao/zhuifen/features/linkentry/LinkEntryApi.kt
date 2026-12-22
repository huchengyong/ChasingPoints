package cn.dianzaozao.zhuifen.features.linkentry

import cn.dianzaozao.zhuifen.core.network.HttpMethod
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.serialization.Serializable

@Serializable
data class LinkEntryPreviewRequest(
    val inviteCode: String,
) {
    /** 邀请短码属于凭据，打印时脱敏。 */
    override fun toString(): String = "LinkEntryPreviewRequest(inviteCode=<redacted>)"
}

/** `PublicMatchInvitePreviewInfo`：访客在兑换前只能看到邀请人的公开资料。 */
@Serializable
data class LinkEntryPreviewInfo(
    val inviterName: String = "",
    val inviterAvatar: String = "",
    val expiresAt: String = "",
)

/** `PublicMatchInvitePreviewResp`。 */
@Serializable
data class LinkEntryPreviewResponse(
    val success: Boolean = true,
    val message: String? = null,
    val preview: LinkEntryPreviewInfo? = null,
)

/** 公开预览接口；访客也能调用，登录态下仍走统一的凭证与失效规则。 */
class LinkEntryApi(
    private val session: SessionStore,
) {
    suspend fun preview(inviteCode: String): LinkEntryPreviewResponse {
        val body = session.api.json.encodeToString(
            LinkEntryPreviewRequest.serializer(),
            LinkEntryPreviewRequest(inviteCode = inviteCode.trim()),
        ).encodeToByteArray()
        return session.optionalAuthRequest(
            path = "/api/public/match-invite/preview",
            method = HttpMethod.POST,
            body = body,
        )
    }
}
