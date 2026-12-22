package cn.dianzaozao.zhuifen.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

class ApiError(
    override val message: String,
    val statusCode: Int? = null,
    val reason: String? = null,
    kind: Kind? = null,
    val responseBody: ByteArray? = null,
) : Exception(message) {
    enum class Kind {
        NETWORK,
        SERVER,
        BUSINESS,
        UNAUTHORIZED,
        SESSION_INVALID,
        INVALID_RESPONSE,
        CANCELED,
    }

    val kind: Kind = kind ?: inferKind(statusCode = statusCode, reason = reason)

    val isUnauthorized: Boolean
        get() = statusCode == 401

    val isSessionInvalid: Boolean
        get() = reason == "SESSION_INVALID"

    /** 按接口的 snake_case 契约解码响应体里的结构化字段。 */
    inline fun <reified T> decodeBody(json: Json = ApiClient.defaultJson()): T? {
        val bytes = responseBody ?: return null
        return runCatching {
            json.decodeFromString(json.serializersModule.serializer<T>(), bytes.decodeToString())
        }.getOrNull()
    }

    companion object {
        private fun inferKind(statusCode: Int?, reason: String?): Kind {
            if (reason == "SESSION_INVALID") return Kind.SESSION_INVALID
            if (statusCode == 401) return Kind.UNAUTHORIZED
            if (statusCode != null && statusCode >= 500) return Kind.SERVER
            if (statusCode != null) return Kind.BUSINESS
            return Kind.NETWORK
        }
    }
}
