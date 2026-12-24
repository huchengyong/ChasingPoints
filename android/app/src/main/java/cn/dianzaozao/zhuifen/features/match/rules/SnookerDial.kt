package cn.dianzaozao.zhuifen.features.match.rules

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 斯诺克 V2 彩球拨盘的纯展示逻辑，逐条对应小程序 `utils/snooker-dial.js` 与 iOS `SnookerDial.swift`：
 * 中心按钮跟随目标球。裁判逐杆记录，红球后外圈彩边直接展开；
 * 选手单向给对手记分，轻点红球 +1，记过红球后可按住红球展开彩边，
 * 滑到彩边上松手记分，在别处松手回到红球。
 * 六种彩球是贴在中心按钮边框上的彩边，从正上方起顺时针各占 60°：黄、绿、咖啡、蓝、粉、黑。
 * 彩边只在能选彩球时出现，其余时候隐藏。
 * 坐标以 dp 计，舞台 224×224，中心 (112, 112)，中心按钮 112。
 * 颜色均为 `0xRRGGBB`。
 */
object SnookerDial {
    const val STAGE_SIZE: Double = 224.0
    const val HUB_SIZE: Double = 112.0
    const val CENTER_X: Double = 112.0
    const val CENTER_Y: Double = 112.0
    const val SEGMENT_ANGLE: Double = 60.0

    /** 彩边宽度：平时、按下、展开、滑到。 */
    const val RING_IDLE: Double = 6.0
    const val RING_PRESSED: Double = 13.0
    const val RING_OPEN: Double = 46.0
    const val RING_ACTIVE: Double = 54.0

    val paint: List<Long> = listOf(0, 0xD7263D, 0xF2C230, 0x1E8E4E, 0x8B5A2B, 0x1F6FD1, 0xF49AC1, 0x1A1A1A)

    /** 中心按钮上的绿色略深，保证白字 "+3" 对比度 ≥ 4.5:1。 */
    val hubPaint: List<Long> = listOf(0, 0xD7263D, 0xF2C230, 0x1A7F45, 0x8B5A2B, 0x1F6FD1, 0xF49AC1, 0x1A1A1A)

    /** 黄球、粉球用深色字，其余用白字。 */
    val ink: List<Long> = listOf(0, 0xFFFFFF, 0x231C0B, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0x231C0B, 0xFFFFFF)

    const val BLACK: Long = 0x1A1A1A

    /** 状态行圆点在「任选彩球」阶段的颜色。 */
    const val CHOICE_DOT: Long = 0xE0AE12

    data class Ball(
        val value: Int,
        val key: String,
        val label: String,
        /** 彩边展开：带分值、可点。 */
        val open: Boolean,
        /** 滑选时手指正停在这段彩边上。 */
        val active: Boolean,
        val hidden: Boolean,
        val paint: Long,
        val ink: Long,
        val accessibilityLabel: String,
    ) {
        val disabled: Boolean get() = !open
    }

    /** 轻点中心按钮的结果：记目标球、收起彩边、记彩球没进，或不可点。 */
    enum class HubAction { POT, CLOSE, MISS, NONE }

    data class Hub(
        /** 轻点记分的球值；0 表示中性按钮。 */
        val value: Int,
        val action: HubAction,
        val title: String,
        val sub: String,
        val paint: Long,
        val ink: Long,
        val accessibilityLabel: String,
    ) {
        val neutral: Boolean get() = value == 0
        val disabled: Boolean get() = action == HubAction.NONE
    }

    data class ViewState(
        val status: String,
        /** 状态行圆点颜色；null 表示不显示。 */
        val dot: Long?,
        val tip: String,
        /** 长按中心按钮可展开彩边。 */
        val canOpenColors: Boolean,
        /** 台面还有红球且还没记红球：先记红球才能选彩球。 */
        val needsRed: Boolean,
        /** 彩边已展开。 */
        val open: Boolean,
        val hub: Hub,
        val balls: List<Ball>,
        /** 拨盘背后的光晕颜色；null 表示无光晕（中心按钮为中性色时）。 */
        val glow: Long?,
    )

    /** 彩边展开时分值文字的中心点。 */
    fun ballCenter(value: Int): Pair<Double, Double> {
        val angle = (value - 2 + 0.5) * SEGMENT_ANGLE * PI / 180.0
        val radius = HUB_SIZE / 2 + RING_OPEN / 2
        return Pair(CENTER_X + radius * sin(angle), CENTER_Y - radius * cos(angle))
    }

    fun ringThickness(open: Boolean, active: Boolean, pressed: Boolean, hidden: Boolean = false): Double = when {
        hidden -> 0.0
        active -> RING_ACTIVE
        open -> RING_OPEN
        pressed -> RING_PRESSED
        else -> RING_IDLE
    }

    /** 手指离中心按钮圆心的距离（舞台坐标）。 */
    fun distanceFromCenter(x: Double, y: Double): Double = hypot(x - CENTER_X, y - CENTER_Y)

    data class BreakBall(val key: String, val count: Int, val paint: Long, val ink: Long)

    /** 单杆的彩球展示：红球阶段一行、清彩一行，没有入袋的行不出现。 */
    fun breakRows(balls: List<SnookerBreakBall>): List<List<BreakBall>> = listOf(false, true)
        .map { clearance ->
            balls.filter { it.clearance == clearance && it.count > 0 && it.value in 1..7 }
                .map { ball ->
                    BreakBall(
                        key = "${if (clearance) "clearance" else "reds"}-${ball.value}",
                        count = ball.count,
                        paint = paint[ball.value],
                        ink = ink[ball.value],
                    )
                }
        }
        .filter { it.isNotEmpty() }

    /** 犯规扇面：以犯规按钮为圆心向左展开半圈，从上到下各占 45°，依次是 4、5、6、7 分。 */
    val FOUL_PENALTIES = listOf(4, 5, 6, 7)
    const val FOUL_SEGMENT_ANGLE = 45.0
    const val FOUL_BUTTON_SIZE = 52.0

    /** 两侧圆按钮与中心按钮底部对齐，圆心低于舞台中心的距离。 */
    const val SIDE_BUTTON_OFFSET = (HUB_SIZE - FOUL_BUTTON_SIZE) / 2
    const val FOUL_OPEN_RADIUS = 86.0
    const val FOUL_ACTIVE_RADIUS = 95.0

    /** 滑选罚分：坐标以犯规按钮圆心为原点。在按钮上、按钮右侧、离得太远或低于最低罚分时返回 0。 */
    fun pickFoulPenalty(dx: Double, dy: Double, minimum: Int = 4): Int {
        val distance = hypot(dx, dy)
        if (distance <= FOUL_BUTTON_SIZE / 2 || distance > PICK_MAX_DISTANCE) return 0
        val angle = Math.toDegrees(atan2(-dx, -dy))
        if (angle < 0) return 0
        val value = FOUL_PENALTIES[minOf(3, (angle / FOUL_SEGMENT_ANGLE).toInt())]
        return if (value >= minimum) value else 0
    }

    /** 罚分文字中心点，相对犯规按钮圆心。 */
    fun foulLabelOffset(value: Int): Pair<Double, Double> {
        val angle = Math.toRadians((value - 4 + 0.5) * FOUL_SEGMENT_ANGLE)
        val radius = (FOUL_BUTTON_SIZE / 2 + FOUL_OPEN_RADIUS) / 2 + 3
        return -radius * sin(angle) to -radius * cos(angle)
    }

    /** 滑选时手指越过中心按钮边缘即选中，滑过头也算，太远视为取消。 */
    private const val PICK_MAX_DISTANCE = 170.0

    /** 滑选：手指位置（舞台坐标）对应的彩球分值，在中心按钮上或离得太远时返回 0。 */
    fun pickBall(x: Double, y: Double): Int {
        val distance = distanceFromCenter(x, y)
        if (distance <= HUB_SIZE / 2 || distance > PICK_MAX_DISTANCE) return 0
        val angle = (atan2(x - CENTER_X, CENTER_Y - y) * 180.0 / PI + 360.0) % 360.0
        return (angle / SEGMENT_ANGLE).toInt() + 2
    }

    /**
     * @param strikerLabel 得分方文案（对手 / 选手1 / 选手2）。
     * @param oneWay 选手视角，只给对手记分，不要求逐杆记录。
     * @param waiting 选手视角，等对手记完最后一颗红球后的彩球，中心按钮不可点。
     * @param colorsOpen 选手视角下是否正按住红球展开彩边。
     * @param activeBall 滑选时手指所在的彩球分值，0 表示不在彩边上。
     */
    fun view(
        state: SnookerV2State,
        strikerLabel: String,
        oneWay: Boolean = false,
        waiting: Boolean = false,
        colorsOpen: Boolean = false,
        activeBall: Int = 0,
    ): ViewState {
        val options = SnookerV2.potOptions(state)
        // 选手视角下，台面还有红球时中心按钮始终是红球，不论上一杆记了什么。
        val redStaysOn = oneWay && options.isNotEmpty() && state.redsRemaining > 0 &&
            state.ballOn in listOf("red", "color_choice")
        val needsRed = redStaysOn && state.ballOn == "red"
        val colourChoice = if (redStaysOn) colorsOpen && !needsRed else state.ballOn == "color_choice" && options.isNotEmpty()
        val sliding = redStaysOn && colourChoice
        val target = when {
            waiting -> 0
            sliding -> activeBall
            colourChoice -> 0
            redStaysOn -> 1
            options.size == 1 -> options[0].value
            else -> 0
        }
        val ended = options.isEmpty()
        val canOpenColors = redStaysOn && !needsRed && !colourChoice
        val who = strikerLabel.ifEmpty { "击球方" }

        val balls = SnookerV2.balls.drop(1).map { ball ->
            Ball(
                value = ball.value,
                key = ball.key,
                label = ball.label,
                open = colourChoice,
                active = sliding && ball.value == activeBall,
                hidden = !colourChoice && !canOpenColors,
                paint = paint[ball.value],
                ink = ink[ball.value],
                accessibilityLabel = "${ball.label}入袋，${who}加 ${ball.value.toString()} 分",
            )
        }

        val targetBall = SnookerV2.balls.firstOrNull { it.value == target }
        val hub = if (target != 0 && targetBall != null) {
            Hub(
                value = target,
                action = HubAction.POT,
                title = targetBall.label,
                sub = "+${target.toString()}",
                paint = hubPaint[target],
                ink = ink[target],
                accessibilityLabel = "${targetBall.label}入袋，${who}加 ${target.toString()} 分",
            )
        } else if (oneWay && colourChoice) {
            // 展开后的中心按钮：按住滑选时表示松手取消；最后一颗红球之后表示彩球没进。
            Hub(
                value = 0,
                action = if (redStaysOn) HubAction.CLOSE else HubAction.MISS,
                title = if (redStaysOn) "取消" else "没进",
                sub = "",
                paint = 0,
                ink = 0,
                accessibilityLabel = if (redStaysOn) "收起彩边" else "彩球没进",
            )
        } else {
            val title = when {
                waiting -> "等待中"
                colourChoice -> "任选彩球"
                state.phase == "ended" || state.status == 2 -> "本局结束"
                else -> "等待同步"
            }
            Hub(
                value = 0,
                action = HubAction.NONE,
                title = title,
                sub = "",
                paint = 0,
                ink = 0,
                accessibilityLabel = if (colourChoice) "红球后任选彩球，轻点外圈彩边记分" else title,
            )
        }

        val tip = when {
            waiting -> "等对手记完彩球"
            sliding -> "滑到彩边上松手记分"
            redStaysOn && !needsRed -> "轻点红球 +1，按住滑选彩球"
            target == 1 -> "轻点红球 +1"
            colourChoice -> "轻点进袋的彩球"
            target != 0 -> "轻点记分"
            else -> ""
        }

        return ViewState(
            // 选手两端界面相同，点按一律给对方加分，不标轮到谁。
            status = if (ended) hub.title else if (oneWay) "" else "${who}击球",
            dot = when {
                ended || oneWay -> null
                colourChoice && target == 0 -> CHOICE_DOT
                else -> paint[target]
            },
            tip = tip,
            canOpenColors = canOpenColors,
            needsRed = needsRed,
            open = colourChoice,
            hub = hub,
            balls = balls,
            glow = if (target != 0) hubPaint[target] else null,
        )
    }
}
