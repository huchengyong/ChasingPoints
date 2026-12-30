package cn.dianzaozao.zhuifen.features.news

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.waitUntil
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 赛事详情页面模型测试，对齐 iOS `SaiXunDetailModelTests.swift`。 */
class SaiXunDetailModelTest {
    private val viewPath = "/api/event-news/view"
    private val fixedNow = EventNewsTestFixtures.time("2026-04-01T21:00:00+08:00")

    private fun stubLiveView(server: StubHttpServer) {
        server.stub(
            "GET",
            viewPath,
            StubHttpServer.json(
                EventNewsTestFixtures.viewResponseJson(
                    eventNews = EventNewsTestFixtures.eventNewsJson(
                        tournamentName = "进行中的赛事",
                        status = 1,
                        startDate = "2026-03-30",
                        endDate = "2026-04-05",
                    ),
                    matches = listOf(
                        EventNewsTestFixtures.matchJson(id = 1L, roundName = "Semi Finals", roundOrder = 60, status = 1, startTime = "2026-04-01 14:00:00", homeScore = 4, awayScore = 3),
                        EventNewsTestFixtures.matchJson(id = 2L, roundName = "Semi Finals", roundOrder = 60, status = 2, startTime = "2026-04-01 19:30:00", homeScore = 6, awayScore = 4, winnerSide = 1),
                        EventNewsTestFixtures.matchJson(id = 3L, roundName = "Final", roundOrder = 70, status = 0, startTime = "2026-04-02 20:00:00"),
                    ),
                ),
            ),
        )
    }

    @Test
    fun loadMergesTournamentFallbacksAndBuildsSchedule() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            server.stub(
                "GET",
                viewPath,
                StubHttpServer.json(
                    EventNewsTestFixtures.viewResponseJson(
                        eventNews = EventNewsTestFixtures.eventNewsJson(
                            sourceType = "official",
                            tournamentName = "",
                            startDate = "",
                            endDate = "",
                        ),
                        tournament = EventNewsTestFixtures.tournamentJson(id = 3L, name = "赛事实体"),
                        matches = listOf(EventNewsTestFixtures.matchJson(id = 88L, roundName = "Final", roundOrder = 70)),
                    ),
                ),
            )
            val model = SaiXunDetailModel(
                session = session,
                eventId = 18L,
                now = { fixedNow },
                zoneId = { SaiXunCalendar.shanghaiZoneId },
            )

            model.loadIfNeeded()

            assertEquals(SaiXunDetailModel.Phase.Loaded, model.phase)
            val detail = model.detail!!
            assertEquals("赛事实体", detail.card.title)
            assertEquals(SaiXunImageSource.Remote(SaiXunRules.officialDefaultEventCover), detail.card.coverImage)
            assertEquals("1 场比赛", detail.card.matchCountText)
            assertEquals("3月30日 - 4月5日", detail.dateText)
            assertEquals("中国 · Shenzhen", detail.regionText)
            assertFalse(detail.showTime)
            assertEquals("", detail.timeText)
            assertEquals(1, detail.visibleMatchCount)
            assertEquals(listOf("ended", "upcoming"), detail.scheduleTabs.map { it.key })
            assertEquals("upcoming", model.activeScheduleTab.key)
            assertFalse(model.showScheduleTabs)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun championComesFromFinishedFinal() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            server.stub(
                "GET",
                viewPath,
                StubHttpServer.json(
                    EventNewsTestFixtures.viewResponseJson(
                        eventNews = EventNewsTestFixtures.eventNewsJson(tournamentName = "已结束的赛事", status = 2),
                        matches = listOf(
                            EventNewsTestFixtures.matchJson(id = 1L, roundName = "Semi Finals", roundOrder = 60, status = 2, startTime = "2026-03-31 14:00:00", homeScore = 6, awayScore = 4, winnerSide = 1),
                            EventNewsTestFixtures.matchJson(id = 2L, roundName = "Final", roundOrder = 70, status = 2, startTime = "2026-04-01 20:00:00", homeScore = 18, awayScore = 14, winnerSide = 1),
                        ),
                    ),
                ),
            )
            val model = SaiXunDetailModel(session = session, eventId = 18L, now = { fixedNow })

            model.loadIfNeeded()

            val champion = model.detail?.champion
            assertEquals("Yuan Sijun", champion?.name)
            assertEquals("Wu Yize", champion?.opponentName)
            assertEquals("18 : 14", champion?.scoreText)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun scheduleTabSwitchKeepsManualChoiceAndResetsRenderLimit() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            server.stub(
                "GET",
                viewPath,
                StubHttpServer.json(
                    EventNewsTestFixtures.viewResponseJson(
                        eventNews = EventNewsTestFixtures.eventNewsJson(tournamentName = "进行中的赛事", status = 1),
                        matches = listOf(
                            EventNewsTestFixtures.matchJson(id = 1L, roundName = "Semi Finals", roundOrder = 60, status = 2, startTime = "2026-03-31 14:00:00", homeScore = 6, awayScore = 4, winnerSide = 1),
                            EventNewsTestFixtures.matchJson(id = 2L, roundName = "Final", roundOrder = 70, status = 0, startTime = "2026-04-02 20:00:00"),
                        ),
                    ),
                ),
            )
            val model = SaiXunDetailModel(session = session, eventId = 18L, now = { fixedNow }, sleep = {})
            model.loadIfNeeded()

            assertTrue(model.showScheduleTabs)
            assertEquals(2, model.detail?.visibleMatchCount)
            assertEquals("upcoming", model.activeScheduleTab.key)

            model.selectScheduleTab("ended")

            assertEquals("ended", model.selectedScheduleTabKey)
            assertEquals("ended", model.activeScheduleTab.key)
            assertEquals(listOf(1L), model.activeScheduleTab.matches.map { it.id })
            assertEquals(SaiXunRules.SCHEDULE_PAGE_SIZE, model.scheduleRenderLimit)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun singleTabEventHidesTabsAndDoesNotStayOnEmptyTab() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            server.stub(
                "GET",
                viewPath,
                StubHttpServer.json(
                    EventNewsTestFixtures.viewResponseJson(
                        eventNews = EventNewsTestFixtures.eventNewsJson(tournamentName = "已结束的赛事", status = 2),
                        matches = listOf(
                            EventNewsTestFixtures.matchJson(id = 1L, roundName = "Final", roundOrder = 70, status = 2, startTime = "2026-03-31 14:00:00", homeScore = 10, awayScore = 6, winnerSide = 1),
                            EventNewsTestFixtures.matchJson(id = 2L, roundName = "Semi Finals", roundOrder = 60, isPlaceholder = true),
                        ),
                    ),
                ),
            )
            val model = SaiXunDetailModel(session = session, eventId = 18L, now = { fixedNow }, sleep = {})
            model.loadIfNeeded()

            assertFalse(model.showScheduleTabs)
            assertEquals(1, model.detail?.visibleMatchCount)
            assertEquals("ended", model.activeScheduleTab.key)
            model.selectScheduleTab("upcoming")
            assertEquals("ended", model.activeScheduleTab.key)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun scheduleRendersThirtyMatchesThenLoadsMore() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            val matches = (100 until 131).map {
                EventNewsTestFixtures.matchJson(
                    id = it.toLong(),
                    roundName = "Round 1",
                    roundOrder = 10,
                    startTime = "2026-04-10 10:00:00",
                )
            }
            server.stub(
                "GET",
                viewPath,
                StubHttpServer.json(
                    EventNewsTestFixtures.viewResponseJson(
                        eventNews = EventNewsTestFixtures.eventNewsJson(tournamentName = "即将开始的赛事", status = 0),
                        matches = matches,
                    ),
                ),
            )
            val model = SaiXunDetailModel(session = session, eventId = 18L, now = { fixedNow })
            model.loadIfNeeded()

            assertEquals(30, model.visibleDays.sumOf { it.matches.size })
            assertTrue(model.hasMoreScheduleMatches)

            model.showMoreScheduleMatches()

            assertEquals(31, model.visibleDays.sumOf { it.matches.size })
            assertFalse(model.hasMoreScheduleMatches)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun autoRefreshTicksOnlyForLiveEventAndStopsWhenCancelled() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            stubLiveView(server)
            val clock = AtomicReference(fixedNow)
            val ticks = AtomicInteger(0)
            val model = SaiXunDetailModel(
                session = session,
                eventId = 18L,
                now = { clock.get() },
                intervalMs = 30_000L,
                sleep = {
                    ticks.incrementAndGet()
                    delay(5L)
                },
            )
            model.loadIfNeeded()
            assertTrue(model.isLive)
            assertEquals(clock.get(), model.lastRenderedAt)

            val job = launch { model.runAutoRefresh() }
            val advanced = clock.get().plusSeconds(60)
            clock.set(advanced)
            waitUntil { model.lastRenderedAt == advanced }

            job.cancel()
            job.join()
            val rendered = model.lastRenderedAt
            clock.set(advanced.plusSeconds(60))
            delay(30L)
            assertEquals("页面离开后不得继续刷新", rendered, model.lastRenderedAt)
            assertTrue(ticks.get() >= 1)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun autoRefreshDoesNotStartForFinishedEvent() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            server.stub(
                "GET",
                viewPath,
                StubHttpServer.json(
                    EventNewsTestFixtures.viewResponseJson(
                        eventNews = EventNewsTestFixtures.eventNewsJson(tournamentName = "已结束的赛事", status = 2),
                        matches = listOf(EventNewsTestFixtures.matchJson()),
                    ),
                ),
            )
            val ticks = AtomicInteger(0)
            val model = SaiXunDetailModel(
                session = session,
                eventId = 18L,
                now = { fixedNow },
                sleep = {
                    ticks.incrementAndGet()
                    throw CancellationException("unexpected")
                },
            )
            model.loadIfNeeded()
            val rendered = model.lastRenderedAt

            model.runAutoRefresh()

            assertEquals(0, ticks.get())
            assertEquals(rendered, model.lastRenderedAt)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refreshFailureKeepsExistingDetail() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            stubLiveView(server)
            val model = SaiXunDetailModel(session = session, eventId = 18L, now = { fixedNow }, sleep = {})
            model.loadIfNeeded()

            server.stub("GET", viewPath, StubHttpServer.raw("down", status = 503))
            model.refresh()

            assertNotNull(model.detail)
            assertEquals(SaiXunDetailModel.Phase.Loaded, model.phase)
            assertNotNull(model.refreshError)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun failureShowsFeedbackAndRetryReloads() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            server.stub("GET", viewPath, StubHttpServer.raw("down", status = 503))
            val model = SaiXunDetailModel(session = session, eventId = 18L, now = { fixedNow }, sleep = {})

            model.loadIfNeeded()
            val failed = model.phase as SaiXunDetailModel.Phase.Failed
            assertEquals(LoadFailure.Category.SERVER, failed.failure.category)
            assertEquals("服务暂不可用", failed.failure.feedback(resource = "赛事详情").title)

            stubLiveView(server)
            model.retry()

            assertEquals(SaiXunDetailModel.Phase.Loaded, model.phase)
            assertNotNull(model.detail)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun missingEventNewsPayloadIsNotFound() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            server.stub(
                "GET",
                viewPath,
                StubHttpServer.json("""{"success":true,"event_news":null,"matches":[]}"""),
            )
            val model = SaiXunDetailModel(session = session, eventId = 18L, now = { fixedNow }, sleep = {})

            model.loadIfNeeded()

            val failed = model.phase as SaiXunDetailModel.Phase.Failed
            assertEquals(LoadFailure.Category.NOT_FOUND, failed.failure.category)
            assertEquals("赛事数据不存在或已下线", failed.failure.message)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun logoutClearsDetailState() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeSignedInSession(server)
            stubLiveView(server)
            val model = SaiXunDetailModel(session = session, eventId = 18L, now = { fixedNow }, sleep = {})

            model.loadIfNeeded()
            assertNotNull(model.detail)

            session.logout()
            model.syncIdentity()

            assertNull(model.detail)
            assertEquals(SaiXunDetailModel.Phase.Idle, model.phase)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun detailUsesInjectedDeviceLocalZoneForMatchTimes() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            val utcMinus8 = ZoneOffset.ofHours(-8)
            server.stub(
                "GET",
                viewPath,
                StubHttpServer.json(
                    EventNewsTestFixtures.viewResponseJson(
                        eventNews = EventNewsTestFixtures.eventNewsJson(
                            tournamentName = "英锦赛",
                            status = 1,
                            startDate = "2026-11-28",
                            endDate = "2026-12-06",
                        ),
                        matches = listOf(
                            EventNewsTestFixtures.matchJson(
                                id = 1L,
                                roundName = "Round 1",
                                roundOrder = 10,
                                status = 0,
                                startTime = "2026-11-28T21:00:00+08:00",
                            ),
                        ),
                    ),
                ),
            )
            val model = SaiXunDetailModel(
                session = session,
                eventId = 18L,
                now = { EventNewsTestFixtures.time("2026-11-28T21:00:00+08:00") },
                zoneId = { utcMinus8 },
                sleep = {},
            )

            model.loadIfNeeded()

            assertEquals("11月28日 - 12月6日", model.detail?.dateText)
            assertEquals("05:00", model.detail?.rounds?.firstOrNull()?.matches?.firstOrNull()?.clockText)
            assertEquals("2026-11-28", model.visibleDays.firstOrNull()?.key)
            assertEquals("11月28日 周六 · 今天", model.visibleDays.firstOrNull()?.label)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun preloadedFactorySkipsNetworkAndAutoRefresh() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            val view = EventNewsView(
                eventNews = EventNewsTestFixtures.eventNewsModel(
                    id = 18L,
                    sourceType = "official",
                    tournamentName = "Tour Championship 2026",
                    status = 1,
                    startDate = "2026-03-30",
                    endDate = "2026-04-05",
                ),
                matches = listOf(
                    EventNewsTestFixtures.matchModel(
                        id = 1L,
                        sourceType = "official",
                        roundName = "Final",
                        roundOrder = 70,
                        status = 1,
                        startTime = "2026-04-01T20:00:00+08:00",
                        homePlayerName = "Zhao Xintong",
                        homePlayerNameZh = "赵心童",
                        awayPlayerName = "Judd Trump",
                        homeScore = 6,
                        awayScore = 5,
                    ),
                ),
            )
            val model = SaiXunDetailModel.preloaded(
                session = session,
                eventId = 18L,
                view = view,
                now = fixedNow,
                zoneId = SaiXunCalendar.shanghaiZoneId,
            )

            model.loadIfNeeded()
            model.runAutoRefresh()

            assertEquals(SaiXunDetailModel.Phase.Loaded, model.phase)
            assertTrue(model.skipAutoRefresh)
            assertEquals("斯诺克巡回锦标赛 2026", model.detail?.card?.title)
            assertEquals(0, server.requestCount(viewPath))
        } finally {
            server.shutdown()
        }
    }
}
