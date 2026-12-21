package cn.dianzaozao.zhuifen.features.match.rules

import java.time.Duration
import java.time.Instant
import kotlin.math.max

/** 收到快照时的服务端剩余秒数与本地时刻。 */
data class FinishCountdownAnchor(
    val remaining: Int,
    val receivedAt: Instant,
)

data class FinishConfirmInput(
    val finishState: String = "",
    val secondsLeft: Int = 0,
    val isRequester: Boolean = false,
    val opponentName: String = "",
    val myScore: Int = 0,
    val opponentScore: Int = 0,
    val canWithdrawFinish: Boolean = false,
    val canConfirmFinish: Boolean = false,
    val canDisputeFinish: Boolean = false,
    val viewerRole: String = "",
)

data class FinishConfirmView(
    val visible: Boolean,
    /** `"requester"` / `"responder"` / `"observer"`。 */
    val role: String,
    val finishing: Boolean,
    val secondsLeft: Int,
    val title: String,
    val desc: String,
    val showWithdraw: Boolean,
    val showConfirm: Boolean,
    val showDispute: Boolean,
)

/** 记录发起异步动作时的账号与认证代次，响应返回时据此判断是否仍可回写。 */
data class FinishSession(
    val userId: Long?,
    val authGeneration: Int?,
)

/**
 * 逐条对应小程序 `utils/finish-countdown.js` 与 iOS `FinishCountdown.swift`（排位结束确认 30 秒的展示逻辑）。
 * 倒计时以服务端返回的剩余秒数为起点，按本地经过时间递减，不使用手机时钟的绝对值。
 */
object FinishCountdown {
    /** 与后端 `model.FinishRequestTTL` 保持一致，仅用于文案。 */
    const val CONFIRM_SECONDS: Int = 30

    /** 倒计时归零后等待结束消息的时长，超时则回源读取权威状态。 */
    const val SETTLE_GRACE_MS: Int = 3_000

    fun makeAnchor(remainingSeconds: Int, receivedAt: Instant): FinishCountdownAnchor =
        FinishCountdownAnchor(remaining = max(0, remainingSeconds), receivedAt = receivedAt)

    /** 按本地经过时间计算剩余秒数（最小为 0）；本地时钟回拨不会增加剩余时间。 */
    fun secondsLeft(anchor: FinishCountdownAnchor?, now: Instant): Int {
        if (anchor == null) return 0
        val elapsedMs = max(0L, Duration.between(anchor.receivedAt, now).toMillis())
        return max(0, anchor.remaining - (elapsedMs / 1_000L).toInt())
    }

    fun resolveConfirmView(input: FinishConfirmInput = FinishConfirmInput()): FinishConfirmView {
        val hidden = FinishConfirmView(
            visible = false,
            role = "observer",
            finishing = false,
            secondsLeft = 0,
            title = "",
            desc = "",
            showWithdraw = false,
            showConfirm = false,
            showDispute = false,
        )
        if (input.finishState != "pending_confirmation") return hidden

        val left = max(0, input.secondsLeft)
        val other = input.opponentName.ifEmpty { "对方" }
        val score = "${input.myScore.toString()} : ${input.opponentScore.toString()}"
        val isExplicitObserver = input.viewerRole == "spectator" || input.viewerRole == "referee"
        val role = when {
            isExplicitObserver -> "observer"
            input.isRequester -> "requester"
            input.canConfirmFinish || input.canDisputeFinish -> "responder"
            else -> "observer"
        }
        // 本地倒计时归零，或参赛双方已不再提供任何操作：只等服务端按冻结比分结束。
        // 观赛/裁判视角本身无结束确认按钮，在倒计时归零前展示观赛倒计时提示。
        val finishing = left <= 0 ||
            (!isExplicitObserver && !(input.canWithdrawFinish || input.canConfirmFinish || input.canDisputeFinish))

        if (finishing) {
            return FinishConfirmView(
                visible = true,
                role = role,
                finishing = true,
                secondsLeft = left,
                title = "正在结束…",
                desc = "确认期已满，正在按 $score 结束对局。",
                showWithdraw = false,
                showConfirm = false,
                showDispute = false,
            )
        }

        if (role == "requester") {
            return FinishConfirmView(
                visible = true,
                role = role,
                finishing = false,
                secondsLeft = left,
                title = "等待${other}确认",
                desc = "${CONFIRM_SECONDS.toString()}秒内无人处理，将按 $score 自动结束，之后不能再提出异议。",
                showWithdraw = input.canWithdrawFinish,
                showConfirm = false,
                showDispute = false,
            )
        }

        if (role == "responder") {
            return FinishConfirmView(
                visible = true,
                role = role,
                finishing = false,
                secondsLeft = left,
                title = "${other}申请结束对局",
                desc = "比分 $score。${left.toString()} 秒内未处理，将按此比分自动结束，结束后不能再提出异议。",
                showWithdraw = false,
                showConfirm = input.canConfirmFinish,
                showDispute = input.canDisputeFinish,
            )
        }

        return FinishConfirmView(
            visible = true,
            role = role,
            finishing = false,
            secondsLeft = left,
            title = "选手申请结束对局",
            desc = "${left.toString()} 秒内未处理，将按 $score 自动结束。",
            showWithdraw = false,
            showConfirm = false,
            showDispute = false,
        )
    }

    /** 练习写明无需对方确认；排位写明 30 秒确认、可撤销与超时按当前比分结束。 */
    fun buildSlideNote(
        ranked: Boolean,
        opponentName: String = "",
        myScore: Int = 0,
        opponentScore: Int = 0,
    ): String {
        if (!ranked) return "滑到终点后松手即可结束，无需对方确认。"
        val other = opponentName.ifEmpty { "对方" }
        return "松手后需${other}在${CONFIRM_SECONDS.toString()}秒内确认，期间你可撤销；无人处理则按 ${myScore.toString()} : ${opponentScore.toString()} 自动结束，之后不能再提出异议。"
    }

    /**
     * 排位赛果页的「结束方式」：对方确认时完成人是确认方、发起方是另一名参赛者；超时时完成人是发起方。
     * 练习赛的手动结束与达标结束无法区分，不显示。
     */
    fun resolveMethodText(match: FinishMatchDetailInput?): String {
        if (match == null || match.matchMode != "ranked") return ""
        val source = match.completionSource
        if (source != "player_confirmed" && source != "finish_timeout") return ""
        val player1 = match.player1Id
        val player2 = match.player2Id
        val completedBy = match.completedByUserId ?: 0L
        if (completedBy == 0L || (completedBy != player1 && completedBy != player2)) return ""
        val viewer = if (match.viewerRole == "referee") {
            0L
        } else if (match.isPlayer1) {
            player1
        } else {
            player2
        }
        fun nameOf(userId: Long): String {
            if (viewer != 0L && userId == viewer) return "你"
            val opponentName = if (viewer != 0L) match.opponentName else ""
            return opponentName.ifEmpty { "对方" }
        }
        if (source == "finish_timeout") {
            return "${nameOf(completedBy)}发起 · ${CONFIRM_SECONDS.toString()}秒未处理，自动结束"
        }
        val requester = if (completedBy == player1) player2 else player1
        return "${nameOf(requester)}发起 · ${nameOf(completedBy)}确认"
    }

    fun captureSession(userId: Long?, authGeneration: Int?): FinishSession =
        FinishSession(userId = userId, authGeneration = authGeneration)

    fun isSameSession(session: FinishSession?, userId: Long?, authGeneration: Int?): Boolean {
        if (session == null) return false
        return session.userId == userId && session.authGeneration == authGeneration
    }
}
