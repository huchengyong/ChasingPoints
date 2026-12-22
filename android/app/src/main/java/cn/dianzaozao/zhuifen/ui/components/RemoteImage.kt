package cn.dianzaozao.zhuifen.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.compose.LocalPlatformContext
import coil3.compose.SubcomposeAsyncImage
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * 仅允许 `http://` 与 `https://` 远程图片地址；空值或其他协议返回 `null`，不触发网络请求。
 */
fun normalizeRemoteImageUrl(url: String?): String? {
    val trimmed = url?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val lower = trimmed.lowercase()
    return if (lower.startsWith("http://") || lower.startsWith("https://")) {
        trimmed
    } else {
        null
    }
}

/**
 * 为图片请求注入专属 `User-Agent`（如 `ChasingPoints-Android/1.0.0`），避免被七牛 CDN UA 白名单拦截。
 */
fun createImageUserAgentInterceptor(
    userAgent: String = AppConfiguration.imageUserAgent,
): Interceptor = Interceptor { chain ->
    val request = chain.request()
        .newBuilder()
        .header("User-Agent", userAgent)
        .build()
    chain.proceed(request)
}

/**
 * 远程图片专用 OkHttpClient：15 秒超时 + 专属 `User-Agent`。
 */
fun createImageOkHttpClient(
    userAgent: String = AppConfiguration.imageUserAgent,
): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .writeTimeout(15, TimeUnit.SECONDS)
    .addInterceptor(createImageUserAgentInterceptor(userAgent))
    .build()

/**
 * Coil 3 全局 `ImageLoader` 工厂：通过 OkHttp 拦截器统一附带专属 `User-Agent`。
 */
fun createAppImageLoader(
    context: PlatformContext,
    okHttpClient: OkHttpClient = createImageOkHttpClient(),
): ImageLoader = ImageLoader.Builder(context)
    .components {
        add(
            OkHttpNetworkFetcherFactory(
                callFactory = { okHttpClient },
            ),
        )
    }
    .build()

/**
 * 远程图片组件：地址为空、非 http(s) 协议或加载失败时保持占位内容。
 */
@Composable
fun RemoteImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: @Composable () -> Unit = {},
) {
    val validUrl = normalizeRemoteImageUrl(url)
    if (validUrl == null) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            placeholder()
        }
        return
    }

    val platformContext = LocalPlatformContext.current
    SubcomposeAsyncImage(
        model = ImageRequest.Builder(platformContext)
            .data(validUrl)
            .build(),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        loading = { placeholder() },
        error = { placeholder() },
    )
}
