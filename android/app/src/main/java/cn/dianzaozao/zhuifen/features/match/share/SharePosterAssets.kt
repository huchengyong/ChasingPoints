package cn.dianzaozao.zhuifen.features.match.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import cn.dianzaozao.zhuifen.ui.components.defaultAvatarDrawableRes
import cn.dianzaozao.zhuifen.ui.components.normalizeRemoteImageUrl
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 海报渲染前已经下载好的远程图片；会员模板缺哪张就少画哪张，不阻塞整张海报。
 * 1:1 复刻 iOS `SharePosterAssets.swift`。
 */
data class SharePosterAssets(
    val myAvatar: Bitmap? = null,
    val opponentAvatar: Bitmap? = null,
    val frame: Bitmap? = null,
) {
    companion object {
        val EMPTY = SharePosterAssets(myAvatar = null, opponentAvatar = null, frame = null)
    }
}

object SharePosterImageDownloader {
    const val DEFAULT_TIMEOUT_MS: Long = 5_000L

    /** 单张默认 5 秒超时；失败或非 http(s) 地址返回 null，由调用方退回默认头像或跳过头像框。 */
    suspend fun load(
        context: Context,
        url: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): Bitmap? {
        val normalized = normalizeRemoteImageUrl(url) ?: return null
        return withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.IO) {
                try {
                    val request = ImageRequest.Builder(context)
                        .data(normalized)
                        .allowHardware(false)
                        .build()
                    val result = SingletonImageLoader.get(context).execute(request)
                    (result as? SuccessResult)?.image?.toBitmap()
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Throwable) {
                    null
                }
            }
        }
    }

    /** 读取本地默认台球头像（默认 1 号球），供会员模板远程头像下载失败时回退。 */
    fun defaultAvatarBitmap(context: Context, userId: Long = 1L): Bitmap? = runCatching {
        val resId = defaultAvatarDrawableRes(userId)
        BitmapFactory.decodeResource(context.resources, resId)
    }.getOrNull()
}
