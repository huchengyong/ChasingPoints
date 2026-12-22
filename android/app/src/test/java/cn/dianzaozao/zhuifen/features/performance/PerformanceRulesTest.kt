package cn.dianzaozao.zhuifen.features.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceRulesTest {
    @Test
    fun ratingViewShowsExactValuesBoundsAndEmptyState() {
        assertEquals(
            PerformanceRatingView(available = true, value = "1678", qualifier = "", text = "1678"),
            PerformanceRules.resolveRatingView(PerformanceRating(rating = 1678, bound = null)),
        )
        assertEquals(
            PerformanceRatingView(available = true, value = "2415", qualifier = "至少", text = "至少2415"),
            PerformanceRules.resolveRatingView(PerformanceRating(rating = 2415, bound = "at_least")),
        )
        assertEquals(
            PerformanceRatingView(available = true, value = "0", qualifier = "至多", text = "至多0"),
            PerformanceRules.resolveRatingView(PerformanceRating(rating = 0, bound = "at_most")),
        )
        assertEquals(
            PerformanceRatingView(available = false, value = "", qualifier = "", text = "—"),
            PerformanceRules.resolveRatingView(null),
        )
    }

    @Test
    fun sampleCountsAreCappedAtServerLimitAndNeverNegative() {
        assertEquals("0", PerformanceRules.formatSampleCount(0))
        assertEquals("37", PerformanceRules.formatSampleCount(37))
        assertEquals("200+", PerformanceRules.formatSampleCount(200))
        assertEquals("200+", PerformanceRules.formatSampleCount(999))
        assertEquals("0", PerformanceRules.formatSampleCount(-3))
    }

    @Test
    fun summaryViewExplainsActualVersusExpectedWins() {
        val better = PerformanceRules.resolveSummaryView(
            PerformanceSummary(
                wins = 14,
                expectedWins = 11.2,
                winsDiff = 2.8,
                rating = PerformanceRating(rating = 1720, bound = null),
            ),
            sampleCount = 20,
        )
        assertEquals(PerformanceTone.UP, better.tone)
        assertEquals("+2.8", better.diffText)
        assertEquals("11.2", better.expectedText)
        assertEquals(14, better.wins)
        assertEquals("1720", better.rating.text)
        assertTrue(better.headline.contains("更好"))

        val worse = PerformanceRules.resolveSummaryView(
            PerformanceSummary(wins = 8, expectedWins = 9.5, winsDiff = -1.5, rating = null),
            sampleCount = 12,
        )
        assertEquals(PerformanceTone.DOWN, worse.tone)
        assertEquals("-1.5", worse.diffText)
        assertFalse(worse.rating.available)
        assertTrue(worse.ratingHint.contains("样本不足 5 场"))

        val flat = PerformanceRules.resolveSummaryView(
            PerformanceSummary(
                wins = 9,
                expectedWins = 9.2,
                winsDiff = -0.2,
                rating = PerformanceRating(rating = 1500, bound = null),
            ),
            sampleCount = 20,
        )
        assertEquals(PerformanceTone.FLAT, flat.tone)
        assertEquals("-0.2", flat.diffText)

        // 四舍五入后为 0 时不带正负号。
        assertEquals(
            "0.0",
            PerformanceRules.resolveSummaryView(
                PerformanceSummary(wins = 9, expectedWins = 9.004, winsDiff = -0.004, rating = null),
                sampleCount = 9,
            ).diffText,
        )
        assertFalse(PerformanceRules.resolveSummaryView(null, sampleCount = 3).available)
    }

    @Test
    fun monthChartScalesBarsAndEndOfMonthDotsOnSharedAxis() {
        val chart = PerformanceRules.buildMonthChart(
            listOf(
                month("2026-05", samples = 0, rating = null, end = 0),
                month("2026-06", samples = 8, rating = 1500, end = 1480),
                month("2026-07", samples = 6, rating = 1700, end = 1620),
                month("2026-08", samples = 2, rating = null, end = 1630),
                month("2026-09", samples = 5, rating = 1900, end = 1700, bound = "at_least", incomplete = false),
                month("2026-10", samples = 4, rating = 1600, end = 1710),
            ),
        )

        assertTrue(chart.hasData)
        assertEquals(6, chart.bars.size)
        assertEquals(listOf("5月", "6月", "7月", "8月", "9月", "10月"), chart.bars.map { it.label })
        assertEquals(true, chart.bars.last().isCurrent)
        assertEquals(1, chart.bars.count { it.isCurrent })

        val may = chart.bars[0]
        val june = chart.bars[1]
        val july = chart.bars[2]
        val august = chart.bars[3]
        val september = chart.bars[4]
        val october = chart.bars[5]

        assertEquals(PerformanceMonthStatus.INSUFFICIENT, may.status)
        assertEquals(0.0, may.heightPercent, 0.0001)
        assertNull("没有排位分就没有点", may.dotPercent)
        assertEquals("样本不足", august.note)
        assertTrue("没有表现分的月份仍可展示月末排位分", (august.dotPercent ?: 0.0) > 0.0)
        assertEquals("至少", september.qualifier)
        assertTrue(june.heightPercent < july.heightPercent)
        assertTrue(july.heightPercent < september.heightPercent)
        assertTrue(october.heightPercent < july.heightPercent)
        assertTrue(october.heightPercent > june.heightPercent)

        for (bar in chart.bars) {
            assertTrue(bar.heightPercent in 0.0..100.0)
            bar.dotPercent?.let { dot ->
                assertTrue(dot in 0.0..100.0)
            }
        }
        assertEquals(0, chart.scaleMin % 100)
        assertEquals(0, chart.scaleMax % 100)
    }

    @Test
    fun monthTruncatedByReadCapIsMarkedIncompleteAndNeverDrawnAsBar() {
        val chart = PerformanceRules.buildMonthChart(
            listOf(
                month("2026-09", samples = 12, rating = null, end = 1500, incomplete = true),
                // 即使误带了表现分，也不能把残缺数据画成水平。
                month("2026-10", samples = 12, rating = 1800, end = 1520, incomplete = true),
            ),
        )

        assertEquals(
            listOf(PerformanceMonthStatus.INCOMPLETE, PerformanceMonthStatus.INCOMPLETE),
            chart.bars.map { it.status },
        )
        assertEquals(listOf(0.0, 0.0), chart.bars.map { it.heightPercent })
        assertEquals(listOf("数据不全", "数据不全"), chart.bars.map { it.note })
        assertNull(chart.bars[1].ratingValue)
    }

    @Test
    fun monthChartReportsNoDataWhenThereIsNothingToDraw() {
        assertFalse(PerformanceRules.buildMonthChart(emptyList()).hasData)
        assertFalse(PerformanceRules.buildMonthChart(null).hasData)
        assertFalse(
            PerformanceRules.buildMonthChart(
                listOf(month("2026-10", samples = 1, rating = null, end = 0)),
            ).hasData,
        )
    }

    @Test
    fun singleFlatSeriesStillGetsUsableScale() {
        val chart = PerformanceRules.buildMonthChart(
            listOf(month("2026-10", samples = 6, rating = 1500, end = 1500)),
        )

        assertTrue(chart.scaleMax - chart.scaleMin >= 200)
        assertTrue(chart.bars[0].heightPercent > 0.0)
        assertTrue(chart.bars[0].heightPercent < 100.0)
    }

    @Test
    fun notableMatchesDescribeOpponentAndPreMatchExpectation() {
        val best = PerformanceRules.resolveNotableMatchView(
            PerformanceMatchItem(
                matchId = 9L,
                opponentName = "老王",
                opponentAvatar = "a.png",
                opponentBeforeScore = 1800,
                expectedWinRate = 23.5,
                playedAt = "2026-10-01 20:00:00",
            ),
            kind = PerformanceNotableKind.BEST_WIN,
        )
        assertEquals("最佳胜利", best?.title)
        assertEquals("击败 老王", best?.headline)
        assertTrue(best?.detail?.contains("1800") == true)
        assertTrue(best?.detail?.contains("只有 23.5%") == true)
        assertEquals(9L, best?.matchId)

        val loss = PerformanceRules.resolveNotableMatchView(
            PerformanceMatchItem(
                matchId = 10L,
                opponentName = "",
                opponentAvatar = "",
                opponentBeforeScore = 1300,
                expectedWinRate = 80.0,
                playedAt = "",
            ),
            kind = PerformanceNotableKind.WORST_LOSS,
        )
        assertEquals("爆冷失利", loss?.title)
        assertEquals("负于 对手", loss?.headline)
        assertTrue(loss?.detail?.contains("有 80%") == true)
        assertNull(PerformanceRules.resolveNotableMatchView(null, kind = PerformanceNotableKind.BEST_WIN))
    }

    @Test
    fun lockedViewUsesServerSampleCountAndComplianceSwitch() {
        val response = lockedResponse(sampleCount = 200, samples = 6, rating = 1678, bound = null)
        val hidden = PerformanceRules.resolveLockedView(response, canShowPurchase = false)
        assertFalse(hidden.showPurchase)
        assertEquals("200+", hidden.sampleText)
        assertTrue(hidden.preview.available)
        assertEquals("1678", hidden.preview.ratingText)
        assertEquals("10月", hidden.preview.monthText)
        assertTrue(hidden.preview.hint.contains("6 场"))
        assertEquals(4, hidden.features.size)
        assertTrue(PerformanceRules.resolveLockedView(response, canShowPurchase = true).showPurchase)
        assertFalse("默认不展示开通入口", PerformanceRules.resolveLockedView(response, canShowPurchase = false).showPurchase)

        val sparse = PerformanceRules.resolveLockedView(
            lockedResponse(sampleCount = 2, samples = 2, rating = null, bound = null),
            canShowPurchase = false,
        )
        assertFalse(sparse.preview.available)
        assertEquals("—", sparse.preview.ratingText)
        assertTrue(sparse.preview.hint.contains("满 3 场"))

        val bounded = PerformanceRules.resolveLockedView(
            lockedResponse(sampleCount = 5, samples = 3, rating = 2300, bound = "at_least"),
            canShowPurchase = false,
        )
        assertEquals("至少", bounded.preview.qualifier)

        val none = PerformanceRules.resolveLockedView(
            PerformanceResponse(
                success = true,
                gameType = 3,
                locked = true,
                sampleCount = 0,
                monthPreview = null,
                summary = null,
                bestWin = null,
                worstLoss = null,
                months = null,
            ),
            canShowPurchase = false,
        )
        assertFalse(none.hasSamples)
        assertFalse(none.preview.available)
        assertEquals("本月", none.preview.monthText)
    }

    @Test
    fun lockedViewNeverCarriesAnalysisNumbersBeyondServerPreview() {
        val response = PerformanceResponse(
            success = true,
            gameType = 3,
            locked = true,
            sampleCount = 12,
            monthPreview = PerformanceMonthPreview(month = "2026-10", sampleCount = 3, rating = null),
            summary = PerformanceSummary(
                wins = 9,
                expectedWins = 7.0,
                winsDiff = 2.0,
                rating = PerformanceRating(rating = 1800, bound = null),
            ),
            bestWin = PerformanceMatchItem(
                matchId = 1L,
                opponentName = "老王",
                opponentAvatar = "",
                opponentBeforeScore = 1800,
                expectedWinRate = 20.0,
                playedAt = "",
            ),
            worstLoss = null,
            months = listOf(month("2026-10", samples = 4, rating = 1800, end = 1600)),
        )

        val view = PerformanceRules.resolveLockedView(response, canShowPurchase = false)

        assertEquals("12", view.sampleText)
        assertFalse(view.preview.available)
        assertEquals("—", view.preview.ratingText)
    }

    @Test
    fun invalidationVersionCombinesRankAndMemberScopes() {
        assertEquals("2:1", PerformanceRules.version(rankVersion = 2, memberVersion = 1))
        assertEquals("0:0", PerformanceRules.version(rankVersion = 0, memberVersion = 0))
        assertNotEquals(
            PerformanceRules.version(rankVersion = 1, memberVersion = 0),
            PerformanceRules.version(rankVersion = 0, memberVersion = 1),
        )
    }

    @Test
    fun chartFootnoteExplainsMinimumSamplesPerMonth() {
        assertTrue(PerformanceRules.monthFootnote.contains("满 3 场"))
    }

    private fun month(
        month: String,
        samples: Int,
        rating: Int?,
        end: Int,
        bound: String? = null,
        incomplete: Boolean? = null,
    ): PerformanceMonthItem = PerformanceMonthItem(
        month = month,
        sampleCount = samples,
        rating = rating?.let { PerformanceRating(rating = it, bound = bound) },
        endRankScore = end,
        incomplete = incomplete,
    )

    private fun lockedResponse(
        sampleCount: Int,
        samples: Int,
        rating: Int?,
        bound: String?,
    ): PerformanceResponse = PerformanceResponse(
        success = true,
        gameType = 3,
        locked = true,
        sampleCount = sampleCount,
        monthPreview = PerformanceMonthPreview(
            month = "2026-10",
            sampleCount = samples,
            rating = rating?.let { PerformanceRating(rating = it, bound = bound) },
        ),
        summary = null,
        bestWin = null,
        worstLoss = null,
        months = null,
    )
}
