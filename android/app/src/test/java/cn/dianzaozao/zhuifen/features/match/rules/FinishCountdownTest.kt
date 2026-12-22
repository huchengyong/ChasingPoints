package cn.dianzaozao.zhuifen.features.match.rules

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/finish-confirmation.test.mjs` 与 iOS `FinishCountdownTests.swift`。 */
class FinishCountdownTest {
    private val receivedAt: Instant = Instant.ofEpochSecond(1_800_000_000L)

    private fun pending(
        finishState: String = "pending_confirmation",
        secondsLeft: Int = 25,
        isRequester: Boolean = false,
        opponentName: String = "小李",
        myScore: Int = 3,
        opponentScore: Int = 5,
        canWithdrawFinish: Boolean = false,
        canConfirmFinish: Boolean = true,
        canDisputeFinish: Boolean = true,
        viewerRole: String = "",
    ): FinishConfirmInput = FinishConfirmInput(
        finishState = finishState,
        secondsLeft = secondsLeft,
        isRequester = isRequester,
        opponentName = opponentName,
        myScore = myScore,
        opponentScore = opponentScore,
        canWithdrawFinish = canWithdrawFinish,
        canConfirmFinish = canConfirmFinish,
        canDisputeFinish = canDisputeFinish,
        viewerRole = viewerRole,
    )

    @Test
    fun countdownStartsFromServerRemainingSecondsAndOnlyUsesLocalElapsedTime() {
        val anchor = FinishCountdown.makeAnchor(remainingSeconds = 30, receivedAt = receivedAt)
        assertEquals(30, FinishCountdown.secondsLeft(anchor, now = receivedAt))
        assertEquals(30, FinishCountdown.secondsLeft(anchor, now = receivedAt.plusMillis(999L)))
        assertEquals(29, FinishCountdown.secondsLeft(anchor, now = receivedAt.plusSeconds(1L)))
        assertEquals(1, FinishCountdown.secondsLeft(anchor, now = receivedAt.plusMillis(29_999L)))
        assertEquals(0, FinishCountdown.secondsLeft(anchor, now = receivedAt.plusSeconds(30L)))
        assertEquals(0, FinishCountdown.secondsLeft(anchor, now = receivedAt.plusSeconds(90L)))
        assertEquals(
            "本地时钟回拨不增加剩余时间",
            30,
            FinishCountdown.secondsLeft(anchor, now = receivedAt.minusSeconds(60L)),
        )
        assertEquals(
            "后续快照重新校准",
            7,
            FinishCountdown.secondsLeft(
                FinishCountdown.makeAnchor(remainingSeconds = 12, receivedAt = receivedAt),
                now = receivedAt.plusSeconds(5L),
            ),
        )
        assertEquals(
            0,
            FinishCountdown.secondsLeft(
                FinishCountdown.makeAnchor(remainingSeconds = 0, receivedAt = receivedAt),
                now = receivedAt,
            ),
        )
        assertEquals(0, FinishCountdown.secondsLeft(null, now = receivedAt))
    }

    @Test
    fun otherPlayerGetsConfirmDialogWithCountdownSwipeConfirmAndDispute() {
        val view = FinishCountdown.resolveConfirmView(pending())
        assertTrue(view.visible)
        assertEquals("responder", view.role)
        assertFalse(view.finishing)
        assertEquals("小李申请结束对局", view.title)
        assertEquals("比分 3 : 5。25 秒内未处理，将按此比分自动结束，结束后不能再提出异议。", view.desc)
        assertTrue(view.showConfirm)
        assertTrue(view.showDispute)
        assertFalse(view.showWithdraw)
    }

    @Test
    fun requesterSeesOnlyCountdownAndUndoNeverConfirmEntry() {
        val view = FinishCountdown.resolveConfirmView(
            pending(
                isRequester = true,
                opponentName = "小王",
                myScore = 5,
                opponentScore = 3,
                canWithdrawFinish = true,
            ),
        )
        assertEquals("requester", view.role)
        assertEquals("等待小王确认", view.title)
        assertEquals(25, view.secondsLeft)
        assertEquals("30秒内无人处理，将按 5 : 3 自动结束，之后不能再提出异议。", view.desc)
        assertTrue(view.showWithdraw)
        assertFalse("发起方没有确认入口", view.showConfirm)
        assertFalse(view.showDispute)
    }

    @Test
    fun atZeroOrOnceServerStopsOfferingActionsBothSidesOnlySeeFinishing() {
        val inputs = listOf(
            pending(secondsLeft = 0),
            pending(secondsLeft = 12, canConfirmFinish = false, canDisputeFinish = false),
            pending(
                secondsLeft = 0,
                isRequester = true,
                canWithdrawFinish = true,
                canConfirmFinish = false,
                canDisputeFinish = false,
            ),
        )
        val descRegex = Regex("^确认期已满，正在按 \\d+ : \\d+ 结束对局。$")
        for (input in inputs) {
            val view = FinishCountdown.resolveConfirmView(input)
            assertTrue(view.visible)
            assertTrue(input.toString(), view.finishing)
            assertEquals("正在结束…", view.title)
            assertTrue(descRegex.matches(view.desc))
            assertFalse(view.showConfirm || view.showDispute || view.showWithdraw)
        }
        assertFalse(FinishCountdown.resolveConfirmView(FinishConfirmInput(finishState = "none")).visible)
        assertFalse(FinishCountdown.resolveConfirmView().visible)
    }

    @Test
    fun spectatorAndRefereeSeeObserverCountdownUntilZero() {
        for (role in listOf("spectator", "referee")) {
            val active = FinishCountdown.resolveConfirmView(
                pending(
                    secondsLeft = 25,
                    isRequester = false,
                    myScore = 3,
                    opponentScore = 5,
                    canWithdrawFinish = false,
                    canConfirmFinish = false,
                    canDisputeFinish = false,
                    viewerRole = role,
                ),
            )
            assertTrue(active.visible)
            assertEquals("observer", active.role)
            assertFalse("$role 在倒计时归零前不得直接显示正在结束", active.finishing)
            assertEquals(25, active.secondsLeft)
            assertEquals("选手申请结束对局", active.title)
            assertEquals("25 秒内未处理，将按 3 : 5 自动结束。", active.desc)
            assertFalse(active.showConfirm || active.showDispute || active.showWithdraw)

            val expired = FinishCountdown.resolveConfirmView(
                pending(
                    secondsLeft = 0,
                    isRequester = false,
                    myScore = 3,
                    opponentScore = 5,
                    canWithdrawFinish = false,
                    canConfirmFinish = false,
                    canDisputeFinish = false,
                    viewerRole = role,
                ),
            )
            assertTrue(expired.visible)
            assertEquals("observer", expired.role)
            assertTrue(expired.finishing)
            assertEquals("正在结束…", expired.title)
        }
    }

    @Test
    fun slideNoteExplains30SecondConfirmationForRankedAndDirectFinishForPractice() {
        assertEquals(
            "松手后需小王在30秒内确认，期间你可撤销；无人处理则按 5 : 3 自动结束，之后不能再提出异议。",
            FinishCountdown.buildSlideNote(ranked = true, opponentName = "小王", myScore = 5, opponentScore = 3),
        )
        assertEquals(
            "滑到终点后松手即可结束，无需对方确认。",
            FinishCountdown.buildSlideNote(ranked = false, opponentName = "小王", myScore = 5, opponentScore = 3),
        )
        assertEquals(
            "滑到终点后松手即可结束，无需对方确认。",
            FinishCountdown.buildSlideNote(ranked = false),
        )
        assertEquals(30, FinishCountdown.CONFIRM_SECONDS)
    }

    @Test
    fun rankedResultPageTellsWhoStartedFinishAndHowItEnded() {
        val base = FinishMatchDetailInput(
            matchMode = "ranked",
            player1Id = 1001L,
            player2Id = 2002L,
            opponentName = "小王",
        )
        assertEquals(
            "你发起 · 小王确认",
            FinishCountdown.resolveMethodText(
                base.copy(completionSource = "player_confirmed", completedByUserId = 2002L, isPlayer1 = true),
            ),
        )
        assertEquals(
            "小李发起 · 你确认",
            FinishCountdown.resolveMethodText(
                base.copy(
                    opponentName = "小李",
                    completionSource = "player_confirmed",
                    completedByUserId = 2002L,
                    isPlayer1 = false,
                ),
            ),
        )
        assertEquals(
            "你发起 · 30秒未处理，自动结束",
            FinishCountdown.resolveMethodText(
                base.copy(completionSource = "finish_timeout", completedByUserId = 1001L, isPlayer1 = true),
            ),
        )
        assertEquals(
            "小李发起 · 30秒未处理，自动结束",
            FinishCountdown.resolveMethodText(
                base.copy(
                    opponentName = "小李",
                    completionSource = "finish_timeout",
                    completedByUserId = 1001L,
                    isPlayer1 = false,
                ),
            ),
        )

        val emptyCases = listOf(
            base.copy(matchMode = "practice", completionSource = "player_direct", completedByUserId = 1001L, isPlayer1 = true),
            base.copy(completionSource = "player_direct", completedByUserId = 1001L, isPlayer1 = true),
            base.copy(completionSource = "referee", completedByUserId = 3003L, isPlayer1 = true),
            base.copy(completionSource = "finish_timeout", completedByUserId = 3003L, isPlayer1 = true),
            base.copy(completionSource = "unknown", isPlayer1 = true),
        )
        for (match in emptyCases) {
            assertEquals(match.toString(), "", FinishCountdown.resolveMethodText(match))
        }
        assertEquals("", FinishCountdown.resolveMethodText(null))
    }

    @Test
    fun lateResponsesAreDroppedAfterSwitchingAccountOrAuthGeneration() {
        val session = FinishCountdown.captureSession(userId = 1001L, authGeneration = 3)
        assertTrue(FinishCountdown.isSameSession(session, userId = 1001L, authGeneration = 3))
        assertFalse(FinishCountdown.isSameSession(session, userId = 2002L, authGeneration = 3))
        assertFalse(FinishCountdown.isSameSession(session, userId = 1001L, authGeneration = 4))
        assertFalse(FinishCountdown.isSameSession(null, userId = 1001L, authGeneration = 3))
    }
}
