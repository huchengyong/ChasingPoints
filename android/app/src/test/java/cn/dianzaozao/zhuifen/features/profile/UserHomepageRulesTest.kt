package cn.dianzaozao.zhuifen.features.profile

import cn.dianzaozao.zhuifen.core.domain.MemberIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserHomepageRulesTest {
    private val now = ProfileFixtures.time("2026-07-20T12:00:00+08:00")
    private val activeMember = ProfileFixtures.memberStatusModel(
        isActive = true,
        memberExpiresAt = "2026-08-01 12:00:00",
    )

    // 生涯指标

    @Test
    fun coreMetricsCoverAllGameTypes() {
        val metrics = UserHomepageRules.coreMetrics(
            stats = ProfileFixtures.statsModel(
                totalMatches = 86,
                wins = 51,
                losses = 35,
                winRate = 59.3,
                maxWinStreak = 7,
            ),
            isLoading = false,
        )

        assertEquals(listOf("total", "wins", "win-rate", "max-streak"), metrics.map { it.key })
        assertEquals(listOf("场次", "胜场", "胜率", "最高连胜"), metrics.map { it.label })
        assertEquals(listOf("86", "51", "59.3%", "7"), metrics.map { it.value })
    }

    @Test
    fun coreMetricsShowPlaceholdersWhileLoading() {
        val metrics = UserHomepageRules.coreMetrics(stats = null, isLoading = true)

        assertEquals(listOf("—", "—", "—", "—"), metrics.map { it.value })
        assertEquals(listOf("total", "wins", "win-rate", "max-streak"), metrics.map { it.id })
    }

    @Test
    fun winRateDropsTrailingZeroForWholeNumbers() {
        assertEquals(
            "50%",
            UserHomepageRules.coreMetrics(ProfileFixtures.statsModel(winRate = 50.0), false)[2].value,
        )
        assertEquals(
            "66.7%",
            UserHomepageRules.coreMetrics(ProfileFixtures.statsModel(winRate = 66.7), false)[2].value,
        )
        assertEquals(
            "0%",
            UserHomepageRules.coreMetrics(ProfileFixtures.statsModel(winRate = 0.0), false)[2].value,
        )
    }

    // 段位卡

    @Test
    fun rankCardShowsScoreGapToNextRank() {
        val card = UserHomepageRules.rankCard(
            ProfileFixtures.rankInfoModel(
                level = 3,
                name = "黄金",
                icon = "gold.png",
                rankScore = 1320,
                nextName = "铂金",
                nextScore = 1500,
                progress = 64,
            ),
        )

        assertTrue(card.ranked)
        assertEquals("黄金", card.name)
        assertEquals(1320, card.score)
        assertEquals(64, card.progress)
        assertEquals("距铂金还差 180 分", card.hint)
    }

    @Test
    fun rankCardOnlyLevelSixIsTheMaxRank() {
        val diamond = UserHomepageRules.rankCard(
            ProfileFixtures.rankInfoModel(
                level = 5,
                name = "钻石",
                rankScore = 2400,
                nextName = "王者",
                nextScore = 3000,
                progress = 40,
            ),
        )
        assertEquals("距王者还差 600 分", diamond.hint)
        assertEquals(40, diamond.progress)

        val king = UserHomepageRules.rankCard(
            ProfileFixtures.rankInfoModel(
                level = 6,
                name = "王者",
                rankScore = 3200,
                nextScore = 3000,
                progress = 100,
            ),
        )
        assertEquals("已达到最高段位", king.hint)
        assertEquals(100, king.progress)

        val noNextScore = UserHomepageRules.rankCard(
            ProfileFixtures.rankInfoModel(
                level = 3,
                name = "黄金",
                rankScore = 1320,
                progress = 64,
            ),
        )
        assertEquals("", noNextScore.hint)
    }

    @Test
    fun unrankedCardUsesPlaceholderCopy() {
        val card = UserHomepageRules.rankCard(null)

        assertFalse(card.ranked)
        assertEquals("未定级", card.name)
        assertEquals(0, card.score)
        assertEquals(0, card.progress)
        assertEquals("完成首场排位赛后开始定级", card.hint)
    }

    @Test
    fun rankCardIconIsResolvedToTheCdn() {
        val gold = UserHomepageRules.rankCard(
            ProfileFixtures.rankInfoModel(
                name = "黄金",
                icon = "/static/images/ranks/rank_gold.png",
            ),
        )
        assertEquals(
            "https://cdn.zhuifen.cn/static/images/ranks/rank_gold.png",
            gold.iconUrl,
        )
        assertEquals(
            "https://cdn.zhuifen.cn/static/images/ranks/rank_bronze.png",
            UserHomepageRules.rankCard(null).iconUrl,
        )
    }

    // 段位卡球种

    @Test
    fun rankGameTypePrefersSavedGameTypeAndKeepsPlayedOnesSwitchable() {
        val view = UserHomepageRules.rankGameTypeView(
            preferredGameType = 1,
            rankInfoMap = mapOf(
                1 to ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0),
                2 to ProfileFixtures.rankInfoModel(totalWins = 30, totalLosses = 10),
                3 to ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0),
                4 to ProfileFixtures.rankInfoModel(totalWins = 1, totalLosses = 0),
            ),
        )

        assertEquals(1, view.primaryGameType)
        assertEquals("斯诺克", view.primaryLabel)
        assertEquals(listOf(2, 1, 4), view.tabs.map { it.value })
        assertFalse(view.needsPick)
    }

    @Test
    fun rankGameTypeFallsBackToMostPlayedThenScoreThenFixedOrder() {
        assertEquals(
            2,
            UserHomepageRules.rankGameTypeView(
                preferredGameType = 0,
                rankInfoMap = mapOf(
                    1 to ProfileFixtures.rankInfoModel(rankScore = 1800, totalWins = 3, totalLosses = 2),
                    2 to ProfileFixtures.rankInfoModel(totalWins = 20, totalLosses = 25),
                    3 to ProfileFixtures.rankInfoModel(rankScore = 2400, totalWins = 10, totalLosses = 5),
                    4 to ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0),
                ),
            ).primaryGameType,
        )

        assertEquals(
            1,
            UserHomepageRules.rankGameTypeView(
                preferredGameType = 0,
                rankInfoMap = mapOf(
                    1 to ProfileFixtures.rankInfoModel(rankScore = 1300, totalWins = 5, totalLosses = 5),
                    2 to ProfileFixtures.rankInfoModel(rankScore = 1200, totalWins = 4, totalLosses = 6),
                    3 to ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0),
                    4 to ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0),
                ),
            ).primaryGameType,
        )

        assertEquals(
            2,
            UserHomepageRules.rankGameTypeView(
                preferredGameType = 0,
                rankInfoMap = mapOf(
                    1 to ProfileFixtures.rankInfoModel(rankScore = 1200, totalWins = 5, totalLosses = 5),
                    2 to ProfileFixtures.rankInfoModel(rankScore = 1200, totalWins = 4, totalLosses = 6),
                    3 to ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0),
                    4 to ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0),
                ),
            ).primaryGameType,
        )
    }

    @Test
    fun rankGameTypeHidesSwitcherForSingleGameTypePlayers() {
        val view = UserHomepageRules.rankGameTypeView(
            preferredGameType = 0,
            rankInfoMap = mapOf(
                1 to ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0),
                2 to ProfileFixtures.rankInfoModel(totalWins = 12, totalLosses = 3),
                3 to ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0),
                4 to ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0),
            ),
        )

        assertEquals(2, view.primaryGameType)
        assertTrue(view.tabs.isEmpty())
        assertFalse(view.needsPick)
    }

    @Test
    fun rankGameTypeAsksNewPlayersToPickOnlyWhenNothingIsSavedOrPlayed() {
        val fresh = UserHomepageRules.rankGameTypeView(
            preferredGameType = 0,
            rankInfoMap = listOf(1, 2, 3, 4).associateWith {
                ProfileFixtures.rankInfoModel(totalWins = 0, totalLosses = 0)
            },
        )
        assertEquals(3, fresh.primaryGameType)
        assertTrue(fresh.tabs.isEmpty())
        assertTrue(fresh.needsPick)

        assertFalse(UserHomepageRules.rankGameTypeView(preferredGameType = 4, rankInfoMap = emptyMap()).needsPick)
        assertEquals(
            3,
            UserHomepageRules.rankGameTypeView(preferredGameType = 99, rankInfoMap = emptyMap()).primaryGameType,
        )
    }

    // 信誉与会员入口

    @Test
    fun reputationChipNamesTheDimensionAndFlagsABan() {
        assertEquals(
            ReputationChip(text = "信誉良好", restricted = false),
            UserHomepageRules.reputationChip(
                ProfileFixtures.reputationModel(status = "good", statusText = "良好"),
                isLoading = false,
            ),
        )
        assertEquals(
            ReputationChip(text = "禁赛", restricted = true),
            UserHomepageRules.reputationChip(
                ProfileFixtures.reputationModel(status = "restricted", statusText = "禁赛"),
                isLoading = false,
            ),
        )
        assertEquals("信誉同步中", UserHomepageRules.reputationChip(null, isLoading = true).text)
        assertEquals("信誉暂不可用", UserHomepageRules.reputationChip(null, isLoading = false).text)
    }

    @Test
    fun memberEntryOnlyLabelsActiveOrExpiredMemberships() {
        assertEquals(
            MemberEntry(state = "active", text = "2026-08-01 到期"),
            UserHomepageRules.memberEntry(activeMember, now = now),
        )
        assertEquals(
            MemberEntry(state = "expired", text = "已到期"),
            UserHomepageRules.memberEntry(
                ProfileFixtures.memberStatusModel(isActive = true, memberExpiresAt = "2026-06-20 12:00:00"),
                now = now,
            ),
        )
        assertEquals(
            MemberEntry(state = "none", text = ""),
            UserHomepageRules.memberEntry(ProfileFixtures.memberStatusModel(memberExpiresAt = null), now = now),
        )
        assertEquals(MemberEntry(state = "none", text = ""), UserHomepageRules.memberEntry(null, now = now))
    }

    // 会员身份

    @Test
    fun selfIdentityShowsRankFrameAndGrowthTierBadgeForActiveMembers() {
        val identity = UserHomepageRules.selfMemberIdentity(
            isLoggedIn = true,
            memberStatus = ProfileFixtures.memberStatusModel(
                isActive = true,
                memberExpiresAt = "2026-08-01 12:00:00",
                growthLevel = 3,
            ),
            rankInfo = ProfileFixtures.rankInfoModel(level = 5),
            rankLoading = false,
            now = now,
        )

        assertEquals(
            "https://cdn.zhuifen.cn/static/images/avatar-frames/frame_diamond.png",
            identity.frameUrl,
        )
        assertEquals("VIP3", identity.badgeText)
        assertEquals("进阶", identity.tierLabel)

        assertEquals(
            "VIP5",
            UserHomepageRules.selfMemberIdentity(
                isLoggedIn = true,
                memberStatus = ProfileFixtures.memberStatusModel(
                    isActive = true,
                    memberExpiresAt = "2026-08-01 12:00:00",
                    growthPoints = 300,
                ),
                rankInfo = ProfileFixtures.rankInfoModel(level = 1),
                rankLoading = false,
                now = now,
            ).badgeText,
        )
    }

    @Test
    fun selfIdentityHidesForGuestsOrdinaryExpiredAndFailedMembers() {
        val states = listOf(
            null,
            ProfileFixtures.memberStatusModel(
                isActive = false,
                memberExpiresAt = "2026-08-01T12:00:00+08:00",
                growthLevel = 4,
            ),
            ProfileFixtures.memberStatusModel(
                isActive = true,
                memberExpiresAt = "2026-07-20T12:00:00+08:00",
                growthLevel = 4,
            ),
            ProfileFixtures.memberStatusModel(
                isActive = true,
                memberExpiresAt = "invalid",
                growthLevel = 4,
            ),
        )

        states.forEachIndexed { index, memberStatus ->
            val identity = UserHomepageRules.selfMemberIdentity(
                isLoggedIn = true,
                memberStatus = memberStatus,
                rankInfo = ProfileFixtures.rankInfoModel(level = 6),
                rankLoading = false,
                now = now,
            )
            assertFalse("state=$index", identity.showBadge)
            assertNull("state=$index", identity.frameUrl)
        }

        val guest = UserHomepageRules.selfMemberIdentity(
            isLoggedIn = false,
            memberStatus = ProfileFixtures.memberStatusModel(
                isActive = true,
                memberExpiresAt = "2026-08-01T12:00:00+08:00",
                growthLevel = 4,
            ),
            rankInfo = ProfileFixtures.rankInfoModel(level = 6),
            rankLoading = false,
            now = now,
        )
        assertFalse(guest.showBadge)
        assertNull(guest.frameUrl)
    }

    @Test
    fun selfIdentityWaitsForRealRankAndDropsStaleSwitchData() {
        val member = ProfileFixtures.memberStatusModel(
            isActive = true,
            memberExpiresAt = "2026-08-01 12:00:00",
            growthLevel = 2,
        )
        val stale = listOf(
            null to true,
            ProfileFixtures.rankInfoModel(level = 5) to true,
            null to false,
        )

        for ((rankInfo, rankLoading) in stale) {
            val identity = UserHomepageRules.selfMemberIdentity(
                isLoggedIn = true,
                memberStatus = member,
                rankInfo = rankInfo,
                rankLoading = rankLoading,
                now = now,
            )
            assertNull(identity.frameUrl)
            assertEquals("VIP2", identity.badgeText)
        }
    }

    // 资料头部等级标签

    @Test
    fun profileLevelTextCoversLoadingBadgeAndGrowthLevels() {
        assertEquals(
            "等级同步中",
            UserHomepageRules.profileLevelText(
                memberStatus = null,
                identity = MemberIdentity.resolve(vipLevel = 0, rankLevel = 0),
                isLoading = true,
                now = now,
            ),
        )

        val identity = MemberIdentity.resolve(vipLevel = 3, rankLevel = 5)
        assertEquals(
            "VIP3 · 进阶",
            UserHomepageRules.profileLevelText(
                memberStatus = activeMember,
                identity = identity,
                isLoading = false,
                now = now,
            ),
        )

        assertEquals(
            "Lv3",
            UserHomepageRules.profileLevelText(
                memberStatus = ProfileFixtures.memberStatusModel(growthPoints = 78),
                identity = MemberIdentity.resolve(vipLevel = 0, rankLevel = 0),
                isLoading = false,
                now = now,
            ),
        )
    }

    // 常玩球馆奖励紧凑入口

    @Test
    fun compactRewardEntryMarksNotStartedAndRejectedAsFloatable() {
        val notStarted = UserHomepageRules.compactRewardEntry(ProfileFixtures.favoriteVenueRewardModel())
        assertTrue(notStarted.visible)
        assertTrue(notStarted.floatable)
        assertFalse(notStarted.inline)
        assertEquals("not_started", notStarted.state)
        assertEquals("favorite-venue", notStarted.action)
        assertEquals("送 1 个月VIP", notStarted.title)
        assertEquals("添加常玩球馆，审核通过后自动到账", notStarted.description)
        assertEquals("去领取", notStarted.actionText)

        val rejected = UserHomepageRules.compactRewardEntry(
            ProfileFixtures.favoriteVenueRewardModel(status = "rejected", rejectReason = "地址不完整"),
        )
        assertTrue(rejected.visible)
        assertTrue(rejected.floatable)
        assertFalse(rejected.inline)
        assertEquals("rejected", rejected.state)
        assertEquals("favorite-venue", rejected.action)
        assertEquals("常玩球馆未通过", rejected.title)
        assertEquals("重新提交", rejected.actionText)
    }

    @Test
    fun compactRewardEntryMarksPendingReviewAsInlineReadOnly() {
        val pending = UserHomepageRules.compactRewardEntry(
            ProfileFixtures.favoriteVenueRewardModel(
                status = "pending_review",
                submittedVenueName = "测试球馆",
            ),
        )

        assertTrue(pending.visible)
        assertFalse(pending.floatable)
        assertTrue(pending.inline)
        assertEquals("", pending.action)
        assertEquals("", pending.actionText)
        assertEquals("审核中", pending.statusText)
    }

    @Test
    fun compactRewardEntryHidesGrantedAndDisabledStates() {
        val granted = UserHomepageRules.compactRewardEntry(
            ProfileFixtures.favoriteVenueRewardModel(status = "reward_granted"),
        )
        assertFalse(granted.visible)
        assertFalse(granted.floatable)
        assertFalse(granted.inline)

        val disabled = UserHomepageRules.compactRewardEntry(
            ProfileFixtures.favoriteVenueRewardModel(enabled = false),
        )
        assertFalse(disabled.visible)
        assertFalse(disabled.floatable)
        assertFalse(disabled.inline)
    }
}
