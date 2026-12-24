package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.features.vitalitychase.MatchChasePointsInfo

/** 局记录换边后的展示行；`resultText` 用「胜 / 负」表示视角方输赢。 */
data class MatchRoundRecordView(
    val roundNumber: Int,
    val player1Score: Int,
    val player2Score: Int,
    val winner: Int,
    val winType: String,
    val winTypeLabel: String,
    val result: String,
    val resultText: String,
)

data class MatchDetailSide(
    val name: String,
    val avatar: String,
    val vipLevel: Int,
    val rankLevel: Int,
)

/** 详情页比分与对局信息；`player1/2` 是该页面的固定左右视角。 */
data class MatchDetailMatch(
    val player1Score: Int,
    val player2Score: Int,
    val gameType: Int,
    val status: Int,
    val durationSeconds: Long,
    val currentRound: Int,
    val totalRounds: Int,
    val viewerRole: String,
    val refereeBound: Boolean,
    val refereeUserId: Long,
    val refereeName: String,
    val refereeAvatar: String,
    val refereeJoinedAt: String,
    val refereeDurationSeconds: Long,
    val completedByUserId: Long,
    val completionSource: String,
    /** 「再约一场」预填：参与者详情带对手与比赛类型，观战 / 公开详情缺省为空。 */
    val opponentId: Long,
    val opponentName: String,
    val opponentAvatar: String,
    val matchMode: String,
    val isPlayer1: Boolean,
    val vitalityChange: Int?,
    val vitalityReason: String?,
    val chasePoints: MatchChasePointsInfo?,
)

data class MatchDetailViewData(
    val matchData: MatchDetailMatch,
    val player1Info: MatchDetailSide,
    val player2Info: MatchDetailSide,
    val player1UserId: Long,
    val player2UserId: Long,
    val roundRecords: List<MatchRoundRecordView>,
    val roundRecordsSwapped: Boolean,
    val roundRecordsNeutral: Boolean,
    val scoreBreakdown: ChasingScoreView?,
)

/** 逐条对应小程序 `utils/match-detail.js` 与 iOS `MatchDetailRules.swift`。 */
object MatchDetailRules {
    /** 只标注四个九球胜法，以及中八 / 美九由整场认输补记的最后一局；普胜、斯诺克取值和缺失都留空。 */
    private val ROUND_WIN_TYPES: Map<String, String> = mapOf(
        "break_clear" to (MemberReplayView.winTypeLabels["break_clear"] ?: ""),
        "continue_clear" to (MemberReplayView.winTypeLabels["continue_clear"] ?: ""),
        "small_gold" to (MemberReplayView.winTypeLabels["small_gold"] ?: ""),
        "big_gold" to (MemberReplayView.winTypeLabels["big_gold"] ?: ""),
    )

    fun shouldUsePublicMatchDetail(mode: String = "", source: String = ""): Boolean =
        mode == "spectate" || source == "history"

    fun shouldShowSpectateBadge(mode: String = ""): Boolean =
        mode == "spectate"

    /**
     * 「再约一场」：仅已完成对局、本人是选手且对手是平台用户；裁判与旁观不显示。
     * 扫码对局同样可用，所以不看来源，只看详情里的参与者身份。
     */
    fun rematchTarget(data: MatchDetailViewData): ChallengeComposeTarget? {
        val match = data.matchData
        if (match.status != 2 || match.viewerRole == "referee") return null
        val isParticipant = match.isPlayer1 || match.viewerRole == "player1" || match.viewerRole == "player2"
        if (!isParticipant || match.opponentId <= 0L) return null
        return ChallengeComposeTarget(
            userId = match.opponentId,
            nickname = match.opponentName,
            avatar = match.opponentAvatar,
            gameType = match.gameType,
            matchMode = if (match.matchMode == "practice") "practice" else "ranked",
        )
    }

    /** 本场用杆：只有已完成对局的选手有，观战与裁判视角不请求。 */
    fun shouldShowMatchGear(data: MatchDetailViewData, isSpectate: Boolean): Boolean =
        GearMatchRules.shouldShowMatchGear(
            status = data.matchData.status,
            viewerRole = data.matchData.viewerRole,
            isPlayer1 = data.matchData.isPlayer1,
            isSpectate = isSpectate,
        )

    fun normalizeRoundRecords(
        rounds: List<MatchRoundRecord>,
        shouldSwapPerspective: Boolean = false,
        gameType: Int = 0,
    ): List<MatchRoundRecordView> = rounds.map { round ->
        val winner = round.winner ?: 0
        val perspectiveWinner = if (shouldSwapPerspective && winner > 0) {
            if (winner == 1) 2 else 1
        } else {
            winner
        }
        val winType = round.winType.orEmpty()
        MatchRoundRecordView(
            roundNumber = round.roundNumber ?: 0,
            player1Score = if (shouldSwapPerspective) (round.player2Score ?: 0) else (round.player1Score ?: 0),
            player2Score = if (shouldSwapPerspective) (round.player1Score ?: 0) else (round.player2Score ?: 0),
            winner = perspectiveWinner,
            winType = winType,
            winTypeLabel = if (winType == "match_concession" && PoolMatchFormat.isPoolMatchFormatGameType(gameType)) {
                "整场认输"
            } else {
                ROUND_WIN_TYPES[winType].orEmpty()
            },
            result = if (perspectiveWinner == 1) "win" else "loss",
            resultText = if (perspectiveWinner == 1) "胜" else "负",
        )
    }

    /**
     * 实时推送合并：比分保持选手1 / 选手2 固定视角，展示时仍按 `perspectiveUserId` 换边。
     * `sync` 是整场快照，还能覆盖局记录与裁判信息；普通比分推送只带分数与当前局。
     */
    fun mergePush(
        incoming: LiveMatchSnapshot,
        into: LiveMatchSnapshot,
        isSync: Boolean = false,
    ): LiveMatchSnapshot {
        val nextP1 = incoming.player1Score ?: incoming.myScore ?: into.player1Score
        val nextP2 = incoming.player2Score ?: incoming.opponentScore ?: into.player2Score
        val nextRound = incoming.currentRound ?: into.currentRound
        if (!isSync) {
            return into.copy(
                player1Score = nextP1,
                player2Score = nextP2,
                currentRound = nextRound,
            )
        }
        return into.copy(
            player1Score = nextP1,
            player2Score = nextP2,
            currentRound = nextRound,
            totalRounds = incoming.totalRounds ?: into.totalRounds,
            rounds = incoming.rounds?.takeIf { it.isNotEmpty() } ?: into.rounds,
            refereeBound = incoming.refereeBound ?: into.refereeBound,
            refereeUserId = incoming.refereeUserId ?: into.refereeUserId,
            refereeName = incoming.refereeName ?: into.refereeName,
            refereeAvatar = incoming.refereeAvatar ?: into.refereeAvatar,
            refereeJoinedAt = incoming.refereeJoinedAt ?: into.refereeJoinedAt,
            refereeDurationSeconds = incoming.refereeDurationSeconds ?: into.refereeDurationSeconds,
            completedByUserId = incoming.completedByUserId ?: into.completedByUserId,
            completionSource = incoming.completionSource ?: into.completionSource,
        )
    }

    fun normalize(
        match: LiveMatchSnapshot,
        perspectiveUserId: Long = 0L,
    ): MatchDetailViewData {
        val player1Id = match.player1Id ?: 0L
        val player2Id = match.player2Id ?: 0L
        val shouldSwapPerspective = perspectiveUserId > 0L &&
            player2Id == perspectiveUserId &&
            player1Id != perspectiveUserId
        // 参与者详情已按查看者返回「我 / 对手」并带 is_player1；公开详情靠 perspectiveUserId 判断。
        val isReferee = match.viewerRole == "referee"
        val isOwnMatchPayload = match.isPlayer1 != null && !isReferee
        val isPerspectivePlayer = perspectiveUserId > 0L &&
            (player1Id == perspectiveUserId || player2Id == perspectiveUserId)
        // 未登录、观战者或裁判看固定选手1 / 选手2，不跟随查看者换边。
        val neutralPerspective = isReferee || !(isOwnMatchPayload || isPerspectivePlayer)
        val swapScoreBreakdown = shouldSwapPerspective || (isOwnMatchPayload && match.isPlayer1 == false)
        // 局记录是选手1 / 选手2 固定视角：参与者详情跟随查看者换边，裁判和公开详情保持选手1在左。
        val swapRoundRecords = !isReferee && (shouldSwapPerspective || (isOwnMatchPayload && match.isPlayer1 == false))

        val gameType = match.gameType ?: 3
        val matchData = MatchDetailMatch(
            player1Score = if (shouldSwapPerspective) {
                pickNumber(match.player2Score, match.opponentScore)
            } else {
                pickNumber(match.player1Score, match.myScore)
            },
            player2Score = if (shouldSwapPerspective) {
                pickNumber(match.player1Score, match.myScore)
            } else {
                pickNumber(match.player2Score, match.opponentScore)
            },
            gameType = gameType,
            status = match.status ?: 1,
            durationSeconds = match.durationSeconds ?: 0L,
            currentRound = match.currentRound ?: 1,
            totalRounds = match.totalRounds ?: 0,
            viewerRole = match.viewerRole.orEmpty(),
            refereeBound = match.refereeBound == true,
            refereeUserId = match.refereeUserId ?: 0L,
            refereeName = match.refereeName.orEmpty(),
            refereeAvatar = match.refereeAvatar.orEmpty(),
            refereeJoinedAt = match.refereeJoinedAt.orEmpty(),
            refereeDurationSeconds = match.refereeDurationSeconds ?: 0L,
            completedByUserId = match.completedByUserId ?: 0L,
            completionSource = match.completionSource?.takeIf { it.isNotEmpty() } ?: "unknown",
            opponentId = match.opponentId ?: 0L,
            opponentName = match.opponentName.orEmpty(),
            opponentAvatar = match.opponentAvatar.orEmpty(),
            matchMode = match.matchMode.orEmpty(),
            isPlayer1 = match.isPlayer1 == true,
            vitalityChange = match.vitalityChange,
            vitalityReason = match.vitalityReason,
            chasePoints = match.chasePoints,
        )

        val player1Info = MatchDetailSide(
            name = if (shouldSwapPerspective) {
                firstNonEmpty(match.player2Name, match.opponentName, "选手1")
            } else {
                firstNonEmpty(match.player1Name, match.myName, "选手1")
            },
            avatar = if (shouldSwapPerspective) {
                firstNonEmpty(match.player2Avatar, match.opponentAvatar, "")
            } else {
                firstNonEmpty(match.player1Avatar, match.myAvatar, "")
            },
            vipLevel = if (shouldSwapPerspective) {
                match.player2VipLevel ?: match.opponentVipLevel ?: 0
            } else {
                match.player1VipLevel ?: match.myVipLevel ?: 0
            },
            rankLevel = if (shouldSwapPerspective) {
                match.player2RankLevel ?: match.opponentRankLevel ?: 0
            } else {
                match.player1RankLevel ?: match.myRankLevel ?: 0
            },
        )
        val player2Info = MatchDetailSide(
            name = if (shouldSwapPerspective) {
                firstNonEmpty(match.player1Name, match.myName, "选手2")
            } else {
                firstNonEmpty(match.player2Name, match.opponentName, "选手2")
            },
            avatar = if (shouldSwapPerspective) {
                firstNonEmpty(match.player1Avatar, match.myAvatar, "")
            } else {
                firstNonEmpty(match.player2Avatar, match.opponentAvatar, "")
            },
            vipLevel = if (shouldSwapPerspective) {
                match.player1VipLevel ?: match.myVipLevel ?: 0
            } else {
                match.player2VipLevel ?: match.opponentVipLevel ?: 0
            },
            rankLevel = if (shouldSwapPerspective) {
                match.player1RankLevel ?: match.myRankLevel ?: 0
            } else {
                match.player2RankLevel ?: match.opponentRankLevel ?: 0
            },
        )

        return MatchDetailViewData(
            matchData = matchData,
            player1Info = player1Info,
            player2Info = player2Info,
            player1UserId = if (shouldSwapPerspective) player2Id else player1Id,
            player2UserId = if (shouldSwapPerspective) player1Id else player2Id,
            roundRecords = normalizeRoundRecords(
                rounds = match.rounds.orEmpty(),
                shouldSwapPerspective = swapRoundRecords,
                gameType = gameType,
            ),
            roundRecordsSwapped = swapRoundRecords,
            roundRecordsNeutral = neutralPerspective,
            scoreBreakdown = if (gameType == 2) {
                ChasingScore.resolveView(
                    breakdown = match.scoreBreakdown,
                    swap = swapScoreBreakdown,
                    neutral = neutralPerspective,
                )
            } else {
                null
            },
        )
    }

    private fun firstNonEmpty(vararg values: String?): String {
        for (value in values) {
            if (!value.isNullOrEmpty()) return value
        }
        return ""
    }

    /** 详情接口按角色下发 `player*_score` 或 `my_score / opponent_score`，取第一个有值的。 */
    private fun pickNumber(vararg values: Int?): Int {
        for (value in values) {
            if (value != null) return value
        }
        return 0
    }
}
