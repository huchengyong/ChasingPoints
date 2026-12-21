package cn.dianzaozao.zhuifen.features.achievement

import org.junit.Assert.assertEquals
import org.junit.Test

class AchievementPageRulesTest {
    @Test
    fun categoryGroupsUseBackendCodesAndChineseLabels() {
        assertEquals(
            listOf("match", "wins", "streak", "tournament"),
            AchievementPageRules.categoryGroups.map { it.key },
        )
        assertEquals("胜场", AchievementPageRules.categoryLabel("wins"))
        assertEquals("连胜", AchievementPageRules.categoryLabel("streak"))
        assertEquals("特殊", AchievementPageRules.categoryLabel("special"))
        assertEquals("对局", AchievementPageRules.categoryLabel("match"))
        assertEquals("赛事", AchievementPageRules.categoryLabel("tournament"))
        assertEquals("其他", AchievementPageRules.categoryLabel(null))
        assertEquals("🏅", AchievementPageRules.categoryEmoji("wins"))
        assertEquals("🎯", AchievementPageRules.categoryEmoji("unknown"))
    }

    @Test
    fun listGroupsByCategoryAndHidesEmptyGroupsWhilePreservingUnknownOrder() {
        val list = listOf(
            def(id = 1L, category = "wins"),
            def(id = 2L, category = "custom_b"),
            def(id = 3L, category = "streak"),
            def(id = 4L, category = "wins"),
            def(id = 5L, category = "tournament"),
            def(id = 6L, category = "custom_a"),
        )

        val groups = AchievementPageRules.groupAchievementsByCategory(list)
        assertEquals(
            listOf("wins", "streak", "tournament", "custom_b", "custom_a"),
            groups.map { it.key },
        )
        assertEquals(listOf(2, 1, 1, 1, 1), groups.map { it.items.size })
        assertEquals(listOf(1L, 4L), groups[0].items.map { it.id })
    }

    @Test
    fun careerAchievementsSplitUniversalMilestonesFromSpecialties() {
        val list = listOf(
            def(id = 1L, category = "wins", gameType = 0, unlocked = true),
            def(id = 2L, category = "match", gameType = 0),
            def(id = 3L, category = "streak", gameType = 0),
            def(id = 4L, category = "tournament", gameType = 0),
            def(id = 5L, category = "special", gameType = 2, unlocked = true),
            def(id = 6L, category = "special", gameType = 2),
            def(id = 7L, category = "special", gameType = 4, unlocked = true),
        )

        val universalGroups = AchievementPageRules.groupUniversalAchievements(list)
        assertEquals(listOf("match", "wins", "streak", "tournament"), universalGroups.map { it.key })
        assertEquals(listOf(listOf(2L), listOf(1L), listOf(3L), listOf(4L)), universalGroups.map { it.items.map { item -> item.id } })
        assertEquals(emptyList<Long>(), AchievementPageRules.filterSpecialtyAchievements(list, gameType = 1).map { it.id })
        assertEquals(listOf(5L, 6L), AchievementPageRules.filterSpecialtyAchievements(list, gameType = 2).map { it.id })
        assertEquals(
            listOf(5L),
            AchievementPageRules.filterSpecialtyAchievements(list, gameType = 2, unlockedOnly = true).map { it.id },
        )
        assertEquals(emptyList<Long>(), AchievementPageRules.filterSpecialtyAchievements(list, gameType = 3).map { it.id })
        assertEquals(listOf(7L), AchievementPageRules.filterSpecialtyAchievements(list, gameType = 4).map { it.id })
        assertEquals(emptyList<Long>(), AchievementPageRules.filterSpecialtyAchievements(list, gameType = 99).map { it.id })
        assertEquals("斯诺克", AchievementPageRules.gameTypeLabel(1))
        assertEquals("九球追分", AchievementPageRules.gameTypeLabel(2))
        assertEquals("中式八球", AchievementPageRules.gameTypeLabel(3))
        assertEquals("美式九球", AchievementPageRules.gameTypeLabel(4))
        assertEquals("通用", AchievementPageRules.gameTypeLabel(0))
        assertEquals("🔴", AchievementPageRules.fallbackEmoji(def(id = 1L, category = "special", gameType = 1)))
    }

    @Test
    fun titleSourcesDisplayChineseLabelsWhileKeepingStableClasses() {
        assertEquals("成就", AchievementPageRules.titleSourceLabel("achievement"))
        assertEquals("赛季", AchievementPageRules.titleSourceLabel("season"))
        assertEquals("赛事", AchievementPageRules.titleSourceLabel("tournament"))
        assertEquals("成就", AchievementPageRules.titleSourceLabel("成就"))
        assertEquals("其他", AchievementPageRules.titleSourceLabel(null))
        assertEquals("achievement", AchievementPageRules.titleSourceClass("achievement"))
        assertEquals("season", AchievementPageRules.titleSourceClass("赛季"))
        assertEquals("default", AchievementPageRules.titleSourceClass(null))
    }

    @Test
    fun titleOptionsPutEquippedTitleFirstWithoutDisturbingApiOrder() {
        val input = listOf(
            title(id = 1L, name = "胜场新星"),
            title(id = 2L, name = "S3 冠军", equipped = true),
            title(id = 3L, name = "城市杯四强"),
        )

        assertEquals(listOf(2L, 1L, 3L), AchievementPageRules.sortTitleOptions(input).map { it.id })
        assertEquals(listOf(1L, 2L, 3L), input.map { it.id })
    }

    @Test
    fun titleSourceDescriptionsUseSourceTypeAndReadableOriginName() {
        assertEquals(
            "生涯成就 · 五连胜成就",
            AchievementPageRules.titleSourceDescription(title(id = 1L, source = "achievement", sourceRefName = "五连胜成就")),
        )
        assertEquals(
            "赛季荣誉 · S3",
            AchievementPageRules.titleSourceDescription(title(id = 2L, source = "season", sourceRefName = "S3")),
        )
        assertEquals(
            "赛事荣誉",
            AchievementPageRules.titleSourceDescription(title(id = 3L, source = "tournament", sourceRefName = "")),
        )
    }

    @Test
    fun titleSelectionResolvesNoOpEquipAndUnequipActions() {
        assertEquals(
            TitleSelectionAction.Close,
            AchievementPageRules.resolveTitleSelection(currentTitleId = 2L, selectedTitleId = 2L),
        )
        assertEquals(
            TitleSelectionAction.Equip(titleId = 3L),
            AchievementPageRules.resolveTitleSelection(currentTitleId = 2L, selectedTitleId = 3L),
        )
        assertEquals(
            TitleSelectionAction.Unequip(titleId = 2L),
            AchievementPageRules.resolveTitleSelection(currentTitleId = 2L, selectedTitleId = 0L),
        )
        assertEquals(
            TitleSelectionAction.Close,
            AchievementPageRules.resolveTitleSelection(currentTitleId = 0L, selectedTitleId = 0L),
        )
    }

    @Test
    fun detailProgressMatchesUnlockedAndMissingThresholdRules() {
        assertEquals(30, AchievementPageRules.detailProgressPercent(progress = 3, threshold = 10, unlocked = false))
        assertEquals(100, AchievementPageRules.detailProgressPercent(progress = 10, threshold = 10, unlocked = false))
        assertEquals(100, AchievementPageRules.detailProgressPercent(progress = 1, threshold = 0, unlocked = false))
        assertEquals(0, AchievementPageRules.detailProgressPercent(progress = 0, threshold = 0, unlocked = false))
        assertEquals(100, AchievementPageRules.detailProgressPercent(progress = 0, threshold = 10, unlocked = true))
        assertEquals(100, AchievementPageRules.detailProgressPercent(progress = 15, threshold = 10, unlocked = false))
        // Half-up 与 Swift `.rounded()` 对齐：1 / 8 * 100 = 12.5 -> 13
        assertEquals(13, AchievementPageRules.detailProgressPercent(progress = 1, threshold = 8, unlocked = false))
    }

    @Test
    fun honorAndChallengeEmojiFallbacks() {
        assertEquals("👑", AchievementPageRules.honorEmoji("season"))
        assertEquals("🏆", AchievementPageRules.honorEmoji("tournament"))
        assertEquals("🏅", AchievementPageRules.honorEmoji("achievement"))
        assertEquals("🔥", AchievementPageRules.challengeEmoji("season_wins_10"))
        assertEquals("🏆", AchievementPageRules.challengeEmoji("season_tournament_finish_1"))
        assertEquals("🎱", AchievementPageRules.challengeEmoji("season_matches_20"))
    }

    private fun def(
        id: Long,
        category: String = "wins",
        gameType: Int = 0,
        unlocked: Boolean = false,
    ): AchievementDef = AchievementDef(
        id = id,
        key = "k$id",
        name = "成就 $id",
        description = "",
        icon = "",
        category = category,
        gameType = gameType,
        rewardTitleName = null,
        threshold = 10,
        progress = 0,
        unlocked = unlocked,
        unlockedAt = null,
    )

    private fun title(
        id: Long,
        name: String = "称号",
        source: String = "achievement",
        sourceRefName: String = "",
        equipped: Boolean = false,
    ): TitleInfo = TitleInfo(
        id = id,
        titleName = name,
        source = source,
        sourceType = source,
        sourceRefId = null,
        sourceRefName = sourceRefName,
        equipped = equipped,
        grantedAt = null,
        createdAt = "2026-08-01 09:00:00",
    )
}
