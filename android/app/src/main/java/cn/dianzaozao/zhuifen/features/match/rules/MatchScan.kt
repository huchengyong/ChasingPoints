package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.network.ApiError
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

data class MatchScanOpponent(
    val id: Long,
    val nickname: String,
    val avatar: String,
)

/** 裁判入场的凭据；`joinToken` 是服务端签发的一次性凭证，不进日志与打印。 */
@Serializable
data class RefereeJoin(
    val matchId: Long,
    val joinToken: String,
) {
    override fun toString(): String = "RefereeJoin(matchId=${matchId.toString()}, joinToken=<redacted>)"
}

/** 扫码文本的解析与分流结果。 */
sealed interface MatchScanResult {
    data class Error(val message: String) : MatchScanResult {
        override fun toString(): String = "error($message)"
    }

    data class ResolveInviteCode(val inviteCode: String) : MatchScanResult {
        override fun toString(): String = "resolveInviteCode(<redacted>)"
    }

    data class OpenMatch(val matchId: Long) : MatchScanResult {
        override fun toString(): String = "openMatch(matchId=${matchId.toString()})"
    }

    data class JoinReferee(val refereeJoin: RefereeJoin) : MatchScanResult {
        override fun toString(): String = "joinReferee($refereeJoin)"
    }

    data class PreviewMatchInvite(val inviteToken: String) : MatchScanResult {
        override fun toString(): String = "previewMatchInvite(<redacted>)"
    }

    data class StartMatch(
        val inviteToken: String,
        val opponent: MatchScanOpponent,
        val vitalityGateEnabled: Boolean = false,
    ) : MatchScanResult {
        override fun toString(): String = "startMatch(<redacted>, opponentId=${opponent.id.toString()})"
    }
}

/**
 * 逐条对应小程序 `utils/match-scan.js` 与 iOS `MatchScan.swift` 的扫码文本规则。
 * 需要请求接口的地方由调用方注入挂起函数。
 */
object MatchScan {
    private val INVITE_CODE_REGEX = Regex("^[0-9A-Za-z]{12}$")
    private val INVITE_TOKEN_REGEX = Regex("^[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+$")
    private val URL_REGEX = Regex("^https?://", RegexOption.IGNORE_CASE)

    /** 从匹配二维码内容（入口链接或 12 位短码）中提取可手动输入的 12 位匹配码。 */
    fun extractInviteCode(rawValue: String): String? {
        val value = rawValue.trim()
        if (value.isEmpty()) return null
        val parsed = EntryLink.parse(value)
        if (parsed is EntryLinkResult.Invite) {
            return parsed.inviteCode
        }
        return if (INVITE_CODE_REGEX.matches(value)) value else null
    }

    /** 只有入口链接的匹配码 / 对局两种能进业务，其他网址一律无效；不认识的内容按「无法识别」处理。 */
    fun parsePayload(rawValue: String): MatchScanResult {
        val value = rawValue.trim()
        if (value.isEmpty()) {
            return MatchScanResult.Error(message = "无效的二维码")
        }

        if (URL_REGEX.containsMatchIn(value)) {
            return when (val link = EntryLink.parse(value)) {
                is EntryLinkResult.Invite -> MatchScanResult.ResolveInviteCode(inviteCode = link.inviteCode)
                is EntryLinkResult.Match -> MatchScanResult.OpenMatch(matchId = link.matchId)
                EntryLinkResult.Home,
                EntryLinkResult.Other,
                -> MatchScanResult.Error(message = "无效的二维码")
            }
        }

        val parsedElement = runCatching { Json.parseToJsonElement(value) }.getOrNull()
        if (parsedElement is JsonObject || parsedElement is JsonArray) {
            if (parsedElement is JsonObject) {
                val type = stringValue(parsedElement["type"])
                val matchId = longValue(parsedElement["match_id"])
                val joinToken = stringValue(parsedElement["join_token"])
                if (type == "match_referee" && matchId != null && matchId != 0L && !joinToken.isNullOrEmpty()) {
                    return MatchScanResult.JoinReferee(
                        refereeJoin = RefereeJoin(matchId = matchId, joinToken = joinToken),
                    )
                }
            }
            return MatchScanResult.Error(message = "该二维码已不再支持，请让对方刷新匹配二维码")
        }

        if (INVITE_CODE_REGEX.matches(value)) {
            return MatchScanResult.ResolveInviteCode(inviteCode = value)
        }

        if (!INVITE_TOKEN_REGEX.matches(value)) {
            return MatchScanResult.Error(message = "无效的二维码")
        }
        return MatchScanResult.PreviewMatchInvite(inviteToken = value)
    }

    /** 拿到扫码文本之后的分流：短码换成签名 token、校验 token 并归一化对手预览。 */
    suspend fun resolvePayload(
        rawValue: String,
        previewMatchInvite: (suspend (String) -> MatchInvitePreviewResponse)? = null,
        resolveMatchInviteCode: (suspend (String) -> MatchInviteResolveResponse)? = null,
    ): MatchScanResult {
        val parsed = parsePayload(rawValue)

        if (parsed is MatchScanResult.ResolveInviteCode) {
            if (resolveMatchInviteCode == null) {
                return MatchScanResult.Error(message = "匹配二维码服务暂不可用")
            }
            return try {
                val response = resolveMatchInviteCode(parsed.inviteCode)
                val token = response.inviteToken
                val preview = response.preview
                if (!response.success || token.isNullOrEmpty() || preview == null || preview.opponentId == 0L) {
                    MatchScanResult.Error(message = failureMessage(response.message))
                } else {
                    buildStartMatch(inviteToken = token, preview = preview)
                }
            } catch (apiError: ApiError) {
                if (apiError.kind == ApiError.Kind.BUSINESS && apiError.message.isNotEmpty()) {
                    MatchScanResult.Error(message = apiError.message)
                } else {
                    MatchScanResult.Error(message = "匹配二维码服务暂不可用，请稍后重试")
                }
            } catch (_: Throwable) {
                MatchScanResult.Error(message = "匹配二维码服务暂不可用，请稍后重试")
            }
        }

        if (parsed !is MatchScanResult.PreviewMatchInvite) return parsed
        if (previewMatchInvite == null) {
            return MatchScanResult.Error(message = "匹配二维码服务暂不可用")
        }
        return try {
            val response = previewMatchInvite(parsed.inviteToken)
            val preview = response.preview
            if (!response.success || preview == null || preview.opponentId == 0L) {
                MatchScanResult.Error(message = failureMessage(response.message))
            } else {
                buildStartMatch(inviteToken = parsed.inviteToken, preview = preview)
            }
        } catch (apiError: ApiError) {
            if (apiError.kind == ApiError.Kind.BUSINESS && apiError.message.isNotEmpty()) {
                MatchScanResult.Error(message = apiError.message)
            } else {
                MatchScanResult.Error(message = "匹配二维码服务暂不可用，请稍后重试")
            }
        } catch (_: Throwable) {
            MatchScanResult.Error(message = "匹配二维码服务暂不可用，请稍后重试")
        }
    }

    private fun buildStartMatch(
        inviteToken: String,
        preview: MatchInvitePreviewInfo,
    ): MatchScanResult = MatchScanResult.StartMatch(
        inviteToken = inviteToken,
        opponent = MatchScanOpponent(
            id = preview.opponentId,
            nickname = preview.opponentName.ifEmpty { "对手" },
            avatar = preview.opponentAvatar,
        ),
        vitalityGateEnabled = preview.vitalityGateEnabled == true,
    )

    private fun failureMessage(message: String?): String =
        if (message.isNullOrEmpty()) "匹配二维码已失效，请让对方刷新二维码" else message

    private fun stringValue(element: JsonElement?): String? {
        val primitive = element as? JsonPrimitive ?: return null
        return if (primitive.isString) primitive.content else null
    }

    private fun longValue(element: JsonElement?): Long? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) {
            return primitive.content.trim().toLongOrNull()
        }
        return primitive.longOrNull ?: primitive.doubleOrNull?.toLong()
    }
}
