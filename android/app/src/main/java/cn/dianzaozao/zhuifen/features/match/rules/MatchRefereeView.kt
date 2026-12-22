package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.features.match.history.MatchFormatting
import java.time.ZoneId

/** 战报 / 详情页的裁判身份卡；未绑定裁判时 `hasReferee == false`。 */
data class RefereeIdentityCard(
    val hasReferee: Boolean = false,
    val refereeUserId: Long = 0L,
    val refereeName: String = "",
    val refereeAvatar: String = "",
    val refereeJoinedAt: String = "",
    val refereeJoinedAtText: String = "",
    val refereeDurationSeconds: Long = 0L,
    val refereeDurationText: String = "",
    val completedByUserId: Long = 0L,
    val completionSource: String = "",
    val completionLabel: String = "",
    val hasReliableAttribution: Boolean = false,
    val neutralLabel: String = "本场裁判",
)

/** 赛果页按查看者角色切换标题、可见模块与底部操作。 */
data class RefereeResultViewConfig(
    val pageTitle: String,
    val showWinLossBanner: Boolean,
    val showRankChange: Boolean,
    val showRematchButton: Boolean,
    val showShareResultButton: Boolean,
    val showH2HActions: Boolean,
    val showRefereeCard: Boolean,
    /** 亮点与数据按选手「我 / 对手」视角生成，裁判没有个人视角。 */
    val showPersonalInsights: Boolean,
    val roleHint: String,
)

/** 逐条对应小程序 `utils/match-referee-view.js` 与 iOS `MatchRefereeView.swift` 里战报与详情页用到的部分。 */
object MatchRefereeView {
    fun completionSourceLabel(source: String?): String =
        MatchFormatting.completionSourceLabel(source)

    fun hasReliableAttribution(source: String?): Boolean =
        MatchFormatting.hasReliableCompletionSource(source)

    fun identityCard(
        refereeBound: Boolean = false,
        refereeUserId: Long = 0L,
        refereeName: String = "",
        refereeAvatar: String = "",
        refereeJoinedAt: String = "",
        refereeDurationSeconds: Long = 0L,
        completedByUserId: Long = 0L,
        completionSource: String = "",
        status: Int = 0,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): RefereeIdentityCard {
        if (!refereeBound || refereeUserId <= 0L) return RefereeIdentityCard()

        val reliable = status == 2 && hasReliableAttribution(completionSource)
        return RefereeIdentityCard(
            hasReferee = true,
            refereeUserId = refereeUserId,
            refereeName = refereeName.ifEmpty { "本场裁判" },
            refereeAvatar = refereeAvatar,
            refereeJoinedAt = refereeJoinedAt,
            refereeJoinedAtText = AppFormat.dateTime(refereeJoinedAt, zoneId = zoneId),
            refereeDurationSeconds = refereeDurationSeconds,
            refereeDurationText = MatchFormatting.duration(refereeDurationSeconds).orEmpty(),
            completedByUserId = completedByUserId,
            completionSource = completionSource,
            completionLabel = if (reliable) completionSourceLabel(completionSource) else "",
            hasReliableAttribution = reliable,
            neutralLabel = "本场裁判",
        )
    }

    fun resultViewConfig(
        viewerRole: String = "player1",
        status: Int = 1,
    ): RefereeResultViewConfig {
        val isReferee = viewerRole == "referee"
        val isCompleted = status == 2

        if (isReferee) {
            return RefereeResultViewConfig(
                pageTitle = if (isCompleted) "执裁详情" else "执裁完成",
                showWinLossBanner = false,
                showRankChange = false,
                showRematchButton = false,
                showShareResultButton = false,
                showH2HActions = false,
                showRefereeCard = true,
                showPersonalInsights = false,
                roleHint = if (isCompleted) "裁判视角，展示双方选手和执裁归因" else "已完赛，可查看执裁详情",
            )
        }

        return RefereeResultViewConfig(
            pageTitle = "战报",
            showWinLossBanner = true,
            showRankChange = true,
            showRematchButton = true,
            showShareResultButton = true,
            showH2HActions = true,
            showRefereeCard = true,
            showPersonalInsights = true,
            roleHint = "",
        )
    }
}
