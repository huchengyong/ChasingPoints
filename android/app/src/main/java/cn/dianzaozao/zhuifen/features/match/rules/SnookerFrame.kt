package cn.dianzaozao.zhuifen.features.match.rules

/** 下一局 / 结束整场前的判定结果；action 取值与小程序实际执行的动作名一致。 */
data class SnookerFrameAction(
    val action: String,
    val winner: Int? = null,
    val message: String? = null,
)

data class SnookerFrameSettleInput(
    val currentFrameStarted: Boolean = false,
    val myFrameScore: Int? = null,
    val opponentFrameScore: Int? = null,
    val continueOnZeroTie: Boolean = false,
)

/** 逐条对应小程序 `utils/snooker-frame.js` 与 iOS `SnookerFrame.swift`。 */
object SnookerFrame {
    fun nextFrameAction(input: SnookerFrameSettleInput = SnookerFrameSettleInput()): SnookerFrameAction =
        settle(
            input = input,
            continueOnZeroTie = input.continueOnZeroTie,
            successAction = "start_next_round",
            blockedMessage = "当前局比分相同，无法自动判定胜负，请继续记分或结束本场对局",
        )

    fun finishMatchAction(input: SnookerFrameSettleInput = SnookerFrameSettleInput()): SnookerFrameAction =
        settle(
            input = input,
            continueOnZeroTie = true,
            successAction = "finish_match",
            blockedMessage = "当前局比分相同，无法自动判定胜负，请继续记分后再结束本场对局",
        )

    private fun settle(
        input: SnookerFrameSettleInput,
        continueOnZeroTie: Boolean,
        successAction: String,
        blockedMessage: String,
    ): SnookerFrameAction {
        if (!input.currentFrameStarted) {
            return SnookerFrameAction(action = successAction, winner = null, message = null)
        }

        val myScore = input.myFrameScore ?: 0
        val opponentScore = input.opponentFrameScore ?: 0

        if (myScore == opponentScore) {
            // 0 : 0 视为当前局还没开始记分，结束整场时允许直接结束。
            if (continueOnZeroTie && myScore == 0) {
                return SnookerFrameAction(action = successAction, winner = null, message = null)
            }
            return SnookerFrameAction(action = "blocked", winner = null, message = blockedMessage)
        }

        return SnookerFrameAction(
            action = "settle_and_$successAction",
            winner = if (myScore > opponentScore) 1 else 2,
            message = null,
        )
    }
}
