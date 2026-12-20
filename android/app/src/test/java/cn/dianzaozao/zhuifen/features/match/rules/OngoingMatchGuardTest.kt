package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/ongoing-match-guard.test.mjs` 与 iOS `OngoingMatchGuardTests.swift`。 */
class OngoingMatchGuardTest {

    @Test
    fun createdMatchNavigatesWithScannedOpponent() {
        val outcome = OngoingMatchGuard.resolveStartMatchGuardAction(
            response = StartMatchResponse(success = true, action = "created", matchId = 18L),
            selectedGameType = 2,
            scannedOpponent = StartMatchOpponent(nickname = "球友A", avatar = "avatar-a.png"),
        )

        assertEquals(
            StartMatchGuardOutcome.Navigate(
                GuardedMatch(
                    matchId = 18L,
                    gameType = 2,
                    opponentName = "球友A",
                    opponentAvatar = "avatar-a.png",
                    opponentId = 0L,
                    matchMode = "ranked",
                    visibility = "public",
                    challengeId = 0L,
                ),
            ),
            outcome,
        )
    }

    @Test
    fun resumeExistingUsesOngoingMatchPayload() {
        val outcome = OngoingMatchGuard.resolveStartMatchGuardAction(
            response = StartMatchResponse(
                success = true,
                action = "resume_existing",
                matchId = 28L,
                ongoingMatch = OngoingMatchRef(
                    id = 28L,
                    gameType = 3,
                    opponentName = "球友B",
                    opponentAvatar = "avatar-b.png",
                ),
            ),
            selectedGameType = 2,
            scannedOpponent = StartMatchOpponent(nickname = "球友C", avatar = "avatar-c.png"),
        )

        assertEquals(
            StartMatchGuardOutcome.Resume(
                GuardedMatch(
                    matchId = 28L,
                    gameType = 3,
                    opponentName = "球友B",
                    opponentAvatar = "avatar-b.png",
                    opponentId = 0L,
                    matchMode = "ranked",
                    visibility = "public",
                    challengeId = 0L,
                ),
            ),
            outcome,
        )
    }

    @Test
    fun selfBlockPromptsWithActionableMatch() {
        val outcome = OngoingMatchGuard.resolveStartMatchGuardAction(
            response = StartMatchResponse(
                success = true,
                action = "blocked",
                blockReason = "self_ongoing",
                message = "你还有一场中式八球未结束，请先结束之前的对局",
                matchId = 38L,
                ongoingMatch = OngoingMatchRef(
                    id = 38L,
                    gameType = 3,
                    opponentName = "球友D",
                    opponentAvatar = "avatar-d.png",
                ),
            ),
            selectedGameType = 2,
            scannedOpponent = StartMatchOpponent(nickname = "球友E", avatar = "avatar-e.png"),
        )

        assertEquals(
            StartMatchGuardOutcome.PromptSelfOngoing(
                message = "你还有一场中式八球未结束，请先结束之前的对局",
                match = GuardedMatch(
                    matchId = 38L,
                    gameType = 3,
                    opponentName = "球友D",
                    opponentAvatar = "avatar-d.png",
                    opponentId = 0L,
                    matchMode = "ranked",
                    visibility = "public",
                    challengeId = 0L,
                ),
            ),
            outcome,
        )
    }

    @Test
    fun opponentBlockIsToastWithoutNavigationTarget() {
        val outcome = OngoingMatchGuard.resolveStartMatchGuardAction(
            response = StartMatchResponse(
                success = true,
                action = "blocked",
                blockReason = "opponent_ongoing",
                message = "对手还有未结束的对局，暂时无法开始新的 PK",
            ),
            selectedGameType = 3,
            scannedOpponent = StartMatchOpponent(nickname = "球友F", avatar = "avatar-f.png"),
        )

        assertEquals(
            StartMatchGuardOutcome.ToastOpponentOngoing(message = "对手还有未结束的对局，暂时无法开始新的 PK"),
            outcome,
        )
    }

    @Test
    fun vitalityGateBlocksReturnSelfPromptOrOpponentToast() {
        val selfEmpty = OngoingMatchGuard.resolveStartMatchGuardAction(
            response = StartMatchResponse(
                success = false,
                action = "blocked",
                blockReason = "self_vitality_empty",
                hasReviveCard = true,
                availableReviveCards = 2,
                isMember = false,
            ),
            selectedGameType = 3,
        )
        assertTrue(selfEmpty is StartMatchGuardOutcome.PromptSelfVitalityEmpty)
        assertEquals("去用复活卡", (selfEmpty as StartMatchGuardOutcome.PromptSelfVitalityEmpty).prompt.confirmText)

        val opponentEmpty = OngoingMatchGuard.resolveStartMatchGuardAction(
            response = StartMatchResponse(
                success = false,
                action = "blocked",
                blockReason = "opponent_vitality_empty",
                message = "对方活力值不足",
            ),
            selectedGameType = 3,
        )
        assertEquals(
            StartMatchGuardOutcome.ToastOpponentVitalityEmpty(message = "对方活力值不足"),
            opponentEmpty,
        )
    }

    @Test
    fun failedResponseAndUnknownActionReportDefaultCreationError() {
        assertEquals(
            StartMatchGuardOutcome.Error(message = "匹配二维码已失效"),
            OngoingMatchGuard.resolveStartMatchGuardAction(
                response = StartMatchResponse(success = false, action = null, message = "匹配二维码已失效"),
                selectedGameType = 3,
            ),
        )
        assertEquals(
            StartMatchGuardOutcome.Error(message = "创建对局失败"),
            OngoingMatchGuard.resolveStartMatchGuardAction(
                response = StartMatchResponse(success = false, action = null, message = null),
                selectedGameType = 3,
            ),
        )
        assertEquals(
            StartMatchGuardOutcome.Error(message = "创建对局失败"),
            OngoingMatchGuard.resolveStartMatchGuardAction(
                response = StartMatchResponse(success = true, action = "unexpected"),
                selectedGameType = 3,
            ),
        )
    }

    @Test
    fun normalizeFallsBackToDefaultsForMissingFields() {
        assertEquals(
            GuardedMatch(
                matchId = 0L,
                gameType = 3,
                opponentName = "对手",
                opponentAvatar = "",
                opponentId = 0L,
                matchMode = "ranked",
                visibility = "public",
                challengeId = 0L,
            ),
            OngoingMatchGuard.normalizeMatchPayload(null),
        )

        assertEquals(
            GuardedMatch(
                matchId = 7L,
                gameType = 4,
                opponentName = "球友G",
                opponentAvatar = "avatar-g.png",
                opponentId = 8L,
                matchMode = "ranked",
                visibility = "public",
                challengeId = 9L,
            ),
            OngoingMatchGuard.normalizeMatchPayload(
                match = OngoingMatchRef(matchId = 7L),
                fallback = GuardedMatchFallback(
                    gameType = 4,
                    opponentName = "球友G",
                    opponentAvatar = "avatar-g.png",
                    opponentId = 8L,
                    challengeId = 9L,
                ),
            ),
        )
    }

    @Test
    fun resolveQrMatchStartMatchIdOnlyReturnsNewPositiveMatchWhileModalVisible() {
        assertEquals(
            99L,
            OngoingMatchGuard.resolveQrMatchStartMatchId(
                modalVisible = true,
                currentMatchId = 99L,
                initialMatchId = 0L,
            ),
        )
        assertEquals(
            100L,
            OngoingMatchGuard.resolveQrMatchStartMatchId(
                modalVisible = true,
                currentMatchId = 100L,
                initialMatchId = 99L,
            ),
        )
        assertNull(
            OngoingMatchGuard.resolveQrMatchStartMatchId(
                modalVisible = false,
                currentMatchId = 99L,
                initialMatchId = 0L,
            ),
        )
        assertNull(
            OngoingMatchGuard.resolveQrMatchStartMatchId(
                modalVisible = true,
                currentMatchId = null,
                initialMatchId = 0L,
            ),
        )
        assertNull(
            OngoingMatchGuard.resolveQrMatchStartMatchId(
                modalVisible = true,
                currentMatchId = 0L,
                initialMatchId = 0L,
            ),
        )
        assertNull(
            OngoingMatchGuard.resolveQrMatchStartMatchId(
                modalVisible = true,
                currentMatchId = -1L,
                initialMatchId = 0L,
            ),
        )
        assertNull(
            OngoingMatchGuard.resolveQrMatchStartMatchId(
                modalVisible = true,
                currentMatchId = 99L,
                initialMatchId = 99L,
            ),
        )
    }
}
