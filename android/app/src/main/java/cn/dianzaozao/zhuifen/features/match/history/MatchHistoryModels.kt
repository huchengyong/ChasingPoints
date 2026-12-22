package cn.dianzaozao.zhuifen.features.match.history

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

/**
 * 参赛对局列表项（窄解码模型，字段与 `backend/chasing_points.api` 的 `MatchListItem` 对齐）。
 */
@Serializable
data class MatchListItem(
    val id: Long,
    val opponentId: Long = 0L,
    val gameType: Int = 0,
    val gameTypeName: String = "",
    val opponentName: String = "",
    val opponentAvatar: String = "",
    val myScore: Int = 0,
    val opponentScore: Int = 0,
    val result: Int = 0,
    val matchTime: String = "",
)

/**
 * 执裁历史列表项（字段与 `backend/chasing_points.api` 的 `RefereeHistoryItem` 对齐）。
 */
@Serializable
data class RefereeHistoryItem(
    val id: Long,
    val player1Id: Long = 0L,
    val player1Name: String = "",
    val player1Avatar: String = "",
    val player2Id: Long = 0L,
    val player2Name: String = "",
    val player2Avatar: String = "",
    val player1Score: Int = 0,
    val player2Score: Int = 0,
    val gameType: Int = 0,
    val gameTypeName: String = "",
    val status: Int = 0,
    val statusText: String = "",
    val endTime: String? = null,
    val refereeDurationSeconds: Long = 0L,
)

/**
 * `GET /api/match/current` 的窄解码结果，仅用于执裁记录页的「继续执裁」入口。
 */
@Serializable
data class RefereeOngoingMatch(
    val id: Long,
    val viewerRole: String? = null,
    val gameType: Int = 0,
    val player1Id: Long = 0L,
    val player1Name: String = "",
    val player1Avatar: String = "",
    val player2Id: Long = 0L,
    val player2Name: String = "",
    val player2Avatar: String = "",
    val myScore: Int = 0,
    val opponentScore: Int = 0,
) {
    val isRefereeView: Boolean
        get() = viewerRole == "referee"
}

/**
 * 执裁记录页顶部的「继续执裁」卡片数据；只采纳裁判视角。
 */
data class OngoingRefereeMatch(
    val matchId: Long,
    val player1Id: Long,
    val player1Name: String,
    val player1Avatar: String,
    val player2Id: Long,
    val player2Name: String,
    val player2Avatar: String,
    val player1Score: Int,
    val player2Score: Int,
) {
    companion object {
        fun from(ref: RefereeOngoingMatch?): OngoingRefereeMatch? {
            if (ref == null || !ref.isRefereeView) return null
            // 裁判视角下服务端的 my_score / opponent_score 就是两名选手的比分。
            return OngoingRefereeMatch(
                matchId = ref.id,
                player1Id = ref.player1Id,
                player1Name = ref.player1Name,
                player1Avatar = ref.player1Avatar,
                player2Id = ref.player2Id,
                player2Name = ref.player2Name,
                player2Avatar = ref.player2Avatar,
                player1Score = ref.myScore,
                player2Score = ref.opponentScore,
            )
        }
    }
}

enum class HistorySection {
    PARTICIPANT,
    REFEREE,
}

enum class MatchOutcome(val title: String) {
    WIN("胜利"),
    LOSS("失败"),
    DRAW("平局");

    companion object {
        /** 列表使用服务端 `result`（1 胜、2 负、3 平）；未知值不猜测胜负。 */
        fun fromResult(result: Int): MatchOutcome? = when (result) {
            1 -> WIN
            2 -> LOSS
            3 -> DRAW
            else -> null
        }

        /** 缺少已结算 `result` 时的兜底，按最终比分判定。 */
        fun fromScores(myScore: Int, opponentScore: Int): MatchOutcome = when {
            myScore > opponentScore -> WIN
            myScore < opponentScore -> LOSS
            else -> DRAW
        }
    }
}

object MatchFormatting {
    fun gameTypeName(gameType: Int): String =
        GameTypeCatalog.label(gameType, fallback = "台球")

    /** 九球追分按分计分，其余球种按局计分。 */
    fun scoreUnit(gameType: Int): String =
        if (gameType == 2) "分" else "局"

    fun completionSourceLabel(source: String?): String = when (source) {
        "referee" -> "裁判结算"
        "player_direct" -> "选手直接完成"
        "player_confirmed" -> "双方确认完成"
        "finish_timeout" -> "确认超时自动完成"
        else -> "未知"
    }

    /** 完成方式为空或 `unknown` 时不展示归因，避免把缺失数据说成具体结算方。 */
    fun hasReliableCompletionSource(source: String?): Boolean =
        !source.isNullOrEmpty() && source != "unknown"

    fun duration(seconds: Long?): String? {
        if (seconds == null || seconds <= 0L) return null
        if (seconds < 60L) return "${seconds}秒"
        val minutes = seconds / 60L
        val remainSeconds = seconds % 60L
        if (minutes < 60L) {
            return if (remainSeconds > 0L) {
                "${minutes}分${remainSeconds}秒"
            } else {
                "${minutes}分钟"
            }
        }
        val hours = minutes / 60L
        val remainMinutes = minutes % 60L
        return if (remainMinutes > 0L) {
            "${hours}小时${remainMinutes}分"
        } else {
            "${hours}小时"
        }
    }
}

/**
 * 时间字段形如 `2026-10-09T20:30:00+08:00`；解析失败统一显示「时间待同步」，不显示错误时间。
 */
object MatchTimeFormatting {
    const val UNAVAILABLE_TEXT = "时间待同步"

    fun parse(text: String?, zoneId: ZoneId = AppFormat.currentZoneId): Instant? =
        AppFormat.parseDateTime(text, zoneId)

    /** 本地时区 `HH:mm`；无法解析返回 null。 */
    fun clock(text: String?, zoneId: ZoneId = AppFormat.currentZoneId): String? {
        val instant = parse(text, zoneId) ?: return null
        return AppFormat.clock(instant, zoneId)
    }

    /** 与 UniApp 列表的相对时间规则一致：一个月内用相对时间，之后显示本地日期时间。 */
    fun relative(
        text: String?,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val instant = parse(text, zoneId) ?: return UNAVAILABLE_TEXT
        val seconds = Duration.between(instant, now).seconds
        if (seconds < 60L) return "刚刚"
        val minutes = seconds / 60L
        if (minutes < 60L) return "${minutes}分钟前"
        val hours = minutes / 60L
        if (hours < 24L) return "${hours}小时前"
        val days = hours / 24L
        if (days < 30L) return "${days}天前"
        return absolute(text, zoneId)
    }

    fun absolute(text: String?, zoneId: ZoneId = AppFormat.currentZoneId): String {
        val formatted = AppFormat.shortDateTime(text, zoneId)
        return formatted.ifEmpty { UNAVAILABLE_TEXT }
    }
}
