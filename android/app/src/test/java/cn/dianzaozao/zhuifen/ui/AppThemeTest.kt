package cn.dianzaozao.zhuifen.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.core.domain.OpponentRecordTarget
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.InMemoryThemePreferenceStore
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeTest {

    @Test
    fun sharedBrandAndSemanticColorsMatchDesignSpec() {
        assertEquals(Color(0xFFE0AE12), AppTheme.primary)
        assertEquals(Color(0xFF231C0B), AppTheme.onPrimary)
        assertEquals(Color(0xFFDC2626), AppTheme.danger)
        assertEquals(Color(0xFFF97316), AppTheme.warning)
    }

    @Test
    fun lightPaletteColorsMatchDesignSpec() {
        val p = AppTheme.palette(isDark = false)
        assertFalse(p.isDark)
        assertEquals(Color(0xFFF7F4EC), p.page)
        assertEquals(Color(0xFFFFFFFF), p.card)
        assertEquals(Color(0xFFFAF8F2), p.subtle)
        assertEquals(Color(0xFF231C0B), p.textPrimary)
        assertEquals(Color(0xFF6E6242), p.textSecondary)
        assertEquals(Color(0xFF9A8C67), p.textMuted)
        assertEquals(Color(0xFFE9E2CF), p.border)
        assertEquals(Color(0xFF8A6200), p.brandStrong)
        assertEquals(Color(0xFFE0AE12).copy(alpha = 0.14f), p.brandTint)
        assertEquals(Color(0xFFB91C1C), p.danger)
        assertEquals(Color(0xFF18B05B), p.success)
        assertEquals(Color(0xFF3B82F6), p.info)
        assertEquals(Color(0xFFD9A617), p.gradientStart)
        assertEquals(Color(0xFFBB8400), p.gradientEnd)
        assertEquals(
            listOf(Color(0xFF3C2B08), Color(0xFF8F6507), Color(0xFFC69200)),
            p.heroColors,
        )
    }

    @Test
    fun darkPaletteColorsMatchDesignSpec() {
        val p = AppTheme.palette(isDark = true)
        assertTrue(p.isDark)
        assertEquals(Color(0xFF141109), p.page)
        assertEquals(Color(0xFF1E180D), p.card)
        assertEquals(Color(0xFF241D10), p.subtle)
        assertEquals(Color(0xFFFFF7E1), p.textPrimary)
        assertEquals(Color(0xFFD7C89B), p.textSecondary)
        assertEquals(Color(0xFF9F926E), p.textMuted)
        assertEquals(Color(0xFF3A2E16), p.border)
        assertEquals(Color(0xFFF0C542), p.brandStrong)
        assertEquals(Color(0xFFE0AE12).copy(alpha = 0.20f), p.brandTint)
        assertEquals(Color(0xFFF87171), p.danger)
        assertEquals(Color(0xFF22C55E), p.success)
        assertEquals(Color(0xFF60A5FA), p.info)
        assertEquals(Color(0xFFE0AE12), p.gradientStart)
        assertEquals(Color(0xFFBB8400), p.gradientEnd)
        assertEquals(
            listOf(Color(0xFF1E180D), Color(0xFF241D10)),
            p.heroColors,
        )
    }

    @Test
    fun rankMedalColorsMatchDesignSpec() {
        assertEquals(Color(0xFFE0AE12), AppTheme.rankGold)
        assertEquals(Color(0xFFE3E7EC), AppTheme.rankSilverStart)
        assertEquals(Color(0xFFA9B2BD), AppTheme.rankSilverEnd)
        assertEquals(Color(0xFF2F3640), AppTheme.rankSilverForeground)
        assertEquals(Color(0xFFC2834B), AppTheme.rankBronze)

        for (isDark in listOf(false, true)) {
            val palette = AppTheme.palette(isDark = isDark)
            assertEquals(Color.White, AppTheme.rankMedalForeground(1, palette))
            assertEquals(Color(0xFF2F3640), AppTheme.rankMedalForeground(2, palette))
            assertEquals(Color.White, AppTheme.rankMedalForeground(3, palette))
            assertEquals(palette.textSecondary, AppTheme.rankMedalForeground(4, palette))

            assertEquals(SolidColor(Color(0xFFE0AE12)), AppTheme.rankMedalBackground(1, palette))
            assertEquals(SolidColor(Color(0xFFC2834B)), AppTheme.rankMedalBackground(3, palette))
            assertEquals(SolidColor(palette.subtle), AppTheme.rankMedalBackground(4, palette))
        }
    }

    @Test
    fun buttonColorPairsMeetWcagAaContrast() {
        assertTrue(contrastRatio(AppTheme.onPrimary, AppTheme.primary) >= 4.5)
        assertTrue(contrastRatio(Color.White, AppTheme.danger) >= 4.5)

        for (isDark in listOf(false, true)) {
            val p = AppTheme.palette(isDark = isDark)
            assertTrue("gradientStart isDark=$isDark", contrastRatio(AppTheme.onPrimary, p.gradientStart) >= 4.5)
            assertTrue("gradientEnd isDark=$isDark", contrastRatio(AppTheme.onPrimary, p.gradientEnd) >= 4.5)
            assertTrue("secondary button isDark=$isDark", contrastRatio(p.brandStrong, p.subtle) >= 4.5)
            assertTrue("danger outline button isDark=$isDark", contrastRatio(p.danger, p.card) >= 4.5)
        }
    }

    @Test
    fun themeModeResolutionAndInMemoryPreferenceStore() = runTest {
        assertEquals("跟随系统", ThemeMode.SYSTEM.title)
        assertEquals("浅色", ThemeMode.LIGHT.title)
        assertEquals("深色", ThemeMode.DARK.title)

        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageValue("system"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromStorageValue("light"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromStorageValue("dark"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageValue("unknown"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorageValue(null))

        assertTrue(ThemeMode.SYSTEM.isDarkTheme(systemDark = true))
        assertFalse(ThemeMode.SYSTEM.isDarkTheme(systemDark = false))
        assertFalse(ThemeMode.LIGHT.isDarkTheme(systemDark = true))
        assertTrue(ThemeMode.DARK.isDarkTheme(systemDark = false))

        val store = InMemoryThemePreferenceStore()
        assertEquals(ThemeMode.SYSTEM, store.themeMode.first())
        store.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, store.themeMode.first())
        store.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, store.themeMode.first())
    }

    @Test
    fun allAppRoutesHaveExpectedTitles() {
        val friendTarget = FriendHomepageTarget(
            userId = 1L,
            name = "球友甲",
            avatar = "",
            rankName = "黄金",
            vipLevel = 1,
            rankLevel = 3,
        )
        val opponentTarget = OpponentRecordTarget(userId = 2L, name = "球友乙", avatar = "")
        val challengeTarget = ChallengeComposeTarget(userId = 3L, nickname = "球友丙", avatar = "")
        val coordinate = Coordinate(latitude = 31.2304, longitude = 121.4737)

        val expected: List<Pair<AppRoute, String>> = listOf(
            AppRoute.Login to "登录",
            AppRoute.Settings to "设置",
            AppRoute.EditProfile to "编辑资料",
            AppRoute.EditNickname to "编辑昵称",
            AppRoute.MatchHistory to "对局记录",
            AppRoute.MatchReport(matchId = 1L) to "对局详情",
            AppRoute.ShareResult(matchId = 1L) to "战绩海报",
            AppRoute.LinkEntry(url = "https://www.zhuifen.cn/open") to "追分邀请",
            AppRoute.MatchDetail(matchId = 1L, source = null, perspectiveUserId = null) to "对局详情",
            AppRoute.Ranking to "排行榜",
            AppRoute.SpectatorLobby to "观赛大厅",
            AppRoute.LiveMatch(matchId = 1L) to "对局",
            AppRoute.PublicMatchDetail(matchId = 1L) to "对局详情",
            AppRoute.RankExplain(gameType = 3) to "段位说明",
            AppRoute.NotificationSettings to "通知管理",
            AppRoute.OpponentRecord(target = opponentTarget) to "过往对手",
            AppRoute.H2hRecord(
                opponentId = 1L,
                targetUserId = 2L,
                targetName = "甲",
                targetAvatar = "",
                opponentName = "乙",
            ) to "交锋记录",
            AppRoute.MemberCenter to "VIP中心",
            AppRoute.Reputation to "信誉明细",
            AppRoute.StatsDetail(gameType = 2) to "竞技分析",
            AppRoute.Performance(gameType = 3) to "表现分析",
            AppRoute.MatchReplay(matchId = 1L) to "单场复盘",
            AppRoute.ChallengeCompose(target = challengeTarget) to "发起约球",
            AppRoute.ChallengeWaiting(challengeId = 1L) to "等待对手",
            AppRoute.Challenges(tab = ChallengeTab.RECEIVED) to "约球",
            AppRoute.Feedback(prefill = null) to "帮助、投诉与举报",
            AppRoute.UserAgreement to "用户协议",
            AppRoute.PrivacyPolicy to "隐私政策",
            AppRoute.CollectedInfoList to "已收集个人信息清单",
            AppRoute.ThirdPartySharingList to "与第三方共享个人信息清单",
            AppRoute.AchievementWall(gameType = 3) to "荣誉墙",
            AppRoute.AchievementDetail(achievementId = 1L) to "成就详情",
            AppRoute.FriendList to "好友列表",
            AppRoute.FriendHomepage(target = friendTarget) to "好友主页",
            AppRoute.AddFriend to "添加好友",
            AppRoute.FriendRequests to "好友申请",
            AppRoute.Blacklist to "黑名单",
            AppRoute.FriendHonorWall(userId = 1L) to "荣誉墙",
            AppRoute.FriendPkReport(target = friendTarget) to "PK 报表",
            AppRoute.TournamentDetail(id = 1L) to "赛事详情",
            AppRoute.VenueList to "球馆",
            AppRoute.VenueDetail(id = 1L, coordinate = coordinate) to "球馆详情",
            AppRoute.VenueSubmit to "添加球馆",
            AppRoute.RulesIndex to "规则百科",
            AppRoute.RuleDetail(category = "eight_ball") to "规则详情",
            AppRoute.Glossary to "术语词典",
            AppRoute.SeasonIndex to "赛季",
            AppRoute.SeasonHistory(gameType = 3) to "历届赛季",
            AppRoute.SeasonReport(seasonId = 1L, gameType = 3) to "赛季报告",
            AppRoute.GearIndex to "我的装备",
            AppRoute.GearAdd(category = "cue", pickToken = null) to "添加装备",
            AppRoute.GearItem(id = 1L) to "装备详情",
            AppRoute.GearFriend(userId = 1L, name = "球友甲") to "TA 的装备",
            AppRoute.ScanConfirm to "确认对局",
            AppRoute.OpponentSelector to "选择球友",
            AppRoute.VitalityCenter to "活力中心",
            AppRoute.ChasePoints to "追分值",
            AppRoute.VitalityChaseRules to "活力与追分说明",
        )

        // 验证路由总数与不同具体类个数均为 58（含两份安卓独有清单），且标题全部准确。
        assertEquals(58, expected.size)
        assertEquals(58, expected.map { it.first::class }.toSet().size)
        for ((route, expectedTitle) in expected) {
            assertEquals("Route $route title mismatch", expectedTitle, route.title)
        }
    }

    @Test
    fun parameterizedRoutesCompareStructurally() {
        assertNotEquals(AppRoute.MatchReport(1L), AppRoute.MatchReport(2L))
        assertEquals(AppRoute.MatchReport(3L), AppRoute.MatchReport(3L))
        assertNotEquals(AppRoute.Challenges(ChallengeTab.HISTORY), AppRoute.Challenges(ChallengeTab.RECEIVED))
        assertEquals(AppRoute.Challenges(ChallengeTab.SENT), AppRoute.Challenges(ChallengeTab.SENT))
        assertNotEquals(
            AppRoute.MatchDetail(1L, source = "history", perspectiveUserId = 12L),
            AppRoute.MatchDetail(1L, source = null, perspectiveUserId = 12L),
        )
        assertNotEquals(AppRoute.Feedback(prefill = null), AppRoute.Feedback(prefill = "纠错"))
    }

    private fun contrastRatio(first: Color, second: Color): Double {
        val lumA = relativeLuminance(first)
        val lumB = relativeLuminance(second)
        return (max(lumA, lumB) + 0.05) / (min(lumA, lumB) + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun channel(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }
}
