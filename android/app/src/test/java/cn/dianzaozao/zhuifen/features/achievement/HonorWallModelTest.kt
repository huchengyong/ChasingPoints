package cn.dianzaozao.zhuifen.features.achievement

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HonorWallModelTest {
    private val path = "/api/achievement/honor-wall"
    private val titlesPath = "/api/achievement/titles"
    private val equipPath = "/api/achievement/title/equip"

    @Test
    fun firstLoadRequestsHonorWallWithGameTypeAndBearer() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.honorWallJson()))
            val model = HonorWallModel(session = session, gameType = 3)

            model.loadIfNeeded()

            assertTrue(model.hasLoaded)
            assertFalse(model.isInitialLoading)
            assertNull(model.failure)
            assertTrue(model.isSelf)
            assertEquals("测试用户", model.profileName)
            assertEquals("S3 冠军", model.equippedTitleName)
            assertEquals("赛季荣誉 · S3", model.equippedTitleSource)
            assertEquals("更换", model.activeTitleActionText)
            assertEquals(listOf("3/9", "2/4", "1", "1"), model.summaryItems.map { it.value })
            assertEquals(listOf(20L), model.recentHonors.map { it.id })
            assertEquals(listOf("match", "wins", "streak"), model.universalGroups.map { it.key })
            assertEquals(listOf(4L, 5L), model.specialtyAchievements.map { it.id })
            assertEquals(listOf(1L, 3L, 4L), model.upcomingSection.items.map { it.achievement.id })
            assertEquals(HonorWallSeasonMode.ACTIVE, model.currentSeasonState.mode)
            assertEquals("2026.07.01 - 2026.09.30", model.seasonDateText)
            assertEquals(3, model.currentChallenges.size)
            assertEquals(2, model.historyHonors.size)
            assertEquals(listOf(3L), model.historySeasonOptions.map { it.id })
            assertFalse(model.hasMoreHistory)

            val request = server.requests(path).first()
            assertEquals("3", request.query["game_type"])
            assertEquals("1", request.query["history_page"])
            assertEquals("20", request.query["history_page_size"])
            assertNull(request.query["user_id"])
            assertNull(request.query["history_season_id"])
            assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
            assertEquals(1, server.requestCount(path))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun secondAppearanceDoesNotRequestAgain() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.honorWallJson()))
            val model = HonorWallModel(session = session, gameType = 3)

            model.loadIfNeeded()
            model.loadIfNeeded()

            assertEquals(1, server.requestCount(path))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun switchingGameTypeReloadsWithNewQueryAndKeepsContent() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path) { request ->
                val gt = request.query["game_type"]?.toIntOrNull() ?: 3
                StubHttpServer.json(AchievementTestFixtures.honorWallJson(nickname = "球种 $gt"))
            }
            val model = HonorWallModel(session = session, gameType = 3)
            model.loadIfNeeded()

            model.selectGameType(2)

            assertEquals(2, model.currentGameType)
            assertEquals("九球追分", model.currentGameTypeLabel)
            assertEquals("球种 2", model.profileName)
            assertEquals(2, server.requestCount(path))
            assertEquals("2", server.requests(path).last().query["game_type"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun switchingHistorySeasonAndLoadingMoreAppendHonors() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            val firstPage = AchievementTestFixtures.honorWallJson(
                history = JSONObject().apply {
                    put("total", 4)
                    put(
                        "honors",
                        JSONArray(
                            listOf(
                                AchievementTestFixtures.honorItemJson(
                                    id = 10L,
                                    sourceType = "season",
                                    sourceRefId = 3L,
                                    sourceRefName = "S3",
                                ),
                                AchievementTestFixtures.honorItemJson(id = 11L, sourceType = "tournament"),
                            ),
                        ),
                    )
                    put("challenge_season", JSONObject.NULL)
                    put("challenge_records", JSONArray())
                },
            )
            val secondPage = AchievementTestFixtures.honorWallJson(
                history = JSONObject().apply {
                    put("total", 4)
                    put(
                        "honors",
                        JSONArray(listOf(AchievementTestFixtures.honorItemJson(id = 12L, sourceType = "tournament"))),
                    )
                    put("challenge_season", JSONObject.NULL)
                    put("challenge_records", JSONArray())
                },
            )
            server.stub("GET", path) { request ->
                if (request.query["history_page"] == "2") {
                    StubHttpServer.json(secondPage)
                } else {
                    StubHttpServer.json(firstPage)
                }
            }
            val model = HonorWallModel(session = session, gameType = 3)
            model.loadIfNeeded()

            assertTrue(model.hasMoreHistory)
            model.loadMoreHistory()

            assertEquals(listOf(10L, 11L, 12L), model.historyHonors.map { it.id })
            assertFalse(model.isHistoryLoading)
            assertEquals("2", server.requests(path).last().query["history_page"])

            model.selectHistorySeason(3L)
            assertEquals(3L, model.selectedHistorySeasonId)
            assertEquals("3", server.requests(path).last().query["history_season_id"])
            assertEquals("1", server.requests(path).last().query["history_page"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun emptyHonorWallShowsEmptyStates() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.emptyHonorWallJson()))
            val model = HonorWallModel(session = session, gameType = 3)

            model.loadIfNeeded()

            assertTrue(model.hasLoaded)
            assertNull(model.wall?.equippedTitle)
            assertEquals("暂未佩戴称号", model.equippedTitleName)
            assertEquals("", model.equippedTitleSource)
            assertEquals("选择", model.activeTitleActionText)
            assertTrue(model.recentHonors.isEmpty())
            assertTrue(model.universalGroups.isEmpty())
            assertTrue(model.specialtyAchievements.isEmpty())
            assertTrue(model.upcomingSection.items.isEmpty())
            assertFalse(model.upcomingSection.completed)
            assertEquals(HonorWallSeasonMode.NOT_STARTED, model.currentSeasonState.mode)
            assertTrue(model.historyHonors.isEmpty())
            assertFalse(model.hasMoreHistory)
            assertEquals("0", model.historyTotalText)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun initialFailureThenRetryLoadsContent() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
            val model = HonorWallModel(session = session, gameType = 3)

            model.loadIfNeeded()

            assertFalse(model.hasLoaded)
            assertTrue(model.isInitialFailure)
            assertEquals(HonorWallLoadErrorKind.SERVER, model.loadError?.kind)
            assertEquals(true, model.loadError?.showRetry)

            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.honorWallJson()))
            model.retry()

            assertTrue(model.hasLoaded)
            assertNull(model.failure)
            assertFalse(model.isInitialFailure)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refreshFailureKeepsContentAndShowsNotice() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.honorWallJson()))
            val model = HonorWallModel(session = session, gameType = 3)
            model.loadIfNeeded()

            server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
            model.refresh()

            assertTrue(model.hasLoaded)
            assertNull(model.failure)
            assertFalse(model.isInitialFailure)
            assertEquals("服务暂时不可用，请稍后重试", model.notice)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun guestDoesNotRequest() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeGuestSession(server)
            val model = HonorWallModel(session = session, gameType = 3)

            model.loadIfNeeded()

            assertTrue(server.requests.isEmpty())
            assertFalse(model.hasLoaded)
            assertFalse(model.isInitialLoading)
            assertFalse(model.isInitialFailure)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun identityChangeClearsPageState() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.honorWallJson()))
            val model = HonorWallModel(session = session, gameType = 3)
            model.loadIfNeeded()
            assertTrue(model.hasLoaded)

            session.logout()
            model.syncIdentity()

            assertFalse(model.hasLoaded)
            assertNull(model.failure)
            assertTrue(model.titleList.isEmpty())
            assertEquals(3, model.currentGameType)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun friendWallKeepsSeasonTabPrivate() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.friendHonorWallJson()))
            val model = HonorWallModel(session = session, gameType = 3, userId = 2L, tab = HonorWallTab.SEASON)

            model.loadIfNeeded()

            assertFalse(model.isSelf)
            assertEquals(listOf(HonorWallTab.CAREER, HonorWallTab.HISTORY), model.tabs)
            assertEquals(HonorWallTab.CAREER, model.activeTab)
            assertEquals("好友公开荣誉", model.profileKicker)
            assertEquals("", model.equippedTitleSource)
            assertTrue(model.upcomingSection.hidden)
            assertEquals(listOf("match"), model.universalGroups.map { it.key })
            assertTrue(model.specialtyAchievements.isEmpty())
            assertEquals("2", server.requests(path).first().query["user_id"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun titleListLoadsAndEquippingTitleUpdatesWall() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.honorWallJson()))
            server.stub("GET", titlesPath, StubHttpServer.json(AchievementTestFixtures.titlesResponseJson()))
            server.stub("POST", equipPath, StubHttpServer.json(AchievementTestFixtures.commonJson()))
            val model = HonorWallModel(session = session, gameType = 3)
            model.loadIfNeeded()

            model.prepareTitleSelector()

            assertTrue(model.isTitleListLoaded)
            assertFalse(model.isTitleListFailed)
            assertEquals(listOf(2L, 3L), model.titleOptions.map { it.id })
            val option = model.titleOptions.first { it.id == 3L }

            val closed = model.selectTitle(option)

            assertTrue(closed)
            assertEquals("已佩戴「城市杯四强」", model.notice)
            assertEquals(3L, model.wall?.equippedTitle?.id)
            assertEquals(listOf(3L), model.titleOptions.filter { it.equipped }.map { it.id })
            val body = server.requests(equipPath).first().bodyJson
            assertEquals(3L, body.getLong("title_id"))
            assertEquals(true, body.getBoolean("equip"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun equipFailureKeepsCurrentTitleAndKeepsPanelOpen() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.honorWallJson()))
            server.stub("GET", titlesPath, StubHttpServer.json(AchievementTestFixtures.titlesResponseJson()))
            server.stub(
                "POST",
                equipPath,
                StubHttpServer.json("""{"success":false,"message":"称号不存在"}"""),
            )
            val model = HonorWallModel(session = session, gameType = 3)
            model.loadIfNeeded()
            model.prepareTitleSelector()
            val option = model.titleOptions.first { it.id == 3L }

            val closed = model.selectTitle(option)

            assertFalse(closed)
            assertEquals("称号不存在", model.notice)
            assertEquals(2L, model.wall?.equippedTitle?.id)
            assertEquals(true, model.titleOptions.first { it.id == 2L }.equipped)
            assertFalse(model.isTitleSubmitting)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun equipWithoutCurrentTitleAndUnequipClearsWall() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.honorWallJson(equippedTitle = null)))
            server.stub(
                "GET",
                titlesPath,
                StubHttpServer.json(
                    AchievementTestFixtures.titlesResponseJson(
                        listOf(
                            AchievementTestFixtures.titleInfoJson(
                                id = 3L,
                                titleName = "城市杯四强",
                                source = "tournament",
                                sourceType = "tournament",
                            ),
                        ),
                    ),
                ),
            )
            server.stub("POST", equipPath, StubHttpServer.json(AchievementTestFixtures.commonJson()))
            val model = HonorWallModel(session = session, gameType = 3)
            model.loadIfNeeded()
            model.prepareTitleSelector()

            val equipped = model.selectTitle(model.titleOptions.first())
            assertTrue(equipped)
            assertEquals("已佩戴「城市杯四强」", model.notice)
            assertEquals(3L, model.wall?.equippedTitle?.id)

            val unequipped = model.selectNoTitle()
            assertTrue(unequipped)
            assertEquals("已停止展示称号", model.notice)
            assertNull(model.wall?.equippedTitle)
            assertEquals(false, server.requests(equipPath).last().bodyJson.getBoolean("equip"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun titleListFailureShowsRetryState() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.honorWallJson()))
            server.stub("GET", titlesPath, StubHttpServer.raw("service down", status = 503))
            val model = HonorWallModel(session = session, gameType = 3)
            model.loadIfNeeded()

            model.prepareTitleSelector()

            assertTrue(model.isTitleListFailed)
            assertFalse(model.isTitleListLoaded)
            assertFalse(model.isTitleListLoading)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun latestUnreadRolloverIsHandledByPresenterNotModel() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub(
                "GET",
                "/api/notification/list",
                StubHttpServer.json(
                    AchievementTestFixtures.notificationListJson(listOf(AchievementTestFixtures.notificationJson(id = 2L))),
                ),
            )
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.honorWallJson()))
            val model = HonorWallModel(session = session, gameType = 3)

            model.loadIfNeeded()

            assertTrue(model.hasLoaded)
            assertEquals(0, server.requestCount("/api/notification/list"))
            assertEquals(0, server.requestCount("/api/notification/read"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun preloadedFactorySkipsNetworkAndPreservesErrorOrContentSnapshot() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            val wall = HonorWallResponse(
                profile = HonorWallProfile(userId = 1L, nickname = "快照用户"),
                summary = HonorWallSummary(universalUnlocked = 2, universalTotal = 6),
            )
            val preloaded = HonorWallModel.preloaded(session = session, wall = wall)
            preloaded.loadIfNeeded()

            assertTrue(preloaded.hasLoaded)
            assertTrue(preloaded.skipAutoRolloverCheck)
            assertEquals(0, server.requestCount(path))

            val errorPreloaded = HonorWallModel.preloaded(
                session = session,
                wall = null,
                failure = LoadFailure(LoadFailure.Category.SERVER, "service down"),
            )
            errorPreloaded.loadIfNeeded()
            assertTrue(errorPreloaded.isInitialFailure)
            assertEquals(0, server.requestCount(path))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun staleResponseFromEarlierGameTypeIsDiscarded() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            val firstStarted = CountDownLatch(1)
            val releaseFirst = CountDownLatch(1)
            server.stub("GET", path) { request ->
                val gt = request.query["game_type"]
                if (gt == "3") {
                    firstStarted.countDown()
                    releaseFirst.await(5, TimeUnit.SECONDS)
                    StubHttpServer.json(AchievementTestFixtures.honorWallJson(nickname = "旧球种3"))
                } else {
                    StubHttpServer.json(AchievementTestFixtures.honorWallJson(nickname = "新球种2"))
                }
            }
            val model = HonorWallModel(session = session, gameType = 3)

            val firstJob = async { model.loadIfNeeded() }
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS))

            model.selectGameType(2)
            releaseFirst.countDown()
            firstJob.await()

            assertEquals(2, model.currentGameType)
            assertEquals("新球种2", model.profileName)
        } finally {
            server.shutdown()
        }
    }
}
