package cn.dianzaozao.zhuifen.features.match.rules

/**
 * 逐条对应小程序 `utils/match-replay-entry.js` 与 iOS `MatchReplayEntry.swift`。
 * 「单场复盘」只对已完成对局的选手展示；资格最终由服务端判断。
 */
object MatchReplayEntry {
    private val PLAYER_ROLES: Set<String> = setOf("player1", "player2")

    fun replayDestination(matchId: Long): MatchDestination =
        MatchDestination.Replay(matchId = matchId)

    /**
     * 本人对局详情带 `viewer_role`；战绩列表进入的公开详情没有 `viewer_role`，
     * 只有当视角用户就是当前登录用户时才算本人的对局。
     */
    fun canOpenMatchReplay(
        status: Int = 0,
        viewerRole: String = "",
        source: String = "",
        perspectiveUserId: Long = 0L,
        currentUserId: Long = 0L,
    ): Boolean {
        if (status != 2) return false
        if (PLAYER_ROLES.contains(viewerRole)) return true
        if (viewerRole == "referee") return false
        return source == "history" && perspectiveUserId > 0L && perspectiveUserId == currentUserId
    }
}
