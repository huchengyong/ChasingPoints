package cn.dianzaozao.zhuifen.features.match.live

import cn.dianzaozao.zhuifen.app.CurrentMatchInfo
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.features.match.rules.LiveMatchSnapshot
import cn.dianzaozao.zhuifen.features.match.rules.ScoringActionOption
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** 进入实时计分页的三种来源：本人对局（含裁判）用登录态详情，观赛用公开详情。 */
enum class LiveMatchEntry {
    /** 按当前登录状态选择：未登录读公开详情，已登录先读详情，无权限时回退公开详情。 */
    AUTOMATIC,
    PARTICIPANT,
    SPECTATOR,
}

/** 页面需要跳转到的目的地；返回上一页由 `shouldDismiss` 通知视图关闭。 */
sealed interface LiveMatchDestination {
    data class Result(val matchId: Long) : LiveMatchDestination
    data class PublicDetail(val matchId: Long) : LiveMatchDestination
    data object MatchHistory : LiveMatchDestination
}

enum class LiveMatchConfirmKind {
    FINISH_MATCH,
    REQUEST_FINISH,
    CANCEL_UNSCORED_MATCH,
    NEXT_ROUND,
    OFFER_SNOOKER_CONCESSION,
    AWARD_SNOOKER_FRAME,
    BACK,
}

/** 与小程序 `uni.showActionSheet` 对应的单选弹层；选项按下标回传。 */
data class LiveMatchChoice(
    val id: UUID = UUID.randomUUID(),
    val title: String = "",
    val options: List<Option>,
) {
    data class Option(
        val title: String,
    )
}

/** 与小程序 `uni.showModal` 对应的确认弹层。 */
data class LiveMatchConfirm(
    val kind: LiveMatchConfirmKind,
    val title: String,
    val message: String,
    val confirmTitle: String,
    val cancelTitle: String,
) {
    val id: String get() = "$kind-$title-$message"
}

/** 认输后直接进入下一局，只在这段时间内可以撤销；局面一有新变化就不再提供。 */
data class ConcedeUndo(
    val id: UUID = UUID.randomUUID(),
    val revision: Long,
    val isPending: Boolean = false,
) {
    companion object {
        const val DURATION_MS = 5_000L
    }
}

data class LiveMatchPlayerInfo(
    val userId: Long = 0L,
    val nickname: String = "",
    val avatar: String = "",
    val vipLevel: Int = 0,
    val rankLevel: Int = 0,
    val winRate: Int = 0,
    val maxScore: Int = 0,
)

data class LiveMatchRoundWinGroup(
    val actor: Int,
    val label: String,
    val options: List<ScoringActionOption>,
) {
    val id: Int get() = actor
}

data class LiveMatchJiuqiuGroup(
    val actor: Int,
    val label: String,
    val foulScoringLabel: String,
    val options: List<ScoringActionOption>,
) {
    val id: Int get() = actor
}

data class LiveMatchMenuOption(
    val kind: Kind,
    val title: String,
) {
    enum class Kind {
        SETTINGS,
        CONCEDE_MATCH,
        FINISH_MATCH,
        INVITE_REFEREE,
        SNOOKER_FORMAT,
        AWARD_FRAME_PLAYER1,
        AWARD_FRAME_PLAYER2,
        RECORD_CONCESSION,
    }

    /** 认输、判局等会改变比赛走向的菜单项用危险色提示。 */
    val isDestructive: Boolean
        get() = when (kind) {
            Kind.SETTINGS, Kind.INVITE_REFEREE, Kind.SNOOKER_FORMAT -> false
            else -> true
        }

    val id: Kind get() = kind
}

@Serializable
data class LiveMatchDetailResponse(
    val success: Boolean = false,
    val match: LiveMatchSnapshot? = null,
)

/** 各写接口响应的并集；`snapshot` 在失败响应里也可能缺省。 */
@Serializable
data class LiveMatchWriteResponse(
    val accepted: Boolean? = null,
    val success: Boolean? = null,
    val message: String? = null,
    val action: String? = null,
    val clientActionId: String? = null,
    val serverRevision: Long? = null,
    val snapshot: LiveMatchSnapshot? = null,
    val myScore: Int? = null,
    val opponentScore: Int? = null,
    val player1Score: Int? = null,
    val player2Score: Int? = null,
    val currentFrameStarted: Boolean? = null,
    val currentFrameMyScore: Int? = null,
    val currentFrameOpponentScore: Int? = null,
    val roundNo: Int? = null,
    val finishState: String? = null,
    val finishRequestedBy: Long? = null,
    val result: Int? = null,
    /** JSON 中 `snapshot` 是否显式携带了 `"last_action"` 键（用于区分显式 `null` 清空与缺省保留）。 */
    @Transient
    val snapshotHasLastActionKey: Boolean = false,
) {
    companion object {
        fun decodeFromBytes(
            bytes: ByteArray?,
            json: Json = ApiClient.defaultJson(),
        ): LiveMatchWriteResponse? {
            if (bytes == null) return null
            val root = runCatching {
                json.parseToJsonElement(bytes.decodeToString())
            }.getOrNull() as? JsonObject ?: return null
            val target = (root["data"] as? JsonObject) ?: root
            val decoded = runCatching {
                json.decodeFromJsonElement(serializer(), target)
            }.getOrNull() ?: return null
            val hasLastAction = (target["snapshot"] as? JsonObject)?.containsKey("last_action") == true
            return decoded.copy(snapshotHasLastActionKey = hasLastAction)
        }
    }
}

@Serializable
data class LiveRefereeQRCodeResponse(
    val success: Boolean = false,
    val qrcodeData: String? = null,
    val expiresInSeconds: Long? = null,
    val message: String? = null,
)

@Serializable
data class LiveCancelMatchResponse(
    val success: Boolean = false,
    val message: String? = null,
)

/** `GET /api/match/current` 的响应；`CurrentMatchInfo` 含修订号与赛制，供加载时校验当前对局。 */
@Serializable
data class LiveCurrentMatchResponse(
    val success: Boolean = false,
    val match: CurrentMatchInfo? = null,
)

/** 对应小程序 `utils/rank-cache.js` 的 `shouldInvalidateRankAfterSettlement`。 */
object LiveMatchSettlement {
    fun shouldInvalidateRank(
        isParticipant: Boolean,
        matchMode: String,
        status: Int?,
        result: Int?,
        player1Score: Int?,
        player2Score: Int?,
        myScore: Int,
        opponentScore: Int,
    ): Boolean {
        if (!isParticipant || matchMode != "ranked" || status != 2) return false
        if (result != null && result > 0) return result != 3
        val first = player1Score ?: myScore
        val second = player2Score ?: opponentScore
        return first != second
    }
}

/** 模板里与球种、视角相关的文案；与 `playing.vue` 和 iOS `LiveMatchText` 逐字一致。 */
object LiveMatchText {
    fun gameTitle(gameType: Int): String = when (gameType) {
        1 -> "斯诺克"
        2 -> "九球追分"
        3 -> "中式八球"
        4 -> "美式九球"
        else -> "未知"
    }

    fun gameSubtitle(
        gameType: Int,
        isSnookerV2: Boolean,
        isReferee: Boolean,
        isSpectator: Boolean = false,
    ): String {
        if (gameType == 1 && isSnookerV2) {
            return "后端权威维护击球方、目标球与上手"
        }
        if (isSpectator) {
            return if (gameType == 1) "上方为整场 frame，下方同步当前局得分" else "实时同步选手1与选手2比分"
        }
        if (isReferee) {
            return when (gameType) {
                1 -> "上方为整场 frame，下方记录当前局得分"
                2 -> "分别记录选手1与选手2得分"
                3, 4 -> "明确判定双方的本局胜法"
                else -> ""
            }
        }
        return when (gameType) {
            1 -> "上方为整场 frame，下方记录当前局得分"
            2 -> "区分我方得分与对手得分"
            3, 4 -> "明确判定对手的本局胜法"
            else -> ""
        }
    }

    fun roundText(
        gameType: Int,
        currentFrameStarted: Boolean,
        currentRound: Int,
    ): String {
        if (gameType == 1 && !currentFrameStarted) {
            return "待开始第 ${currentRound.toString()} 局"
        }
        return "第 ${currentRound.toString()} 局"
    }

    fun actionPanelDescription(
        canScore: Boolean,
        readonlyHint: String,
        gameType: Int,
        isSnookerV2: Boolean,
        isReferee: Boolean,
        isSpectator: Boolean = false,
    ): String {
        if (!canScore) {
            if (readonlyHint.isNotEmpty()) return readonlyHint
            return if (isSpectator) "比分将随现场实时同步" else "当前由裁判负责记分"
        }
        if (gameType == 1 && isSnookerV2) return "按当前击球方和目标球记录一次真实击球结果"
        if (isReferee) {
            return when (gameType) {
                1 -> "分别选择得分方和犯规方，再记录对应球值"
                2 -> "为选手1或选手2记录得分与犯规"
                3, 4 -> "以下按钮会判给对应选手本局胜"
                else -> "请按选手1 / 选手2 的实际结果记分"
            }
        }
        return when (gameType) {
            1 -> "对手每进一个球，都在下方点击对应的球进行记分"
            2 -> "对手普胜/大小金记到对手，对手犯规记到我方"
            3, 4 -> "以下按钮都会判给对手本局胜"
            else -> "请确认分数归属后再点击"
        }
    }

    fun finishButtonLabel(isFreeNormalFinish: Boolean): String =
        if (isFreeNormalFinish) "结束整场对局" else "结束本场对局"

    fun finishRequestButtonLabel(isFreeNormalFinish: Boolean): String =
        if (isFreeNormalFinish) "结束整场对局" else "发起结束确认"

    /** 与 `matchDetail.vue` 的 `formatDuration` 一致。 */
    fun duration(seconds: Long): String {
        if (seconds <= 0L) return ""
        val totalMinutes = seconds / 60L
        if (totalMinutes < 1L) return "${seconds.toString()}秒"
        if (totalMinutes < 60L) return "${totalMinutes.toString()}分钟"
        val hours = totalMinutes / 60L
        val remainMinutes = totalMinutes % 60L
        if (hours < 24L) {
            return if (remainMinutes > 0L) {
                "${hours.toString()}小时${remainMinutes.toString()}分钟"
            } else {
                "${hours.toString()}小时"
            }
        }
        val days = hours / 24L
        val remainHours = hours % 24L
        return if (remainHours > 0L) {
            "${days.toString()}天${remainHours.toString()}小时"
        } else {
            "${days.toString()}天"
        }
    }
}
