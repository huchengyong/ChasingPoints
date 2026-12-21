package cn.dianzaozao.zhuifen.core.network

import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

enum class HttpMethod(val rawValue: String) {
    GET("GET"),
    POST("POST"),
    PUT("PUT"),
    DELETE("DELETE"),
}

class ApiClient(
    private val baseUrl: String = AppConfiguration.apiBaseUrl,
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    val json: Json = defaultJson(),
) {
    suspend inline fun <reified Response> get(
        path: String,
        bearerToken: String? = null,
    ): Response = request(
        path = path,
        method = HttpMethod.GET,
        body = null,
        bearerToken = bearerToken,
        deserializer = json.serializersModule.serializer<Response>(),
    )

    suspend inline fun <reified Body, reified Response> post(
        path: String,
        body: Body,
        bearerToken: String? = null,
    ): Response = post(
        path = path,
        body = body,
        serializer = json.serializersModule.serializer<Body>(),
        deserializer = json.serializersModule.serializer<Response>(),
        bearerToken = bearerToken,
    )

    suspend fun <Body, Response> post(
        path: String,
        body: Body,
        serializer: SerializationStrategy<Body>,
        deserializer: DeserializationStrategy<Response>,
        bearerToken: String? = null,
    ): Response {
        val encoded = json.encodeToString(serializer, body).encodeToByteArray()
        return request(
            path = path,
            method = HttpMethod.POST,
            body = encoded,
            bearerToken = bearerToken,
            deserializer = deserializer,
        )
    }

    suspend inline fun <reified Response> request(
        path: String,
        method: HttpMethod = HttpMethod.GET,
        body: ByteArray? = null,
        bearerToken: String? = null,
    ): Response = request(
        path = path,
        method = method,
        body = body,
        bearerToken = bearerToken,
        deserializer = json.serializersModule.serializer<Response>(),
    )

    suspend fun <Response> request(
        path: String,
        method: HttpMethod = HttpMethod.GET,
        body: ByteArray? = null,
        bearerToken: String? = null,
        deserializer: DeserializationStrategy<Response>,
    ): Response {
        val resolvedUrl = baseUrl.toHttpUrlOrNull()?.resolve(path)
            ?: throw ApiError(message = "请求地址无效", statusCode = null, reason = null)

        val requestBody = when (method) {
            HttpMethod.GET -> null
            HttpMethod.DELETE -> body?.toRequestBody(JSON_MEDIA_TYPE)
            HttpMethod.POST, HttpMethod.PUT -> (body ?: ByteArray(0)).toRequestBody(JSON_MEDIA_TYPE)
        }

        val requestBuilder = Request.Builder()
            .url(resolvedUrl)
            .method(method.rawValue, requestBody)
            .header("Content-Type", "application/json")
        if (bearerToken != null) {
            requestBuilder.header("Authorization", "Bearer $bearerToken")
        }

        val rawResponse = executeCall(requestBuilder.build())
        val statusCode = rawResponse.statusCode
        val rawBody = rawResponse.body
        val bodyText = rawBody.decodeToString()

        val rootElement = runCatching { json.parseToJsonElement(bodyText) }.getOrNull()
        val status = if (rootElement is JsonObject) {
            runCatching { json.decodeFromJsonElement(ResponseStatus.serializer(), rootElement) }.getOrNull()
        } else {
            null
        }

        if (statusCode !in 200..299) {
            throw ApiError(
                message = failureMessage(status, rawBody, statusCode, resolvedUrl.encodedPath),
                statusCode = statusCode,
                reason = status?.reason,
                responseBody = rawBody,
            )
        }
        if (status != null && isBusinessFailure(status)) {
            throw ApiError(
                message = failureMessage(status, rawBody, statusCode, resolvedUrl.encodedPath),
                statusCode = statusCode,
                reason = status.reason,
                responseBody = rawBody,
            )
        }

        val payloadElement: JsonElement = when {
            rootElement is JsonObject && rootElement.containsKey("data") -> rootElement.getValue("data")
            rootElement != null -> rootElement
            else -> throw ApiError(
                message = "服务器响应格式错误",
                statusCode = statusCode,
                kind = ApiError.Kind.INVALID_RESPONSE,
            )
        }

        return try {
            json.decodeFromJsonElement(deserializer, payloadElement)
        } catch (_: Throwable) {
            throw ApiError(
                message = "服务器响应格式错误",
                statusCode = statusCode,
                kind = ApiError.Kind.INVALID_RESPONSE,
            )
        }
    }

    private suspend fun executeCall(request: Request): RawHttpResponse =
        suspendCancellableCoroutine { cont ->
            val call = okHttpClient.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!cont.isActive) return
                    val apiError = if (call.isCanceled()) {
                        ApiError(message = "请求已取消", kind = ApiError.Kind.CANCELED)
                    } else {
                        ApiError(message = "网络连接失败，请检查网络后重试", kind = ApiError.Kind.NETWORK)
                    }
                    cont.resumeWithException(apiError)
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = try {
                        response.use { resp ->
                            RawHttpResponse(
                                statusCode = resp.code,
                                body = resp.body?.bytes() ?: ByteArray(0),
                            )
                        }
                    } catch (_: IOException) {
                        if (!cont.isActive) return
                        val apiError = if (call.isCanceled()) {
                            ApiError(message = "请求已取消", kind = ApiError.Kind.CANCELED)
                        } else {
                            ApiError(message = "网络连接失败，请检查网络后重试", kind = ApiError.Kind.NETWORK)
                        }
                        cont.resumeWithException(apiError)
                        return
                    }
                    if (cont.isActive) {
                        cont.resume(result)
                    }
                }
            })
        }

    private class RawHttpResponse(
        val statusCode: Int,
        val body: ByteArray,
    )

    @Serializable
    private data class ResponseStatus(
        val success: Boolean? = null,
        val code: Int? = null,
        val accepted: Boolean? = null,
        val message: String? = null,
        val msg: String? = null,
        val reason: String? = null,
    )

    companion object {
        const val GENERIC_BUSINESS_MESSAGE = "请求失败，请稍后重试"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val AUTH_PATHS = setOf(
            "/api/auth/send-sms",
            "/api/auth/login",
            "/api/auth/refresh-token",
            "/api/user/info",
        )

        private val AUTH_ALLOWED_MESSAGES = setOf(
            "手机号格式不正确",
            "验证码错误",
            "验证码已过期或不存在",
            "登录失败，请稍后重试",
            "注册失败",
            "系统错误",
            "系统错误，请稍后重试",
            "请求参数错误",
            "不支持的验证码场景",
            "发送短信失败，请稍后重试",
            "refresh token 不能为空",
            "登录状态已失效",
            "登录状态已失效，请重新登录",
        )

        private val AUTH_WAIT_REGEX = Regex("^请等待[0-9]+秒后再试$")

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        @OptIn(ExperimentalSerializationApi::class)
        fun defaultJson(): Json = Json {
            namingStrategy = JsonNamingStrategy.SnakeCase
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }

        private fun isBusinessFailure(status: ResponseStatus): Boolean {
            status.success?.let { return !it }
            status.code?.let { return it != 0 && status.accepted == null }
            return false
        }

        private fun failureMessage(
            status: ResponseStatus?,
            data: ByteArray,
            statusCode: Int,
            path: String,
        ): String {
            if (statusCode >= 500) return genericMessage(statusCode)
            if (path in AUTH_PATHS) {
                val message = status?.message ?: status?.msg ?: data.decodeToString()
                return authenticationMessage(message) ?: genericMessage(statusCode)
            }
            if (!status?.message.isNullOrEmpty()) return status!!.message!!
            if (!status?.msg.isNullOrEmpty()) return status!!.msg!!
            return genericMessage(statusCode)
        }

        /** 仅展示现有认证 logic 和短信 CodeManager 已定义的用户提示。 */
        private fun authenticationMessage(message: String?): String? {
            val text = message?.trim() ?: return null
            if (text in AUTH_ALLOWED_MESSAGES) return text
            return if (AUTH_WAIT_REGEX.matches(text)) text else null
        }

        private fun genericMessage(statusCode: Int): String = when (statusCode) {
            401 -> "登录状态已失效，请重新登录"
            403 -> "没有权限执行此操作"
            404 -> "请求的资源不存在"
            429 -> "操作过于频繁，请稍后重试"
            in 500..599 -> "服务暂时不可用，请稍后重试"
            else -> GENERIC_BUSINESS_MESSAGE
        }
    }
}
