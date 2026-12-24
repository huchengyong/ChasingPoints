package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.features.vitalitychase.MatchChasePointsInfo
import cn.dianzaozao.zhuifen.features.vitalitychase.MatchVitalityChaseCardRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/match-detail.test.mjs` 与 iOS `MatchDetailRulesTests.swift`。 */
class MatchDetailRulesTest {
    private val json = ApiClient.defaultJson()

    private val chasingBreakdown = ChasingScoreBreakdown(
        available = true,
        player1 = ChasingScoreSide(
            score = 16,
            normalWins = 2,
            smallGolds = 1,
            bigGolds = 0,
            foulCount = 3,
            foulPointsGiven = 3,
            otherPoints = 0,
        ),
        player2 = ChasingScoreSide(
            score = 13,
            normalWins = 0,
            smallGolds = 0,
            bigGolds = 1,
            foulCount = 1,
            foulPointsGiven = 1,
            otherPoints = 0,
        ),
        events = listOf(
            ChasingScoreEvent(
                seq = 1,
                kind = "big_gold",
                scorer = 2,
                points = 10,
                player1Score = 5,
                player2Score = 10,
                createdAt = "2026-11-10 12:00:03",
            ),
            ChasingScoreEvent(
                seq = 2,
                kind = "foul",
                scorer = 1,
                points = 1,
                player1Score = 11,
                player2Score = 10,
                createdAt = "2026-11-10 12:00:04",
            ),
        ),
        eventsTruncated = false,
    )

    private val chasingMatch = LiveMatchSnapshot(
        player1Id = 1L,
        player2Id = 2L,
        player1Name = "创建者",
        player2Name = "当前用户",
        player1Score = 16,
        player2Score = 13,
        gameType = 2,
        status = 2,
        scoreBreakdown = chasingBreakdown,
    )

    @Test
    fun historyMatchDetailUsesPublicDetailDataWithoutShowingSpectateBadge() {
        assertTrue(MatchDetailRules.shouldUsePublicMatchDetail(source = "history"))
        assertFalse(MatchDetailRules.shouldShowSpectateBadge(mode = ""))
    }

    @Test
    fun spectateMatchDetailUsesPublicDetailDataAndShowsSpectateBadge() {
        assertTrue(MatchDetailRules.shouldUsePublicMatchDetail(mode = "spectate"))
        assertTrue(MatchDetailRules.shouldShowSpectateBadge(mode = "spectate"))
    }

    @Test
    fun normalizeMapsPrivateDetailFieldsIntoDisplayFields() {
        val data = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                myScore = 7,
                opponentScore = 5,
                myName = "张三",
                opponentName = "李四",
                myAvatar = "a.png",
                opponentAvatar = "b.png",
                gameType = 2,
                status = 2,
            ),
        )
        val match = data.matchData

        assertEquals(7, match.player1Score)
        assertEquals(5, match.player2Score)
        assertEquals(2, match.gameType)
        assertEquals(2, match.status)
        assertEquals(0L, match.durationSeconds)
        assertEquals(1, match.currentRound)
        assertEquals(0, match.totalRounds)
        assertEquals("", match.viewerRole)
        assertFalse(match.refereeBound)
        assertEquals(0L, match.refereeUserId)
        assertEquals("", match.refereeName)
        assertEquals("", match.refereeAvatar)
        assertEquals("", match.refereeJoinedAt)
        assertEquals(0L, match.refereeDurationSeconds)
        assertEquals(0L, match.completedByUserId)
        assertEquals("unknown", match.completionSource)
        assertEquals(MatchDetailSide(name = "张三", avatar = "a.png", vipLevel = 0, rankLevel = 0), data.player1Info)
        assertEquals(MatchDetailSide(name = "李四", avatar = "b.png", vipLevel = 0, rankLevel = 0), data.player2Info)
    }

    @Test
    fun normalizeKeepsEachSideMemberIdentityNextToItsOwnAvatar() {
        val data = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                myName = "张三",
                opponentName = "李四",
                myAvatar = "a.png",
                opponentAvatar = "b.png",
                myVipLevel = 0,
                myRankLevel = 0,
                opponentVipLevel = 5,
                opponentRankLevel = 4,
            ),
        )

        assertEquals(listOf(0, 0), listOf(data.player1Info.vipLevel, data.player1Info.rankLevel))
        assertEquals(listOf(5, 4), listOf(data.player2Info.vipLevel, data.player2Info.rankLevel))
    }

    @Test
    fun normalizeSwapsMemberIdentityWithAvatarForOtherPerspective() {
        val data = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                player1Id = 1L,
                player2Id = 2L,
                player1Name = "创建者",
                player2Name = "当前用户",
                player1Avatar = "p1.png",
                player2Avatar = "p2.png",
                player1VipLevel = 3,
                player1RankLevel = 2,
                player2VipLevel = 0,
                player2RankLevel = 0,
            ),
            perspectiveUserId = 2L,
        )

        assertEquals("p2.png", data.player1Info.avatar)
        assertEquals(0, data.player1Info.vipLevel)
        assertEquals("p1.png", data.player2Info.avatar)
        assertEquals(listOf(3, 2), listOf(data.player2Info.vipLevel, data.player2Info.rankLevel))
    }

    @Test
    fun normalizeTreatsMissingMemberFieldsAsNonMembers() {
        val data = MatchDetailRules.normalize(
            LiveMatchSnapshot(player1Id = 1L, player2Id = 2L, player1Name = "A", player2Name = "B"),
        )
        assertEquals(listOf(0, 0), listOf(data.player1Info.vipLevel, data.player2Info.vipLevel))
    }

    @Test
    fun normalizeKeepsRefereeIdentityAndCompletionAttribution() {
        val match = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                player1Score = 5,
                player2Score = 3,
                gameType = 3,
                status = 2,
                viewerRole = "referee",
                refereeBound = true,
                refereeUserId = 3L,
                refereeName = "裁判丙",
                refereeAvatar = "referee.png",
                refereeJoinedAt = "2026-07-22T14:00:00+08:00",
                refereeDurationSeconds = 600L,
                completedByUserId = 3L,
                completionSource = "referee",
            ),
        ).matchData

        assertEquals("referee", match.viewerRole)
        assertEquals("裁判丙", match.refereeName)
        assertEquals("referee.png", match.refereeAvatar)
        assertEquals("referee", match.completionSource)
    }

    @Test
    fun normalizeConvertsPublicRoundsToRequestedUserPerspective() {
        val data = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                player1Id = 1L,
                player1Name = "创建者",
                player1Score = 66,
                player2Id = 2L,
                player2Name = "当前用户",
                player2Score = 52,
                rounds = listOf(
                    MatchRoundRecord(roundNumber = 1, player1Score = 21, player2Score = 0, winner = 1),
                    MatchRoundRecord(roundNumber = 2, player1Score = 21, player2Score = 10, winner = 2),
                ),
            ),
            perspectiveUserId = 2L,
        )

        assertEquals("当前用户", data.player1Info.name)
        assertEquals("创建者", data.player2Info.name)
        assertEquals(52, data.matchData.player1Score)
        assertEquals(66, data.matchData.player2Score)
        assertEquals(listOf("0-21", "10-21"), data.roundRecords.map { "${it.player1Score}-${it.player2Score}" })
        assertEquals(listOf("loss", "win"), data.roundRecords.map { it.result })
        assertEquals(listOf("负", "胜"), data.roundRecords.map { it.resultText })
    }

    @Test
    fun normalizeSwapsParticipantRoundRecordsOnceForPlayerTwo() {
        val rounds = listOf(
            MatchRoundRecord(roundNumber = 1, player1Score = 21, player2Score = 10, winner = 1),
            MatchRoundRecord(roundNumber = 2, player1Score = 33, player2Score = 21, winner = 2),
            MatchRoundRecord(roundNumber = 3, player1Score = 8, player2Score = 60, winner = 2),
        )
        val asPlayer2 = MatchDetailRules.normalize(
            LiveMatchSnapshot(isPlayer1 = false, viewerRole = "player2", rounds = rounds),
        )
        assertEquals(listOf("10-21", "21-33", "60-8"), asPlayer2.roundRecords.map { "${it.player1Score}-${it.player2Score}" })
        assertEquals(listOf(2, 1, 1), asPlayer2.roundRecords.map { it.winner })
        assertEquals(listOf("loss", "win", "win"), asPlayer2.roundRecords.map { it.result })
        assertEquals(listOf("负", "胜", "胜"), asPlayer2.roundRecords.map { it.resultText })
        assertTrue(asPlayer2.roundRecordsSwapped)

        val withPerspective = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                isPlayer1 = false,
                viewerRole = "player2",
                player1Id = 1L,
                player2Id = 2L,
                rounds = rounds,
            ),
            perspectiveUserId = 2L,
        )
        assertEquals(listOf("10-21", "21-33", "60-8"), withPerspective.roundRecords.map { "${it.player1Score}-${it.player2Score}" })
    }

    @Test
    fun normalizeKeepsRoundRecordsForPlayerOneAndReferees() {
        val rounds = listOf(MatchRoundRecord(roundNumber = 1, player1Score = 21, player2Score = 10, winner = 1))
        val asPlayer1 = MatchDetailRules.normalize(
            LiveMatchSnapshot(isPlayer1 = true, viewerRole = "player1", rounds = rounds),
        )
        assertEquals(listOf(listOf(21, 10)), asPlayer1.roundRecords.map { listOf(it.player1Score, it.player2Score) })
        assertEquals(listOf("胜"), asPlayer1.roundRecords.map { it.resultText })
        assertFalse(asPlayer1.roundRecordsSwapped)

        val asReferee = MatchDetailRules.normalize(
            LiveMatchSnapshot(isPlayer1 = false, viewerRole = "referee", rounds = rounds),
        )
        assertEquals(listOf(listOf(21, 10)), asReferee.roundRecords.map { listOf(it.player1Score, it.player2Score) })
        assertEquals(listOf("胜"), asReferee.roundRecords.map { it.resultText })
        assertFalse(asReferee.roundRecordsSwapped)
    }

    @Test
    fun normalizeRoundRecordsLabelsOnlyFourNineBallWinTypes() {
        val records = MatchDetailRules.normalizeRoundRecords(
            listOf(
                MatchRoundRecord(roundNumber = 1, winner = 1, winType = "break_clear"),
                MatchRoundRecord(roundNumber = 2, winner = 1, winType = "continue_clear"),
                MatchRoundRecord(roundNumber = 3, winner = 2, winType = "small_gold"),
                MatchRoundRecord(roundNumber = 4, winner = 2, winType = "big_gold"),
                MatchRoundRecord(roundNumber = 5, winner = 1, winType = "normal"),
                MatchRoundRecord(roundNumber = 6, winner = 1, winType = null),
                MatchRoundRecord(roundNumber = 7, winner = 1, winType = ""),
                MatchRoundRecord(roundNumber = 8, winner = 1, winType = "snooker_century"),
            ),
        )

        assertEquals(listOf("炸清", "接清", "小金", "大金", "", "", "", ""), records.map { it.winTypeLabel })
        assertEquals(
            listOf("break_clear", "continue_clear", "small_gold", "big_gold", "normal", "", "", "snooker_century"),
            records.map { it.winType },
        )
    }

    @Test
    fun theFrameThatEndsAPoolMatchByGivingUpSaysSoWhileSnookerRowsStayBlank() {
        listOf(3 to "整场认输", 4 to "整场认输", 1 to "").forEach { (gameType, label) ->
            val data = MatchDetailRules.normalize(
                LiveMatchSnapshot(
                    gameType = gameType,
                    isPlayer1 = true,
                    rounds = listOf(
                        MatchRoundRecord(roundNumber = 8, player1Score = 3, player2Score = 7, winner = 2, winType = "match_concession"),
                    ),
                ),
            )
            assertEquals(listOf(label), data.roundRecords.map { it.winTypeLabel })
            assertEquals(listOf(listOf(3, 7)), data.roundRecords.map { listOf(it.player1Score, it.player2Score) })
        }
    }

    @Test
    fun normalizeKeepsWinTypeAttachedToSwappedRound() {
        val data = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                isPlayer1 = false,
                viewerRole = "player2",
                rounds = listOf(
                    MatchRoundRecord(roundNumber = 1, player1Score = 21, player2Score = 10, winner = 1, winType = "break_clear"),
                    MatchRoundRecord(roundNumber = 2, player1Score = 10, player2Score = 21, winner = 2, winType = "big_gold"),
                ),
            ),
        )

        assertEquals(listOf(2, 1), data.roundRecords.map { it.winner })
        assertEquals(listOf("break_clear", "big_gold"), data.roundRecords.map { it.winType })
        assertEquals(listOf("炸清", "大金"), data.roundRecords.map { it.winTypeLabel })
    }

    @Test
    fun normalizeReportsNeutralRoundRecordsForRefereesSpectatorsAndPublicDetail() {
        val asPlayer1 = MatchDetailRules.normalize(LiveMatchSnapshot(isPlayer1 = true, viewerRole = "player1"))
        assertFalse(asPlayer1.roundRecordsNeutral)

        val asReferee = MatchDetailRules.normalize(LiveMatchSnapshot(isPlayer1 = false, viewerRole = "referee"))
        assertTrue(asReferee.roundRecordsNeutral)

        val publicDetail = MatchDetailRules.normalize(LiveMatchSnapshot(player1Id = 1L, player2Id = 2L))
        assertTrue(publicDetail.roundRecordsNeutral)
    }

    @Test
    fun normalizeMapsChasingBreakdownForPlayerTwoWithSwappedSides() {
        val view = MatchDetailRules.normalize(chasingMatch, perspectiveUserId = 2L).scoreBreakdown!!

        assertEquals(listOf("我", "对手"), listOf(view.leftLabel, view.rightLabel))
        assertEquals(listOf(13, 16), listOf(view.leftScore, view.rightScore))
        assertEquals(
            listOf(
                listOf("总分", "13", "16"),
                listOf("普胜", "0", "2"),
                listOf("小金", "0", "1"),
                listOf("大金", "1", "0"),
            ),
            view.rows.take(4).map { listOf(it.label, it.left, it.right) },
        )
        assertEquals(listOf("right", "我犯规"), listOf(view.events[0].side, view.events[0].desc))
        assertEquals("10 : 11", view.events[0].scoreText)
        assertEquals(listOf("left", "10 : 5"), listOf(view.events[1].side, view.events[1].scoreText))
    }

    @Test
    fun normalizeKeepsPlayerOneAndTwoLabelsForSpectators() {
        val view = MatchDetailRules.normalize(chasingMatch).scoreBreakdown!!

        assertEquals(listOf("选手1", "选手2"), listOf(view.leftLabel, view.rightLabel))
        assertEquals(listOf(16, 13), listOf(view.leftScore, view.rightScore))
        assertEquals(listOf("left", "选手1"), listOf(view.events[0].side, view.events[0].sideLabel))
        assertEquals("选手2犯规", view.events[0].desc)
        assertEquals(listOf("right", "选手2"), listOf(view.events[1].side, view.events[1].sideLabel))
    }

    @Test
    fun normalizeKeepsRefereePerspectiveNeutralEvenForPlayer() {
        val view = MatchDetailRules.normalize(
            chasingMatch.copy(viewerRole = "referee"),
            perspectiveUserId = 2L,
        ).scoreBreakdown!!

        assertEquals(listOf("选手1", "选手2"), listOf(view.leftLabel, view.rightLabel))
        assertEquals(listOf(16, 13), listOf(view.leftScore, view.rightScore))
    }

    @Test
    fun normalizeHasNoScoreBreakdownForOtherGameTypesOrMissingData() {
        assertNull(MatchDetailRules.normalize(chasingMatch.copy(gameType = 3)).scoreBreakdown)
        assertNull(MatchDetailRules.normalize(chasingMatch.copy(scoreBreakdown = null)).scoreBreakdown)
        assertNull(
            MatchDetailRules.normalize(LiveMatchSnapshot(gameType = 3, player1Score = 5, player2Score = 3)).scoreBreakdown,
        )
    }

    @Test
    fun normalizeFollowsViewerOnParticipantDetailWithoutPerspectiveUser() {
        val asPlayer2 = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                player1Id = 1L,
                player2Id = 2L,
                myName = "我",
                opponentName = "对手",
                gameType = 2,
                status = 2,
                scoreBreakdown = chasingBreakdown,
                isPlayer1 = false,
                viewerRole = "player2",
                myScore = 13,
                opponentScore = 16,
            ),
        )
        assertEquals(listOf(13, 16), listOf(asPlayer2.matchData.player1Score, asPlayer2.matchData.player2Score))
        assertEquals(listOf("我", "对手"), listOf(asPlayer2.scoreBreakdown?.leftLabel, asPlayer2.scoreBreakdown?.rightLabel))
        assertEquals(listOf(13, 16), listOf(asPlayer2.scoreBreakdown?.leftScore, asPlayer2.scoreBreakdown?.rightScore))

        val asPlayer1 = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                player1Id = 1L,
                player2Id = 2L,
                myName = "我",
                opponentName = "对手",
                gameType = 2,
                status = 2,
                scoreBreakdown = chasingBreakdown,
                isPlayer1 = true,
                viewerRole = "player1",
                myScore = 16,
                opponentScore = 13,
            ),
        )
        val scoreView = asPlayer1.scoreBreakdown!!
        assertEquals("我", scoreView.leftLabel)
        assertEquals(16, scoreView.leftScore)
        assertEquals(13, scoreView.rightScore)
    }

    @Test
    fun normalizeKeepsRefereeNeutralOnParticipantDetail() {
        val view = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                player1Id = 1L,
                player2Id = 2L,
                myName = "我",
                opponentName = "对手",
                gameType = 2,
                status = 2,
                scoreBreakdown = chasingBreakdown,
                isPlayer1 = false,
                viewerRole = "referee",
                myScore = 16,
                opponentScore = 13,
            ),
        ).scoreBreakdown!!

        assertEquals(listOf("选手1", "选手2"), listOf(view.leftLabel, view.rightLabel))
        assertEquals(listOf(16, 13), listOf(view.leftScore, view.rightScore))
    }

    // 实时推送合并

    @Test
    fun scorePushUpdatesScoresAndRoundButKeepsLoadedRounds() {
        val loaded = LiveMatchSnapshot(
            rounds = listOf(MatchRoundRecord(roundNumber = 1, winner = 1)),
            refereeName = "裁判小王",
            totalRounds = 7,
        )
        val next = MatchDetailRules.mergePush(
            incoming = LiveMatchSnapshot(myScore = 20, opponentScore = 15, currentRound = 6),
            into = loaded,
        )

        assertEquals(listOf(20, 15), listOf(next.player1Score, next.player2Score))
        assertEquals(6, next.currentRound)
        assertEquals(listOf(1), next.rounds?.map { it.roundNumber })
        assertEquals("裁判小王", next.refereeName)
        assertEquals(7, next.totalRounds)
    }

    @Test
    fun syncPushReplacesRoundsAndRefereeFromSnapshot() {
        val loaded = LiveMatchSnapshot(
            rounds = listOf(MatchRoundRecord(roundNumber = 1, winner = 1)),
            refereeName = "旧裁判",
        )
        val next = MatchDetailRules.mergePush(
            incoming = LiveMatchSnapshot(
                player1Score = 4,
                player2Score = 2,
                totalRounds = 9,
                refereeBound = true,
                refereeName = "新裁判",
                rounds = listOf(
                    MatchRoundRecord(roundNumber = 1, winner = 1),
                    MatchRoundRecord(roundNumber = 2, winner = 2),
                ),
            ),
            into = loaded,
            isSync = true,
        )

        assertEquals(listOf(4, 2), listOf(next.player1Score, next.player2Score))
        assertEquals(9, next.totalRounds)
        assertTrue(next.refereeBound == true)
        assertEquals("新裁判", next.refereeName)
        assertEquals(listOf(1, 2), next.rounds?.map { it.roundNumber })
    }

    @Test
    fun syncPushKeepsLoadedRoundsWhenSnapshotOmitsThem() {
        val loaded = LiveMatchSnapshot(rounds = listOf(MatchRoundRecord(roundNumber = 1, winner = 1)))
        val next = MatchDetailRules.mergePush(
            incoming = LiveMatchSnapshot(rounds = emptyList()),
            into = loaded,
            isSync = true,
        )
        assertEquals(listOf(1), next.rounds?.map { it.roundNumber })
    }

    // 本场用杆与再约一场

    @Test
    fun gearCardNeedsFinishedMatchViewedByParticipant() {
        val finishedPlayer = MatchDetailRules.normalize(
            LiveMatchSnapshot(status = 2, isPlayer1 = true, viewerRole = "player1"),
        )
        assertTrue(MatchDetailRules.shouldShowMatchGear(finishedPlayer, isSpectate = false))
        assertFalse(MatchDetailRules.shouldShowMatchGear(finishedPlayer, isSpectate = true))

        val liveMatch = MatchDetailRules.normalize(
            LiveMatchSnapshot(status = 1, isPlayer1 = true, viewerRole = "player1"),
        )
        assertFalse(MatchDetailRules.shouldShowMatchGear(liveMatch, isSpectate = false))

        val referee = MatchDetailRules.normalize(
            LiveMatchSnapshot(status = 2, isPlayer1 = true, viewerRole = "referee"),
        )
        assertFalse(MatchDetailRules.shouldShowMatchGear(referee, isSpectate = false))
    }

    @Test
    fun rematchNeedsOpponentAndParticipantViewer() {
        val participant = MatchDetailRules.normalize(
            LiveMatchSnapshot(
                status = 2,
                isPlayer1 = true,
                viewerRole = "player1",
                opponentId = 2L,
                opponentName = "对手",
                opponentAvatar = "a.png",
                gameType = 2,
                matchMode = "practice",
            ),
        )
        val target = MatchDetailRules.rematchTarget(participant)
        assertNotNull(target)
        assertEquals(2L, target!!.userId)
        assertEquals("对手", target.nickname)
        assertEquals("a.png", target.avatar)
        assertEquals(2, target.gameType)
        assertEquals("practice", target.matchMode)

        val referee = MatchDetailRules.normalize(
            LiveMatchSnapshot(status = 2, isPlayer1 = true, viewerRole = "referee", opponentId = 2L),
        )
        assertNull(MatchDetailRules.rematchTarget(referee))

        val guest = MatchDetailRules.normalize(
            LiveMatchSnapshot(status = 2, player1Id = 1L, player2Id = 2L, opponentId = 2L),
        )
        assertNull(MatchDetailRules.rematchTarget(guest))

        val noOpponent = MatchDetailRules.normalize(
            LiveMatchSnapshot(status = 2, isPlayer1 = true, viewerRole = "player2", opponentId = 0L),
        )
        assertNull(MatchDetailRules.rematchTarget(noOpponent))

        val inProgress = MatchDetailRules.normalize(
            LiveMatchSnapshot(status = 1, isPlayer1 = true, viewerRole = "player1", opponentId = 2L),
        )
        assertNull(MatchDetailRules.rematchTarget(inProgress))

        val ranked = MatchDetailRules.normalize(
            LiveMatchSnapshot(status = 2, isPlayer1 = true, viewerRole = "player1", opponentId = 2L),
        )
        assertEquals("ranked", MatchDetailRules.rematchTarget(ranked)?.matchMode)
    }

    @Test
    fun normalizeMapsVitalityAndChasePointsAndCardRules() {
        val plain = MatchDetailRules.normalize(LiveMatchSnapshot(status = 2))
        assertNull(plain.matchData.vitalityChange)
        assertNull(plain.matchData.vitalityReason)
        assertNull(plain.matchData.chasePoints)
        assertFalse(
            MatchVitalityChaseCardRules.shouldShow(
                viewerRole = plain.matchData.viewerRole,
                vitalityChange = plain.matchData.vitalityChange,
                vitalityReason = plain.matchData.vitalityReason,
                chasePoints = plain.matchData.chasePoints,
            ),
        )

        val enrichedSnapshot = json.decodeFromString<LiveMatchSnapshot>(
            """
            {
              "status": 2,
              "viewer_role": "player1",
              "vitality_change": 1,
              "vitality_reason": "ranked_win_bonus",
              "chase_points": {
                "points": 0,
                "status": "pending_voucher",
                "reason_code": "below_line",
                "chase_line_before": 100,
                "chase_line_after": 110
              }
            }
            """.trimIndent(),
        )
        val enriched = MatchDetailRules.normalize(enrichedSnapshot)
        assertEquals(1, enriched.matchData.vitalityChange)
        assertEquals("ranked_win_bonus", enriched.matchData.vitalityReason)
        val chase = enriched.matchData.chasePoints!!
        assertEquals("pending_voucher", chase.status)
        assertTrue(
            MatchVitalityChaseCardRules.shouldShow(
                viewerRole = "player1",
                vitalityChange = enriched.matchData.vitalityChange,
                vitalityReason = enriched.matchData.vitalityReason,
                chasePoints = chase,
            ),
        )
        assertFalse(
            MatchVitalityChaseCardRules.shouldShow(
                viewerRole = "referee",
                vitalityChange = enriched.matchData.vitalityChange,
                vitalityReason = enriched.matchData.vitalityReason,
                chasePoints = chase,
            ),
        )
        assertEquals("", MatchVitalityChaseCardRules.unearnedReasonLabel(chase))
        assertTrue(MatchVitalityChaseCardRules.allowsVoucherUpload(chase, isSpectating = false))
        assertFalse(MatchVitalityChaseCardRules.allowsVoucherUpload(chase, isSpectating = true))

        val noneChase = json.decodeFromString<MatchChasePointsInfo>(
            """{"points":0,"status":"none","reason_code":"below_line"}""",
        )
        assertTrue(MatchVitalityChaseCardRules.unearnedReasonLabel(noneChase).isNotEmpty())
    }

    @Test
    fun normalizeFallsBackToContestantLabelsWhenNamesAreMissing() {
        val detail = MatchDetailRules.normalize(LiveMatchSnapshot(player1Id = 1L, player2Id = 2L))
        assertEquals("选手1", detail.player1Info.name)
        assertEquals("选手2", detail.player2Info.name)
    }
}
