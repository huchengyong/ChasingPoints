package cn.dianzaozao.zhuifen.features.match.rules

import kotlin.math.max
import kotlin.math.min

/** 归一化后的台球赛制。 */
data class PoolMatchFormatState(
    val format: String,
    val targetWins: Int,
)

/** 逐条对应小程序 `utils/pool-match-format.js` 与 iOS `PoolMatchFormat.swift`：中式八球、美式九球的赛制与结束规则。 */
object PoolMatchFormat {
    const val LEGACY: String = "legacy"
    const val FREE: String = "free"
    const val RACE_TO: String = "race_to"
    const val MAX_ROUNDS: Int = 129
    const val MAX_TARGET_WINS: Int = 65
    val targetOptions: List<Int> = (1..MAX_TARGET_WINS).toList()

    fun isPoolMatchFormatGameType(gameType: Int?): Boolean =
        gameType == 3 || gameType == 4

    fun normalize(payload: PoolMatchFormatInput = PoolMatchFormatInput()): PoolMatchFormatState {
        val rawFormat = payload.matchFormat.orEmpty()
        if (rawFormat == LEGACY) {
            return PoolMatchFormatState(format = LEGACY, targetWins = 0)
        }
        val format = if (rawFormat == RACE_TO) RACE_TO else FREE
        val target = payload.targetWins ?: 0
        return PoolMatchFormatState(
            format = format,
            targetWins = if (format == RACE_TO) clampedTarget(target) else 0,
        )
    }

    fun label(format: String, targetWins: Int = 0): String {
        if (format == LEGACY) return "传统赛制"
        return if (format == RACE_TO) "抢 ${clampedTarget(targetWins).toString()}" else "自由局数"
    }

    fun hint(format: String, targetWins: Int = 0): String {
        if (format == LEGACY) return "按旧版手动结束规则进行"
        if (format != RACE_TO) {
            return "不预设胜局，最多进行${MAX_ROUNDS.toString()}局，允许平局"
        }
        val target = clampedTarget(targetWins)
        return "先达到${target.toString()}胜，最多可能进行${(target * 2 - 1).toString()}局"
    }

    /** 自由局数至少打出一局才能结束。 */
    fun canFinishFreePoolMatch(
        format: String,
        myScore: Int?,
        opponentScore: Int?,
    ): Boolean = format == FREE && (myScore ?: 0) + (opponentScore ?: 0) >= 1

    fun canContinuePoolMatch(
        format: String,
        targetWins: Int? = null,
        myScore: Int?,
        opponentScore: Int?,
    ): Boolean {
        val myWins = myScore ?: 0
        val opponentWins = opponentScore ?: 0
        if (format == FREE) return myWins + opponentWins < MAX_ROUNDS
        if (format == RACE_TO) {
            val target = clampedTarget(targetWins ?: 0)
            return myWins < target && opponentWins < target
        }
        return true
    }

    /**
     * 记下这一胜后整场是否立即结算：达到赛制终点，且不需要对手确认（练习赛，或由裁判记分）。
     * [uiActor] 是赢下这一局的一方：1 左侧、2 右侧。
     */
    fun willPoolWinSettleMatch(
        format: String,
        targetWins: Int,
        myScore: Int,
        opponentScore: Int,
        uiActor: Int,
        matchMode: String,
        viewerRole: String,
    ): Boolean {
        if (matchMode != "practice" && viewerRole != "referee") return false
        return !canContinuePoolMatch(
            format = format,
            targetWins = targetWins,
            myScore = myScore + if (uiActor == 1) 1 else 0,
            opponentScore = opponentScore + if (uiActor == 1) 0 else 1,
        )
    }

    /** 整场认输后左右两侧的最终比分：认输方保留已赢局数，对方直接补到目标局数。 */
    fun concededScore(targetWins: Int, myScore: Int, opponentScore: Int, uiActor: Int): Pair<Int, Int> =
        if (uiActor == 1) myScore to targetWins else targetWins to opponentScore

    /** JS 的 `Math.min(Math.max(Number(value) || 1, 1), 65)`：0 和负数都按 1 处理。 */
    private fun clampedTarget(value: Int): Int =
        min(max(if (value == 0) 1 else value, 1), MAX_TARGET_WINS)
}
