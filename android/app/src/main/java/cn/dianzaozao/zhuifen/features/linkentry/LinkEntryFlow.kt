package cn.dianzaozao.zhuifen.features.linkentry

import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.EntryLink
import cn.dianzaozao.zhuifen.features.match.rules.EntryLinkResult
import cn.dianzaozao.zhuifen.features.match.rules.MatchInviteResolveResponse
import cn.dianzaozao.zhuifen.features.match.rules.MatchScanOpponent
import cn.dianzaozao.zhuifen.features.match.start.MatchStartApi
import cn.dianzaozao.zhuifen.features.match.start.QuickScanFlow
import java.time.Instant
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException

data class LinkEntryInviter(
    val name: String,
    val avatar: String,
)

/** 承接页的状态结果；`Ignore` 表示已有请求在途、已结束或身份不符，页面保持原状。 */
sealed interface LinkEntryAction {
    data class AwaitLogin(
        val inviter: LinkEntryInviter,
        val expiresAt: String,
    ) : LinkEntryAction

    data object Confirm : LinkEntryAction
    data class Expired(val message: String) : LinkEntryAction
    data class Error(val message: String) : LinkEntryAction
    data object Ignore : LinkEntryAction
}

/**
 * 逐条对应小程序 `utils/link-entry-flow.js` 与 iOS `LinkEntryFlow.swift`：
 * 先匿名预览，登录后兑换一次并交接给确认页。
 */
class LinkEntryFlow(
    private val currentIdentity: () -> SessionIdentity?,
    private val previewInvite: suspend (String) -> LinkEntryPreviewResponse,
    private val resolveInvite: suspend (String) -> MatchInviteResolveResponse,
    private val handoffResolved: (SessionIdentity, String, MatchScanOpponent, Boolean) -> Boolean,
) {
    /** 生产入口：预览走公开接口，兑换复用扫码同一接口，成功凭据交给扫码流程持有。 */
    constructor(
        session: SessionStore,
        quickScan: QuickScanFlow,
        api: LinkEntryApi? = null,
        startApi: MatchStartApi? = null,
    ) : this(
        currentIdentity = { session.currentIdentity },
        previewInvite = { code -> (api ?: LinkEntryApi(session)).preview(code) },
        resolveInvite = { code -> (startApi ?: MatchStartApi(session)).resolveMatchInviteCode(code) },
        handoffResolved = { identity, token, opponent, vitalityGateEnabled ->
            quickScan.handoffResolved(
                identity = identity,
                inviteToken = token,
                opponent = opponent,
                vitalityGateEnabled = vitalityGateEnabled,
            )
        },
    )

    private val stateLock = Any()
    private var inviteCode: String = ""
    private var started: Boolean = false
    private var resolving: Boolean = false
    private var settled: Boolean = false

    /** 进入承接页时调用：已登录直接兑换，未登录先展示邀请人。 */
    suspend fun begin(code: String): LinkEntryAction {
        synchronized(stateLock) {
            inviteCode = code
            started = true
        }
        val identity = currentIdentity()
        return if (identity != null) {
            exchange(identity)
        } else {
            loadPreview()
        }
    }

    /** 登录页返回或页面重新显示时调用；每次只兑换一次。 */
    suspend fun resume(): LinkEntryAction {
        val canProceed = synchronized(stateLock) { started && !settled && !resolving }
        if (!canProceed) return LinkEntryAction.Ignore
        val identity = currentIdentity() ?: return LinkEntryAction.Ignore
        return exchange(identity)
    }

    /** 网络失败后由页面「重试」触发：短码已确认失效或已交接时不再请求。 */
    suspend fun retry(): LinkEntryAction {
        val code = synchronized(stateLock) {
            if (!started || settled || resolving) return LinkEntryAction.Ignore
            inviteCode
        }
        return begin(code)
    }

    private suspend fun loadPreview(): LinkEntryAction {
        val code = synchronized(stateLock) { inviteCode }
        return try {
            val response = previewInvite(code)
            val preview = response.preview
            if (!response.success || preview == null) {
                synchronized(stateLock) { settled = true }
                LinkEntryAction.Expired(message = failureMessage(response.message))
            } else {
                LinkEntryAction.AwaitLogin(
                    inviter = LinkEntryInviter(
                        name = preview.inviterName.ifEmpty { "球友" },
                        avatar = preview.inviterAvatar,
                    ),
                    expiresAt = preview.expiresAt,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            val message = businessMessage(error)
            if (message != null) {
                synchronized(stateLock) { settled = true }
                LinkEntryAction.Expired(message = message)
            } else {
                // 网络或服务异常不代表短码失效：不结束流程，页面可以重试。
                LinkEntryAction.Error(message = UNAVAILABLE_MESSAGE)
            }
        }
    }

    private suspend fun exchange(identity: SessionIdentity): LinkEntryAction {
        val code = synchronized(stateLock) {
            if (resolving || settled) return LinkEntryAction.Ignore
            resolving = true
            inviteCode
        }
        return try {
            val response = resolveInvite(code)
            // 迟到响应：登录期间换了账号或登出，直接丢弃，不交接凭据。
            if (!isCurrent(identity)) return LinkEntryAction.Ignore

            busyAction(response)?.let { return it }

            val token = response.inviteToken
            val preview = response.preview
            if (!response.success || token.isNullOrEmpty() || preview == null || preview.opponentId == 0L) {
                synchronized(stateLock) { settled = true }
                return LinkEntryAction.Expired(message = failureMessage(response.message))
            }

            val handed = handoffResolved(
                identity,
                token,
                MatchScanOpponent(
                    id = preview.opponentId,
                    nickname = preview.opponentName.ifEmpty { "对手" },
                    avatar = preview.opponentAvatar,
                ),
                preview.vitalityGateEnabled == true,
            )
            if (!handed) return LinkEntryAction.Ignore

            synchronized(stateLock) { settled = true }
            LinkEntryAction.Confirm
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (!isCurrent(identity)) return LinkEntryAction.Ignore
            (error as? ApiError)?.decodeBody<MatchInviteResolveResponse>(responseJson)
                ?.let(::busyAction)?.let { return it }
            val message = businessMessage(error)
            if (message != null) {
                synchronized(stateLock) { settled = true }
                LinkEntryAction.Expired(message = message)
            } else {
                LinkEntryAction.Error(message = UNAVAILABLE_MESSAGE)
            }
        } finally {
            synchronized(stateLock) {
                resolving = false
            }
        }
    }

    private fun isCurrent(identity: SessionIdentity): Boolean =
        currentIdentity() == identity

    companion object {
        const val EXPIRED_MESSAGE: String = "匹配二维码已失效，请让对方刷新二维码"
        const val UNAVAILABLE_MESSAGE: String = "匹配二维码服务暂不可用，请稍后重试"

        private val responseJson = ApiClient.defaultJson()

        /** 码还有效，只是正被别人占用：不结束流程，页面可以重试。 */
        private fun busyAction(response: MatchInviteResolveResponse): LinkEntryAction? =
            if (!response.success && response.blockReason == "invite_busy") {
                LinkEntryAction.Error(message = response.message ?: UNAVAILABLE_MESSAGE)
            } else {
                null
            }

        private fun failureMessage(message: String?): String =
            if (message.isNullOrEmpty()) EXPIRED_MESSAGE else message

        /** 业务失败（HTTP 200 + success:false）沿用服务端文案；网络/服务异常才允许重试。 */
        private fun businessMessage(error: Throwable): String? {
            val apiError = error as? ApiError ?: return null
            if (apiError.kind != ApiError.Kind.BUSINESS) return null
            return failureMessage(apiError.message)
        }
    }
}

/** 入口链接在原生端的落点：认识的链接都先进入承接页，由承接页按类型分流。 */
object LinkEntryRouting {
    fun route(url: String): AppRoute? = when (EntryLink.parse(url)) {
        EntryLinkResult.Other -> null
        EntryLinkResult.Home,
        is EntryLinkResult.Invite,
        is EntryLinkResult.Match,
        -> AppRoute.LinkEntry(url = url)
    }

    /** 小程序对局链接是 `redirectTo(buildSpectateRoute(...))`，即观战详情而非实时对局页。 */
    fun landing(result: EntryLinkResult): LinkEntryLanding = when (result) {
        is EntryLinkResult.Invite -> LinkEntryLanding.Invite(code = result.inviteCode)
        is EntryLinkResult.Match -> LinkEntryLanding.PublicMatch(matchId = result.matchId)
        EntryLinkResult.Home,
        EntryLinkResult.Other,
        -> LinkEntryLanding.Home
    }
}

sealed interface LinkEntryLanding {
    data class Invite(val code: String) : LinkEntryLanding
    data class PublicMatch(val matchId: Long) : LinkEntryLanding
    data object Home : LinkEntryLanding
}

/** 承接页的展示规则，对应 `linkEntry.vue` 里的剩余有效期计算。 */
object LinkEntryRules {
    fun remainingText(expiresAt: String, now: Instant = Instant.now()): String {
        val date = AppFormat.parseDateTime(expiresAt) ?: return ""
        val remainingMs = (date.toEpochMilli() - now.toEpochMilli()).toDouble()
        if (!remainingMs.isFinite() || remainingMs <= 0.0) return ""
        val minutes = ceil(remainingMs / 60_000.0).toInt()
        return "${minutes.toString()} 分钟内有效"
    }
}
