package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.MatchLastAction

/** 进行中页面的视角展示模型；只带结束确认能力时才带末尾六个字段。 */
data class PlayingViewerUi(
    val leftIdentity: String,
    val rightIdentity: String,
    val subtitleSuffix: String,
    val roleLabel: String,
    val showActionPanel: Boolean,
    val showUndoButton: Boolean,
    val showFinishButton: Boolean,
    val readonlyHint: String,
    val showFinishRequestButton: Boolean? = null,
    val showFinishConfirmButton: Boolean? = null,
    val showFinishDisputeButton: Boolean? = null,
    val showFinishWithdrawButton: Boolean? = null,
    val finishState: String? = null,
    val lastAction: MatchLastAction? = null,
)

data class PlayingViewerUiInput(
    val viewerRole: String = "player1",
    val canScore: Boolean = true,
    val canUndo: Boolean = true,
    val canFinish: Boolean = true,
    val refereeName: String = "",
    val canRequestFinish: Boolean? = null,
    val canConfirmFinish: Boolean? = null,
    val canDisputeFinish: Boolean? = null,
    val canWithdrawFinish: Boolean? = null,
    val finishState: String = "none",
    val lastAction: MatchLastAction? = null,
)

/** 逐条对应小程序 `utils/match-role-view.js` 与 iOS `MatchRoleView.swift`。 */
object MatchRoleView {
    fun resolvePlayingViewerUi(input: PlayingViewerUiInput = PlayingViewerUiInput()): PlayingViewerUi {
        val hasFinishCapabilities = input.canRequestFinish == true ||
            input.canConfirmFinish == true ||
            input.canDisputeFinish == true ||
            input.canWithdrawFinish == true ||
            input.finishState != "none" ||
            input.lastAction != null

        fun withFinishCapabilities(base: PlayingViewerUi): PlayingViewerUi {
            if (!hasFinishCapabilities) return base
            val pendingHint = if (input.viewerRole == "spectator") {
                "选手正在确认结束对局"
            } else {
                "等待对手处理结束确认"
            }
            return base.copy(
                readonlyHint = if (input.finishState == "pending_confirmation") pendingHint else base.readonlyHint,
                showFinishRequestButton = input.canRequestFinish ?: false,
                showFinishConfirmButton = input.canConfirmFinish ?: false,
                showFinishDisputeButton = input.canDisputeFinish ?: false,
                showFinishWithdrawButton = input.canWithdrawFinish ?: false,
                finishState = input.finishState,
                lastAction = input.lastAction,
            )
        }

        if (input.viewerRole == "spectator") {
            val trimmedReferee = input.refereeName.trim()
            return withFinishCapabilities(
                PlayingViewerUi(
                    leftIdentity = "选手1",
                    rightIdentity = "选手2",
                    subtitleSuffix = "左选手1右选手2",
                    roleLabel = "观赛视角",
                    showActionPanel = false,
                    showUndoButton = false,
                    showFinishButton = false,
                    readonlyHint = if (trimmedReferee.isEmpty()) {
                        "比分将随现场实时同步"
                    } else {
                        "本场由${trimmedReferee}负责记分"
                    },
                ),
            )
        }

        if (input.viewerRole == "referee") {
            return withFinishCapabilities(
                PlayingViewerUi(
                    leftIdentity = "选手1",
                    rightIdentity = "选手2",
                    subtitleSuffix = "左选手1右选手2",
                    roleLabel = "裁判视角",
                    showActionPanel = input.canScore,
                    showUndoButton = input.canUndo,
                    showFinishButton = input.canFinish,
                    readonlyHint = "",
                ),
            )
        }

        return withFinishCapabilities(
            PlayingViewerUi(
                leftIdentity = "我方",
                rightIdentity = "对手",
                subtitleSuffix = "左我右敌",
                roleLabel = "选手视角",
                showActionPanel = input.canScore,
                showUndoButton = input.canUndo,
                showFinishButton = input.canFinish,
                readonlyHint = if (input.canScore) {
                    ""
                } else {
                    "本场由${input.refereeName.ifEmpty { "裁判" }}负责记分"
                },
            ),
        )
    }

    /**
     * 对应小程序 `utils/match-role-view.js` 与 iOS `MatchRoleView.swift` 的 `canCancelUnscoredMatch`：
     * 九球追分、中式八球与美式九球 0:0 尚未记分且无裁判接管时，仅向发起方开放「取消对局」入口。
     */
    fun canCancelUnscoredMatch(
        viewerRole: String,
        refereeBound: Boolean,
        finishState: String,
        matchStatus: Int?,
        gameType: Int,
        myScore: Int,
        opponentScore: Int,
        canFinish: Boolean,
        canRequestFinish: Boolean,
    ): Boolean {
        if (matchStatus == 2 || matchStatus == 3) return false
        if (viewerRole != "player1" || refereeBound || finishState == "pending_confirmation") return false
        if (gameType !in 2..4 || myScore != 0 || opponentScore != 0) return false
        return !canFinish && !canRequestFinish
    }
}
