package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/match-referee-view.test.mjs` 与 iOS `MatchRefereeViewRulesTests.swift`。 */
class MatchRefereeViewRulesTest {

    @Test
    fun playerAndRefereeResultModesStayDistinct() {
        assertTrue(MatchRefereeView.resultViewConfig(viewerRole = "player1", status = 2).showH2HActions)
        assertTrue(MatchRefereeView.resultViewConfig(viewerRole = "player2", status = 2).showH2HActions)

        val referee = MatchRefereeView.resultViewConfig(viewerRole = "referee", status = 2)
        assertEquals("执裁详情", referee.pageTitle)
        assertFalse(referee.showH2HActions)
        assertFalse(referee.showRematchButton)
    }

    @Test
    fun personalInsightsOnlyBelongToPlayerViews() {
        assertFalse(MatchRefereeView.resultViewConfig(viewerRole = "referee", status = 2).showPersonalInsights)
        assertFalse(MatchRefereeView.resultViewConfig(viewerRole = "referee", status = 1).showPersonalInsights)
        assertTrue(MatchRefereeView.resultViewConfig(viewerRole = "player1", status = 2).showPersonalInsights)
        assertTrue(MatchRefereeView.resultViewConfig(viewerRole = "player2", status = 2).showPersonalInsights)
    }

    @Test
    fun unknownAttributionNeverClaimsRefereeSettlement() {
        val unknown = MatchRefereeView.identityCard(
            refereeBound = true,
            refereeUserId = 3L,
            completionSource = "unknown",
            status = 2,
        )

        assertFalse(unknown.hasReliableAttribution)
        assertEquals("", unknown.completionLabel)
    }

    @Test
    fun ordinaryRefereeCopyStaysNeutralAndKnownCompletionLabelsStaySafe() {
        val card = MatchRefereeView.identityCard(
            refereeBound = true,
            refereeUserId = 3L,
            refereeName = "裁判丙",
            completionSource = "referee",
            status = 2,
        )

        assertEquals("本场裁判", card.neutralLabel)
        assertEquals("裁判结算", card.completionLabel)
        assertEquals("未知", MatchRefereeView.completionSourceLabel("player_cancelled"))
        assertEquals("确认超时自动完成", MatchRefereeView.completionSourceLabel("finish_timeout"))
    }
}
