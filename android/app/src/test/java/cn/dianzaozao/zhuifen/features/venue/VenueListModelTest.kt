package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.platform.LocationError
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 球馆列表状态单测，1:1 对齐 iOS `VenueListModelTests.swift`。 */
class VenueListModelTest {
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
    fun locatedListUsesNearbyEndpoint() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val provider = StubLocationProvider(StubLocationProvider.Outcome.Success(Coordinate(22.54, 113.91)))
        server.stub(
            "GET",
            "/api/venue/nearby",
            StubHttpServer.json(
                VenueFixtures.listResponseJson(
                    listOf(
                        VenueFixtures.venueObj(id = 1L, distance = 860.0),
                        VenueFixtures.venueObj(id = 2L, distance = 2400.0),
                    ),
                ),
            ),
        )

        val model = VenueListModel(session = session, location = provider, api = VenueApi(session))
        model.loadIfNeeded()

        assertEquals(VenueListModel.Mode.NEARBY, model.mode)
        assertEquals(VenueListModel.LocationStatus.LOCATED, model.locationStatus)
        assertEquals("当前位置", model.locationTitle)
        assertEquals("10 公里内 · 2 家", model.locationDetail)
        assertEquals(listOf(1L, 2L), model.items.map { it.id })
        assertFalse("附近接口不再分页", model.hasMore)
        assertEquals(VenueListModel.Phase.Loaded, model.phase)
        assertEquals(
            mapOf("latitude" to "22.54", "longitude" to "113.91", "radius" to "10000", "limit" to "20"),
            server.requests("/api/venue/nearby").first().query,
        )
        assertEquals(0, server.requestCount("/api/venue/list"))
    }

    @Test
    fun deniedLocationFallsBackToListWithoutToast() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val provider = StubLocationProvider(StubLocationProvider.Outcome.Failure(LocationError.Denied))
        server.stub(
            "GET",
            "/api/venue/list",
            StubHttpServer.json(VenueFixtures.listResponseJson(listOf(VenueFixtures.venueObj()))),
        )

        val model = VenueListModel(session = session, location = provider, api = VenueApi(session))
        model.loadIfNeeded()

        assertEquals(VenueListModel.Mode.LIST, model.mode)
        assertEquals(VenueListModel.LocationStatus.DENIED, model.locationStatus)
        assertEquals("定位未开启", model.locationTitle)
        assertEquals("", model.locationDetail)
        assertEquals("去开启", model.locationBanner?.actionTitle)
        assertEquals(listOf(1L), model.items.map { it.id })
        assertEquals(0, server.requestCount("/api/venue/nearby"))
        assertEquals(1, server.requestCount("/api/venue/list"))
    }

    /** 刚授权、位置还没取到时显示「定位中」，不再提示「去开启」。 */
    @Test
    fun locatingAfterGrantHidesTheEnablePrompt() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub("GET", "/api/venue/list", StubHttpServer.json(VenueFixtures.listResponseJson(emptyList())))
        server.stub("GET", "/api/venue/nearby", StubHttpServer.json(VenueFixtures.listResponseJson(emptyList())))
        lateinit var model: VenueListModel
        var granted = false
        var stateWhileLocating: VenueListModel.UiState? = null
        val provider = object : LocationProviding {
            override suspend fun currentLocation(): Coordinate {
                if (!granted) throw LocationError.Denied
                stateWhileLocating = model.state.value
                return Coordinate(22.54, 113.91)
            }
        }
        model = VenueListModel(session = session, location = provider, api = VenueApi(session))
        model.loadIfNeeded()
        assertEquals("去开启", model.locationBanner?.actionTitle)

        granted = true
        model.requestCurrentLocation()

        assertEquals("定位中…", stateWhileLocating?.locationTitle)
        assertNull(stateWhileLocating?.locationBanner)
        assertEquals(VenueListModel.LocationStatus.LOCATED, model.locationStatus)
        assertEquals(VenueListModel.Mode.NEARBY, model.mode)
    }

    @Test
    fun unavailableLocationFallsBackToListWithFailureCopy() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val provider = StubLocationProvider(StubLocationProvider.Outcome.Failure(LocationError.Unavailable))
        server.stub("GET", "/api/venue/list", StubHttpServer.json(VenueFixtures.listResponseJson(emptyList())))

        val model = VenueListModel(session = session, location = provider, api = VenueApi(session))
        model.loadIfNeeded()

        assertEquals(VenueListModel.Mode.LIST, model.mode)
        assertEquals(VenueListModel.LocationStatus.UNAVAILABLE, model.locationStatus)
        assertEquals("定位失败", model.locationTitle)
        assertEquals("", model.locationDetail)
        assertEquals("重试", model.locationBanner?.actionTitle)
        assertEquals(VenueListModel.Phase.Empty, model.phase)
    }

    @Test
    fun listModePaginatesUntilTotal() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val provider = StubLocationProvider(StubLocationProvider.Outcome.Failure(LocationError.Denied))
        val firstPage = (1..10).map { VenueFixtures.venueObj(id = it.toLong()) }
        val secondPage = (11..15).map { VenueFixtures.venueObj(id = it.toLong()) }
        server.stub("GET", "/api/venue/list") { request ->
            if (request.query["page"] == "1") {
                StubHttpServer.json(VenueFixtures.listResponseJson(firstPage, total = 15))
            } else {
                StubHttpServer.json(VenueFixtures.listResponseJson(secondPage, total = 15))
            }
        }
        val model = VenueListModel(session = session, location = provider, api = VenueApi(session))

        model.switchMode(VenueListModel.Mode.LIST)
        assertEquals(10, model.items.size)
        assertTrue(model.hasMore)

        model.loadMore()
        assertEquals(15, model.items.size)
        assertFalse(model.hasMore)
        assertEquals(listOf("1", "2"), server.requests("/api/venue/list").map { it.query["page"] })
        assertEquals(listOf("10", "10"), server.requests("/api/venue/list").map { it.query["page_size"] })
    }

    @Test
    fun emptyNearbyShowsNearbyEmptyCopy() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val provider = StubLocationProvider(StubLocationProvider.Outcome.Success(Coordinate(22.54, 113.91)))
        server.stub("GET", "/api/venue/nearby", StubHttpServer.json(VenueFixtures.listResponseJson(emptyList())))

        val model = VenueListModel(session = session, location = provider, api = VenueApi(session))
        model.loadIfNeeded()

        assertEquals(VenueListModel.Phase.Empty, model.phase)
        assertEquals("当前位置", model.locationTitle)
        assertEquals("10 公里内暂无球馆", model.emptyTitle)
        assertEquals("", model.emptyDetail)
    }

    @Test
    fun emptyListModeShowsListEmptyCopy() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val provider = StubLocationProvider(StubLocationProvider.Outcome.Failure(LocationError.Denied))
        server.stub("GET", "/api/venue/list", StubHttpServer.json(VenueFixtures.listResponseJson(emptyList())))

        val model = VenueListModel(session = session, location = provider, api = VenueApi(session))
        model.switchMode(VenueListModel.Mode.LIST)

        assertEquals(VenueListModel.Phase.Empty, model.phase)
        assertEquals("暂无球馆数据", model.emptyTitle)
        assertEquals("审核通过后会展示给附近球友", model.emptyDetail)
    }

    @Test
    fun failureCanBeRetried() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val provider = StubLocationProvider(StubLocationProvider.Outcome.Success(Coordinate(22.54, 113.91)))
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/venue/nearby") {
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.raw("down", status = 503)
            } else {
                StubHttpServer.json(VenueFixtures.listResponseJson(listOf(VenueFixtures.venueObj(id = 3L))))
            }
        }
        val model = VenueListModel(session = session, location = provider, api = VenueApi(session))

        model.loadIfNeeded()
        val failed = model.phase as? VenueListModel.Phase.Failed
            ?: return@runBlocking fail("首次应失败：${model.phase}")
        assertEquals(LoadFailure.Category.SERVER, failed.failure.category)

        model.retry()
        assertEquals(listOf(3L), model.items.map { it.id })
        assertEquals(VenueListModel.Phase.Loaded, model.phase)
        assertEquals(2, server.requestCount("/api/venue/nearby"))
    }

    @Test
    fun foregroundReturnAfterLocationDeniedSwitchesBackToNearby() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val provider = StubLocationProvider(StubLocationProvider.Outcome.Failure(LocationError.Denied))
        server.stub(
            "GET",
            "/api/venue/list",
            StubHttpServer.json(VenueFixtures.listResponseJson(listOf(VenueFixtures.venueObj(id = 10L)))),
        )
        server.stub(
            "GET",
            "/api/venue/nearby",
            StubHttpServer.json(VenueFixtures.listResponseJson(listOf(VenueFixtures.venueObj(id = 20L, distance = 420.0)))),
        )

        val model = VenueListModel(session = session, location = provider, api = VenueApi(session))
        model.loadIfNeeded()
        assertEquals(VenueListModel.Mode.LIST, model.mode)
        assertEquals(VenueListModel.LocationStatus.DENIED, model.locationStatus)

        provider.outcome = StubLocationProvider.Outcome.Success(Coordinate(22.54, 113.91))
        model.handleForegroundReturn()

        assertEquals(VenueListModel.LocationStatus.LOCATED, model.locationStatus)
        assertEquals(VenueListModel.Mode.NEARBY, model.mode)
        assertEquals(listOf(20L), model.items.map { it.id })
        assertNull(model.locationBanner)
    }

    @Test
    fun requestCurrentLocationAfterUnavailableSwitchesBackToNearby() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val provider = StubLocationProvider(StubLocationProvider.Outcome.Failure(LocationError.Unavailable))
        server.stub(
            "GET",
            "/api/venue/list",
            StubHttpServer.json(VenueFixtures.listResponseJson(listOf(VenueFixtures.venueObj(id = 10L)))),
        )
        server.stub(
            "GET",
            "/api/venue/nearby",
            StubHttpServer.json(VenueFixtures.listResponseJson(listOf(VenueFixtures.venueObj(id = 30L, distance = 650.0)))),
        )

        val model = VenueListModel(session = session, location = provider, api = VenueApi(session))
        model.loadIfNeeded()
        assertEquals(VenueListModel.Mode.LIST, model.mode)
        assertEquals(VenueListModel.LocationStatus.UNAVAILABLE, model.locationStatus)

        provider.outcome = StubLocationProvider.Outcome.Success(Coordinate(22.54, 113.91))
        model.requestCurrentLocation()

        assertEquals(VenueListModel.LocationStatus.LOCATED, model.locationStatus)
        assertEquals(VenueListModel.Mode.NEARBY, model.mode)
        assertEquals(listOf(30L), model.items.map { it.id })
    }

    @Test
    fun preloadedModelDoesNotRequestLocationOrNetwork() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val provider = StubLocationProvider(StubLocationProvider.Outcome.Failure(LocationError.Denied))
        val model = VenueListModel.preloaded(
            session = session,
            location = provider,
            items = listOf(VenueInfo(id = 1L, name = "星轨台球", distance = 500.0)),
            coordinate = Coordinate(22.54, 113.91),
        )

        model.loadIfNeeded()

        assertEquals(0, provider.callCount)
        assertTrue(server.requests.isEmpty())
        assertEquals(VenueListModel.Phase.Loaded, model.phase)
    }
}
