package cn.dianzaozao.zhuifen.features.rank

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.features.profile.RankInfo
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RankExplainRulesTest {
    private val rankList = listOf(
        RankItem(level = 1, name = "青铜新手", icon = "/static/images/ranks/rank_bronze.png", minScore = 0),
        RankItem(level = 2, name = "白银球手", icon = "/static/images/ranks/rank_silver.png", minScore = 500),
        RankItem(level = 3, name = "黄金球手", icon = "/static/images/ranks/rank_gold.png", minScore = 1000),
        RankItem(level = 4, name = "铂金大师", icon = "/static/images/ranks/rank_platinum.png", minScore = 1500),
        RankItem(level = 5, name = "钻石宗师", icon = "/static/images/ranks/rank_diamond.png", minScore = 2000),
        RankItem(level = 6, name = "台球王者", icon = "/static/images/ranks/rank_king.png", minScore = 2500),
    )

    private fun goldRankInfo(
        placementRemaining: Int? = null,
        chasePointsEnabled: Boolean? = null,
        chaseLine: Int? = null,
        chaseGap: Int? = null,
    ) = RankInfo(
        level = 3,
        name = "黄金球手",
        icon = "/static/images/ranks/rank_gold.png",
        rankScore = 1280,
        nextLevel = 4,
        nextName = "铂金大师",
        nextScore = 1500,
        progress = 56,
        placementRemaining = placementRemaining,
        chaseLine = chaseLine,
        chaseGap = chaseGap,
        chasePointsEnabled = chasePointsEnabled,
    )

    private fun kingRankInfo() = RankInfo(
        level = 6,
        name = "台球王者",
        icon = "/static/images/ranks/rank_king.png",
        rankScore = 2850,
        nextLevel = 6,
        nextName = "",
        nextScore = 0,
        progress = 100,
    )

    @Test
    fun growthPathReturnsSixRanksFromKingToBronzeWithAdjacentRangesAndStates() {
        val path = RankExplainRules.growthPath(rankList = rankList, currentLevel = 3, rankScore = 1280)

        assertEquals(6, path.size)
        assertEquals(listOf(6, 5, 4, 3, 2, 1), path.map { it.level })
        assertEquals(
            listOf(
                "2500 分以上",
                "2000–2499 分",
                "1500–1999 分",
                "1000–1499 分",
                "500–999 分",
                "0–499 分",
            ),
            path.map { it.rangeText },
        )

        val stateByLevel = path.associate { it.level to it.state }
        assertEquals(RankGrowthState.CURRENT, stateByLevel[3])
        assertEquals(RankGrowthState.REACHED, stateByLevel[1])
        assertEquals(RankGrowthState.REACHED, stateByLevel[2])
        assertEquals(RankGrowthState.PENDING, stateByLevel[4])
        assertEquals(RankGrowthState.PENDING, stateByLevel[5])
        assertEquals(RankGrowthState.PENDING, stateByLevel[6])
        assertEquals(1, path.count { it.state == RankGrowthState.CURRENT })
        assertEquals("当前", path.first { it.level == 3 }.stateText)
        assertEquals("已达成", path.first { it.level == 1 }.stateText)
        assertEquals("待晋级", path.first { it.level == 6 }.stateText)
    }

    @Test
    fun heroModelComputesProgressMaxPlacementAndChaseGapHint() {
        val hero = RankExplainRules.heroModel(
            rankInfo = goldRankInfo(placementRemaining = 7, chasePointsEnabled = true, chaseLine = 1350, chaseGap = 70),
            rankList = rankList,
        )
        assertNotNull(hero)
        assertFalse(hero!!.isMax)
        assertEquals("铂金大师", hero.nextName)
        assertEquals(280, hero.earned)
        assertEquals(500, hero.span)
        assertEquals(220, hero.remaining)
        assertEquals(56, hero.progressPercent)
        assertEquals(7, hero.placementRemaining)
        assertEquals("本季追分线 1350 分 · 再追 70 分刷新最高", hero.chaseGapHint)

        val atLine = RankExplainRules.heroModel(
            rankInfo = goldRankInfo(chasePointsEnabled = true, chaseLine = 1280, chaseGap = 0),
            rankList = rankList,
        )!!
        assertEquals("本季追分线 1280 分 · 下场赢球即可刷新最高赚追分值", atLine.chaseGapHint)

        val king = RankExplainRules.heroModel(rankInfo = kingRankInfo(), rankList = rankList)!!
        assertTrue(king.isMax)
        assertEquals(100, king.progressPercent)
        assertNull(king.remaining)
        assertNull(king.nextName)
        assertNull(king.earned)
        assertNull(king.span)

        assertNull(RankExplainRules.heroModel(rankInfo = null, rankList = rankList))
    }

    @Test
    fun legacyAndV2ScoringCopyStayAlignedWithSharedRules() {
        val legacyText = ruleText(RankExplainRules.legacyRules)
        assertTrue(legacyText.contains("+8～40"))
        assertTrue(legacyText.contains("+500"))
        assertTrue(legacyText.contains("败方基础扣分"))
        assertTrue(legacyText.contains("第 4～6 场按 30%"))
        assertTrue(legacyText.contains("第 7 场起不计"))
        assertTrue(legacyText.contains("最低 +2"))
        assertTrue(legacyText.contains("单日最多 200 分；输球不计"))
        assertTrue(RankExplainRules.legacyRules.example.formula.contains("+20"))
        assertTrue(RankExplainRules.legacyRules.example.formula.contains("+16"))
        assertFalse(legacyText.contains("失败减免"))

        val v2Text = ruleText(RankExplainRules.ratingV2Rules)
        assertTrue(v2Text.contains("±45"))
        assertTrue(v2Text.contains("+68"))
        assertTrue(v2Text.contains("只扣 21"))
        assertTrue(v2Text.contains("抢 1 为 ±20，抢 3 为 ±35，抢 5 为 ±45，抢 9 为 ±60"))
        assertTrue(v2Text.contains("5:0 与 5:4 分值相同"))
        assertTrue(v2Text.contains("前 10 场为定级赛，涨跌加倍"))
        assertTrue(v2Text.contains("涨跌减半"))
        assertTrue(v2Text.contains("第 3 场按 80%，第 4～6 场按 30%，双方同比例"))
        assertTrue(v2Text.contains("每天最多上涨 500"))
        assertTrue(v2Text.contains("不改变排位分，会员与普通用户规则相同"))
        assertTrue(v2Text.contains("打满 5 场、遇到至少 3 位不同对手"))
        assertTrue(v2Text.contains("不做重置"))
        assertFalse(v2Text.contains("VIP"))
        assertFalse(v2Text.contains("倍率"))
    }

    @Test
    fun rulesSwitchByEffectiveTimeAcrossTimeZones() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val la = ZoneId.of("America/Los_Angeles")
        val effectiveAt = "2026-11-01T00:00:00+08:00"
        val before = instant("2026-10-31T23:59:59+08:00")
        val atEffective = instant("2026-11-01T00:00:00+08:00")

        val scheduledSh = RankExplainRules.rules(1, effectiveAt, now = before, zoneId = shanghai)
        assertEquals(1, scheduledSh.version)
        assertTrue(scheduledSh.notice.contains("2026年11月1日起生效"))
        assertTrue(scheduledSh.notice.contains("重算你的历史排位"))

        val scheduledLa = RankExplainRules.rules(1, effectiveAt, now = before, zoneId = la)
        assertEquals(1, scheduledLa.version)
        assertTrue(scheduledLa.notice.contains("2026年10月31日起生效"))

        val activeSh = RankExplainRules.rules(1, effectiveAt, now = atEffective, zoneId = shanghai)
        assertEquals(2, activeSh.version)
        assertTrue(activeSh.notice.contains("已于2026年11月1日生效"))

        val activeLa = RankExplainRules.rules(1, effectiveAt, now = atEffective, zoneId = la)
        assertEquals(2, activeLa.version)
        assertTrue(activeLa.notice.contains("已于2026年10月31日生效"))

        val unconfigured = RankExplainRules.rules(1, "", now = before, zoneId = shanghai)
        assertEquals(1, unconfigured.version)
        assertEquals("", unconfigured.notice)

        val directV2 = RankExplainRules.rules(2, "", now = before, zoneId = shanghai)
        assertEquals(2, directV2.version)
        assertEquals("", directV2.notice)
    }

    @Test
    fun rankIconsResolveToCdnUrls() {
        val hero = RankExplainRules.heroModel(rankInfo = goldRankInfo(), rankList = rankList)!!
        val path = RankExplainRules.growthPath(rankList = rankList, currentLevel = 3, rankScore = 1280)

        assertEquals(
            "https://cdn.zhuifen.cn/static/images/ranks/rank_gold.png",
            CdnAsset.urlFor(hero.icon),
        )
        assertEquals(
            "https://cdn.zhuifen.cn/static/images/ranks/rank_king.png",
            CdnAsset.urlFor(path.first { it.level == 6 }.icon),
        )
    }

    private fun ruleText(rules: RankRules): String = buildList {
        rules.summaryStats.forEach { add("${it.value} ${it.label}") }
        add(rules.note)
        rules.detailRows.forEach { add("${it.title} ${it.description}") }
        add(rules.example.title)
        add(rules.example.formula)
    }.joinToString(" ")

    private fun instant(text: String): Instant = AppFormat.parseDateTime(text)!!
}
