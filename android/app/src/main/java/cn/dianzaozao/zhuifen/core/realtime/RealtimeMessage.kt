package cn.dianzaozao.zhuifen.core.realtime

import cn.dianzaozao.zhuifen.core.network.ApiClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 与服务端 `ws.Message` 信封一致：`{ "type": ..., "data": ... }`。 */
data class RealtimeMessage(
    val type: String,
    /** 原始 `data` JSON 字节；业务侧按各自模型解码，通道不持有业务结构。 */
    val payload: ByteArray? = null,
) {
    inline fun <reified T> decodePayload(json: Json = ApiClient.defaultJson()): T? {
        val bytes = payload ?: return null
        return runCatching {
            json.decodeFromString<T>(bytes.decodeToString())
        }.getOrNull()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RealtimeMessage) return false
        if (type != other.type) return false
        return payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = type.hashCode()
        result = 31 * result + (payload?.contentHashCode() ?: 0)
        return result
    }

    companion object {
        private val envelopeJson: Json = ApiClient.defaultJson()

        /** 解析失败或缺少字符串 `type` 的消息返回 null，由连接层忽略。 */
        fun parse(text: String): RealtimeMessage? {
            val root = runCatching { envelopeJson.parseToJsonElement(text) }.getOrNull() as? JsonObject
                ?: return null
            val typePrimitive = root["type"] as? JsonPrimitive ?: return null
            if (!typePrimitive.isString) return null
            val type = typePrimitive.content
            val data = root["data"]
            val payload = if (data != null && data !is JsonNull) {
                data.toString().encodeToByteArray()
            } else {
                null
            }
            return RealtimeMessage(type = type, payload = payload)
        }
    }
}

/** `WS_MESSAGE_TYPES` 的全量类型常量，与服务端及 iOS `WSMessageType` 一一对应。 */
object WSMessageType {
    const val scoreUpdate = "score_update"
    const val roundEnd = "round_end"
    const val roundStart = "round_start"
    const val matchEnd = "match_end"
    const val matchStart = "match_start"
    const val matchRoleChanged = "match_role_changed"
    const val matchFinishRequest = "match_finish_request"
    const val matchFinishConfirm = "match_finish_confirm"
    const val matchFinishDispute = "match_finish_dispute"
    const val matchFinishWithdraw = "match_finish_withdraw"
    const val matchFinishExpired = "match_finish_expired"
    const val matchFinishTimeout = "match_finish_timeout"
    const val matchInviteState = "match_invite_state"
    const val notificationUpdate = "notification_update"
    const val rankInfoUpdated = "rank_info_updated"
    const val userDataUpdated = "user_data_updated"
    const val sessionInvalid = "session_invalid"
    const val sync = "sync"
    const val ping = "ping"
    const val pong = "pong"

    /** 对应 JS 里的 `'*'` 全量订阅。 */
    const val any = "*"
}
