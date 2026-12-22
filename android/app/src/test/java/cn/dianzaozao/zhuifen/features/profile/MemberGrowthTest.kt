package cn.dianzaozao.zhuifen.features.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemberGrowthTest {
    private val now = ProfileFixtures.time("2026-04-11T10:00:00+08:00")

    @Test
    fun activeMemberSeesGrowthProgress() {
        val card = MemberGrowthCard.resolve(
            ProfileFixtures.memberStatusModel(
                isActive = true,
                memberExpiresAt = "2026-05-30 10:00:00",
                growthPoints = 78,
                todayGrowthCount = 3,
            ),
            now = now,
        )

        assertEquals("成长中", card.statusText)
        assertEquals(3, card.level)
        assertEquals("Lv3", card.levelLabel)
        assertEquals(78, card.growthPoints)
        assertEquals("成长值 78", card.growthPointsText)
        assertEquals(3, card.todayGrowthCount)
        assertEquals("今日已计入 3/8", card.todayProgressText)
        assertEquals("距 Lv4 还差 42 场", card.nextLevelText)
        assertEquals(4, card.nextLevel)
        assertFalse(card.frozen)
        assertEquals(48, card.progressPercent)
    }

    @Test
    fun expiredMembershipFreezesGrowth() {
        val card = MemberGrowthCard.resolve(
            ProfileFixtures.memberStatusModel(
                isActive = false,
                memberExpiresAt = "2026-03-31 10:00:00",
                growthPoints = 78,
                todayGrowthCount = 1,
            ),
            now = now,
        )

        assertEquals("Lv3", card.levelLabel)
        assertEquals("成长已冻结", card.statusText)
        assertTrue(card.frozen)
        assertTrue(card.description, card.description.contains("续开后恢复"))
        assertEquals("续开后，再完成 42 场可升到 Lv4", card.nextLevelText)
    }

    @Test
    fun unopenedMemberSeesGuidance() {
        val card = MemberGrowthCard.resolve(
            ProfileFixtures.memberStatusModel(memberExpiresAt = null),
            now = now,
        )

        assertEquals("Lv1", card.levelLabel)
        assertEquals("成长值 0", card.growthPointsText)
        assertEquals("今日已计入 0/8", card.todayProgressText)
        assertEquals("开通VIP后，完成真实对局可累计成长", card.nextLevelText)
        assertEquals("", card.description)
        assertFalse(card.frozen)
    }

    @Test
    fun highestLevelHasNoNextLevelAndFullProgress() {
        val card = MemberGrowthCard.resolve(
            ProfileFixtures.memberStatusModel(
                isActive = true,
                memberExpiresAt = "2026-05-30 10:00:00",
                growthPoints = 360,
            ),
            now = now,
        )

        assertEquals("Lv5", card.levelLabel)
        assertNull(card.nextLevel)
        assertEquals(100, card.progressPercent)
        assertEquals("当前已达到最高成长等级", card.nextLevelText)
    }

    @Test
    fun dailyCapAndExplicitRemainingPointsWin() {
        val card = MemberGrowthCard.resolve(
            ProfileFixtures.memberStatusModel(
                isActive = true,
                memberExpiresAt = "2026-05-30 10:00:00",
                growthPoints = 78,
                todayGrowthCount = 9,
                growthDailyCap = 3,
                remainingGrowthPoints = 5,
            ),
            now = now,
        )

        assertEquals(3, card.dailyCap)
        assertEquals("今日已计入不超过每日上限", 3, card.todayGrowthCount)
        assertEquals("今日已计入 3/3", card.todayProgressText)
        assertEquals("距 Lv4 还差 5 场", card.nextLevelText)
    }
}
