package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.ScanRematch

/**
 * 对应小程序 `utils/match-core-flow.js` 与 iOS `MatchCoreFlow.swift` 的 `buildRematchContext`。
 * 原生端只保留扫码流程实际使用的字段：对手由扫码结果带出，昵称与头像不从旧对局猜测。
 */
object MatchCoreFlow {
    fun rematch(report: MatchReport): ScanRematch? {
        val opponentId = report.opponentId ?: report.player2Id ?: 0L
        if (opponentId <= 0L) return null
        return ScanRematch(
            opponentId = opponentId,
            gameType = report.gameType,
            matchMode = if (report.matchMode == "ranked") "ranked" else "practice",
            visibility = visibility(report.visibility),
        )
    }

    private fun visibility(value: String?): String? {
        if (value.isNullOrEmpty()) return null
        return if (value == "public") "public" else "private"
    }
}
