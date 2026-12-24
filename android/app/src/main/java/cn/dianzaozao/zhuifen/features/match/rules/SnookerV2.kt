package cn.dianzaozao.zhuifen.features.match.rules

import kotlin.math.max
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

data class SnookerBall(
    val value: Int,
    /** `red` / `yellow` / ... / `black`。 */
    val key: String,
    val label: String,
    val color: String,
) {
    val id: String get() = key
}

/** 服务端权威的斯诺克 V2 局面；字段与 `normalizeSnookerV2State` 的输出一致。 */
data class SnookerV2State(
    val rulesVersion: Int = 0,
    val bestOfFrames: Int = 0,
    val startingActor: Int = 0,
    val phase: String = "",
    val ballOn: String = "",
    val striker: Int = 0,
    val visitNo: Int = 0,
    val currentBreak: Int = 0,
    val breakBalls: List<SnookerBreakBall> = emptyList(),
    val redsRemaining: Int = 0,
    val freeBallAvailable: Boolean = false,
    val cueBallInHand: Boolean = false,
    val missWarningActive: Boolean = false,
    val respottedBlackPending: Boolean = false,
    val pendingConcessionActor: Int = 0,
    val pendingConcessionScope: String = "",
    val frameEndReason: String = "",
    val currentFrameStarted: Boolean = true,
    val status: Int = 1,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class SnookerV2PotPayload(
    val actor: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val outcome: String = "pot",
    val ballOnValue: Int,
    val pottedReds: Int,
    val ballOnPotted: Boolean,
    val freeBallValue: Int,
    val freeBallPotted: Boolean,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class SnookerV2NoScorePayload(
    val actor: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val outcome: String = "no_score",
    val ballOnValue: Int,
    /** 只有大于 0 时才下发。 */
    val freeBallValue: Int? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class SnookerV2FoulPayload(
    val actor: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val outcome: String = "foul",
    val ballOnValue: Int,
    val penalty: Int,
    val redsRemoved: Int,
    val foulResolution: String,
    val freeBallAwarded: Boolean,
    val foulAndMiss: Boolean,
    val missSequenceEligible: Boolean,
    val cueBallInHand: Boolean,
)

/** 逐条对应小程序 `utils/snooker-v2.js` 与 iOS `SnookerV2.swift`。 */
object SnookerV2 {
    val balls: List<SnookerBall> = listOf(
        SnookerBall(value = 1, key = "red", label = "红球", color = "red"),
        SnookerBall(value = 2, key = "yellow", label = "黄球", color = "yellow"),
        SnookerBall(value = 3, key = "green", label = "绿球", color = "green"),
        SnookerBall(value = 4, key = "brown", label = "咖啡球", color = "brown"),
        SnookerBall(value = 5, key = "blue", label = "蓝球", color = "blue"),
        SnookerBall(value = 6, key = "pink", label = "粉球", color = "pink"),
        SnookerBall(value = 7, key = "black", label = "黑球", color = "black"),
    )

    private val BALL_VALUE_BY_KEY: Map<String, Int> = balls.associate { it.key to it.value }

    fun isRulesV2(payload: SnookerV2SnapshotInput): Boolean =
        (payload.snookerRulesVersion ?: 0) == 2

    fun normalizeState(payload: SnookerV2SnapshotInput = SnookerV2SnapshotInput()): SnookerV2State =
        SnookerV2State(
            rulesVersion = payload.snookerRulesVersion ?: 0,
            bestOfFrames = payload.bestOfFrames ?: 0,
            startingActor = payload.startingActor ?: 0,
            phase = payload.snookerPhase.orEmpty(),
            ballOn = payload.snookerBallOn.orEmpty(),
            striker = payload.snookerStriker ?: 0,
            visitNo = payload.snookerVisitNo ?: 0,
            currentBreak = payload.snookerCurrentBreak ?: 0,
            breakBalls = payload.snookerBreakBalls.orEmpty(),
            redsRemaining = max(0, payload.snookerRedsRemaining ?: 0),
            freeBallAvailable = payload.snookerFreeBallAvailable == true,
            cueBallInHand = payload.snookerCueBallInHand == true,
            missWarningActive = payload.snookerMissWarningActive == true,
            respottedBlackPending = payload.snookerRespottedBlackPending == true,
            pendingConcessionActor = payload.snookerPendingConcessionActor ?: 0,
            pendingConcessionScope = payload.snookerPendingConcessionScope.orEmpty(),
            frameEndReason = payload.snookerFrameEndReason.orEmpty(),
            // 服务端只在明确下发 false 时才表示当前局已结束。
            currentFrameStarted = payload.currentFrameStarted != false,
            status = payload.status ?: 1,
        )

    /**
     * 选手单向记分用：把局面推进到轮 [actor] 击球。原击球方没有单独记录的「未进球」由此推断，
     * 与后端 `settleSnookerTurn` 一致，提交后仍以服务端快照为准。
     */
    fun settleTurn(state: SnookerV2State, actor: Int): SnookerV2State {
        if (state.striker !in 1..2 || actor !in 1..2 || state.striker == actor) return state
        val afterColor = state.phase == "color_after_red"
        val redsLeft = state.redsRemaining > 0
        return state.copy(
            phase = if (!afterColor) state.phase else if (redsLeft) "reds" else "colors",
            ballOn = if (!afterColor) state.ballOn else if (redsLeft) "red" else "yellow",
            striker = actor,
            currentBreak = 0,
            breakBalls = emptyList(),
            freeBallAvailable = false,
            cueBallInHand = false,
            missWarningActive = false,
        )
    }

    /**
     * 最后一颗红球后的自选彩球还没有结果，且轮 [actor] 击球。这颗彩球由对手的手机记录，
     * 记完或记「没进」之前，[actor] 自己的手机不能提前跳到黄球，否则误点会让这颗彩球无法补记。
     */
    fun isLastColorPending(state: SnookerV2State, actor: Int): Boolean =
        actor in 1..2 && state.striker == actor && state.phase == "color_after_red" && state.redsRemaining == 0

    fun ballOnValue(state: SnookerV2State, selectedColor: Int = 0): Int {
        if (state.ballOn == "red") return 1
        if (state.ballOn == "color_choice") {
            return if (selectedColor in 2..7) selectedColor else 0
        }
        return BALL_VALUE_BY_KEY[state.ballOn] ?: 0
    }

    fun potOptions(state: SnookerV2State): List<SnookerBall> {
        if (!state.currentFrameStarted || state.status == 2 ||
            state.phase == "ended" || state.phase == "respotted_black_pending"
        ) {
            return emptyList()
        }
        if (state.ballOn == "red") {
            return if (state.redsRemaining > 0) listOf(balls[0]) else emptyList()
        }
        if (state.ballOn == "color_choice") {
            return balls.drop(1)
        }
        val value = ballOnValue(state)
        return if (value != 0) balls.filter { it.value == value } else emptyList()
    }

    /** 自由球只能把任意彩球当作目标球，不能选真正的目标球。 */
    fun freeBallOptions(state: SnookerV2State, ballOnValue: Int = 0): List<SnookerBall> {
        if (!state.freeBallAvailable) return emptyList()
        val target = ballOnValue(state, selectedColor = ballOnValue)
        if (target == 0) return emptyList()
        return balls.drop(1).filter { it.value != target }
    }

    fun phaseLabel(state: SnookerV2State): String = when (state.phase) {
        "reds" -> "红球阶段"
        "color_after_red" -> "红球后的彩球"
        "colors" -> "顺序清彩"
        "respotted_black_pending" -> "等待重置黑球"
        "respotted_black" -> "重置黑球决胜"
        "ended" -> "本局已结束"
        else -> "等待同步局面"
    }

    fun ballOnLabel(state: SnookerV2State): String {
        if (state.ballOn == "color_choice") return "自选彩球"
        return balls.firstOrNull { it.key == state.ballOn }?.label ?: "等待裁判确认"
    }

    fun potPayload(
        state: SnookerV2State = SnookerV2State(),
        actor: Int = 0,
        ballOnValue: Int = 0,
        pottedReds: Int = 0,
        freeBallValue: Int = 0,
        freeBallPotted: Boolean = false,
        ballOnPotted: Boolean = false,
    ): SnookerV2PotPayload = SnookerV2PotPayload(
        actor = actor,
        ballOnValue = ballOnValue(state, selectedColor = ballOnValue),
        pottedReds = max(0, pottedReds),
        ballOnPotted = ballOnPotted,
        freeBallValue = freeBallValue,
        freeBallPotted = freeBallPotted,
    )

    fun noScorePayload(
        state: SnookerV2State = SnookerV2State(),
        actor: Int = 0,
        ballOnValue: Int = 0,
        freeBallValue: Int = 0,
    ): SnookerV2NoScorePayload {
        val resolvedBallOn = if (state.ballOn == "color_choice") {
            ballOnValue
        } else {
            ballOnValue(state)
        }
        return SnookerV2NoScorePayload(
            actor = actor,
            ballOnValue = resolvedBallOn,
            freeBallValue = if (freeBallValue > 0) freeBallValue else null,
        )
    }

    fun foulPayload(
        state: SnookerV2State = SnookerV2State(),
        actor: Int = 0,
        penalty: Int = 4,
        ballOnValue: Int = 0,
        redsRemoved: Int = 0,
        resolution: String = "incoming_plays",
        freeBallAwarded: Boolean = false,
        foulAndMiss: Boolean = false,
        missSequenceEligible: Boolean = false,
        cueBallInHand: Boolean = false,
    ): SnookerV2FoulPayload = SnookerV2FoulPayload(
        actor = actor,
        ballOnValue = ballOnValue(state, selectedColor = ballOnValue),
        penalty = penalty,
        redsRemoved = max(0, redsRemoved),
        foulResolution = resolution,
        freeBallAwarded = resolution == "incoming_plays" && freeBallAwarded,
        foulAndMiss = foulAndMiss,
        missSequenceEligible = resolution == "offender_replays_original" && foulAndMiss && missSequenceEligible,
        cueBallInHand = resolution != "offender_replays_original" && cueBallInHand,
    )

    /** 台面剩余分数，与后端 `SnookerRemainingPoints` 一致。 */
    fun remainingPoints(state: SnookerV2State): Int = when (state.phase) {
        "reds" -> max(0, state.redsRemaining) * 8 + 27 + if (state.freeBallAvailable) 8 else 0
        "color_after_red" -> max(0, state.redsRemaining) * 8 + 34
        "colors" -> {
            val value = ballOnValue(state)
            if (value <= 0) 0 else (value..7).sum() + if (state.freeBallAvailable) value else 0
        }
        "respotted_black_pending", "respotted_black" -> 7
        else -> 0
    }

    /** 落后分数大于台面剩余分数：对方已超分，可以认输本局。 */
    fun isOverScored(state: SnookerV2State, score: Int, opponentScore: Int): Boolean {
        if (!state.currentFrameStarted || state.status == 2 || state.phase == "ended") return false
        return opponentScore - score > remainingPoints(state)
    }

    fun minimumPenalty(state: SnookerV2State, ballOnValue: Int = 0): Int =
        max(4, ballOnValue(state, selectedColor = ballOnValue))
}
