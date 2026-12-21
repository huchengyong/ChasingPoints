package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/chasing-score.test.mjs` 与 iOS `ChasingScoreTests.swift`。 */
class ChasingScoreTest {
    private val breakdown = ChasingScoreBreakdown(
        available = true,
        player1 = ChasingScoreSide(
            score = 16,
            normalWins = 2,
            smallGolds = 1,
            bigGolds = 0,
            foulCount = 3,
            foulPointsGiven = 3,
            otherPoints = 0,
        ),
        player2 = ChasingScoreSide(
            score = 13,
            normalWins = 0,
            smallGolds = 0,
            bigGolds = 1,
            foulCount = 1,
            foulPointsGiven = 1,
            otherPoints = 0,
        ),
        events = listOf(
            ChasingScoreEvent(
                seq = 1,
                kind = "foul",
                scorer = 1,
                points = 1,
                player1Score = 1,
                player2Score = 0,
                createdAt = "2026-11-10 12:00:01",
            ),
            ChasingScoreEvent(
                seq = 2,
                kind = "normal",
                scorer = 1,
                points = 4,
                player1Score = 5,
                player2Score = 0,
                createdAt = "2026-11-10 12:00:02",
            ),
            ChasingScoreEvent(
                seq = 3,
                kind = "big_gold",
                scorer = 2,
                points = 10,
                player1Score = 5,
                player2Score = 10,
                createdAt = "2026-11-10 12:00:03",
            ),
        ),
        eventsTruncated = false,
    )

    @Test
    fun returnsNilForNullBreakdown() {
        assertNull(ChasingScore.resolveView(null))
    }

    @Test
    fun player1PerspectiveShowsMeAndOpponentWithFixedRowOrder() {
        val view = ChasingScore.resolveView(breakdown)!!
        assertTrue(view.available)
        assertEquals(listOf("我", "对手"), listOf(view.leftLabel, view.rightLabel))
        assertEquals(listOf(16, 13), listOf(view.leftScore, view.rightScore))
        assertEquals(
            listOf(
                listOf("score", "总分", "16", "13"),
                listOf("normal_wins", "普胜", "2", "0"),
                listOf("small_golds", "小金", "1", "0"),
                listOf("big_golds", "大金", "0", "1"),
                listOf("foul_count", "犯规", "3", "1"),
                listOf("foul_points_given", "犯规送分", "3", "1"),
            ),
            view.rows.map { listOf(it.key, it.label, it.left, it.right) },
        )
        assertEquals("", view.notice)
        assertFalse(view.eventsTruncated)
    }

    @Test
    fun player2PerspectiveSwapsRowsAndEventScores() {
        val view = ChasingScore.resolveView(breakdown, swap = true)!!
        assertEquals(listOf(13, 16), listOf(view.leftScore, view.rightScore))
        assertEquals(
            listOf(
                listOf("总分", "13", "16"),
                listOf("普胜", "0", "2"),
                listOf("小金", "0", "1"),
            ),
            view.rows.take(3).map { listOf(it.label, it.left, it.right) },
        )
        val latest = view.events[0]
        val fouled = view.events[2]
        assertEquals("大金", latest.kindLabel)
        assertEquals(listOf("left", "我"), listOf(latest.side, latest.sideLabel))
        assertEquals("10 : 5", latest.scoreText)
        assertEquals(listOf("right", "我犯规"), listOf(fouled.side, fouled.desc))
        assertEquals("0 : 1", fouled.scoreText)
    }

    @Test
    fun neutralPerspectiveIgnoresSwapAndLabelsSidesPlayer1AndPlayer2() {
        val view = ChasingScore.resolveView(breakdown, swap = true, neutral = true)!!
        assertEquals(listOf("选手1", "选手2"), listOf(view.leftLabel, view.rightLabel))
        assertEquals(listOf(16, 13), listOf(view.leftScore, view.rightScore))
        val latest = view.events[0]
        val fouled = view.events[2]
        assertEquals(listOf("right", "选手2"), listOf(latest.side, latest.sideLabel))
        assertEquals("5 : 10", latest.scoreText)
        assertEquals(listOf("left", "选手2犯规"), listOf(fouled.side, fouled.desc))
    }

    @Test
    fun eventsAreListedNewestFirstWithTimeAndDescriptionText() {
        val view = ChasingScore.resolveView(breakdown, neutral = true)!!
        assertEquals(listOf(3, 2, 1), view.events.map { it.seq })
        assertEquals(listOf("大金", "普胜", "犯规"), view.events.map { it.kindLabel })
        assertEquals(listOf("+10", "+4", "选手1 +1"), view.events.map { it.pointsText })
        assertEquals(listOf("选手2 大金", "选手1 普胜", "选手2犯规"), view.events.map { it.desc })
        assertEquals(listOf("12:00:03", "12:00:02", "12:00:01"), view.events.map { it.timeText })
    }

    @Test
    fun otherPointsRowOnlyAppearsWhenEitherSideScoredSome() {
        val withoutOther = ChasingScore.resolveView(breakdown)!!
        assertFalse(withoutOther.rows.any { it.key == "other_points" })

        val withOther = breakdown.copy(player2 = breakdown.player2.copy(otherPoints = 3))
        val view = ChasingScore.resolveView(withOther)!!
        assertEquals(
            ChasingScoreRow(key = "other_points", label = "其他得分", left = "0", right = "3"),
            view.rows.last(),
        )

        val otherEvent = breakdown.copy(
            events = listOf(
                ChasingScoreEvent(
                    seq = 4,
                    kind = "other",
                    scorer = 1,
                    points = 2,
                    player1Score = 18,
                    player2Score = 13,
                    createdAt = "2026-11-10 12:00:04",
                ),
            ),
        )
        val otherEventView = ChasingScore.resolveView(otherEvent)!!
        assertEquals("我 得分", otherEventView.events[0].desc)
    }

    @Test
    fun unavailableBreakdownDegradesToTotalScoreOnly() {
        val unavailable = breakdown.copy(available = false)
        val view = ChasingScore.resolveView(unavailable)!!
        assertFalse(view.available)
        assertEquals(
            listOf(ChasingScoreRow(key = "score", label = "总分", left = "16", right = "13")),
            view.rows,
        )
        assertEquals(emptyList<ChasingScoreEventView>(), view.events)
        assertEquals("记分明细暂不可用，仅显示总分", view.notice)
    }

    @Test
    fun truncatedEventsSayOnlyLatest200AreShown() {
        val truncated = breakdown.copy(eventsTruncated = true)
        val view = ChasingScore.resolveView(truncated)!!
        assertTrue(view.eventsTruncated)
        assertEquals("仅显示最近 200 条记分", view.notice)
    }

    @Test
    fun dirtyPayloadsDoNotThrowAndFallBackToZeroValues() {
        val view = ChasingScore.resolveView(
            ChasingScoreBreakdown(
                available = true,
                player1 = ChasingScoreSide(),
                events = listOf(ChasingScoreEvent(seq = 1, kind = "mystery", scorer = 9, points = 4)),
            ),
        )
        assertNotNull(view)
        assertEquals(0, view!!.leftScore)
        assertEquals("0", view.rows[0].right)
        assertEquals("0", view.rows.firstOrNull { it.key == "foul_count" }?.left)
        assertEquals("其他", view.events[0].kindLabel)
        assertEquals("left", view.events[0].side)
        assertEquals("+4", view.events[0].pointsText)
        assertEquals("", view.events[0].timeText)
    }
}
