package cn.dianzaozao.zhuifen.features.match.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/member-replay-view.test.mjs` 与 iOS `MemberReplayViewTests.swift`。 */
class MemberReplayViewTest {

    private val snookerResponse = MatchReplayResponse(
        gameType = 1,
        frameCount = 2,
        summary = ReplaySummary(
            myFrameWins = 1,
            opponentFrameWins = 1,
            myMaxRun = 68,
            opponentMaxRun = 41,
        ),
        frames = listOf(
            ReplayFrame(
                frameNo = 1,
                winner = 1,
                myScore = 72,
                opponentScore = 40,
                durationSeconds = 1260,
                maxDeficit = 12,
                keyTags = listOf("comeback"),
                myMaxRun = 68,
                opponentMaxRun = 20,
                myFoulCount = 1,
                opponentFoulCount = 0,
                myFoulPoints = 4,
                opponentFoulPoints = 0,
                trend = listOf(
                    ReplayTrendPoint(step = 0, diff = 0),
                    ReplayTrendPoint(step = 1, diff = -12),
                    ReplayTrendPoint(step = 2, diff = 6),
                    ReplayTrendPoint(step = 3, diff = 32),
                ),
            ),
            ReplayFrame(
                frameNo = 2,
                winner = 2,
                myScore = 30,
                opponentScore = 61,
                durationSeconds = 45,
                keyTags = listOf("decider"),
                myMaxRun = 18,
                opponentMaxRun = 41,
                trend = emptyList(),
            ),
        ),
    )

    private val nineBallBreakdown = ChasingScoreBreakdown(
        available = true,
        player1 = ChasingScoreSide(
            score = 21,
            normalWins = 3,
            smallGolds = 1,
            bigGolds = 1,
            foulCount = 2,
            foulPointsGiven = 2,
            otherPoints = 0,
        ),
        player2 = ChasingScoreSide(
            score = 15,
            normalWins = 1,
            smallGolds = 2,
            bigGolds = 0,
            foulCount = 1,
            foulPointsGiven = 1,
            otherPoints = 0,
        ),
        events = emptyList(),
        eventsTruncated = false,
    )

    private val nineBallFrame = ReplayFrame(
        frameNo = 1,
        winner = 1,
        myScore = 21,
        opponentScore = 15,
        durationSeconds = 1500,
        maxDeficit = 4,
        myMaxRun = 12,
        opponentMaxRun = 5,
        myFoulCount = 2,
        opponentFoulCount = 1,
        myFoulPoints = 2,
        opponentFoulPoints = 1,
        trend = listOf(
            ReplayTrendPoint(step = 0, diff = 0),
            ReplayTrendPoint(step = 1, diff = -4),
            ReplayTrendPoint(step = 2, diff = 3),
            ReplayTrendPoint(step = 3, diff = 6),
        ),
    )

    private val nineBallResponse = MatchReplayResponse(
        gameType = 2,
        viewerActor = 1,
        frameCount = 3,
        summary = ReplaySummary(
            myMaxRun = 12,
            opponentMaxRun = 5,
            scoreBreakdown = nineBallBreakdown,
        ),
        frames = listOf(nineBallFrame),
    )

    private fun rowLabels(rows: List<ReplaySummaryRow>?): List<List<String>> =
        rows.orEmpty().map { listOf(it.label, it.mine, it.opponent) }

    @Test
    fun lockedReplayCarriesOnlyFrameCountAndPurchaseEntryFollowsComplianceSwitch() {
        val response = MatchReplayResponse(
            gameType = 3,
            locked = true,
            frameCount = 7,
            summary = ReplaySummary(myFrameWins = 4, opponentFrameWins = 3),
            frames = listOf(ReplayFrame(frameNo = 1, winner = 1)),
        )
        val view = MemberReplayView.resolveReplayView(response, canShowPurchase = false)
        assertTrue(view.locked)
        assertEquals(7, view.frameCount)
        assertFalse(view.showPurchase)
        assertTrue(MemberReplayView.resolveReplayView(response, canShowPurchase = true).showPurchase)
        assertFalse(MemberReplayView.resolveReplayView(response).showPurchase)
        assertNull(view.frames)
        assertNull(view.summaryRows)
        assertFalse(view.toString().contains("第 1 局"))
    }

    @Test
    fun snookerReplayShowsFrameScoresBreaksFoulsTagsAndComebackDescription() {
        val view = MemberReplayView.resolveReplayView(snookerResponse)
        assertFalse(view.wholeMatch)
        assertEquals("斯诺克复盘", view.title)
        assertEquals("1 : 1", view.scoreText)
        assertEquals(
            listOf(
                listOf("赢下局数", "1", "1"),
                listOf("单杆最高", "68", "41"),
            ),
            rowLabels(view.summaryRows),
        )

        val frames = view.frames.orEmpty()
        assertEquals(2, frames.size)
        val first = frames[0]
        assertEquals("72 : 40", first.scoreText)
        assertEquals("我赢", first.winnerText)
        assertEquals("21分", first.durationText)
        assertEquals(listOf("逆转局"), first.tags.map { it.label })
        assertEquals("我曾落后 12 分后赢下", first.deficitText)
        assertEquals(listOf("单杆最高", "犯规（次 / 罚分）"), first.details.map { it.label })
        assertEquals(
            ReplayDetailRow(label = "犯规（次 / 罚分）", mine = "1 / 4", opponent = "0 / 0"),
            first.details[1],
        )
        assertTrue(first.trend.hasData)

        val second = frames[1]
        assertEquals("对手赢", second.winnerText)
        assertEquals("45秒", second.durationText)
        assertEquals("赢家从未落后时没有落后描述", "", second.deficitText)
        assertFalse(second.trend.hasData)
        assertEquals(listOf(1, 2), view.keyFrames.orEmpty().map { it.frameNo })
        assertEquals("", view.notice)
        assertEquals(true, view.hasDetail)
    }

    @Test
    fun nineBallChaseReplaysWholeMatchInsteadOfPerFrameResults() {
        val view = MemberReplayView.resolveReplayView(nineBallResponse)
        assertTrue(view.wholeMatch)
        assertEquals("21 : 15", view.scoreText)
        assertEquals(
            listOf(
                listOf("总分", "21", "15"),
                listOf("普胜", "3", "1"),
                listOf("小金", "1", "2"),
                listOf("大金", "1", "0"),
                listOf("犯规", "2", "1"),
                listOf("犯规送分", "2", "1"),
                listOf("最大连续得分", "12", "5"),
            ),
            rowLabels(view.summaryRows),
        )
        assertFalse(view.summaryRows.orEmpty().any { it.label.contains("赢下局数") })
        assertEquals(emptyList<ReplaySummaryRow>(), view.winTypeRows)
        assertEquals(emptyList<ReplaySequenceItem>(), view.sequence)
        assertEquals(emptyList<ReplayFrameView>(), view.keyFrames)

        val frames = view.frames.orEmpty()
        assertEquals(1, frames.size)
        val frame = frames[0]
        assertEquals("整场走势", frame.title)
        assertEquals("", frame.winTypeText)
        assertEquals(emptyList<ReplayTag>(), frame.tags)
        assertFalse(frame.isKey)
        assertEquals("我赢", frame.winnerText)
        assertEquals("21 : 15", frame.scoreText)
        assertEquals("25分", frame.durationText)
        assertEquals("我曾落后 4 分后赢下", frame.deficitText)
        assertTrue(frame.trend.hasData)
        assertEquals("", view.notice)
        assertEquals(true, view.hasDetail)
        assertEquals(false, view.empty)
    }

    @Test
    fun nineBallChaseSwapsComparisonForPlayer2Perspective() {
        val view = MemberReplayView.resolveReplayView(
            MatchReplayResponse(
                gameType = 2,
                viewerActor = 2,
                frameCount = 3,
                summary = ReplaySummary(
                    myMaxRun = 12,
                    opponentMaxRun = 5,
                    scoreBreakdown = nineBallBreakdown,
                ),
                frames = listOf(
                    ReplayFrame(
                        frameNo = 1,
                        winner = 2,
                        myScore = 15,
                        opponentScore = 21,
                        durationSeconds = 1500,
                        maxDeficit = 4,
                        myMaxRun = 12,
                        opponentMaxRun = 5,
                    ),
                ),
            ),
        )
        assertEquals("15 : 21", view.scoreText)
        assertEquals(
            listOf(
                listOf("总分", "15", "21"),
                listOf("普胜", "1", "3"),
                listOf("小金", "2", "1"),
                listOf("大金", "0", "1"),
            ),
            rowLabels(view.summaryRows).take(4),
        )
        assertEquals("对手赢", view.frames?.firstOrNull()?.winnerText)
        assertEquals(emptyList<ReplayDetailRow>(), view.frames?.firstOrNull()?.details)
        assertEquals("最大连续得分", view.summaryRows?.lastOrNull()?.label)
    }

    @Test
    fun nineBallChaseSaysWhyOnlyTotalScoreIsShown() {
        val frameOnly = MemberReplayView.resolveReplayView(nineBallResponse.copy(frameOnly = true))
        assertEquals("这场对局的记分记录不完整，只显示总分。", frameOnly.notice)
        assertEquals(false, frameOnly.hasDetail)

        val truncated = MemberReplayView.resolveReplayView(
            nineBallResponse.copy(detailTruncated = true, frameOnly = true),
        )
        assertEquals("这场对局的记录太长，只显示总分。", truncated.notice)
        assertEquals(false, truncated.hasDetail)
    }

    @Test
    fun lockedNineBallChaseListsWholeMatchFeaturesWithoutFrameCounts() {
        val view = MemberReplayView.resolveReplayView(
            MatchReplayResponse(gameType = 2, locked = true, frameCount = 7),
            canShowPurchase = true,
        )
        assertTrue(view.wholeMatch)
        assertEquals(7, view.frameCount)
        assertTrue(view.showPurchase)
        assertEquals(
            listOf(
                "整场走势：谁领先、什么时候被追上",
                "双方普胜、小金、大金次数对照",
                "犯规次数与送分",
                "最大连续得分",
            ),
            view.features,
        )
        assertFalse(view.toString().contains("局数"))
    }

    @Test
    fun chineseEightBallShowsWinSequenceLongestStreakWinTypesAndNoScorePerFrame() {
        val view = MemberReplayView.resolveReplayView(
            MatchReplayResponse(
                gameType = 3,
                frameCount = 8,
                summary = ReplaySummary(
                    myFrameWins = 5,
                    opponentFrameWins = 3,
                    myLongestStreak = 4,
                    opponentLongestStreak = 2,
                    winTypeStats = listOf(
                        ReplayWinTypeStat(winType = "normal", label = "普胜", myCount = 3, opponentCount = 3),
                        ReplayWinTypeStat(winType = "break_clear", label = "炸清", myCount = 2, opponentCount = 0),
                    ),
                ),
                frames = listOf(
                    ReplayFrame(frameNo = 1, winner = 1, myScore = 1, winType = "normal"),
                    ReplayFrame(frameNo = 2, winner = 2, opponentScore = 1, winType = "break_clear"),
                    ReplayFrame(frameNo = 3, winner = 1, myScore = 1, winType = "normal", keyTags = listOf("decider")),
                ),
            ),
        )
        assertEquals(listOf("me", "opponent", "me"), view.sequence.orEmpty().map { it.winner })
        assertFalse(view.wholeMatch)
        assertEquals(listOf("赢下局数", "最长连胜（局）"), view.summaryRows.orEmpty().map { it.label })
        assertEquals(
            listOf(
                ReplaySummaryRow(label = "普胜", mine = "3", opponent = "3"),
                ReplaySummaryRow(label = "炸清", mine = "2", opponent = "0"),
            ),
            view.winTypeRows,
        )
        assertEquals("", view.frames?.get(0)?.scoreText)
        assertEquals("炸清", view.frames?.get(1)?.winTypeText)
        assertEquals(listOf(3), view.keyFrames.orEmpty().map { it.frameNo })
    }

    @Test
    fun aFrameLostByGivingUpTheMatchUsesTheNameTheServerSends() {
        val view = MemberReplayView.resolveReplayView(
            MatchReplayResponse(
                gameType = 4,
                frameCount = 2,
                summary = ReplaySummary(
                    myFrameWins = 1,
                    opponentFrameWins = 1,
                    winTypeStats = listOf(
                        ReplayWinTypeStat(winType = "normal", label = "普胜", myCount = 1, opponentCount = 0),
                        ReplayWinTypeStat(winType = "match_concession", label = "整场认输", myCount = 0, opponentCount = 1),
                    ),
                ),
                frames = listOf(
                    ReplayFrame(frameNo = 1, winner = 1, myScore = 1, winType = "normal"),
                    ReplayFrame(frameNo = 2, winner = 2, opponentScore = 1, winType = "match_concession"),
                ),
            ),
        )
        assertEquals(listOf("普胜", "整场认输"), view.frames.orEmpty().map { it.winTypeText })
    }

    @Test
    fun frameOnlyAndTruncatedReplaysSayWhyThereIsNoPerFrameDetail() {
        val frameOnly = MemberReplayView.resolveReplayView(
            MatchReplayResponse(
                gameType = 1,
                frameCount = 1,
                frameOnly = true,
                summary = ReplaySummary(myFrameWins = 1),
                frames = listOf(ReplayFrame(frameNo = 1, winner = 1, myScore = 60, opponentScore = 20)),
            ),
        )
        assertTrue(frameOnly.notice?.contains("没有逐杆记录") == true)
        assertEquals(false, frameOnly.hasDetail)

        val truncated = MemberReplayView.resolveReplayView(
            MatchReplayResponse(
                gameType = 2,
                frameCount = 1,
                frameOnly = true,
                detailTruncated = true,
                frames = listOf(ReplayFrame(frameNo = 1, winner = 2)),
            ),
        )
        assertTrue(truncated.notice?.contains("记录太长") == true)
        assertEquals(false, truncated.hasDetail)

        val none = MemberReplayView.resolveReplayView(MatchReplayResponse(gameType = 3, frames = emptyList()))
        assertEquals(true, none.empty)
    }

    @Test
    fun trendColumnsAreCenteredOnZeroWithHeightsNormalizedToLargestGap() {
        val trend = MemberReplayView.buildTrendColumns(
            listOf(
                ReplayTrendPoint(step = 0, diff = 0),
                ReplayTrendPoint(step = 1, diff = 20),
                ReplayTrendPoint(step = 2, diff = -10),
                ReplayTrendPoint(step = 3, diff = 5),
            ),
        )
        assertTrue(trend.hasData)
        assertEquals(20, trend.maxAbs)
        assertEquals(listOf("flat", "up", "down", "up"), trend.columns.map { it.direction })
        assertEquals(listOf(0.0, 100.0, 50.0, 25.0), trend.columns.map { it.heightPercent })

        assertFalse(MemberReplayView.buildTrendColumns(listOf(ReplayTrendPoint())).hasData)
        assertFalse(
            MemberReplayView.buildTrendColumns(
                listOf(ReplayTrendPoint(step = 0, diff = 0), ReplayTrendPoint(step = 1, diff = 0)),
            ).hasData,
        )
        assertFalse(MemberReplayView.buildTrendColumns(null).hasData)

        val many = MemberReplayView.buildTrendColumns((0 until 120).map { ReplayTrendPoint(step = it, diff = it - 60) })
        assertEquals(MemberReplayView.MAX_TREND_COLUMNS, many.columns.size)
    }

    @Test
    fun frameSequenceAndDurationHelpersAreDefensiveAboutMissingValues() {
        assertEquals(
            listOf(
                ReplaySequenceItem(frameNo = 1, winner = "me"),
                ReplaySequenceItem(frameNo = 2, winner = "none"),
                ReplaySequenceItem(frameNo = 0, winner = "none"),
            ),
            MemberReplayView.buildFrameSequence(
                listOf(
                    ReplayFrame(frameNo = 1, winner = 1),
                    ReplayFrame(frameNo = 2, winner = 0),
                    ReplayFrame(),
                ),
            ),
        )
        assertEquals(
            listOf("", "", "45秒", "1分", "1分1秒", "21分"),
            listOf(0, null, 45, 60, 61, 1260).map { MemberReplayView.formatFrameDuration(it) },
        )
    }
}
