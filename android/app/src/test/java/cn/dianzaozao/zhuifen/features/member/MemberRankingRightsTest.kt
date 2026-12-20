package cn.dianzaozao.zhuifen.features.member

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemberRankingRightsTest {
    @Test
    fun achievementRecordsKeepOnlyPositiveSpecialAchievementsInOrder() {
        val records = MemberRankingRights.achievementRecords(
            mapOf(
                "break_clear" to 1,
                "break_100" to 2,
                "golden_break" to 0,
            ),
        )

        assertEquals(listOf("炸清" to 1, "单杆100+" to 2), records.map { it.label to it.count })
    }

    @Test
    fun v2SummaryExplainsMatchWithoutMemberWording() {
        val recorded = MemberRankingRights.summary(
            MatchRankingRightsInput(
                rankRulesVersion = 2,
                achievements = mapOf("break_clear" to 1),
                myRankDetails = listOf(RankingRightsDetail("胜负结算（赛前胜率 36%）", 57)),
            ),
        )
        assertEquals("高光不计分", recorded.badgeText)
        assertFalse(recorded.countedInRanking)
        assertTrue(recorded.description.contains("炸清x1"))
        assertTrue(recorded.description.contains("排位分只看胜负与对手实力"))
        assertFalse(recorded.description.contains("VIP"))

        val plain = MemberRankingRights.summary(
            MatchRankingRightsInput(rankRulesVersion = 2, achievements = emptyMap()),
        )
        assertEquals("只看胜负", plain.badgeText)
        assertTrue(plain.description.contains("会员与普通用户规则相同"))
    }

    @Test
    fun practiceMatchIsNotCountedInRanking() {
        val recorded = MemberRankingRights.summary(
            MatchRankingRightsInput(
                matchMode = "practice",
                achievements = mapOf("break_clear" to 1),
            ),
        )
        assertEquals("练习赛", recorded.badgeText)
        assertEquals("练习赛不计入排位", recorded.title)
        assertEquals("slate", recorded.tone)
        assertFalse(recorded.countedInRanking)
        assertEquals("炸清x1", recorded.recordedAchievementsText)
        assertEquals("本场记录了 炸清x1，高光会保留在战报和成就里。", recorded.description)

        val plain = MemberRankingRights.summary(MatchRankingRightsInput(matchMode = "practice"))
        assertEquals("", plain.recordedAchievementsText)
        assertEquals("练习赛的胜负和战绩不影响排位分。", plain.description)
    }

    @Test
    fun legacyRankedMatchHandlesCountedCappedRecordedOnlyAndEmpty() {
        val counted = MemberRankingRights.summary(
            MatchRankingRightsInput(
                achievements = mapOf("break_clear" to 1),
                myRankDetails = listOf(
                    RankingRightsDetail("基础分", 10),
                    RankingRightsDetail("VIP特殊战绩分（炸清）", 6),
                ),
            ),
        )
        assertTrue(counted.countedInRanking)
        assertFalse(counted.capped)
        assertEquals("高光已计入排位", counted.badgeText)
        assertEquals("emerald", counted.tone)

        val capped = MemberRankingRights.summary(
            MatchRankingRightsInput(
                achievements = mapOf("break_clear" to 2),
                myRankDetails = listOf(
                    RankingRightsDetail("VIP特殊战绩分", 12),
                    RankingRightsDetail("每日封顶扣减", -5),
                ),
            ),
        )
        assertTrue(capped.capped)
        assertEquals("gold", capped.tone)
        assertTrue(capped.badgeText.contains("触发封顶"))
        assertTrue(capped.description.contains("5 分受到VIP特殊战绩单日上限影响"))

        val recordedOnly = MemberRankingRights.summary(
            MatchRankingRightsInput(
                achievements = mapOf("break_clear" to 1),
                myRankDetails = listOf(RankingRightsDetail("基础分", 10)),
            ),
        )
        assertEquals("高光仅记录", recordedOnly.badgeText)
        assertEquals("blue", recordedOnly.tone)
        assertFalse(recordedOnly.countedInRanking)

        val empty = MemberRankingRights.summary(MatchRankingRightsInput(achievements = emptyMap()))
        assertEquals("无高光排位分", empty.badgeText)
        assertEquals("本场排位只按基础分结算。", empty.description)
    }
}
