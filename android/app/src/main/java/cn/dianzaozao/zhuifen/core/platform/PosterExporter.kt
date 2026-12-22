package cn.dianzaozao.zhuifen.core.platform

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import cn.dianzaozao.zhuifen.ui.components.defaultAvatarDrawableRes
import cn.dianzaozao.zhuifen.ui.components.normalizeRemoteImageUrl
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 海报导出与系统分享工具，供 PK 报表海报与 Phase 5 战绩海报共用：
 * - `saveToGallery`：通过 `MediaStore.Images.Media` 保存 PNG（API 29+ 零存储权限，API 26–28 优雅容错）；
 * - `shareBitmap`：写入 `cacheDir/posters/` 并通过 `FileProvider`（`${packageName}.fileprovider`）唤起系统分享；
 * - `preloadAvatarBitmap`：导出前通过 Coil 预下载远程头像，失败自动回退本地默认台球头像不阻塞导出。
 */
object PosterExporter {
    const val POSTER_CACHE_DIR: String = "posters"
    private const val GALLERY_SUB_DIR: String = "ChasingPoints"
    private val UNSAFE_FILE_CHARS = Regex("[^A-Za-z0-9._-]")

    /** 规范化导出文件名，屏蔽路径分隔符与非法字符并补齐 `.png` 后缀。 */
    fun sanitizeFileName(rawName: String, fallback: String = "poster"): String {
        val base = rawName.trim()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(UNSAFE_FILE_CHARS, "_")
            .trim('_')
            .ifEmpty { fallback }
        return if (base.endsWith(".png", ignoreCase = true)) base else "$base.png"
    }

    /** 保存 PNG 到系统相册；API 29+ 走 `IS_PENDING` 分区存储，无需额外存储权限。 */
    suspend fun saveToGallery(
        context: Context,
        bitmap: Bitmap,
        displayName: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val fileName = sanitizeFileName(displayName, fallback = "chasing_points_poster")
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/$GALLERY_SUB_DIR",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = try {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        } catch (error: SecurityException) {
            return@withContext Result.failure(
                IllegalStateException("保存失败，请检查系统相册写入权限", error),
            )
        } catch (error: Throwable) {
            return@withContext Result.failure(
                IllegalStateException("保存海报到相册失败", error),
            )
        } ?: return@withContext Result.failure(
            IllegalStateException("无法创建相册图片记录"),
        )

        try {
            val wrote = resolver.openOutputStream(uri)?.use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            } ?: false
            if (!wrote) {
                runCatching { resolver.delete(uri, null, null) }
                return@withContext Result.failure(IllegalStateException("写入相册图片失败"))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val complete = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, complete, null, null)
            }
            Result.success(Unit)
        } catch (error: SecurityException) {
            runCatching { resolver.delete(uri, null, null) }
            Result.failure(IllegalStateException("保存失败，请检查系统相册写入权限", error))
        } catch (error: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            Result.failure(IllegalStateException("保存海报到相册失败", error))
        }
    }

    /** 写入 `cacheDir/posters/` 并经 `FileProvider` 唤起系统 `ACTION_SEND` 分享面板。 */
    suspend fun shareBitmap(
        context: Context,
        bitmap: Bitmap,
        fileName: String,
        title: String = "分享海报",
    ): Result<Unit> {
        val writtenFile = withContext(Dispatchers.IO) {
            runCatching {
                val safeName = sanitizeFileName(fileName, fallback = "share_poster")
                val dir = File(context.cacheDir, POSTER_CACHE_DIR).apply { mkdirs() }
                val target = File(dir, safeName)
                FileOutputStream(target).use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        "PNG 编码失败"
                    }
                }
                target
            }
        }.getOrElse { error ->
            return Result.failure(IllegalStateException("生成分享图片失败", error))
        }

        return withContext(Dispatchers.Main.immediate) {
            runCatching {
                val authority = "${context.packageName}.fileprovider"
                val contentUri = FileProvider.getUriForFile(context, authority, writtenFile)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    clipData = ClipData.newRawUri(title, contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(sendIntent, title).apply {
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(chooser)
            }.fold(
                onSuccess = { Result.success(Unit) },
                onFailure = { error ->
                    Result.failure(IllegalStateException("无法拉起系统分享面板", error))
                },
            )
        }
    }

    /**
     * 导出前通过 Coil 预下载远程头像；地址为空或网络失败时回退至本地默认球头像，绝不阻塞导出。
     */
    suspend fun preloadAvatarBitmap(
        context: Context,
        avatarUrl: String?,
        userId: Long,
        sizePx: Int = 128,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val normalized = normalizeRemoteImageUrl(avatarUrl)
        if (normalized != null) {
            val remoteBitmap = runCatching {
                val request = ImageRequest.Builder(context)
                    .data(normalized)
                    .size(sizePx, sizePx)
                    .allowHardware(false)
                    .build()
                val result = SingletonImageLoader.get(context).execute(request)
                (result as? SuccessResult)?.image?.toBitmap()
            }.getOrNull()
            if (remoteBitmap != null) return@withContext remoteBitmap
        }
        runCatching {
            val resId = defaultAvatarDrawableRes(userId)
            BitmapFactory.decodeResource(context.resources, resId)
        }.getOrNull()
    }
}
