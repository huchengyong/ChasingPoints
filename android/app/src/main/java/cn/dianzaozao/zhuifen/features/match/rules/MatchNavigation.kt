package cn.dianzaozao.zhuifen.features.match.rules

/**
 * 小程序页面路径在原生端换成「去哪」的目的地；分支与参数以 JS 实际生成的路径和查询参数为准。
 * 不引用 `AppRoute`，避免与导航表耦合。
 */
sealed interface MatchDestination {
    /** `/subPages/match/matchDetail?match_id=...&mode=spectate` */
    data class Spectate(val matchId: Long) : MatchDestination

    /** `/subPages/match/matchReplay?match_id=...` */
    data class Replay(val matchId: Long) : MatchDestination

    /** `/subPages/user/matchHistory` */
    data object MatchHistory : MatchDestination

    /** `/pages/user/index`（Tab 页） */
    data object UserCenter : MatchDestination
}

/** 赛果页一次性跳转守卫状态。 */
class ResultNavigationGuard(
    var hasNavigatedToResult: Boolean = false,
)

/** 逐条对应小程序 `utils/match-navigation.js` 与 iOS `MatchNavigation.swift`。 */
object MatchNavigation {
    val historyTab: MatchDestination = MatchDestination.UserCenter
    val historyPage: MatchDestination = MatchDestination.MatchHistory

    /** 赛果页只允许跳转一次：第一次消费返回 true 并置位，之后返回 false。 */
    fun consumeResultNavigationGuard(guard: ResultNavigationGuard): Boolean {
        if (guard.hasNavigatedToResult) return false
        guard.hasNavigatedToResult = true
        return true
    }

    /**
     * 对局已结束，或服务端的当前对局已经不是这一场时，进行中页面必须离开。
     * `currentMatchId == null` 表示当前对局暂时未知，此时不离开。
     */
    fun shouldLeavePlayingPage(
        pageMatchId: Long?,
        detailStatus: Int?,
        currentMatchId: Long? = null,
    ): Boolean {
        val normalizedPageMatchId = pageMatchId ?: 0L
        if (normalizedPageMatchId == 0L) return false

        val normalizedDetailStatus = detailStatus ?: 0
        if (normalizedDetailStatus != 0 && normalizedDetailStatus != 1) {
            return true
        }

        if (normalizedDetailStatus == 1) {
            if (currentMatchId == null) return false
            return currentMatchId != normalizedPageMatchId
        }

        return false
    }
}
