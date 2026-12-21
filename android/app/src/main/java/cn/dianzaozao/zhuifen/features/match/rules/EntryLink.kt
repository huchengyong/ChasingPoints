package cn.dianzaozao.zhuifen.features.match.rules

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** 入口链接的解析结果；`Home` 是无参数首页，`Other` 表示根本不认识（不是入口链接）。 */
sealed interface EntryLinkResult {
    data object Home : EntryLinkResult
    data class Invite(val inviteCode: String) : EntryLinkResult
    data class Match(val matchId: Long) : EntryLinkResult
    data object Other : EntryLinkResult
}

sealed interface EntryLinkTarget {
    data object Home : EntryLinkTarget
    data class Invite(val code: String) : EntryLinkTarget
    data class Match(val matchId: Long) : EntryLinkTarget
}

/** 逐条对应小程序 `utils/entry-link.js` 与 iOS `EntryLink.swift`。入口链接、扫码和分享卡片共用同一套识别规则。 */
object EntryLink {
    const val BASE: String = "https://www.zhuifen.cn/go/"

    private val ENTRY_LINK_REGEX = Regex(
        "^https://www\\.zhuifen\\.cn/go/?(?:\\?([^#]*))?(?:#.*)?$",
        RegexOption.IGNORE_CASE,
    )
    private val INVITE_CODE_REGEX = Regex("^[0-9A-Za-z]{12}$")
    private val POSITIVE_INTEGER_REGEX = Regex("^[1-9][0-9]*$")

    /** JS 的 `Number.isSafeInteger` 上限。 */
    private const val MAX_SAFE_INTEGER: Long = 9_007_199_254_740_991L

    fun buildLink(target: EntryLinkTarget): String = when (target) {
        is EntryLinkTarget.Invite -> "$BASE?j=${target.code}"
        is EntryLinkTarget.Match -> "$BASE?m=${target.matchId.toString()}"
        EntryLinkTarget.Home -> BASE
    }

    /** 入口链接、端内扫码和分享卡片打开对局时共用的观战详情目的地。 */
    fun spectateDestination(matchId: Long): MatchDestination =
        MatchDestination.Spectate(matchId = matchId)

    fun parse(raw: String?): EntryLinkResult {
        val value = raw.orEmpty().trim()
        val matched = ENTRY_LINK_REGEX.matchEntire(value) ?: return EntryLinkResult.Other
        val query = matched.groupValues[1]
        val params = readQuery(query)
        val hasCode = params.containsKey("j")
        val hasMatchId = params.containsKey("m")
        if (hasCode && hasMatchId) return EntryLinkResult.Home

        val code = params["j"]
        if (code != null) {
            return if (INVITE_CODE_REGEX.matches(code)) {
                EntryLinkResult.Invite(inviteCode = code)
            } else {
                EntryLinkResult.Home
            }
        }
        val rawMatchId = params["m"]
        if (rawMatchId != null) {
            if (!POSITIVE_INTEGER_REGEX.matches(rawMatchId)) return EntryLinkResult.Home
            val matchId = rawMatchId.toLongOrNull() ?: return EntryLinkResult.Home
            if (matchId > MAX_SAFE_INTEGER) return EntryLinkResult.Home
            return EntryLinkResult.Match(matchId = matchId)
        }
        return EntryLinkResult.Home
    }

    /** 微信启动参数 q 是原链接的 URL 编码，少数场景会编码两次；缺失或解码失败时原样返回。 */
    fun decodeLaunchQuery(q: String?): String {
        var value = q.orEmpty()
        repeat(2) {
            val decoded = percentDecodeStrict(value) ?: return value
            if (decoded == value) return value
            value = decoded
        }
        return value
    }

    /** 同名参数只取第一个；没有 `=` 的参数值为空串，与小程序的 URL 解析一致。 */
    private fun readQuery(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        val params = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val eqIndex = pair.indexOf('=')
            val key = if (eqIndex >= 0) pair.substring(0, eqIndex) else pair
            if (params.containsKey(key)) continue
            params[key] = if (eqIndex >= 0) pair.substring(eqIndex + 1) else ""
        }
        return params
    }

    /** 严格按 UTF-8 百分号解码（不把 `+` 当空格），非法转义或非法 UTF-8 序列返回 null。 */
    private fun percentDecodeStrict(input: String): String? {
        if (!input.contains('%')) return input
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%') {
                if (i + 2 >= input.length) return null
                val hi = hexDigit(input[i + 1])
                val lo = hexDigit(input[i + 2])
                if (hi < 0 || lo < 0) return null
                out.write((hi shl 4) or lo)
                i += 3
            } else {
                val bytes = ch.toString().toByteArray(StandardCharsets.UTF_8)
                out.write(bytes)
                i += 1
            }
        }
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return runCatching {
            decoder.decode(ByteBuffer.wrap(out.toByteArray())).toString()
        }.getOrNull()
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
