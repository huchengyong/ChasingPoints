package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.network.ApiError
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/match-scan.test.mjs` 与 iOS `MatchScanTests.swift`。 */
class MatchScanTest {

    @Test
    fun legacyProfileQrPayloadIsRejectedButSignedInviteShapeIsAccepted() {
        assertEquals(
            MatchScanResult.Error(message = "该二维码已不再支持，请让对方刷新匹配二维码"),
            MatchScan.parsePayload("""{"user_id":2002,"nickname":"可伪造昵称"}"""),
        )
        assertEquals(
            MatchScanResult.PreviewMatchInvite(inviteToken = "header.payload"),
            MatchScan.parsePayload("header.payload"),
        )
        assertTrue("多段 token 不应被当成匹配码", MatchScan.parsePayload("headerXpayload") is MatchScanResult.Error)
        assertTrue("普通文本不应被当成匹配码", MatchScan.parsePayload("not a code") is MatchScanResult.Error)
    }

    @Test
    fun previewReturnsTrustedOpponentBeforeBuildingStartAction() = runBlocking(Dispatchers.Default) {
        val result = MatchScan.resolvePayload(
            rawValue = "signed.invite",
            previewMatchInvite = {
                MatchInvitePreviewResponse(
                    success = true,
                    message = null,
                    preview = MatchInvitePreviewInfo(
                        opponentId = 2002L,
                        opponentName = "可信对手",
                        opponentAvatar = "trusted.png",
                    ),
                )
            },
        )
        assertEquals(
            MatchScanResult.StartMatch(
                inviteToken = "signed.invite",
                opponent = MatchScanOpponent(id = 2002L, nickname = "可信对手", avatar = "trusted.png"),
                vitalityGateEnabled = false,
            ),
            result,
        )
    }

    @Test
    fun previewForwardsVitalityGateEnabledFlag() = runBlocking(Dispatchers.Default) {
        val result = MatchScan.resolvePayload(
            rawValue = "signed.invite",
            previewMatchInvite = {
                MatchInvitePreviewResponse(
                    success = true,
                    message = null,
                    preview = MatchInvitePreviewInfo(
                        opponentId = 2002L,
                        opponentName = "可信对手",
                        opponentAvatar = "trusted.png",
                        vitalityGateEnabled = true,
                    ),
                )
            },
        )
        assertEquals(
            MatchScanResult.StartMatch(
                inviteToken = "signed.invite",
                opponent = MatchScanOpponent(id = 2002L, nickname = "可信对手", avatar = "trusted.png"),
                vitalityGateEnabled = true,
            ),
            result,
        )
    }

    @Test
    fun refereeJoinPreservesCredentialsAndRedactsToStringAndExpiredInvitesExplainWhy() = runBlocking(Dispatchers.Default) {
        val parsed = MatchScan.parsePayload("""{"type":"match_referee","match_id":88,"join_token":"server-issued-join-token"}""")
        assertEquals(
            MatchScanResult.JoinReferee(
                refereeJoin = RefereeJoin(matchId = 88L, joinToken = "server-issued-join-token"),
            ),
            parsed,
        )
        assertFalse(parsed.toString().contains("server-issued-join-token"))
        assertFalse(MatchScanResult.PreviewMatchInvite("secret.token").toString().contains("secret.token"))
        assertFalse(MatchScanResult.ResolveInviteCode("Ab3dEf6hIj9k").toString().contains("Ab3dEf6hIj9k"))

        val expired = MatchScan.resolvePayload(
            rawValue = "signed.expired",
            previewMatchInvite = {
                MatchInvitePreviewResponse(success = false, message = "匹配二维码已失效，请让对方刷新二维码", preview = null)
            },
        )
        assertEquals(MatchScanResult.Error(message = "匹配二维码已失效，请让对方刷新二维码"), expired)
    }

    @Test
    fun entryLinksAreSeparatedBeforeRefereeJsonAndBareTokens() {
        val code = "Ab3dEf6hIj9k"
        assertEquals(
            MatchScanResult.ResolveInviteCode(inviteCode = code),
            MatchScan.parsePayload("https://www.zhuifen.cn/go/?j=$code"),
        )
        assertEquals(
            MatchScanResult.OpenMatch(matchId = 123L),
            MatchScan.parsePayload("https://www.zhuifen.cn/go/?m=123"),
        )
        assertEquals(
            MatchScanResult.Error(message = "无效的二维码"),
            MatchScan.parsePayload("https://www.zhuifen.cn/go/"),
        )
        assertEquals(
            MatchScanResult.Error(message = "无效的二维码"),
            MatchScan.parsePayload("https://example.com/go/?j=Ab3dEf6hIj9k"),
        )
    }

    @Test
    fun inviteLinkCodeResolvesIntoSameStartActionAsBareToken() = runBlocking(Dispatchers.Default) {
        val result = MatchScan.resolvePayload(
            rawValue = "https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9k",
            resolveMatchInviteCode = { code ->
                assertEquals("Ab3dEf6hIj9k", code)
                MatchInviteResolveResponse(
                    success = true,
                    message = null,
                    inviteToken = "header.payload",
                    preview = MatchInvitePreviewInfo(
                        opponentId = 9L,
                        opponentName = "对手乙",
                        opponentAvatar = "a.png",
                    ),
                )
            },
        )
        assertEquals(
            MatchScanResult.StartMatch(
                inviteToken = "header.payload",
                opponent = MatchScanOpponent(id = 9L, nickname = "对手乙", avatar = "a.png"),
            ),
            result,
        )
    }

    @Test
    fun failedInviteLinkExchangeReportsServerMessage() = runBlocking(Dispatchers.Default) {
        val expired = MatchScan.resolvePayload(
            rawValue = "https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9k",
            resolveMatchInviteCode = {
                MatchInviteResolveResponse(
                    success = false,
                    message = "匹配二维码已失效，请让对方刷新二维码",
                    inviteToken = null,
                    preview = null,
                )
            },
        )
        assertEquals(MatchScanResult.Error(message = "匹配二维码已失效，请让对方刷新二维码"), expired)

        val broken = MatchScan.resolvePayload(
            rawValue = "https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9k",
            resolveMatchInviteCode = { throw IOException("not connected") },
        )
        assertEquals(MatchScanResult.Error(message = "匹配二维码服务暂不可用，请稍后重试"), broken)

        val missing = MatchScan.resolvePayload(rawValue = "https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9k")
        assertEquals(MatchScanResult.Error(message = "匹配二维码服务暂不可用"), missing)
    }

    @Test
    fun bareInviteShortCodeResolvesAndExtractsCleanly() = runBlocking(Dispatchers.Default) {
        val code = "Ab3dEf6hIj9k"
        assertEquals(MatchScanResult.ResolveInviteCode(inviteCode = code), MatchScan.parsePayload("  $code\n"))
        assertEquals(code, MatchScan.extractInviteCode("https://www.zhuifen.cn/go/?j=$code"))
        assertEquals(code, MatchScan.extractInviteCode(code))
        assertNull(MatchScan.extractInviteCode("https://www.zhuifen.cn/go/?m=12"))
        assertNull(MatchScan.extractInviteCode("short"))

        val result = MatchScan.resolvePayload(
            rawValue = code,
            resolveMatchInviteCode = { received ->
                assertEquals(code, received)
                MatchInviteResolveResponse(
                    success = true,
                    message = null,
                    inviteToken = "header.payload",
                    preview = MatchInvitePreviewInfo(
                        opponentId = 12L,
                        opponentName = "手动码对手",
                        opponentAvatar = "b.png",
                    ),
                )
            },
        )
        assertEquals(
            MatchScanResult.StartMatch(
                inviteToken = "header.payload",
                opponent = MatchScanOpponent(id = 12L, nickname = "手动码对手", avatar = "b.png"),
            ),
            result,
        )

        val expired = MatchScan.resolvePayload(
            rawValue = code,
            resolveMatchInviteCode = {
                throw ApiError(message = "匹配二维码已失效，请让对方刷新二维码", kind = ApiError.Kind.BUSINESS)
            },
        )
        assertEquals(MatchScanResult.Error(message = "匹配二维码已失效，请让对方刷新二维码"), expired)
    }
}
