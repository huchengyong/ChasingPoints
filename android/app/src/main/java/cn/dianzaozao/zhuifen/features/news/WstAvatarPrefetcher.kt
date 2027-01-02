package cn.dianzaozao.zhuifen.features.news

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import cn.dianzaozao.zhuifen.BuildConfig
import cn.dianzaozao.zhuifen.core.network.ApiClient
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private val WST_AVATAR_URL_REGEX = Regex(
    """^https://[a-z0-9.-]+(?::\d+)?/wst/players/([0-9a-f]{64}\.(?:png|jpe?g|webp|gif))$""",
    RegexOption.IGNORE_CASE,
)
private val WST_FALLBACK_AVATAR_URL_REGEX = Regex(
    """^https://[a-z0-9.-]+(?::\d+)?/static/images/wst-fallback/(wst-player-placeholder\.png)$""",
    RegexOption.IGNORE_CASE,
)
private val CONTENT_ADDRESSED_FILE_REGEX = Regex(
    """^[0-9a-f]{64}\.(?:png|jpe?g|webp|gif)$""",
    RegexOption.IGNORE_CASE,
)

private const val PREFS_NAME = "wst_avatar_prefetch"
private const val KEY_VERSION = "version_key"
private const val KEY_DONE = "done"
private const val KEY_ATTEMPTS = "attempts"
internal const val WST_PREFETCH_MAX_ATTEMPTS = 3
internal const val WST_PREFETCH_MAX_FAILURE_RATIO = 0.1

/** 仅允许 https 且路径严格匹配七牛内容寻址规则或默认占位头像的 URL，返回文件名；否则返回 null。 */
internal fun wstAvatarFileName(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val match = WST_AVATAR_URL_REGEX.matchEntire(url)
        ?: WST_FALLBACK_AVATAR_URL_REGEX.matchEntire(url)
        ?: return null
    return match.groupValues[1]
}

internal fun isContentAddressedAvatarFile(fileName: String): Boolean =
    CONTENT_ADDRESSED_FILE_REGEX.matches(fileName)

data class WstAvatarPrefetchState(
    val versionKey: String,
    val done: Boolean,
    val attempts: Int,
)

data class WstAvatarPrefetchResult(
    val skipped: Boolean,
    val attempted: Int,
    val failed: Int,
    val done: Boolean,
)

internal fun shouldRunWstAvatarPrefetch(
    state: WstAvatarPrefetchState?,
    versionKey: String,
): Boolean {
    if (state == null || state.versionKey != versionKey) return true
    if (state.done) return false
    return state.attempts < WST_PREFETCH_MAX_ATTEMPTS
}

internal fun isWstAvatarPrefetchDone(attempted: Int, failed: Int): Boolean {
    if (attempted <= 0) return true
    return failed.toDouble() / attempted.toDouble() <= WST_PREFETCH_MAX_FAILURE_RATIO
}

interface WstAvatarPrefetchStateStore {
    fun read(): WstAvatarPrefetchState?
    fun write(state: WstAvatarPrefetchState)
}

class SharedPreferencesWstAvatarPrefetchStateStore(
    context: Context,
) : WstAvatarPrefetchStateStore {
    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    override fun read(): WstAvatarPrefetchState? {
        val versionKey = prefs.getString(KEY_VERSION, null) ?: return null
        return WstAvatarPrefetchState(
            versionKey = versionKey,
            done = prefs.getBoolean(KEY_DONE, false),
            attempts = prefs.getInt(KEY_ATTEMPTS, 0),
        )
    }

    override fun write(state: WstAvatarPrefetchState) {
        prefs.edit()
            .putString(KEY_VERSION, state.versionKey)
            .putBoolean(KEY_DONE, state.done)
            .putInt(KEY_ATTEMPTS, state.attempts)
            .apply()
    }
}

@Serializable
internal data class WstPlayerAvatarsResponse(
    val success: Boolean = false,
    val urls: List<String>? = null,
)

suspend fun fetchWstPlayerAvatarUrls(apiClient: ApiClient): List<String> {
    val response: WstPlayerAvatarsResponse = apiClient.get("/api/public/wst/player-avatars")
    return response.urls.orEmpty()
}

private fun isNetworkAvailable(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

/**
 * 每个 App 版本首次进入主界面（且网络已连接）时，后台预取 WST 球员头像写入 Coil 磁盘缓存。
 */
class WstAvatarPrefetcher(
    private val context: Context,
    private val imageLoader: ImageLoader,
    private val fetchUrls: suspend () -> List<String>,
    private val stateStore: WstAvatarPrefetchStateStore = SharedPreferencesWstAvatarPrefetchStateStore(context),
    private val versionKey: String = "${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})",
    private val isNetworkAvailable: () -> Boolean = { isNetworkAvailable(context) },
    private val concurrency: Int = 3,
) {
    private val mutex = Mutex()

    suspend fun runIfNeeded(): WstAvatarPrefetchResult = withContext(Dispatchers.IO) {
        if (!mutex.tryLock()) {
            return@withContext WstAvatarPrefetchResult(skipped = true, attempted = 0, failed = 0, done = false)
        }
        try {
            val prevState = stateStore.read()
            if (!shouldRunWstAvatarPrefetch(prevState, versionKey)) {
                return@withContext WstAvatarPrefetchResult(
                    skipped = true,
                    attempted = 0,
                    failed = 0,
                    done = prevState?.done == true,
                )
            }
            if (!isNetworkAvailable()) {
                return@withContext WstAvatarPrefetchResult(skipped = true, attempted = 0, failed = 0, done = false)
            }

            val prevAttempts = if (prevState?.versionKey == versionKey) prevState.attempts else 0
            val rawUrls = try {
                fetchUrls()
            } catch (_: Throwable) {
                stateStore.write(
                    WstAvatarPrefetchState(
                        versionKey = versionKey,
                        done = false,
                        attempts = prevAttempts + 1,
                    ),
                )
                return@withContext WstAvatarPrefetchResult(skipped = false, attempted = 0, failed = 0, done = false)
            }

            val targetByName = linkedMapOf<String, String>()
            for (url in rawUrls) {
                val fileName = wstAvatarFileName(url) ?: continue
                targetByName.putIfAbsent(fileName, url)
            }

            val diskCache = imageLoader.diskCache
            val queue = targetByName.entries.filter { (fileName, url) ->
                if (!isContentAddressedAvatarFile(fileName)) return@filter true
                val cached = runCatching {
                    diskCache?.openSnapshot(url)?.use { true } == true
                }.getOrDefault(false)
                !cached
            }

            val semaphore = Semaphore(concurrency.coerceAtLeast(1))
            val failures = if (queue.isEmpty()) {
                0
            } else {
                coroutineScope {
                    queue.map { (fileName, url) ->
                        async {
                            semaphore.withPermit {
                                val builder = ImageRequest.Builder(context)
                                    .data(url)
                                    .memoryCachePolicy(CachePolicy.DISABLED)
                                if (!isContentAddressedAvatarFile(fileName)) {
                                    builder.diskCachePolicy(CachePolicy.WRITE_ONLY)
                                }
                                runCatching { imageLoader.execute(builder.build()) is SuccessResult }
                                    .getOrDefault(false)
                            }
                        }
                    }.awaitAll().count { !it }
                }
            }

            val attempted = queue.size
            val done = isWstAvatarPrefetchDone(attempted, failures)
            stateStore.write(
                WstAvatarPrefetchState(
                    versionKey = versionKey,
                    done = done,
                    attempts = prevAttempts + 1,
                ),
            )
            WstAvatarPrefetchResult(
                skipped = false,
                attempted = attempted,
                failed = failures,
                done = done,
            )
        } finally {
            mutex.unlock()
        }
    }
}
