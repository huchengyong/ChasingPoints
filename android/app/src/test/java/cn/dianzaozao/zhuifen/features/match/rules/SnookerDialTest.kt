package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/snooker-dial.test.mjs` 与 iOS `SnookerDialTests.swift`。 */
class SnookerDialTest {
    private fun state(
        phase: String = "reds",
        ballOn: String = "red",
        striker: Int = 1,
        redsRemaining: Int = 6,
    ): SnookerV2State = SnookerV2State(
        rulesVersion = 2,
        phase = phase,
        ballOn = ballOn,
        striker = striker,
        redsRemaining = redsRemaining,
        currentFrameStarted = true,
        status = 1,
    )

    @Test
    fun redBallOnShowsRedHubForStrikerWithClosedColours() {
        val view = SnookerDial.view(state(), strikerLabel = "我方")
        assertEquals("我方击球", view.status)
        assertEquals(1, view.hub.value)
        assertEquals("红球", view.hub.title)
        assertEquals("+1", view.hub.sub)
        assertEquals(0xD7263DL, view.hub.paint)
        assertFalse(view.hub.disabled)
        assertEquals("轻点红球 +1", view.tip)
        assertEquals(6, view.balls.size)
        assertTrue(view.balls.all { !it.open && it.disabled && !it.hidden })
        assertEquals(0xD7263DL, view.glow)
    }

    @Test
    fun redHubLabelNamesTheScorer() {
        val view = SnookerDial.view(state(redsRemaining = 1), strikerLabel = "对手")
        assertTrue(view.hub.accessibilityLabel.endsWith("对手加 1 分"))
    }

    @Test
    fun colourChoiceOpensEveryColourAndNeutralisesHub() {
        val view = SnookerDial.view(state(phase = "color_after_red", ballOn = "color_choice"), strikerLabel = "我方")
        assertEquals("任选彩球", view.hub.title)
        assertTrue(view.hub.neutral)
        assertTrue(view.hub.disabled)
        assertEquals("轻点进袋的彩球", view.tip)
        assertEquals(listOf(2, 3, 4, 5, 6, 7), view.balls.map { it.value })
        assertTrue(view.balls.all { it.open && !it.disabled })
        assertEquals("蓝球入袋，我方加 5 分", view.balls[3].accessibilityLabel)
        assertNull(view.glow)
        assertEquals(SnookerDial.CHOICE_DOT, view.dot)
    }

    @Test
    fun clearanceHubTakesColourOnWithReadableInk() {
        val yellow = SnookerDial.view(state(phase = "colors", ballOn = "yellow", redsRemaining = 0), strikerLabel = "我方")
        assertEquals(2, yellow.hub.value)
        assertEquals("+2", yellow.hub.sub)
        assertEquals(0x231C0BL, yellow.hub.ink)
        assertEquals("轻点记分", yellow.tip)
        val green = SnookerDial.view(state(phase = "colors", ballOn = "green", redsRemaining = 0), strikerLabel = "我方")
        assertEquals("中心按钮绿色加深以保证白字对比度", 0x1A7F45L, green.hub.paint)
        assertEquals(0x1E8E4EL, green.balls[1].paint)
    }

    @Test
    fun finishedFrameHidesColoursAndDisablesHub() {
        val view = SnookerDial.view(state(phase = "ended", ballOn = ""), strikerLabel = "我方")
        assertEquals("本局结束", view.hub.title)
        assertTrue(view.hub.disabled)
        assertEquals("本局结束", view.status)
        assertNull(view.dot)
        assertTrue(view.balls.all { it.hidden })
    }

    @Test
    fun coloursSplitTheHubBorderEvenlyClockwiseFromTheTop() {
        val points = (2..7).map(SnookerDial::ballCenter)
        assertEquals(SnookerDial.STAGE_SIZE, points[0].first + points[5].first, 0.001)
        assertEquals(SnookerDial.STAGE_SIZE, points[0].second + points[2].second, 0.001)
        assertTrue("黄色在右上", points[0].first > SnookerDial.CENTER_X)

        val idle = SnookerDial.ringThickness(open = false, active = false, pressed = false)
        val pressed = SnookerDial.ringThickness(open = false, active = false, pressed = true)
        val open = SnookerDial.ringThickness(open = true, active = false, pressed = false)
        val active = SnookerDial.ringThickness(open = true, active = true, pressed = false)
        assertTrue(idle < pressed && pressed < open && open < active)
        assertTrue("最宽时不超出舞台", SnookerDial.HUB_SIZE / 2 + active <= SnookerDial.STAGE_SIZE / 2)
    }

    @Test
    fun oneWayColoursNeedARecordedRedFirst() {
        val view = SnookerDial.view(state(), strikerLabel = "对手", oneWay = true, colorsOpen = true, activeBall = 5)
        assertEquals(1, view.hub.value)
        assertTrue(view.needsRed)
        assertFalse(view.canOpenColors)
        assertEquals("轻点红球 +1", view.tip)
        assertTrue(view.balls.all { !it.open && !it.active && it.disabled })
    }

    @Test
    fun oneWayAlwaysShowsRedAndOpensColoursOnRequest() {
        val state = state(phase = "color_after_red", ballOn = "color_choice")
        val closed = SnookerDial.view(state, strikerLabel = "对手", oneWay = true)
        assertEquals("", closed.status)
        assertEquals(1, closed.hub.value)
        assertTrue(closed.canOpenColors)
        assertEquals("轻点红球 +1，长按选彩球", closed.tip)
        assertTrue(closed.balls.all { it.disabled })

        val open = SnookerDial.view(state, strikerLabel = "对手", oneWay = true, colorsOpen = true)
        assertEquals(SnookerDial.HubAction.CLOSE, open.hub.action)
        assertFalse(open.canOpenColors)
        assertTrue(open.balls.all { it.open })
    }

    @Test
    fun oneWayAfterLastRedOffersMissedColour() {
        val view = SnookerDial.view(
            state(phase = "color_after_red", ballOn = "color_choice", redsRemaining = 0),
            strikerLabel = "对手",
            oneWay = true,
        )
        assertEquals(SnookerDial.HubAction.MISS, view.hub.action)
        assertTrue(view.balls.all { it.open })
    }

    @Test
    fun settleTurnStartsAFreshVisitForTheOtherSide() {
        val before = state(phase = "color_after_red", ballOn = "color_choice", redsRemaining = 3)
            .copy(freeBallAvailable = true)
        assertEquals(before, SnookerV2.settleTurn(before, actor = 1))
        val after = SnookerV2.settleTurn(before, actor = 2)
        assertEquals(2, after.striker)
        assertEquals("red", after.ballOn)
        assertFalse(after.freeBallAvailable)
        assertEquals("yellow", SnookerV2.settleTurn(before.copy(redsRemaining = 0), actor = 2).ballOn)
    }

    @Test
    fun slidePicksNearestColourPastTheHub() {
        (2..7).forEach { value ->
            val (x, y) = SnookerDial.ballCenter(value)
            assertEquals(value, SnookerDial.pickBall(x, y))
        }
        assertEquals("正上方偏左是黑球", 7, SnookerDial.pickBall(100.0, 31.0))
        assertEquals("中心按钮上", 0, SnookerDial.pickBall(101.0, 101.0))
        assertEquals("仍在中心按钮边缘内", 0, SnookerDial.pickBall(101.0, 46.0))
        assertEquals("太远", 0, SnookerDial.pickBall(101.0, -80.0))

        val view = SnookerDial.view(state(phase = "color_after_red", ballOn = "color_choice"), strikerLabel = "对手", oneWay = true, colorsOpen = true, activeBall = 5)
        assertEquals("+5", view.hub.sub)
        assertEquals("滑到彩边上松手记分", view.tip)
        assertEquals(listOf(5), view.balls.filter { it.active }.map { it.value })
    }
}
