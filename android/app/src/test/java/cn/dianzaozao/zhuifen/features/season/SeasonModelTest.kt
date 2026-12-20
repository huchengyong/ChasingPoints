package cn.dianzaozao.zhuifen.features.season

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.achievement.HonorWallSeasonMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 赛季页状态单测，1:1 对齐 iOS `SeasonModelTests.swift`。 */
class SeasonModelTest {
    private val overviewPath = "/api/season/overview"
    private val currentPath = "/api/season/current"
    private val leaderboardPath = "/api/season/leaderboard"

    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun firstLoadReadsOverviewForTheCurrentGameType() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", overviewPath, StubHttpServer.json(SeasonFixtures.overviewJson()))
        val model = SeasonModel(session = session)

        model.loadIfNeeded()

        assertEquals(SeasonModel.Phase.Ready, model.phase)
        assertTrue(model.isActiveSeason)
        assertEquals("S3", model.season?.name)
        assertEquals("进行中", model.statusText)
        assertEquals(8, model.myRecord?.matchesPlayed)
        assertEquals(75, model.winRate)
        assertEquals("+60", model.netChangeText)
        assertEquals(3, model.myRank)
        assertTrue(model.myRankAvailable)
        assertEquals(listOf("1"), model.leaderboardRows.map { it.rank.text })
        assertFalse(model.seasonDataUnavailable)

        val request = server.requests(overviewPath).first()
        assertEquals("3", request.query["game_type"])
        assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
    }

    @Test
    fun secondAppearanceDoesNotRequestAgain() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", overviewPath, StubHttpServer.json(SeasonFixtures.overviewJson()))
        val model = SeasonModel(session = session)

        model.loadIfNeeded()
        model.loadIfNeeded()

        assertEquals(1, server.requestCount(overviewPath))
    }

    @Test
    fun guestReadsOnlyPublicSeasonAndLeaderboard() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeGuestSession(server)
        server.stub("GET", currentPath, StubHttpServer.json(SeasonFixtures.currentJson()))
        server.stub("GET", leaderboardPath, StubHttpServer.json(SeasonFixtures.leaderboardJson()))
        val model = SeasonModel(session = session, gameType = 2)

        model.loadIfNeeded()

        assertEquals(SeasonModel.Phase.Ready, model.phase)
        assertTrue(model.isGuest)
        assertEquals(0, server.requestCount(overviewPath))
        assertEquals(1, server.requestCount(currentPath))
        assertEquals("2", server.requests(leaderboardPath).first().query["game_type"])
        assertNull(server.requests(leaderboardPath).first().bearerToken)
        assertNull(model.myRecord)
        assertFalse(model.myRankAvailable)
        assertEquals(1, model.leaderboardRows.size)
    }

    @Test
    fun switchingGameTypeKeepsSeasonCardAndReplacesData() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", overviewPath) { request ->
            val gameType = request.query["game_type"]?.toIntOrNull() ?: 3
            StubHttpServer.json(
                SeasonFixtures.overviewJson(
                    record = SeasonFixtures.recordObj(seasonName = "S3", matchesPlayed = gameType),
                    leaderboard = listOf(SeasonFixtures.leaderboardItemObj(rank = 1, userId = gameType.toLong())),
                ),
            )
        }
        val model = SeasonModel(session = session)
        model.loadIfNeeded()

        model.selectGameType(2)

        assertEquals(2, model.currentGameType)
        assertEquals("九球追分", model.currentGameTypeLabel)
        assertEquals("切换球种必须保留赛季卡片", "S3", model.season?.name)
        assertEquals(2, model.myRecord?.matchesPlayed)
        assertEquals(listOf(2L), model.leaderboardRows.map { it.id })
        assertFalse(model.isSwitchingGameType)
        assertEquals("2", server.requests(overviewPath).last().query["game_type"])
    }

    @Test
    fun switchingGameTypeFailureMarksDataUnavailableAndKeepsSeasonCard() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", overviewPath, StubHttpServer.json(SeasonFixtures.overviewJson()))
        val model = SeasonModel(session = session)
        model.loadIfNeeded()

        server.stub("GET", overviewPath, StubHttpServer.raw("service down", status = 503))
        model.selectGameType(2)

        assertEquals(SeasonModel.Phase.Ready, model.phase)
        assertEquals("S3", model.season?.name)
        assertTrue(model.recordUnavailable)
        assertTrue(model.leaderboardUnavailable)
        assertTrue(model.seasonDataUnavailable)
        assertNotNull(model.refreshFailure)
        assertFalse(model.isSwitchingGameType)
    }

    @Test
    fun notStartedAndUnavailableSeasonsShowLifecycleStateWithoutData() = runBlocking(Dispatchers.Default) {
        for (state in listOf("not_started", "unavailable")) {
            val localServer = StubHttpServer()
            try {
                val session = SeasonFixtures.makeSignedInSession(localServer)
                localServer.stub(
                    "GET",
                    overviewPath,
                    StubHttpServer.json(
                        SeasonFixtures.overviewJson(
                            seasonState = state,
                            season = null,
                            record = null,
                            myRank = 0,
                            leaderboard = emptyList(),
                        ),
                    ),
                )
                val model = SeasonModel(session = session)

                model.loadIfNeeded()

                assertEquals(SeasonModel.Phase.Ready, model.phase)
                assertFalse(model.isActiveSeason)
                assertNull(model.season)
                assertNull(model.myRecord)
                assertTrue(model.leaderboardRows.isEmpty())
                assertFalse(model.hasMoreLeaderboard)
                assertEquals(
                    if (state == "unavailable") HonorWallSeasonMode.UNAVAILABLE else HonorWallSeasonMode.NOT_STARTED,
                    model.seasonStateView.mode,
                )
            } finally {
                localServer.shutdown()
            }
        }
    }

    @Test
    fun emptyRecordAndLeaderboardAreNotFailures() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            overviewPath,
            StubHttpServer.json(
                SeasonFixtures.overviewJson(
                    record = null,
                    myRank = 0,
                    leaderboard = emptyList(),
                ),
            ),
        )
        val model = SeasonModel(session = session)

        model.loadIfNeeded()

        assertEquals(SeasonModel.Phase.Ready, model.phase)
        assertTrue(model.isActiveSeason)
        assertNull(model.myRecord)
        assertEquals(0, model.winRate)
        assertEquals("", model.netChangeText)
        assertTrue(model.leaderboardRows.isEmpty())
        assertTrue("无门槛赛季的空记录仍可参与排名", model.qualification.qualified)
    }

    @Test
    fun initialFailureThenRetryLoadsContent() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", overviewPath, StubHttpServer.raw("service down", status = 503))
        val model = SeasonModel(session = session)

        model.loadIfNeeded()

        val failed = model.phase as? SeasonModel.Phase.Failed
            ?: return@runBlocking fail("首次加载失败应进入失败态，实际为 ${model.phase}")
        assertEquals(LoadFailure.Category.SERVER, failed.failure.category)
        assertFalse(model.isActiveSeason)

        server.stub("GET", overviewPath, StubHttpServer.json(SeasonFixtures.overviewJson()))
        model.retry()

        assertEquals(SeasonModel.Phase.Ready, model.phase)
        assertEquals("S3", model.season?.name)
    }

    @Test
    fun partialAvailabilityHidesOnlyUnavailableBlocks() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            overviewPath,
            StubHttpServer.json(
                SeasonFixtures.overviewJson(
                    record = SeasonFixtures.recordObj(matchesPlayed = 9),
                    availability = mapOf("record" to false, "leaderboard" to false, "my_rank" to false),
                ),
            ),
        )
        val model = SeasonModel(session = session)

        model.loadIfNeeded()

        assertEquals(SeasonModel.Phase.Ready, model.phase)
        assertEquals("S3", model.season?.name)
        assertTrue(model.recordUnavailable)
        assertTrue(model.leaderboardUnavailable)
        assertTrue(model.seasonDataUnavailable)
        assertNull("不可用的个人记录不能被当成真实数据", model.myRecord)
        assertTrue(model.leaderboardRows.isEmpty())
        assertFalse(model.myRankAvailable)
        assertEquals(0, model.myRank)
        assertFalse(model.hasMoreLeaderboard)
    }

    @Test
    fun unavailableRankKeepsVisibleRecord() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            overviewPath,
            StubHttpServer.json(
                SeasonFixtures.overviewJson(
                    record = SeasonFixtures.recordObj(matchesPlayed = 4, wins = 3),
                    myRank = 0,
                    availability = mapOf("my_rank" to false),
                ),
            ),
        )
        val model = SeasonModel(session = session)

        model.loadIfNeeded()

        assertEquals("名次分区不可用时仍应保留记录", 4, model.myRecord?.matchesPlayed)
        assertFalse(model.myRankAvailable)
        assertEquals(0, model.myRank)
        assertFalse(model.seasonDataUnavailable)
    }

    @Test
    fun loadMoreLeaderboardMergesDuplicateRowsAndAdvancesPage() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val firstPage = (1..20).map { SeasonFixtures.leaderboardItemObj(rank = it, userId = it.toLong()) }
        server.stub("GET", overviewPath, StubHttpServer.json(SeasonFixtures.overviewJson(leaderboard = firstPage)))
        server.stub(
            "GET",
            leaderboardPath,
            StubHttpServer.json(
                SeasonFixtures.leaderboardJson(
                    total = 23L,
                    list = listOf(
                        SeasonFixtures.leaderboardItemObj(rank = 20, userId = 20L),
                        SeasonFixtures.leaderboardItemObj(rank = 21, userId = 21L),
                        SeasonFixtures.leaderboardItemObj(rank = 22, userId = 22L),
                    ),
                ),
            ),
        )
        val model = SeasonModel(session = session)
        model.loadIfNeeded()

        assertTrue(model.hasMoreLeaderboard)
        model.loadMoreLeaderboard()

        assertEquals((1L..22L).toList(), model.leaderboardRows.map { it.id })
        assertEquals(2, model.page)
        assertFalse(model.hasMoreLeaderboard)
        assertFalse(model.isLoadingMore)
        assertEquals("2", server.requests(leaderboardPath).first().query["page"])
    }

    @Test
    fun loadMoreFailureKeepsRowsAndKeepsPage() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val firstPage = (1..20).map { SeasonFixtures.leaderboardItemObj(rank = it, userId = it.toLong()) }
        server.stub("GET", overviewPath, StubHttpServer.json(SeasonFixtures.overviewJson(leaderboard = firstPage)))
        server.stub("GET", leaderboardPath, StubHttpServer.raw("service down", status = 503))
        val model = SeasonModel(session = session)
        model.loadIfNeeded()

        model.loadMoreLeaderboard()

        assertEquals(20, model.leaderboardRows.size)
        assertEquals(1, model.page)
        assertNotNull(model.refreshFailure)
        assertFalse(model.isLoadingMore)
    }

    @Test
    fun lateOverviewAfterLogoutIsDiscarded() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val gate = CountDownLatch(1)
        server.stub("GET", overviewPath) {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(SeasonFixtures.overviewJson())
        }
        val model = SeasonModel(session = session)

        val load = async { model.loadIfNeeded() }
        waitUntil { server.requestCount(overviewPath) == 1 }
        session.logout()
        model.syncIdentity()
        gate.countDown()
        load.await()

        assertEquals(SeasonModel.Phase.Idle, model.phase)
        assertNull(model.season)
        assertTrue(model.leaderboardRows.isEmpty())
        assertEquals("退出后旧请求结果不得落到新身份", 1, server.requestCount(overviewPath))
    }

    @Test
    fun preloadedModelDoesNotRequestOnLoadIfNeeded() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val model = SeasonModel.preloaded(
            session = session,
            season = SeasonInfo(id = 3L, name = "S3", status = 1),
            myRecord = SeasonRecordInfo(seasonId = 3L, matchesPlayed = 5, wins = 4),
            myRank = 2,
        )

        model.loadIfNeeded()

        assertEquals(SeasonModel.Phase.Ready, model.phase)
        assertEquals(0, server.requestCount(overviewPath))
        assertEquals(80, model.winRate)
    }
}
