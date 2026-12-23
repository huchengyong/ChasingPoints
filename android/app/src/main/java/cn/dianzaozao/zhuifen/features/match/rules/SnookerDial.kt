package cn.dianzaozao.zhuifen.features.match.rules

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 斯诺克 V2 彩球拨盘的纯展示逻辑，逐条对应小程序 `utils/snooker-dial.js` 与 iOS `SnookerDial.swift`：
 * 中心按钮跟随目标球。裁判逐杆记录，红球后外圈彩球直接展开；
 * 选手单向给对手记分，轻点红球 +1，随时可长按红球展开彩球。
 * 坐标以 dp 计，舞台 300×202，中心 (150, 140)，外圈半径 112，彩球 50，中心按钮 104。
 * 颜色均为 `0xRRGGBB`。
 */
object SnookerDial {
    const val STAGE_WIDTH: Double = 300.0
    const val STAGE_HEIGHT: Double = 202.0
    const val BALL_SIZE: Double = 50.0
    const val HUB_SIZE: Double = 104.0
    const val CENTER_X: Double = 150.0
    const val CENTER_Y: Double = 140.0
    const val RADIUS: Double = 112.0

    val paint: List<Long> = listOf(0, 0xD7263D, 0xF2C230, 0x1E8E4E, 0x8B5A2B, 0x1F6FD1, 0xF49AC1, 0x1A1A1A)

    /** 中心按钮上的绿色略深，保证白字 "+3" 对比度 ≥ 4.5:1。 */
    val hubPaint: List<Long> = listOf(0, 0xD7263D, 0xF2C230, 0x1A7F45, 0x8B5A2B, 0x1F6FD1, 0xF49AC1, 0x1A1A1A)

    /** 黄球、粉球用深色字，其余用白字。 */
    val ink: List<Long> = listOf(0, 0xFFFFFF, 0x231C0B, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0x231C0B, 0xFFFFFF)

    const val BLACK: Long = 0x1A1A1A

    /** 状态行圆点在「任选彩球」阶段的颜色。 */
    const val CHOICE_DOT: Long = 0xE0AE12

    private val ANGLES: List<Double> = listOf(-72.0, -43.2, -14.4, 14.4, 43.2, 72.0)

    data class Ball(
        val value: Int,
        val key: String,
        val label: String,
        /** 彩球展开：全尺寸、带分值、可点。 */
        val open: Boolean,
        val hidden: Boolean,
        val paint: Long,
        val ink: Long,
        /** 球心坐标。 */
        val x: Double,
        val y: Double,
        val accessibilityLabel: String,
    ) {
        val disabled: Boolean get() = !open
    }

    /** 轻点中心按钮的结果：记目标球、收起彩球、记彩球没进，或不可点。 */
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
        /** 长按中心按钮可展开彩球。 */
        val canOpenColors: Boolean,
        val hub: Hub,
        val balls: List<Ball>,
        /** 拨盘背后的光晕颜色；null 表示无光晕（中心按钮为中性色时）。 */
        val glow: Long?,
    )

    fun ballCenter(value: Int): Pair<Double, Double> {
        val angle = ANGLES[value - 2] * PI / 180.0
        return Pair(CENTER_X + RADIUS * sin(angle), CENTER_Y - RADIUS * cos(angle))
    }

    /**
     * @param strikerLabel 得分方文案（对手 / 选手1 / 选手2）。
     * @param oneWay 选手视角，只给对手记分，不要求逐杆记录。
     * @param colorsOpen 选手视角下是否已长按展开彩球。
     */
    fun view(
        state: SnookerV2State,
        strikerLabel: String,
        oneWay: Boolean = false,
        colorsOpen: Boolean = false,
    ): ViewState {
        val options = SnookerV2.potOptions(state)
        // 选手视角下，台面还有红球时中心按钮始终是红球，不论上一杆记了什么。
        val redStaysOn = oneWay && options.isNotEmpty() && state.redsRemaining > 0 &&
            state.ballOn in listOf("red", "color_choice")
        val colourChoice = if (redStaysOn) colorsOpen else state.ballOn == "color_choice" && options.isNotEmpty()
        val target = when {
            colourChoice -> 0
            redStaysOn -> 1
            options.size == 1 -> options[0].value
            else -> 0
        }
        val ended = options.isEmpty()
        val who = strikerLabel.ifEmpty { "击球方" }

        val balls = SnookerV2.balls.drop(1).map { ball ->
            val (x, y) = ballCenter(ball.value)
            Ball(
                value = ball.value,
                key = ball.key,
                label = ball.label,
                open = colourChoice,
                hidden = ended,
                paint = paint[ball.value],
                ink = ink[ball.value],
                x = x,
                y = y,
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
            // 展开后的中心按钮：还有红球时收起彩球；最后一颗红球之后表示彩球没进。
            Hub(
                value = 0,
                action = if (redStaysOn) HubAction.CLOSE else HubAction.MISS,
                title = if (redStaysOn) "收起" else "没进",
                sub = "",
                paint = 0,
                ink = 0,
                accessibilityLabel = if (redStaysOn) "收起彩球" else "${who}彩球没进，换我打",
            )
        } else {
            val title = when {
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
                accessibilityLabel = if (colourChoice) "红球后任选彩球，轻点外圈彩球记分" else title,
            )
        }

        val tip = when {
            redStaysOn && !colourChoice -> "轻点红球 +1，长按选彩球"
            target == 1 -> "轻点红球 +1"
            colourChoice -> "轻点进袋的彩球"
            target != 0 -> "轻点记分"
            else -> ""
        }

        return ViewState(
            status = if (ended) hub.title else if (oneWay) "给${who}记分" else "${who}击球",
            dot = when {
                ended -> null
                colourChoice -> CHOICE_DOT
                else -> paint[target]
            },
            tip = tip,
            canOpenColors = redStaysOn && !colourChoice,
            hub = hub,
            balls = balls,
            glow = if (target != 0) hubPaint[target] else null,
        )
    }
}
