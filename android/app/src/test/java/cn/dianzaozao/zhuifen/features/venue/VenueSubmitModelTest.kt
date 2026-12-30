package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.platform.LocationError
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 添加球馆表单状态单测，1:1 对齐 iOS `VenueSubmitModelTests.swift`。 */
class VenueSubmitModelTest {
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
    fun validationReportsFirstMissingFieldInSourceOrder() {
        val session = VenueFixtures.makeGuestSession(server)
        val model = makeModel(session)

        assertEquals("请输入球馆名称", model.validate())
        assertTrue(model.showValidation)

        model.updateName(" 星轨台球 ")
        assertEquals("请选择地区", model.validate())

        model.updateForm { it.copy(regionText = "广东省 深圳市 南山区") }
        assertEquals("请输入详细地址", model.validate())

        model.updateAddress("科苑路 8 号")
        assertNull(model.validate())
        assertEquals("", model.barCopy.title)
    }

    @Test
    fun requestSubmitChecksFieldsAndLoginBeforeConfirmingInVenue() {
        val session = VenueFixtures.makeGuestSession(server)
        val location = StubLocationProvider(StubLocationProvider.Outcome.Success(Coordinate(22.54, 113.91)))
        val model = makeModel(session, location = location)

        model.requestSubmit()
        assertEquals("请输入球馆名称", model.notice)
        assertNull(model.activeDialog)
        assertEquals(0, location.preciseCallCount)

        fill(model)
        model.requestSubmit()
        assertEquals("请先登录", model.notice)
        assertNull(model.activeDialog)
        assertEquals(0, location.preciseCallCount)
    }

    @Test
    fun confirmInVenueSubmitsOnSiteCoordinates() = runBlocking(Dispatchers.Default) {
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
        val location = StubLocationProvider(
            StubLocationProvider.Outcome.Success(Coordinate(31.210445, 121.62593)),
            accuracyMeters = 35.0,
        )
        val model = makeModel(session, location = location)
        fill(model)

        model.requestSubmit()
        assertEquals(VenueSubmitModel.SubmitDialog.ConfirmInVenue, model.activeDialog)

        model.confirmInVenueAndSubmit()

        assertNull(model.activeDialog)
        assertTrue(model.didSubmit)
        assertFalse(model.isSubmitting)
        assertEquals("提交成功，等待审核", model.notice)
        assertEquals(1, location.preciseCallCount)
        val request = server.requests("/api/venue/create").first()
        assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
        assertEquals(
            listOf("address", "city", "district", "latitude", "longitude", "name", "on_site"),
            request.bodyJson.keys().asSequence().toList().sorted(),
        )
        assertEquals(31.210445, request.bodyJson.optDouble("latitude"), 1e-6)
        assertEquals(121.62593, request.bodyJson.optDouble("longitude"), 1e-6)
        assertEquals(true, request.bodyJson.optBoolean("on_site"))
    }

    @Test
    fun accuracyLimitIsAcceptedAndAboveLimitIsRejected() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "POST",
            "/api/venue/create",
            StubHttpServer.json(JSONObject().put("success", true).put("venue_id", 42L).put("message", "").toString()),
        )

        val badModel = makeModel(
            session,
            location = StubLocationProvider(
                StubLocationProvider.Outcome.Success(Coordinate(31.21, 121.62)),
                accuracyMeters = 1500.0,
            ),
        )
        fill(badModel)
        badModel.confirmInVenueAndSubmit()
        assertEquals(VenueSubmitModel.SubmitDialog.InaccurateLocation(1500), badModel.activeDialog)
        assertFalse(badModel.didSubmit)
        assertEquals(0, server.requestCount("/api/venue/create"))

        val okModel = makeModel(
            session,
            location = StubLocationProvider(
                StubLocationProvider.Outcome.Success(Coordinate(31.21, 121.62)),
                accuracyMeters = 100.0,
            ),
        )
        fill(okModel)
        okModel.confirmInVenueAndSubmit()
        assertTrue(okModel.didSubmit)
        assertEquals("已提交，待审核", okModel.notice)
        assertEquals(1, server.requestCount("/api/venue/create"))
    }

    @Test
    fun permissionDeniedAndUnavailableBlockSubmit() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)

        val deniedModel = makeModel(
            session,
            location = StubLocationProvider(StubLocationProvider.Outcome.Failure(LocationError.Denied)),
        )
        fill(deniedModel)
        deniedModel.confirmInVenueAndSubmit()
        assertEquals("位置信息权限未开启，无法添加球馆，请到设置中打开后重试。", deniedModel.notice)
        assertEquals(0, server.requestCount("/api/venue/create"))

        val unavailableModel = makeModel(
            session,
            location = StubLocationProvider(StubLocationProvider.Outcome.Failure(LocationError.Unavailable)),
        )
        fill(unavailableModel)
        unavailableModel.confirmInVenueAndSubmit()
        assertEquals("定位失败，请检查手机定位是否开启", unavailableModel.notice)
        assertEquals(0, server.requestCount("/api/venue/create"))
    }

    @Test
    fun failedSubmitKeepsFormAndCanRetry() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        val attempts = AtomicInteger(0)
        server.stub("POST", "/api/venue/create") { _ ->
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.raw("down", status = 503)
            } else {
                StubHttpServer.json(JSONObject().put("success", true).put("venue_id", 42L).put("message", "").toString())
            }
        }
        val model = makeModel(session)
        fill(model)

        model.confirmInVenueAndSubmit()
        assertFalse(model.didSubmit)
        assertFalse(model.isSubmitting)
        assertEquals("提交失败，请稍后重试", model.notice)
        assertEquals("星轨台球", model.form.name)

        model.confirmInVenueAndSubmit()
        assertTrue(model.didSubmit)
        assertEquals("已提交，待审核", model.notice)
        assertEquals(2, server.requestCount("/api/venue/create"))
    }

    @Test
    fun businessFailureSurfacesServerMessage() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "POST",
            "/api/venue/create",
            StubHttpServer.json(JSONObject().put("success", false).put("message", "该地址已存在，请勿重复上传").toString()),
        )
        val model = makeModel(session)
        fill(model)

        model.confirmInVenueAndSubmit()

        assertFalse(model.didSubmit)
        assertEquals("该地址已存在，请勿重复上传", model.notice)
    }

    @Test
    fun submittingBlocksDuplicateRequests() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        val gate = CountDownLatch(1)
        server.stub("POST", "/api/venue/create") { _ ->
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(JSONObject().put("success", true).put("venue_id", 42L).put("message", "已提交").toString())
        }
        val model = makeModel(session)
        fill(model)

        val first = async(Dispatchers.Default) { model.confirmInVenueAndSubmit() }
        waitUntil { server.requestCount("/api/venue/create") == 1 }

        model.confirmInVenueAndSubmit()
        assertEquals(1, server.requestCount("/api/venue/create"))

        gate.countDown()
        first.await()
        assertTrue(model.didSubmit)
    }

    @Test
    fun areasLoadAndConfirmSelection() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        stubAreas()
        val model = makeModel(session)

        model.loadIfNeeded()

        assertTrue(model.isAreaReady)
        assertEquals(listOf(1, 1, 1), model.columns.map { it.size })
        val confirmed = model.confirmAreaSelection()
        assertTrue(confirmed)
        assertEquals("广东省 深圳市 南山区", model.form.regionText)
        assertEquals("深圳市", model.form.city)
        assertEquals("南山区", model.form.district)
        assertEquals(listOf(19L, 321L, 2723L), model.form.areaIds)
    }

    @Test
    fun rewardStatusDrivesIntroCopy() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val status = FavoriteVenueRewardStatus(
            success = true,
            enabled = true,
            popupEnabled = true,
            rewardDays = 30,
            newUserWindowDays = 7,
            status = "not_started",
        )
        val model = VenueSubmitModel(session = session, rewardStatusLoader = { status })
        stubAreas()

        model.loadIfNeeded()

        assertEquals("免费领取 1 个月VIP", model.intro.title)
        assertTrue(model.intro.desc.startsWith("请在球馆里提交，你当时的位置会保存为球馆坐标"))
    }

    @Test
    fun accountChangeClearsDraftAndDialog() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        val model = makeModel(session)
        fill(model)
        model.requestSubmit()
        assertEquals(VenueSubmitModel.SubmitDialog.ConfirmInVenue, model.activeDialog)

        session.logout()
        model.syncIdentity()

        assertEquals(VenueSubmitForm(), model.form)
        assertNull(model.activeDialog)
        assertFalse(model.showValidation)
        assertFalse(model.didSubmit)
    }

    private fun makeModel(
        session: SessionStore,
        location: LocationProviding = StubLocationProvider(StubLocationProvider.Outcome.Success(Coordinate(22.54, 113.91))),
    ): VenueSubmitModel = VenueSubmitModel(
        session = session,
        location = location,
        rewardStatusLoader = { null },
    )

    private fun fill(model: VenueSubmitModel) {
        model.updateForm {
            it.copy(
                name = "星轨台球",
                regionText = "广东省 深圳市 南山区",
                areaIds = listOf(19L, 321L, 2723L),
                city = "深圳市",
                district = "南山区",
                address = "科苑路 8 号",
            )
        }
    }

    private fun stubAreas() {
        server.stub("GET", "/api/venue/areas") { request ->
            val rows = when (request.query["parent_id"]) {
                "0" -> JSONArray().put(JSONObject().put("area_id", 19L).put("parent_id", 0L).put("name", "广东省"))
                "19" -> JSONArray().put(JSONObject().put("area_id", 321L).put("parent_id", 19L).put("name", "深圳市"))
                else -> JSONArray().put(JSONObject().put("area_id", 2723L).put("parent_id", 321L).put("name", "南山区"))
            }
            StubHttpServer.json(JSONObject().put("success", true).put("list", rows).toString())
        }
    }
}
