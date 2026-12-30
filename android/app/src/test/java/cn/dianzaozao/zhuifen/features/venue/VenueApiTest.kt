package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 球馆 API 门面单测，1:1 对齐 iOS `VenueAPITests.swift`。 */
class VenueApiTest {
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
    fun listSendsPageAndCoordinatesWithoutAuthorizationForGuests() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub(
            "GET",
            "/api/venue/list",
            StubHttpServer.json(VenueFixtures.listResponseJson(listOf(VenueFixtures.venueObj()))),
        )

        val page = VenueApi(session).list(
            page = 2,
            coordinate = Coordinate(latitude = 22.540796, longitude = 113.917176),
        )

        assertEquals(listOf(1L), page.items.map { it.id })
        assertEquals(1, page.total)
        val request = server.requests("/api/venue/list").first()
        assertEquals(
            mapOf(
                "page" to "2",
                "page_size" to "10",
                "latitude" to "22.540796",
                "longitude" to "113.917176",
            ),
            request.query,
        )
        assertNull(request.bearerToken)
    }

    @Test
    fun listOmitsCoordinatesWhenLocationIsUnavailable() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub("GET", "/api/venue/list", StubHttpServer.json(VenueFixtures.listResponseJson(emptyList())))

        VenueApi(session).list(page = 1, coordinate = null)

        val request = server.requests("/api/venue/list").first()
        assertEquals(listOf("page", "page_size"), request.query.keys.sorted())
    }

    @Test
    fun nearbyUsesFixedRadiusAndLimit() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub(
            "GET",
            "/api/venue/nearby",
            StubHttpServer.json(VenueFixtures.listResponseJson(listOf(VenueFixtures.venueObj(distance = 860.0)))),
        )

        val page = VenueApi(session).nearby(Coordinate(latitude = 22.54, longitude = 113.91))

        assertEquals(860.0, page.items.first().distance ?: 0.0, 0.0001)
        val request = server.requests("/api/venue/nearby").first()
        assertEquals(
            mapOf(
                "latitude" to "22.54",
                "longitude" to "113.91",
                "radius" to "10000",
                "limit" to "20",
            ),
            request.query,
        )
        assertNull(request.bearerToken)
    }

    @Test
    fun detailSendsVenueIdAndReadsPublicVenue() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub(
            "GET",
            "/api/venue/detail",
            StubHttpServer.json(
                VenueFixtures.detailResponseJson(
                    venue = VenueFixtures.venueObj(id = 7L, name = "南山台球会", distance = 1200.0),
                    hasCheckedIn = false,
                    recentCheckins = listOf(VenueFixtures.recentCheckinObj(userId = 101L, nickname = "阿伟", vipLevel = 2)),
                ),
            ),
        )

        val payload = VenueApi(session).detail(
            id = 7L,
            coordinate = Coordinate(latitude = 22.54, longitude = 113.91),
        )

        assertEquals(7L, payload.venue.id)
        assertEquals("南山台球会", payload.venue.name)
        assertEquals(1200.0, payload.venue.distance ?: 0.0, 0.0001)
        assertFalse(payload.hasCheckedIn)
        assertEquals(listOf("阿伟"), payload.recentCheckins.map { it.nickname })
        assertEquals(2, payload.recentCheckins.first().vipLevel)
        assertEquals(
            mapOf("venue_id" to "7", "latitude" to "22.54", "longitude" to "113.91"),
            server.requests("/api/venue/detail").first().query,
        )
    }

    @Test
    fun detailOmitsZeroCoordinateAndDefaultsMissingCheckinFields() = runBlocking(Dispatchers.Default) {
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

        val payload = VenueApi(session).detail(
            id = 7L,
            coordinate = Coordinate(latitude = 0.0, longitude = 113.91),
        )

        assertEquals(7L, payload.venue.id)
        assertFalse(payload.hasCheckedIn)
        assertTrue(payload.recentCheckins.isEmpty())
        assertEquals(mapOf("venue_id" to "7"), server.requests("/api/venue/detail").first().query)
    }

    @Test
    fun detailRejectsMissingIdWithoutRequest() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)

        try {
            VenueApi(session).detail(id = 0L)
            fail("缺少 venue_id 不应请求")
        } catch (e: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, e.kind)
            assertEquals(404, e.statusCode)
        }
        assertEquals(0, server.requestCount("/api/venue/detail"))
    }

    @Test
    fun detailReportsMissingVenueAsNotFound() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub(
            "GET",
            "/api/venue/detail",
            StubHttpServer.json(JSONObject().put("success", true).put("venue", JSONObject.NULL).toString()),
        )

        try {
            VenueApi(session).detail(id = 99L)
            fail("venue 为空应当抛错")
        } catch (error: Throwable) {
            assertEquals(LoadFailure.Category.NOT_FOUND, LoadFailure(error).category)
        }
    }

    @Test
    fun areasSendParentId() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub(
            "GET",
            "/api/venue/areas",
            StubHttpServer.json(VenueFixtures.areaJson(listOf(Triple(19L, 0L, "广东省")))),
        )

        val areas = VenueApi(session).areas(parentId = 0L)

        assertEquals(listOf(VenueAreaOption(areaId = 19L, parentId = 0L, name = "广东省")), areas)
        assertEquals(mapOf("parent_id" to "0"), server.requests("/api/venue/areas").first().query)
    }

    @Test
    fun createPostsOnlyBasicFieldsWithAuthorization() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "POST",
            "/api/venue/create",
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("venue_id", 42L)
                    .put("message", "提交成功，等待审核")
                    .toString(),
            ),
        )
        val payload = VenueSubmitPayload(
            name = "星轨台球",
            city = "深圳市",
            district = "南山区",
            address = "科苑路 8 号",
            latitude = 22.54,
            longitude = 113.91,
            onSite = true,
        )

        val result = VenueApi(session).create(payload)

        assertEquals(VenueCreateResult(venueId = 42L, message = "提交成功，等待审核"), result)
        val request = server.requests("/api/venue/create").first()
        assertEquals("POST", request.method)
        assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
        assertEquals(
            listOf("address", "city", "district", "latitude", "longitude", "name", "on_site"),
            request.bodyJson.keys().asSequence().toList().sorted(),
        )
        assertEquals("星轨台球", request.bodyJson.optString("name"))
        assertEquals("南山区", request.bodyJson.optString("district"))
        assertEquals(true, request.bodyJson.optBoolean("on_site"))
    }

    @Test
    fun createOmitsCoordinatesWhenLocationWasNotPicked() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "POST",
            "/api/venue/create",
            StubHttpServer.json(JSONObject().put("success", true).put("venue_id", 42L).put("message", "").toString()),
        )
        val payload = VenueSubmitPayload(
            name = "星轨台球",
            city = "深圳市",
            district = "",
            address = "科苑路 8 号",
            latitude = null,
            longitude = null,
            onSite = null,
        )

        VenueApi(session).create(payload)

        val request = server.requests("/api/venue/create").first()
        assertEquals(
            listOf("address", "city", "district", "name"),
            request.bodyJson.keys().asSequence().toList().sorted(),
        )
    }

    @Test
    fun checkinPostsVenueIdWithAuthorization() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "POST",
            "/api/venue/checkin",
            StubHttpServer.json(JSONObject().put("success", true).put("message", "签到成功！").toString()),
        )

        val message = VenueApi(session).checkin(venueId = 7L)

        assertEquals("签到成功！", message)
        val request = server.requests("/api/venue/checkin").first()
        assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
        assertEquals(listOf("venue_id"), request.bodyJson.keys().asSequence().toList().sorted())
        assertEquals(7L, request.bodyJson.optLong("venue_id"))
    }

    @Test
    fun checkinPostsCoordinatesWhenProvided() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "POST",
            "/api/venue/checkin",
            StubHttpServer.json(JSONObject().put("success", true).put("message", "签到成功！").toString()),
        )

        val message = VenueApi(session).checkin(
            venueId = 7L,
            coordinate = Coordinate(22.54, 113.91),
        )

        assertEquals("签到成功！", message)
        val request = server.requests("/api/venue/checkin").first()
        assertEquals(
            listOf("latitude", "longitude", "venue_id"),
            request.bodyJson.keys().asSequence().toList().sorted(),
        )
        assertEquals(22.54, request.bodyJson.optDouble("latitude"), 1e-6)
        assertEquals(113.91, request.bodyJson.optDouble("longitude"), 1e-6)
    }

    @Test
    fun reverseRegionSendsAuthorizedCoordinatesAndDecodesRegion() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/venue/reverse-region",
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("province", "上海市")
                    .put("city", "")
                    .put("district", "浦东新区")
                    .toString(),
            ),
        )

        val region = VenueApi(session).reverseRegion(Coordinate(latitude = 31.204, longitude = 121.602))

        assertEquals(VenueReverseRegion(province = "上海市", city = "", district = "浦东新区"), region)
        val request = server.requests("/api/venue/reverse-region").first()
        assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
        assertEquals(mapOf("latitude" to "31.204", "longitude" to "121.602"), request.query)
    }

    @Test
    fun reverseRegionThrowsBusinessErrorWhenSuccessIsFalse() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/venue/reverse-region",
            StubHttpServer.json(
                JSONObject()
                    .put("success", false)
                    .put("message", "操作太频繁，请稍后再试")
                    .put("province", "")
                    .put("city", "")
                    .put("district", "")
                    .toString(),
            ),
        )

        try {
            VenueApi(session).reverseRegion(Coordinate(latitude = 31.204, longitude = 121.602))
            fail("success=false 应当抛错")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("操作太频繁，请稍后再试", error.message)
        }
    }
}
