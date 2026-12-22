package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.ScanRematch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 逐条对应 iOS `MatchCoreFlowTests.swift`。 */
class MatchCoreFlowTest {
    private fun baseReport(
        gameType: Int = 3,
        matchMode: String? = null,
        visibility: String? = null,
        opponentId: Long? = null,
        player2Id: Long? = null,
    ): MatchReport = MatchReport(
        id = 101L,
        gameType = gameType,
        status = 2,
        matchMode = matchMode,
        visibility = visibility,
        myName = "我",
        myAvatar = "",
        myScore = 5,
        myWinRate = 50.0,
        myRankChange = 10,
        opponentName = "对手",
        opponentAvatar = "",
        opponentScore = 3,
        opponentWinRate = 50.0,
        opponentRankChange = -10,
        createdAt = "2026-10-09T20:30:00+08:00",
        opponentId = opponentId,
        player2Id = player2Id,
    )

    @Test
    fun rematchContextKeepsOpponentGameTypeAndPreviousMode() {
        val context = MatchCoreFlow.rematch(
            baseReport(
                opponentId = 2001L,
                gameType = 3,
                matchMode = "practice",
                visibility = "private",
            ),
        )

        assertEquals(
            ScanRematch(
                opponentId = 2001L,
                gameType = 3,
                matchMode = "practice",
                visibility = "private",
            ),
            context,
        )
    }

    @Test
    fun rematchNeedsOpponentAndClampsModeAndVisibility() {
        assertNull(MatchCoreFlow.rematch(baseReport(player2Id = 0L)))

        val context = MatchCoreFlow.rematch(
            baseReport(
                player2Id = 2002L,
                matchMode = "friendly",
                visibility = "unlisted",
            ),
        )
        assertEquals(2002L, context?.opponentId)
        assertEquals("practice", context?.matchMode)
        assertEquals("private", context?.visibility)

        val noVisibility = MatchCoreFlow.rematch(baseReport(player2Id = 2002L))
        assertNull(noVisibility?.visibility)
    }
}
