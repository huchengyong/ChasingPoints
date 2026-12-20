package cn.dianzaozao.zhuifen.features.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteVenueRewardTest {
    @Test
    fun formatDurationUsesWholeMonthsThenDays() {
        assertEquals("1 个月VIP", FavoriteVenueReward.formatDuration(rewardDays = 30))
        assertEquals("2 个月VIP", FavoriteVenueReward.formatDuration(rewardDays = 60))
        assertEquals("31 天VIP", FavoriteVenueReward.formatDuration(rewardDays = 31))
    }

    @Test
    fun claimableOnlyWhenEnabledAndNotGranted() {
        assertTrue(FavoriteVenueReward.isClaimable(ProfileFixtures.favoriteVenueRewardModel()))
        assertFalse(FavoriteVenueReward.isClaimable(ProfileFixtures.favoriteVenueRewardModel(enabled = false)))
        assertFalse(
            FavoriteVenueReward.isClaimable(
                ProfileFixtures.favoriteVenueRewardModel(status = "reward_granted"),
            ),
        )
        assertFalse(FavoriteVenueReward.isClaimable(null))
    }

    @Test
    fun taskCardReturnsEntryCopyForNotStartedUsers() {
        val card = FavoriteVenueReward.taskCard(
            ProfileFixtures.favoriteVenueRewardModel(status = "not_started"),
        )

        assertTrue(card.visible)
        assertEquals("添加常玩球馆，送 1 个月VIP", card.title)
        assertEquals("首次有效添加并审核通过后，VIP会自动到账。", card.description)
        assertEquals("去领取", card.actionText)
        assertEquals("常玩球馆奖励", card.statusText)
    }

    @Test
    fun taskCardReturnsWaitingCopyForPendingReviewUsers() {
        val card = FavoriteVenueReward.taskCard(
            ProfileFixtures.favoriteVenueRewardModel(
                status = "pending_review",
                submittedVenueName = "南山台球会",
            ),
        )

        assertTrue(card.visible)
        assertEquals("常玩球馆", card.title)
        assertEquals("南山台球会 · 通过后自动发放 VIP", card.description)
        assertEquals("", card.actionText)
        assertEquals("审核中", card.statusText)
    }

    @Test
    fun taskCardHidesGrantedRewards() {
        val card = FavoriteVenueReward.taskCard(
            ProfileFixtures.favoriteVenueRewardModel(status = "reward_granted"),
        )

        assertFalse(card.visible)
        assertEquals("", card.title)
        assertEquals("", card.description)
        assertEquals("", card.actionText)
    }

    @Test
    fun taskCardReturnsRetryCopyForRejectedUsers() {
        val card = FavoriteVenueReward.taskCard(
            ProfileFixtures.favoriteVenueRewardModel(
                status = "rejected",
                rejectReason = "地址信息不完整",
            ),
        )

        assertTrue(card.visible)
        assertEquals("常玩球馆未通过", card.title)
        assertEquals("原因：地址信息不完整", card.description)
        assertEquals("重新提交", card.actionText)
        assertEquals("未通过", card.statusText)
    }

    @Test
    fun taskCardHidesUntouchedTasksWhenActivityIsDisabled() {
        val card = FavoriteVenueReward.taskCard(
            ProfileFixtures.favoriteVenueRewardModel(enabled = false, status = "not_started"),
        )

        assertFalse(card.visible)
    }

    @Test
    fun taskCardDropsVipPromisesWhenActivityIsDisabled() {
        val pending = FavoriteVenueReward.taskCard(
            ProfileFixtures.favoriteVenueRewardModel(
                enabled = false,
                status = "pending_review",
                submittedVenueName = "南山台球会",
            ),
        )
        assertTrue(pending.visible)
        assertEquals("南山台球会 · 通过后展示给附近球友", pending.description)

        val rejected = FavoriteVenueReward.taskCard(
            ProfileFixtures.favoriteVenueRewardModel(
                enabled = false,
                status = "rejected",
                rejectReason = "地址信息不完整",
            ),
        )
        assertEquals("常玩球馆未通过", rejected.title)

        val rejectedNoReason = FavoriteVenueReward.taskCard(
            ProfileFixtures.favoriteVenueRewardModel(enabled = true, status = "rejected"),
        )
        assertEquals("补充完整后，审核通过仍可领取 VIP", rejectedNoReason.description)
    }

    @Test
    fun taskCardDoesNotUseNewUserWording() {
        val card = FavoriteVenueReward.taskCard(ProfileFixtures.favoriteVenueRewardModel())

        assertEquals("常玩球馆奖励", card.statusText)
        assertFalse(card.title.contains("新用户福利"))
    }

    @Test
    fun taskCardWithoutStatusHidesEntry() {
        val card = FavoriteVenueReward.taskCard(null)

        assertFalse("没有状态时按活动未开启处理", card.visible)
        assertEquals("", card.title)
    }

    @Test
    fun floatSnoozeKeyScopesByUserAndStatus() {
        assertEquals(
            "favorite-venue-reward-float-snoozed-until:12:not_started",
            FavoriteVenueReward.floatSnoozeKey(userId = 12L, status = "not_started"),
        )
        assertEquals(
            "favorite-venue-reward-float-snoozed-until:42:rejected",
            FavoriteVenueReward.floatSnoozeKey(userId = 42L, status = "rejected"),
        )
        assertNotEquals(
            FavoriteVenueReward.floatSnoozeKey(userId = 12L, status = "not_started"),
            FavoriteVenueReward.floatSnoozeKey(userId = 12L, status = "rejected"),
        )
        assertNotEquals(
            FavoriteVenueReward.floatSnoozeKey(userId = 12L, status = "not_started"),
            FavoriteVenueReward.floatSnoozeKey(userId = 18L, status = "not_started"),
        )
    }

    @Test
    fun snoozeUntilIsThreeDaysAfterNow() {
        val now = ProfileFixtures.time("2026-07-21T12:00:00+08:00")
        assertEquals(
            now.plusSeconds(3L * 24L * 60L * 60L),
            FavoriteVenueReward.snoozeUntil(from = now),
        )
    }

    @Test
    fun snoozedOnlyWhileDeadlineIsInTheFuture() {
        val now = ProfileFixtures.time("2026-07-22T00:00:00+08:00")
        val futureDeadline = ProfileFixtures.time("2026-07-25T00:00:00+08:00")
        val pastDeadline = ProfileFixtures.time("2026-07-21T00:00:00+08:00")

        assertTrue(FavoriteVenueReward.isSnoozed(until = futureDeadline, now = now))
        assertFalse(FavoriteVenueReward.isSnoozed(until = pastDeadline, now = now))
        assertFalse(FavoriteVenueReward.isSnoozed(until = null, now = now))
    }

    @Test
    fun snoozedIsFalseWhenDeadlineEqualsNow() {
        val now = ProfileFixtures.time("2026-07-24T12:00:00+08:00")
        assertFalse(FavoriteVenueReward.isSnoozed(until = now, now = now))
    }
}
