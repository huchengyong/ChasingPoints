package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.network.ApiClient
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/start-match.test.mjs` 与 iOS `StartMatchTests.swift`。 */
class StartMatchTest {
    private val json = ApiClient.defaultJson()

    @Test
    fun validateStartMatchPayloadRejectsEmptyOpponentId() {
        assertEquals(
            "请选择有效的平台对手",
            StartMatch.validate(StartMatchRequest(gameType = 3, opponentId = 0L, opponentName = "球友A")),
        )
    }

    @Test
    fun validateStartMatchPayloadAcceptsPositiveOpponentId() {
        assertEquals(
            "",
            StartMatch.validate(StartMatchRequest(gameType = 3, opponentId = 2001L, opponentName = "球友A")),
        )
    }

    @Test
    fun validateStartMatchPayloadSupportsFlexibleSnookerFormatsAndLegacyRequests() {
        assertEquals(
            "",
            StartMatch.validate(
                StartMatchRequest(gameType = 1, opponentId = 2001L, snookerFormat = "free", snookerTargetWins = 0),
            ),
        )
        assertEquals(
            "自由局数不能设置目标胜局",
            StartMatch.validate(
                StartMatchRequest(gameType = 1, opponentId = 2001L, snookerFormat = "free", snookerTargetWins = 1),
            ),
        )
        assertEquals(
            "",
            StartMatch.validate(
                StartMatchRequest(gameType = 1, opponentId = 2001L, snookerFormat = "race_to", snookerTargetWins = 10),
            ),
        )
        assertEquals(
            "抢N局目标必须在1至25之间",
            StartMatch.validate(
                StartMatchRequest(gameType = 1, opponentId = 2001L, snookerFormat = "race_to", snookerTargetWins = 26),
            ),
        )
        assertEquals(
            "斯诺克总局数必须为正奇数",
            StartMatch.validate(
                StartMatchRequest(gameType = 1, opponentId = 2001L, bestOfFrames = 4, startingActor = 1),
            ),
        )
        assertEquals(
            "请选择首局开球方",
            StartMatch.validate(
                StartMatchRequest(gameType = 1, opponentId = 2001L, bestOfFrames = 3, startingActor = 0),
            ),
        )
        assertEquals(
            "",
            StartMatch.validate(
                StartMatchRequest(gameType = 1, opponentId = 2001L, bestOfFrames = 7, startingActor = 2),
            ),
        )
        assertEquals(
            "",
            StartMatch.validate(
                StartMatchRequest(gameType = 1, opponentId = 2001L, snookerRulesVersion = 1),
            ),
        )
        assertEquals(
            "不支持的斯诺克规则版本",
            StartMatch.validate(
                StartMatchRequest(gameType = 1, opponentId = 2001L, snookerRulesVersion = 3),
            ),
        )
    }

    @Test
    fun normalizeStartMatchOptionsDefaultsPracticeToPrivateAndRankedToPublic() {
        assertEquals(
            NormalizedStartMatchOptions(matchMode = "practice", visibility = "private"),
            StartMatch.normalizeOptions(matchMode = "practice"),
        )
        assertEquals(
            NormalizedStartMatchOptions(matchMode = "ranked", visibility = "public"),
            StartMatch.normalizeOptions(matchMode = "ranked"),
        )
    }

    @Test
    fun buildStartMatchPayloadNeverSendsChallengeIdMatchesComeFromBothPlayersEntering() {
        assertEquals(
            StartMatchRequest(
                gameType = 3,
                opponentId = 2001L,
                opponentName = "球友A",
                opponentAvatar = "a.png",
                matchMode = "practice",
                visibility = "public",
                matchFormat = "free",
                targetWins = 0,
            ),
            StartMatch.buildPayload(
                gameType = 3,
                opponent = StartMatchOpponent(id = 2001L, nickname = "球友A", avatar = "a.png"),
                matchMode = "practice",
                visibility = "public",
            ),
        )
    }

    @Test
    fun signedInviteStartPayloadOmitsMutableOpponentIdentityFieldsAndRedactsToString() {
        val payload = StartMatch.buildPayload(
            gameType = 3,
            opponent = StartMatchOpponent(id = 2001L, nickname = "仅用于预览"),
            matchMode = "practice",
            inviteToken = "signed.invite",
        )
        assertEquals(
            StartMatchRequest(
                gameType = 3,
                inviteToken = "signed.invite",
                matchMode = "practice",
                visibility = "private",
                matchFormat = "free",
                targetWins = 0,
            ),
            payload,
        )
        assertEquals("", StartMatch.validate(payload))
        assertFalse(payload.toString().contains("signed.invite"))
        val encoded = json.encodeToString(payload)
        assertFalse(encoded.contains("opponent_id"))
        assertFalse(encoded.contains("opponent_name"))
    }

    @Test
    fun validateStartMatchPayloadSupportsPoolFreeAndRaceToFormats() {
        assertEquals(
            "",
            StartMatch.validate(StartMatchRequest(gameType = 3, opponentId = 2001L, matchFormat = "free", targetWins = 0)),
        )
        assertEquals(
            "",
            StartMatch.validate(StartMatchRequest(gameType = 4, opponentId = 2001L, matchFormat = "race_to", targetWins = 65)),
        )
        assertEquals(
            "自由局数不能设置目标胜局",
            StartMatch.validate(StartMatchRequest(gameType = 3, opponentId = 2001L, matchFormat = "free", targetWins = 1)),
        )
        assertEquals(
            "抢N局目标必须在1至65之间",
            StartMatch.validate(StartMatchRequest(gameType = 4, opponentId = 2001L, matchFormat = "race_to", targetWins = 66)),
        )
    }

    @Test
    fun buildStartMatchPayloadDefaultsNewSnookerMatchesToFreeFormat() {
        assertEquals(
            StartMatchRequest(
                gameType = 1,
                opponentId = 2001L,
                opponentName = "球友A",
                opponentAvatar = "",
                matchMode = "ranked",
                visibility = "public",
                snookerRulesVersion = 2,
                snookerFormat = "free",
                snookerTargetWins = 0,
            ),
            StartMatch.buildPayload(
                gameType = 1,
                opponent = StartMatchOpponent(id = 2001L, nickname = "球友A"),
            ),
        )
    }

    @Test
    fun scanStartPayloadKeepsSignedInviteAndNeverSendsChallengeId() {
        assertEquals(
            StartMatchRequest(
                gameType = 3,
                inviteToken = "signed.invite",
                matchMode = "practice",
                visibility = "private",
                matchFormat = "free",
                targetWins = 0,
            ),
            StartMatch.buildPayload(
                gameType = 3,
                opponent = StartMatchOpponent(userId = 2001L, nickname = "扫码昵称", avatar = "scan.png"),
                matchMode = "practice",
                visibility = "private",
                inviteToken = "signed.invite",
            ),
        )
    }
}
