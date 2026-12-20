package cn.dianzaozao.zhuifen.features.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.session.SessionStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * 头像图片压缩处理：最长边缩放到不超过 512px（不放大），再按 80% 质量编码 JPEG。
 * 对应 iOS `AvatarImageProcessing`。
 */
object AvatarImageProcessing {
    fun jpegData(
        data: ByteArray,
        maxEdge: Int = SettingsProfileRules.avatarImageMaxEdge,
        quality: Int = SettingsProfileRules.avatarImageQuality,
    ): ByteArray? {
        if (data.isEmpty()) return null
        val decoded = BitmapFactory.decodeByteArray(data, 0, data.size) ?: return null
        val oriented = applyExifOrientation(decoded, data)
        val width = oriented.width
        val height = oriented.height
        if (width <= 0 || height <= 0) {
            if (oriented !== decoded) oriented.recycle()
            decoded.recycle()
            return null
        }

        val target = SettingsProfileRules.getAvatarCompressionDimensions(
            width = width,
            height = height,
            maxEdge = maxEdge,
        )
        val finalBitmap = if (target.width == width && target.height == height) {
            oriented
        } else {
            Bitmap.createScaledBitmap(oriented, target.width, target.height, true)
        }

        return try {
            val out = ByteArrayOutputStream()
            val ok = finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), out)
            if (ok && out.size() > 0) out.toByteArray() else null
        } finally {
            if (finalBitmap !== oriented) finalBitmap.recycle()
            if (oriented !== decoded) oriented.recycle()
            decoded.recycle()
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, data: ByteArray): Bitmap {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(data)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }
}

/**
 * 编辑资料页的头像上传模型，1:1 复刻 iOS `AvatarUploadModel.swift` 与小程序 `uploadAvatar`。
 */
class AvatarUploadModel(
    private val session: SessionStore,
    private val uploader: QiniuUploading,
    private val profileApi: ProfileApi = ProfileApi(session),
    private val imageProcessor: (ByteArray) -> ByteArray? = { AvatarImageProcessing.jpegData(it) },
    private val now: () -> Instant = Instant::now,
) {
    private val uploadLock = Any()
    private val _isUploading = MutableStateFlow(false)
    val isUploading: StateFlow<Boolean> = _isUploading.asStateFlow()

    /** 处理图片并上传；返回要展示的 Toast 文案，身份变化或已有上传在途时返回 null。 */
    suspend fun upload(imageData: ByteArray): String? {
        if (_isUploading.value) return null
        val jpeg = withContext(Dispatchers.Default) { imageProcessor(imageData) }
            ?: return "头像上传失败"
        return uploadPreparedJpeg(jpeg)
    }

    suspend fun uploadPreparedJpeg(preparedJpeg: ByteArray): String? {
        val (identity, user) = synchronized(uploadLock) {
            if (_isUploading.value) return null
            val currentIdentity = session.currentIdentity ?: return null
            val currentUser = session.user.value ?: return null
            _isUploading.value = true
            currentIdentity to currentUser
        }

        return try {
            val fileExt = SettingsProfileRules.getFileExtensionFromPath("avatar.jpg")
            val tokenResponse = profileApi.uploadToken(fileExt = fileExt)
            if (session.currentIdentity != identity) return null
            val uploadToken = tokenResponse.uploadToken
            if (uploadToken.isNullOrEmpty()) {
                throw ApiError(message = "头像上传失败", kind = ApiError.Kind.INVALID_RESPONSE)
            }

            val uploadKey = tokenResponse.key?.takeIf { it.isNotEmpty() }
                ?: SettingsProfileRules.buildQiniuAvatarObjectKey(
                    userId = user.id,
                    filePath = "avatar.jpg",
                    timestamp = now(),
                )

            val uploadUrl = resolveUploadUrl(tokenResponse.uploadUrl)
            val uploadedKey = uploader.upload(
                data = preparedJpeg,
                uploadUrl = uploadUrl,
                token = uploadToken,
                key = uploadKey,
            )
            if (session.currentIdentity != identity) return null

            val avatarUrl = SettingsProfileRules.normalizeQiniuUploadResult(
                domain = tokenResponse.domain.orEmpty(),
                key = uploadedKey.ifEmpty { uploadKey },
            )
            if (avatarUrl.isEmpty()) {
                throw ApiError(message = "头像地址生成失败", kind = ApiError.Kind.INVALID_RESPONSE)
            }

            session.updateAvatar(avatarUrl)
            if (session.currentIdentity != identity) return null
            "头像更新成功"
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (session.currentIdentity != identity) return null
            val text = error.message.orEmpty().trim()
            text.ifEmpty { "头像上传失败" }
        } finally {
            synchronized(uploadLock) {
                _isUploading.value = false
            }
        }
    }

    private fun resolveUploadUrl(rawUrl: String?): String {
        val trimmed = rawUrl.orEmpty().trim()
        if (trimmed.isEmpty()) return SettingsProfileRules.defaultQiniuUploadUrl
        val lower = trimmed.lowercase()
        return if (lower.startsWith("http://") || lower.startsWith("https://")) {
            trimmed
        } else {
            SettingsProfileRules.defaultQiniuUploadUrl
        }
    }
}
