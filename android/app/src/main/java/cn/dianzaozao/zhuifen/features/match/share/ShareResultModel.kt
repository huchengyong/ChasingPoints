package cn.dianzaozao.zhuifen.features.match.share

import android.content.Context
import android.graphics.Bitmap
import cn.dianzaozao.zhuifen.core.platform.QrCodeGenerator
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.normalizeRemoteImageUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 战绩海报页状态模型，1:1 复刻小程序 `subPages/match/shareResult.vue` 与 iOS `ShareResultModel.swift`。
 * 无论接口成功还是失败都渲染一张海报：接口失败走降级数据，只有渲染失败才展示「海报生成失败」。
 */
class ShareResultModel(
    private val session: SessionStore,
    val matchId: Long,
    private val api: ShareResultApi = ShareResultApi(session),
    private val loadImage: suspend (String) -> Bitmap? = { null },
    private val fallbackAvatar: () -> Bitmap? = { null },
    private val render: (SharePosterPayload, SharePosterAssets) -> Bitmap? = { payload, assets ->
        val qr = QrCodeGenerator.generateBitmap(content = payload.qrURL, sizePx = 120)
        ShareResultPosterRenderer.renderBitmap(payload = payload, qrBitmap = qr, assets = assets)
    },
    initialState: ShareResultState = ShareResultState(),
    val skipAutoLoad: Boolean = false,
) {
    enum class Phase {
        LOADING,
        READY,
        FAILED,
    }

    data class ShareResultState(
        val phase: Phase = Phase.LOADING,
        val payload: SharePosterPayload? = null,
        val posterBitmap: Bitmap? = null,
    )

    constructor(
        session: SessionStore,
        matchId: Long,
        context: Context,
    ) : this(
        session = session,
        matchId = matchId,
        api = ShareResultApi(session),
        loadImage = { url -> SharePosterImageDownloader.load(context = context.applicationContext, url = url) },
        fallbackAvatar = { SharePosterImageDownloader.defaultAvatarBitmap(context = context.applicationContext) },
    )

    private val lock = Any()
    private var requestToken: Int = 0

    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<ShareResultState> = _state.asStateFlow()

    val phase: Phase get() = _state.value.phase
    val payload: SharePosterPayload? get() = _state.value.payload
    val posterBitmap: Bitmap? get() = _state.value.posterBitmap

    /** 无论接口成功还是失败都渲染一张海报：失败走降级数据，只有渲染失败才进入 FAILED。 */
    suspend fun load() {
        val token = synchronized(lock) {
            requestToken += 1
            requestToken
        }
        val requestOwner = session.currentIdentity
        _state.value = ShareResultState(
            phase = Phase.LOADING,
            payload = null,
            posterBitmap = null,
        )

        val resolvedPayload = try {
            val data = api.matchShareData(matchId = matchId)
            if (!isCurrent(token, requestOwner)) return
            ShareResultRules.payload(from = data)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            if (!isCurrent(token, requestOwner)) return
            ShareResultRules.fallbackPayload()
        }

        // 会员模板需要远程头像与头像框；下载期间身份变化就丢弃这次结果。
        val assets = loadAssets(forPayload = resolvedPayload)
        if (!isCurrent(token, requestOwner)) return

        val bitmap = render(resolvedPayload, assets)
        if (!isCurrent(token, requestOwner)) return
        _state.value = ShareResultState(
            phase = if (bitmap == null) Phase.FAILED else Phase.READY,
            payload = resolvedPayload,
            posterBitmap = bitmap,
        )
    }

    private fun isCurrent(token: Int, requestOwner: cn.dianzaozao.zhuifen.core.session.SessionIdentity?): Boolean =
        synchronized(lock) { token == requestToken } && session.currentIdentity == requestOwner

    private suspend fun loadAssets(forPayload: SharePosterPayload): SharePosterAssets {
        if (!forPayload.isMember) return SharePosterAssets.EMPTY
        // 下载失败退回本地默认头像；头像框失败就不画，海报照常生成。
        val defaultAvatar = fallbackAvatar()
        // 三张图并行下载，弱网下最多等一张的超时，而不是三张累加。
        return coroutineScope {
            val myAvatar = async { download(forPayload.myAvatar) }
            val opponentAvatar = async { download(forPayload.opponentAvatar) }
            val frame = async { download(forPayload.myIdentity.frameUrl.orEmpty()) }
            SharePosterAssets(
                myAvatar = myAvatar.await() ?: defaultAvatar,
                opponentAvatar = opponentAvatar.await() ?: defaultAvatar,
                frame = frame.await(),
            )
        }
    }

    private suspend fun download(value: String): Bitmap? {
        // 与 AvatarView 一致：只有 http(s) 地址才下载，本地资源名和相对路径直接跳过。
        val validUrl = normalizeRemoteImageUrl(value) ?: return null
        return loadImage(validUrl)
    }

    companion object {
        /** 供单元测试与 Robolectric 快照同步预填，不触发网络请求。 */
        fun preloaded(
            session: SessionStore,
            matchId: Long,
            payload: SharePosterPayload,
            assets: SharePosterAssets = SharePosterAssets.EMPTY,
            qrBitmap: Bitmap? = QrCodeGenerator.generateBitmap(content = payload.qrURL, sizePx = 120),
            posterBitmap: Bitmap? = ShareResultPosterRenderer.renderBitmap(
                payload = payload,
                qrBitmap = qrBitmap,
                assets = assets,
            ),
            phase: Phase = if (posterBitmap != null) Phase.READY else Phase.FAILED,
        ): ShareResultModel = ShareResultModel(
            session = session,
            matchId = matchId,
            initialState = ShareResultState(
                phase = phase,
                payload = payload,
                posterBitmap = posterBitmap,
            ),
            skipAutoLoad = true,
        )
    }
}
