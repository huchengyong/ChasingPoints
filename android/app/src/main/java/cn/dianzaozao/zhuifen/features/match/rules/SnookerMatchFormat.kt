package cn.dianzaozao.zhuifen.features.match.rules

import kotlin.math.max
import kotlin.math.min

/** 归一化后的斯诺克赛制。 */
data class SnookerMatchFormatState(
    val format: String,
    val targetWins: Int,
)

/** 逐条对应小程序 `utils/snooker-match-format.js` 与 iOS `SnookerMatchFormat.swift`。 */
object SnookerMatchFormat {
    const val FREE: String = "free"
    const val RACE_TO: String = "race_to"
    const val MAX_FRAMES: Int = 49
    const val MAX_TARGET_WINS: Int = 25
    val targetOptions: List<Int> = (1..MAX_TARGET_WINS).toList()

    fun normalize(payload: SnookerMatchFormatInput = SnookerMatchFormatInput()): SnookerMatchFormatState {
        val format = if (payload.snookerFormat == RACE_TO) RACE_TO else FREE
        val target = payload.snookerTargetWins ?: 0
        return SnookerMatchFormatState(
            format = format,
            targetWins = if (format == RACE_TO) clampedTarget(target) else 0,
        )
    }

    fun label(format: String, targetWins: Int = 0): String =
        if (format == RACE_TO) "抢${clampedTarget(targetWins).toString()}局制" else "自由局数"

    fun hint(format: String, targetWins: Int = 0): String {
        if (format != RACE_TO) {
            return "不预设胜局，最多进行${MAX_FRAMES.toString()}局"
        }
        val target = clampedTarget(targetWins)
        return "先达到${target.toString()}胜，最多可能进行${(target * 2 - 1).toString()}局"
    }

    /** 自由局数必须打完当前局才能结束整场。 */
    fun canFinishFreeSnookerMatch(
        format: String,
        currentFrameStarted: Boolean = false,
        myScore: Int?,
        opponentScore: Int?,
    ): Boolean = format == FREE && !currentFrameStarted && (myScore ?: 0) + (opponentScore ?: 0) >= 1

    fun canStartNextSnookerFrame(
        format: String,
        targetWins: Int? = null,
        myScore: Int?,
        opponentScore: Int?,
    ): Boolean {
        val myWins = myScore ?: 0
        val opponentWins = opponentScore ?: 0
        if (format == FREE) return myWins + opponentWins < MAX_FRAMES
        val target = clampedTarget(targetWins ?: 0)
        return myWins < target && opponentWins < target
    }

    /** JS 的 `Math.min(Math.max(Number(value) || 1, 1), 25)`：0 和负数都按 1 处理。 */
    private fun clampedTarget(value: Int): Int =
        min(max(if (value == 0) 1 else value, 1), MAX_TARGET_WINS)
}
