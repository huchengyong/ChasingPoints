package cn.dianzaozao.zhuifen.core.network

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** 七牛第三方对象上传接口，便于业务模型注入替身单测。 */
interface QiniuUploading {
    suspend fun upload(
        data: ByteArray,
        uploadUrl: String,
        token: String,
        key: String,
    ): String
}

/**
 * 七牛第三方上传：multipart/form-data（token / key / file），不带 Authorization，60s 超时。
 * 对应 iOS `QiniuAvatarUploader`。
 */
class QiniuUploader(
    private val okHttpClient: OkHttpClient = defaultUploadClient(),
    private val json: Json = ApiClient.defaultJson(),
) : QiniuUploading {

    override suspend fun upload(
        data: ByteArray,
        uploadUrl: String,
        token: String,
        key: String,
    ): String {
        val url = uploadUrl.trim().toHttpUrlOrNull()
            ?: throw ApiError(message = "上传失败", kind = ApiError.Kind.INVALID_RESPONSE)

        val filename = key.split('/').lastOrNull { it.isNotEmpty() } ?: DEFAULT_FILENAME
        val multipartBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("token", token)
            .addFormDataPart("key", key)
            .addFormDataPart("file", filename, data.toRequestBody(JPEG_MEDIA_TYPE))
            .build()

        val request = Request.Builder()
            .url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .post(multipartBody)
            .build()

        val rawResponse = executeCall(request)
        if (rawResponse.statusCode !in 200..299) {
            throw ApiError(
                message = "上传失败",
                statusCode = rawResponse.statusCode,
                kind = ApiError.Kind.SERVER,
                responseBody = rawResponse.body,
            )
        }

        val payload = runCatching {
            json.parseToJsonElement(rawResponse.body.decodeToString()) as? JsonObject
        }.getOrNull() ?: throw ApiError(
            message = "上传结果解析失败",
            statusCode = rawResponse.statusCode,
            kind = ApiError.Kind.INVALID_RESPONSE,
            responseBody = rawResponse.body,
        )

        return (payload["key"] as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content
            .orEmpty()
    }

    private suspend fun executeCall(request: Request): RawUploadResponse =
        suspendCancellableCoroutine { continuation ->
            val call = okHttpClient.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (!continuation.isActive) return
                        val error = if (call.isCanceled()) {
                            ApiError(message = "请求已取消", kind = ApiError.Kind.CANCELED)
                        } else {
                            ApiError(message = "上传失败", kind = ApiError.Kind.NETWORK)
                        }
                        continuation.resumeWithException(error)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { res ->
                            val bytes = runCatching { res.body?.bytes() ?: ByteArray(0) }
                                .getOrElse {
                                    if (continuation.isActive) {
                                        continuation.resumeWithException(
                                            ApiError(message = "上传失败", kind = ApiError.Kind.NETWORK),
                                        )
                                    }
                                    return
                                }
                            if (continuation.isActive) {
                                continuation.resume(RawUploadResponse(statusCode = res.code, body = bytes))
                            }
                        }
                    }
                },
            )
        }

    private data class RawUploadResponse(
        val statusCode: Int,
        val body: ByteArray,
    )

    companion object {
        private const val DEFAULT_FILENAME = "avatar.jpg"
        private const val UPLOAD_TIMEOUT_SECONDS = 60L
        private val JPEG_MEDIA_TYPE = "image/jpeg".toMediaType()

        fun defaultUploadClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(UPLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(UPLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(UPLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(UPLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }
}
