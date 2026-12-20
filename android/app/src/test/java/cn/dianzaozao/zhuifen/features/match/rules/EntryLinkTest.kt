package cn.dianzaozao.zhuifen.features.match.rules

import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/entry-link.test.mjs` 与 iOS `EntryLinkTests.swift`。 */
class EntryLinkTest {
    private val code = "Ab3dEf6hIj9k"

    @Test
    fun entryLinkBuildsAndParsesAllThreeTypes() {
        val invite = EntryLink.buildLink(EntryLinkTarget.Invite(code = code))
        val match = EntryLink.buildLink(EntryLinkTarget.Match(matchId = 123L))
        val home = EntryLink.buildLink(EntryLinkTarget.Home)

        assertEquals("https://www.zhuifen.cn/go/?j=$code", invite)
        assertEquals("https://www.zhuifen.cn/go/?m=123", match)
        assertEquals("https://www.zhuifen.cn/go/", home)

        assertEquals(EntryLinkResult.Invite(inviteCode = code), EntryLink.parse(invite))
        assertEquals(EntryLinkResult.Match(matchId = 123L), EntryLink.parse(match))
        assertEquals(EntryLinkResult.Home, EntryLink.parse(home))
        assertEquals(MatchDestination.Spectate(matchId = 88L), EntryLink.spectateDestination(matchId = 88L))
    }

    @Test
    fun entryLinkAcceptsPathWithOrWithoutTrailingSlash() {
        assertEquals(
            EntryLinkResult.Invite(inviteCode = code),
            EntryLink.parse("https://www.zhuifen.cn/go?j=$code"),
        )
        assertEquals(
            EntryLinkResult.Invite(inviteCode = code),
            EntryLink.parse("https://www.zhuifen.cn/go/?j=$code#frag"),
        )
        assertEquals(EntryLinkResult.Home, EntryLink.parse("https://www.zhuifen.cn/go"))
    }

    @Test
    fun entryLinkRejectsOtherHostsProtocolsAndLookalikePaths() {
        val rejected = listOf(
            "http://www.zhuifen.cn/go/?j=$code",
            "https://evil.example.com/go/?j=$code",
            "https://zhuifen.cn/go/?j=$code",
            "https://sub.www.zhuifen.cn/go/?j=$code",
            "https://www.zhuifen.cn/gox?j=$code",
            "https://www.zhuifen.cn/go/extra?j=$code",
            "https://www.zhuifen.cn.evil.com/go/?j=$code",
            "not a link",
            "",
        )
        for (raw in rejected) {
            assertEquals(raw, EntryLinkResult.Other, EntryLink.parse(raw))
        }
    }

    @Test
    fun entryLinkFallsBackToHomeWhenParamsAreInvalidOrAmbiguous() {
        val invalid = listOf(
            "https://www.zhuifen.cn/go/?j=$code&m=1",
            "https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9",
            "https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9kk",
            "https://www.zhuifen.cn/go/?j=Ab3d-Ef6hIj9",
            "https://www.zhuifen.cn/go/?m=abc",
            "https://www.zhuifen.cn/go/?m=0",
            "https://www.zhuifen.cn/go/?m=-1",
            "https://www.zhuifen.cn/go/?m=1.5",
            "https://www.zhuifen.cn/go/?m=",
            "https://www.zhuifen.cn/go/?unknown=1",
        )
        for (raw in invalid) {
            assertEquals(raw, EntryLinkResult.Home, EntryLink.parse(raw))
        }
    }

    @Test
    fun launchQueryDecodesOnceOrTwiceAndSurvivesBadInput() {
        val invite = "https://www.zhuifen.cn/go/?j=$code"
        assertEquals(invite, EntryLink.decodeLaunchQuery(encodeUriComponent(invite)))
        assertEquals(invite, EntryLink.decodeLaunchQuery(encodeUriComponent(encodeUriComponent(invite))))
        assertEquals(invite, EntryLink.decodeLaunchQuery(invite))
        assertEquals("", EntryLink.decodeLaunchQuery(""))
        assertEquals("", EntryLink.decodeLaunchQuery(null))
        assertEquals("%E0%A4%A", EntryLink.decodeLaunchQuery("%E0%A4%A"))
    }

    /** 与 JS 的 `encodeURIComponent` 一样保留 `-_.!~*'()`。 */
    private fun encodeUriComponent(value: String): String {
        val hex = "0123456789ABCDEF"
        val allowed = "-_.!~*'()"
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if ((ch in 'A'..'Z') || (ch in 'a'..'z') || (ch in '0'..'9') || ch in allowed) {
                sb.append(ch)
            } else {
                sb.append('%')
                sb.append(hex[c ushr 4])
                sb.append(hex[c and 0x0F])
            }
        }
        return sb.toString()
    }
}
