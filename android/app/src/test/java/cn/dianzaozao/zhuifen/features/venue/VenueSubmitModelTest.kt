package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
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
    fun submitRequiresLoginWithoutSendingRequest() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        val model = makeModel(session)
        fill(model)

        model.submit()

        assertEquals("请先登录", model.notice)
        assertFalse(model.didSubmit)
        assertEquals(0, server.requestCount("/api/venue/create"))
    }

    @Test
    fun successfulSubmitSendsBasicFieldsAndLocation() = runBlocking(Dispatchers.Default) {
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
        val model = makeModel(session)
        fill(model)

        model.submit()

        assertTrue(model.didSubmit)
        assertFalse(model.isSubmitting)
        assertEquals("提交成功，等待审核", model.notice)
        val request = server.requests("/api/venue/create").first()
        assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
        assertEquals(
            listOf("address", "city", "district", "latitude", "longitude", "name"),
            request.bodyJson.keys().asSequence().toList().sorted(),
        )
        assertEquals("深圳市", request.bodyJson.optString("city"))
        assertEquals(22.54, request.bodyJson.optDouble("latitude"), 0.0001)
    }

    @Test
    fun failedSubmitKeepsFormAndCanRetry() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        val attempts = AtomicInteger(0)
        server.stub("POST", "/api/venue/create") {
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.raw("down", status = 503)
            } else {
                StubHttpServer.json(JSONObject().put("success", true).put("venue_id", 42L).put("message", "").toString())
            }
        }
        val model = makeModel(session)
        fill(model)

        model.submit()

        assertFalse(model.didSubmit)
        assertFalse(model.isSubmitting)
        assertEquals("提交失败，请稍后重试", model.notice)
        assertEquals("星轨台球", model.form.name)
        assertEquals("科苑路 8 号", model.form.address)

        model.submit()

        assertTrue(model.didSubmit)
        assertEquals("已提交，审核通过后会展示给附近球友", model.notice)
        assertEquals(2, server.requestCount("/api/venue/create"))
    }

    @Test
    fun businessFailureSurfacesServerMessage() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        server.stub(
            "POST",
            "/api/venue/create",
            StubHttpServer.json(
                JSONObject()
                    .put("success", false)
                    .put("message", "该地址已存在，请勿重复上传")
                    .toString(),
            ),
        )
        val model = makeModel(session)
        fill(model)

        model.submit()

        assertFalse(model.didSubmit)
        assertEquals("该地址已存在，请勿重复上传", model.notice)
    }

    @Test
    fun submittingBlocksDuplicateRequests() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        val gate = CountDownLatch(1)
        server.stub("POST", "/api/venue/create") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(JSONObject().put("success", true).put("venue_id", 42L).put("message", "已提交").toString())
        }
        val model = makeModel(session)
        fill(model)

        val first = async { model.submit() }
        waitUntil { server.requestCount("/api/venue/create") == 1 }

        model.submit()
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
    fun confirmWithoutCityShowsIncompleteRegionCopy() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub(
            "GET",
            "/api/venue/areas",
            StubHttpServer.json(JSONObject().put("success", true).put("list", JSONArray()).toString()),
        )
        val model = makeModel(session)

        model.loadIfNeeded()
        val confirmed = model.confirmAreaSelection()

        assertFalse(confirmed)
        assertFalse(model.isAreaReady)
        assertEquals("请选择完整地区", model.notice)
        assertEquals("", model.form.regionText)
    }

    @Test
    fun areaLoadFailureShowsCopy() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeGuestSession(server)
        server.stub("GET", "/api/venue/areas", StubHttpServer.raw("down", status = 503))
        val model = makeModel(session)

        model.loadIfNeeded()

        assertFalse(model.isAreaReady)
        assertEquals("地区数据加载失败", model.notice)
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
            memberExpiresAt = null,
            submittedVenueId = null,
            submittedVenueName = null,
            rejectReason = null,
        )
        val model = VenueSubmitModel(session = session, rewardStatusLoader = { status })
        stubAreas()

        model.loadIfNeeded()

        assertEquals("免费领取 1 个月VIP", model.intro.title)
        assertTrue(model.intro.desc.contains("VIP"))
        fill(model)
        assertEquals("", model.barCopy.tip)
    }

    @Test
    fun accountChangeClearsDraft() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        val model = makeModel(session)
        fill(model)
        assertFalse(model.form.name.isEmpty())

        session.logout()
        model.syncIdentity()

        assertEquals(VenueSubmitForm(), model.form)
        assertFalse(model.showValidation)
        assertFalse(model.didSubmit)
    }

    @Test
    fun applyPickedLocationAutoFillsNameRegionAndStrippedAddress() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        stubAreas()
        val model = makeModel(session)

        model.applyPickedLocation(
            PickedLocation(
                latitude = 22.54,
                longitude = 113.91,
                name = "星轨台球俱乐部",
                address = "广东省深圳市南山区科苑路 8 号",
            ),
        )

        assertEquals("星轨台球俱乐部", model.form.name)
        assertEquals("广东省 深圳市 南山区", model.form.regionText)
        assertEquals("深圳市", model.form.city)
        assertEquals("南山区", model.form.district)
        assertEquals("科苑路 8 号", model.form.address)
        assertEquals(0, server.requestCount("/api/venue/reverse-region"))
    }

    @Test
    fun applyPickedLocationFallsBackToReverseRegionWhenAddressLacksPrefix() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        stubAreas()
        server.stub(
            "GET",
            "/api/venue/reverse-region",
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("province", "广东省")
                    .put("city", "深圳市")
                    .put("district", "南山区")
                    .toString(),
            ),
        )
        val model = makeModel(session)

        model.applyPickedLocation(
            PickedLocation(
                latitude = 22.54,
                longitude = 113.91,
                name = "",
                address = "科苑路 8 号",
            ),
        )

        assertEquals("", model.form.name)
        assertEquals("广东省 深圳市 南山区", model.form.regionText)
        assertEquals("科苑路 8 号", model.form.address)
        assertEquals(1, server.requestCount("/api/venue/reverse-region"))
    }

    @Test
    fun applyPickedLocationPreservesManualNameAndAddressEdits() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        stubAreas()
        val model = makeModel(session)

        model.applyPickedLocation(
            PickedLocation(22.54, 113.91, "第一家球馆", "广东省深圳市南山区科苑路 8 号"),
        )
        model.updateName("我的自定义球馆")
        model.updateAddress("科苑路 8 号 3 楼")

        model.applyPickedLocation(
            PickedLocation(22.55, 113.92, "第二家球馆", "广东省深圳市南山区海德三道 100 号"),
        )

        assertEquals("我的自定义球馆", model.form.name)
        assertEquals("科苑路 8 号 3 楼", model.form.address)
    }

    @Test
    fun submitBlockedWhileResolvingLocationRegion() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        stubAreas()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/venue/reverse-region") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("province", "广东省")
                    .put("city", "深圳市")
                    .put("district", "南山区")
                    .toString(),
            )
        }
        val model = makeModel(session)
        fill(model)

        val job = async {
            model.applyPickedLocation(PickedLocation(22.54, 113.91, "星轨台球", "科苑路 8 号"))
        }
        waitUntil { model.isResolvingLocationRegion }

        model.submit()
        assertEquals("正在识别位置地区，请稍候", model.notice)
        assertEquals(0, server.requestCount("/api/venue/create"))

        gate.countDown()
        job.await()
        assertFalse(model.isResolvingLocationRegion)
    }

    @Test
    fun clearLocationAndAccountChangeInvalidateInFlightRegionResolution() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        stubAreas()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/venue/reverse-region") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("province", "广东省")
                    .put("city", "深圳市")
                    .put("district", "南山区")
                    .toString(),
            )
        }
        val model = makeModel(session)

        val job1 = async {
            model.applyPickedLocation(PickedLocation(22.54, 113.91, "", "科苑路 8 号"))
        }
        waitUntil { model.isResolvingLocationRegion && server.requestCount("/api/venue/reverse-region") == 1 }

        model.clearLocation()
        assertNull(model.form.location)
        assertFalse(model.isResolvingLocationRegion)

        gate.countDown()
        job1.await()
        assertEquals("", model.form.regionText)

        // 切号也必须丢弃迟到的地区识别结果
        val gate2 = CountDownLatch(1)
        server.stub("GET", "/api/venue/reverse-region") {
            gate2.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(
                JSONObject()
                    .put("success", true)
                    .put("province", "广东省")
                    .put("city", "深圳市")
                    .put("district", "南山区")
                    .toString(),
            )
        }
        val job2 = async {
            model.applyPickedLocation(PickedLocation(22.54, 113.91, "星轨台球", "科苑路 8 号"))
        }
        waitUntil { model.isResolvingLocationRegion && server.requestCount("/api/venue/reverse-region") == 2 }

        session.logout()
        model.syncIdentity()
        gate2.countDown()
        job2.await()

        assertEquals(VenueSubmitForm(), model.form)
        assertFalse(model.isResolvingLocationRegion)
    }

    @Test
    fun locationAndRegionFieldHintsAlignWithUniApp() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        stubAreas()
        val model = makeModel(session)

        assertEquals("", model.locationFieldHint)
        assertEquals("", model.regionFieldHint)

        model.applyPickedLocation(PickedLocation(22.54, 113.91, "星轨台球", "广东省深圳市南山区科苑路 8 号"))
        assertEquals("", model.locationFieldHint)
        assertEquals("", model.regionFieldHint)

        model.clearLocation()
        assertEquals("", model.locationFieldHint)
        assertEquals("", model.regionFieldHint)

        server.stub("GET", "/api/venue/reverse-region", StubHttpServer.raw("down", status = 503))
        model.updateForm { it.copy(regionText = "") }
        model.applyPickedLocation(PickedLocation(22.54, 113.91, "星轨台球", "未知路 1 号"))
        assertEquals("已记录地图位置，未能自动匹配地区，请手动选择地区。", model.locationFieldHint)
        assertEquals("", model.regionFieldHint)

        model.loadIfNeeded()
        model.confirmAreaSelection()
        assertEquals("", model.locationFieldHint)
        assertEquals("", model.regionFieldHint)
    }

    @Test
    fun preloadedModelDoesNotRequestNetwork() = runBlocking(Dispatchers.Default) {
        val session = VenueFixtures.makeSignedInSession(server)
        val model = VenueSubmitModel.preloaded(
            session = session,
            form = VenueSubmitForm(name = "星轨台球", regionText = "广东省 深圳市 南山区", city = "深圳市", district = "南山区", address = "科苑路 8 号"),
        )

        model.loadIfNeeded()

        assertEquals(0, server.requestCount("/api/venue/areas"))
        assertEquals("星轨台球", model.form.name)
    }

    private fun makeModel(session: SessionStore): VenueSubmitModel =
        VenueSubmitModel(session = session, rewardStatusLoader = { null })

    private fun fill(model: VenueSubmitModel) {
        model.updateForm {
            VenueSubmitForm(
                name = "星轨台球",
                regionText = "广东省 深圳市 南山区",
                areaIds = listOf(19L, 321L, 2723L),
                city = "深圳市",
                district = "南山区",
                address = "科苑路 8 号",
                location = PickedLocation(22.54, 113.91, "", ""),
            )
        }
    }

    private fun stubAreas() {
        server.stub("GET", "/api/venue/areas") { request ->
            when (request.query["parent_id"]) {
                "0" -> StubHttpServer.json(VenueFixtures.areaJson(listOf(Triple(19L, 0L, "广东省"))))
                "19" -> StubHttpServer.json(VenueFixtures.areaJson(listOf(Triple(321L, 19L, "深圳市"))))
                else -> StubHttpServer.json(VenueFixtures.areaJson(listOf(Triple(2723L, 321L, "南山区"))))
            }
        }
    }
}
