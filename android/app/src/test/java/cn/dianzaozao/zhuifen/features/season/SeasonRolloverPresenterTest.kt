package cn.dianzaozao.zhuifen.features.season

import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.NotificationInfo
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 换季提醒弹窗单测，1:1 对齐 iOS `SeasonRolloverPresenterTests.swift`。 */
class SeasonRolloverPresenterTest {
    private val listPath = "/api/notification/list"
    private val readPath = "/api/notification/read"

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
    fun noUnreadRolloverShowsNothing() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        stubList(emptyList())
        val presenter = SeasonRolloverPresenter(session)

        presenter.present()

        assertNull(presenter.alert.value)
        assertEquals(0, server.requestCount(readPath))
        val request = server.requests(listPath).first()
        assertEquals("season_rollover", request.query["type"])
        assertEquals("1", request.query["page"])
        assertEquals("10", request.query["page_size"])
    }

    @Test
    fun unreadRolloverIsShownButNotMarkedReadUntilClosed() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        stubList(listOf(SeasonFixtures.rolloverNotificationObj(id = 2L)))
        server.stub("POST", readPath, StubHttpServer.json(SeasonFixtures.commonSuccessJson()))
        val presenter = SeasonRolloverPresenter(session)
        val readCallbacks = AtomicInteger(0)

        val job = async {
            presenter.present(
                onRead = { readCallbacks.incrementAndGet() },
            )
        }
        waitUntil { presenter.alert.value != null }

        val activeAlert = presenter.alert.value
        assertEquals("S3 已结算", activeAlert?.title)
        assertEquals("知道了", activeAlert?.confirmText)
        assertEquals(false, activeAlert?.showCancel)
        assertNull(activeAlert?.reportRoute)
        assertEquals("弹窗关闭前不得标已读", 0, server.requestCount(readPath))
        assertEquals(0, readCallbacks.get())

        presenter.respond(confirmed = false)
        job.await()

        assertNull(presenter.alert.value)
        assertEquals(1, server.requestCount(readPath))
        assertEquals(2L, server.requests(readPath).first().bodyJson.optLong("notification_id"))
        assertEquals(1, readCallbacks.get())
    }

    @Test
    fun respondOnlyMarksReadOnce() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        stubList(listOf(SeasonFixtures.rolloverNotificationObj(id = 3L)))
        server.stub("POST", readPath, StubHttpServer.json(SeasonFixtures.commonSuccessJson()))
        val presenter = SeasonRolloverPresenter(session)
        val readCallbacks = AtomicInteger(0)

        val job = async {
            presenter.present(onRead = { readCallbacks.incrementAndGet() })
        }
        waitUntil { presenter.alert.value != null }

        presenter.dismiss()
        presenter.dismiss()
        job.await()

        assertEquals(1, server.requestCount(readPath))
        assertEquals(1, readCallbacks.get())
    }

    @Test
    fun confirmNavigatesToReportAfterMarkingRead() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val reportData = """{"from_season_name":"S3","to_season_id":4,"to_season_name":"S4","url":"/subPages/season/report?id=4&game_type=2"}"""
        stubList(listOf(SeasonFixtures.rolloverNotificationObj(id = 5L, data = reportData)))
        server.stub("POST", readPath, StubHttpServer.json(SeasonFixtures.commonSuccessJson()))
        val presenter = SeasonRolloverPresenter(session)
        var navigated: AppRoute? = null
        val events = mutableListOf<String>()

        val job = async {
            presenter.present(
                onRead = { events.add("read") },
                onNavigate = { route ->
                    events.add("navigate")
                    navigated = route
                },
            )
        }
        waitUntil { presenter.alert.value != null }

        val activeAlert = presenter.alert.value
        assertEquals("S4 已开启", activeAlert?.title)
        assertEquals("查看回顾", activeAlert?.confirmText)
        assertEquals(true, activeAlert?.showCancel)
        assertEquals(AppRoute.SeasonReport(seasonId = 4L, gameType = 2), activeAlert?.reportRoute)

        presenter.openReport()
        job.await()

        assertEquals(AppRoute.SeasonReport(seasonId = 4L, gameType = 2), navigated)
        assertEquals("必须先标已读再跳转", listOf("read", "navigate"), events)
    }

    @Test
    fun reportEntryIsHiddenWithoutNavigationHandler() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val reportData = """{"from_season_name":"S3","to_season_id":4,"to_season_name":"S4","url":"/subPages/season/report?id=4&game_type=2"}"""
        stubList(listOf(SeasonFixtures.rolloverNotificationObj(id = 5L, data = reportData)))
        server.stub("POST", readPath, StubHttpServer.json(SeasonFixtures.commonSuccessJson()))
        val presenter = SeasonRolloverPresenter(session)

        val job = async { presenter.present() }
        waitUntil { presenter.alert.value != null }

        val activeAlert = presenter.alert.value
        assertEquals("知道了", activeAlert?.confirmText)
        assertEquals(false, activeAlert?.showCancel)
        assertNull(activeAlert?.reportRoute)

        presenter.respond(confirmed = true)
        job.await()
        assertEquals(1, server.requestCount(readPath))
    }

    @Test
    fun invalidReportUrlIsIgnored() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val reportData = """{"from_season_name":"S3","to_season_id":4,"to_season_name":"S4","url":"/subPages/season/report?id=0&game_type=2"}"""
        stubList(listOf(SeasonFixtures.rolloverNotificationObj(id = 5L, data = reportData)))
        server.stub("POST", readPath, StubHttpServer.json(SeasonFixtures.commonSuccessJson()))
        val presenter = SeasonRolloverPresenter(session)
        var navigated: AppRoute? = null

        val job = async {
            presenter.present(onNavigate = { navigated = it })
        }
        waitUntil { presenter.alert.value != null }

        assertNull(presenter.alert.value?.reportRoute)
        assertEquals("知道了", presenter.alert.value?.confirmText)

        presenter.respond(confirmed = true)
        job.await()
        assertNull(navigated)
    }

    @Test
    fun unsupportedGameTypeInReportUrlFallsBackToDefaultThree() {
        assertEquals(
            AppRoute.SeasonReport(seasonId = 12L, gameType = 3),
            SeasonRolloverPresenter.reportRoute("/subPages/season/report?id=12&game_type=99"),
        )
        assertEquals(
            AppRoute.SeasonReport(seasonId = 12L, gameType = 3),
            SeasonRolloverPresenter.reportRoute("/subPages/season/report?id=12"),
        )
        assertNull(SeasonRolloverPresenter.reportRoute("/subPages/other/path?id=12&game_type=3"))
    }

    @Test
    fun concurrentPresentationsShowOnlyOnce() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val gate = CountDownLatch(1)
        server.stub("GET", listPath) {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(
                SeasonFixtures.notificationListJson(listOf(SeasonFixtures.rolloverNotificationObj(id = 9L))),
            )
        }
        server.stub("POST", readPath, StubHttpServer.json(SeasonFixtures.commonSuccessJson()))
        val presenter = SeasonRolloverPresenter(session)

        val first = async { presenter.present() }
        val second = async { presenter.present() }
        waitUntil { server.requestCount(listPath) == 1 }
        gate.countDown()
        waitUntil { presenter.alert.value != null }

        assertEquals("同一时刻只能有一次换季提醒读取", 1, server.requestCount(listPath))

        presenter.respond(confirmed = false)
        first.await()
        second.await()

        assertEquals(1, server.requestCount(readPath))
    }

    @Test
    fun lateNotificationAfterLogoutIsNotShown() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val gate = CountDownLatch(1)
        server.stub("GET", listPath) {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(
                SeasonFixtures.notificationListJson(listOf(SeasonFixtures.rolloverNotificationObj(id = 9L))),
            )
        }
        val presenter = SeasonRolloverPresenter(session)

        val job = async { presenter.present() }
        waitUntil { server.requestCount(listPath) == 1 }
        session.logout()
        gate.countDown()
        job.await()

        assertNull("旧身份的迟到通知不得弹给新身份", presenter.alert.value)
    }

    @Test
    fun cachedNotificationSkipsListRequest() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("POST", readPath, StubHttpServer.json(SeasonFixtures.commonSuccessJson()))
        val presenter = SeasonRolloverPresenter(session)
        val notification = NotificationInfo(
            id = 7L,
            type = "season_rollover",
            title = "S3 已结算",
            content = "赛季已归档",
            data = """{"from_season_name":"S3","to_season_id":0,"intermission":true,"challenge_archived_count":3,"challenge_completed_count":2,"season_title_count":1}""",
            isRead = false,
            createdAt = "2026-10-01 00:00:00",
        )

        val job = async { presenter.present(notification = notification) }
        waitUntil { presenter.alert.value != null }

        assertEquals(0, server.requestCount(listPath))
        presenter.respond(confirmed = false)
        job.await()
        assertEquals(1, server.requestCount(readPath))
    }

    @Test
    fun resetClearsAlertWithoutMarkingRead() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        stubList(listOf(SeasonFixtures.rolloverNotificationObj(id = 11L)))
        server.stub("POST", readPath, StubHttpServer.json(SeasonFixtures.commonSuccessJson()))
        val presenter = SeasonRolloverPresenter(session)

        val job = async { presenter.present() }
        waitUntil { presenter.alert.value != null }

        presenter.reset()
        job.await()

        assertNull(presenter.alert.value)
        assertEquals("reset 仅清理弹窗状态，不得误标已读", 0, server.requestCount(readPath))
    }

    @Test
    fun guestShowsNothing() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeGuestSession(server)
        val presenter = SeasonRolloverPresenter(session)

        presenter.present()

        assertNull(presenter.alert.value)
        assertTrue(server.requests.isEmpty())
    }

    private fun stubList(notifications: List<JSONObject>) {
        server.stub("GET", listPath, StubHttpServer.json(SeasonFixtures.notificationListJson(notifications)))
    }
}
