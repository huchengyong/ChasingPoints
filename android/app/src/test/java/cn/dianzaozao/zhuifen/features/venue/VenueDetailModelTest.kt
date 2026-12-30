package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 球馆详情状态单测，1:1 对齐 iOS `VenueDetailModelTests.swift`。 */
class VenueDetailModelTest {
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
    fun loadsPublicDetailWithoutLogin() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub(
            "GET",
            "/api/venue/detail",
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("venue", VenueFixtures.venueObj(id = 7L, name = "南山台球会"))
                    .toString(),
            ),
        )

        val model = VenueDetailModel(session = session, venueId = 7L)
        model.loadIfNeeded()

        assertEquals("南山台球会", model.venue?.name)
        assertNull(server.requests("/api/venue/detail").first().bearerToken)
        assertEquals(mapOf("venue_id" to "7"), server.requests("/api/venue/detail").first().query)
    }

    @Test
    fun checkinRequiresLoginWithoutSendingRequest() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val model = VenueDetailModel(session = session, venueId = 7L)

        val result = model.checkin()

        assertEquals(VenueDetailModel.CheckinResult.REQUIRES_LOGIN, result)
        assertEquals(0, server.requestCount("/api/venue/checkin"))
        assertFalse(model.hasCheckedIn)
    }

    @Test
    fun successfulCheckinRefreshesDetail() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/venue/detail",
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("venue", VenueFixtures.venueObj(id = 7L, checkinCount = 3))
                    .toString(),
            ),
        )
        server.stub(
            "POST",
            "/api/venue/checkin",
            StubHttpServer.json(JSONObject().put("success", true).put("message", "签到成功！").toString()),
        )
        val location = StubLocationProvider(StubLocationProvider.Outcome.Success(Coordinate(22.541, 113.918)))
        val model = VenueDetailModel(session = session, venueId = 7L, location = location)
        model.loadIfNeeded()

        val result = model.checkin()

        assertEquals(VenueDetailModel.CheckinResult.SUCCESS, result)
        assertTrue(model.hasCheckedIn)
        assertEquals("签到成功！", model.notice)
        assertEquals(1, location.preciseCallCount)
        val request = server.requests("/api/venue/checkin").first()
        assertEquals(7L, request.bodyJson.optLong("venue_id"))
        assertEquals(22.541, request.bodyJson.optDouble("latitude"), 1e-6)
        assertEquals(113.918, request.bodyJson.optDouble("longitude"), 1e-6)
        assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
        assertEquals("成功后应刷新详情", 2, server.requestCount("/api/venue/detail"))
    }

    @Test
    fun checkinSkipsLocationWhenVenueHasNoCoordinates() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/venue/detail",
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("venue", VenueFixtures.venueObj(id = 7L, latitude = 0.0, longitude = 0.0))
                    .toString(),
            ),
        )
        server.stub(
            "POST",
            "/api/venue/checkin",
            StubHttpServer.json(JSONObject().put("success", true).put("message", "签到成功！").toString()),
        )
        val location = StubLocationProvider(StubLocationProvider.Outcome.Failure(cn.dianzaozao.zhuifen.core.platform.LocationError.Denied))
        val model = VenueDetailModel(session = session, venueId = 7L, location = location)
        model.loadIfNeeded()

        val result = model.checkin()

        assertEquals(VenueDetailModel.CheckinResult.SUCCESS, result)
        assertEquals(0, location.preciseCallCount)
        assertEquals(listOf("venue_id"), server.requests("/api/venue/checkin").first().bodyJson.keys().asSequence().toList().sorted())
    }

    @Test
    fun checkinReportsDeniedAndUnavailableWithoutRequest() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/venue/detail",
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("venue", VenueFixtures.venueObj(id = 7L))
                    .toString(),
            ),
        )
        val deniedModel = VenueDetailModel(
            session = session,
            venueId = 7L,
            location = StubLocationProvider(StubLocationProvider.Outcome.Failure(cn.dianzaozao.zhuifen.core.platform.LocationError.Denied)),
        )
        deniedModel.loadIfNeeded()
        assertEquals(VenueDetailModel.CheckinResult.LOCATION_PERMISSION_DENIED, deniedModel.checkin())
        assertEquals("位置信息权限未开启，无法签到，请到设置中打开后重试。", deniedModel.notice)
        assertEquals(0, server.requestCount("/api/venue/checkin"))

        val unavailableModel = VenueDetailModel(
            session = session,
            venueId = 7L,
            location = StubLocationProvider(StubLocationProvider.Outcome.Failure(cn.dianzaozao.zhuifen.core.platform.LocationError.Unavailable)),
        )
        unavailableModel.loadIfNeeded()
        assertEquals(VenueDetailModel.CheckinResult.FAILED, unavailableModel.checkin())
        assertEquals("定位失败，请检查手机定位是否开启", unavailableModel.notice)
        assertEquals(0, server.requestCount("/api/venue/checkin"))
    }

    @Test
    fun failedCheckinKeepsStateAndShowsFailureCopy() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/venue/detail",
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("venue", VenueFixtures.venueObj(id = 7L))
                    .toString(),
            ),
        )
        server.stub("POST", "/api/venue/checkin", StubHttpServer.raw("down", status = 503))
        val model = VenueDetailModel(
            session = session,
            venueId = 7L,
            location = StubLocationProvider(StubLocationProvider.Outcome.Success(Coordinate(22.54, 113.91))),
        )
        model.loadIfNeeded()

        val result = model.checkin()

        assertEquals(VenueDetailModel.CheckinResult.FAILED, result)
        assertFalse(model.hasCheckedIn)
        assertEquals("签到失败", model.notice)
        assertEquals(1, server.requestCount("/api/venue/detail"))
    }

    @Test
    fun secondCheckinOnlyShowsAlreadyCheckedInNotice() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/venue/detail",
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("venue", VenueFixtures.venueObj(id = 7L))
                    .toString(),
            ),
        )
        server.stub(
            "POST",
            "/api/venue/checkin",
            StubHttpServer.json(JSONObject().put("success", true).put("message", "签到成功！").toString()),
        )
        val model = VenueDetailModel(
            session = session,
            venueId = 7L,
            location = StubLocationProvider(StubLocationProvider.Outcome.Success(Coordinate(22.54, 113.91))),
        )
        model.loadIfNeeded()

        model.checkin()
        val result = model.checkin()

        assertEquals(VenueDetailModel.CheckinResult.IGNORED, result)
        assertEquals("今日已签到", model.notice)
        assertEquals(1, server.requestCount("/api/venue/checkin"))
    }

    @Test
    fun missingVenueReportsNotFound() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub(
            "GET",
            "/api/venue/detail",
            StubHttpServer.json(JSONObject().put("success", true).put("venue", JSONObject.NULL).toString()),
        )

        val model = VenueDetailModel(session = session, venueId = 99L)
        model.loadIfNeeded()

        assertEquals(LoadFailure.Category.NOT_FOUND, model.loader.state.value.failure?.category)
        assertNull(model.venue)
    }

    @Test
    fun serverHasCheckedInAndRecentCheckinsArePreservedAndClearedOnIdentityChange() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/venue/detail",
            StubHttpServer.json(
                VenueFixtures.detailResponseJson(
                    venue = VenueFixtures.venueObj(id = 7L, checkinCount = 5),
                    hasCheckedIn = true,
                    recentCheckins = listOf(VenueFixtures.recentCheckinObj(userId = 101L, nickname = "阿伟")),
                ),
            ),
        )

        val model = VenueDetailModel(
            session = session,
            venueId = 7L,
            coordinate = Coordinate(22.54, 113.91),
        )
        model.loadIfNeeded()

        assertTrue(model.hasCheckedIn)
        assertEquals(listOf(101L), model.recentCheckins.map { it.userId })
        assertEquals("22.54", server.requests("/api/venue/detail").first().query["latitude"])

        session.logout()
        model.syncIdentity()

        assertFalse(model.hasCheckedIn)
        assertTrue(model.recentCheckins.isEmpty())
    }

    @Test
    fun preloadedModelDoesNotRequestNetwork() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val payload = VenueDetailPayload(
            venue = VenueInfo(id = 7L, name = "南山台球会"),
            hasCheckedIn = true,
            recentCheckins = emptyList(),
        )
        val model = VenueDetailModel.preloaded(session = session, payload = payload)

        model.loadIfNeeded()

        assertEquals("南山台球会", model.venue?.name)
        assertTrue(model.hasCheckedIn)
        assertTrue(server.requests.isEmpty())
    }
}
