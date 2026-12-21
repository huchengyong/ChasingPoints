package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GearModelsLifecycleTest {

    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun restoredSession(): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        runBlocking { session.restore() }
        assertNotNull(session.currentIdentity)
        return session
    }

    @Test
    fun indexModelLoadsAppliesDefaultAndPreservesDataOnRefreshFailure() = runTest {
        val session = restoredSession()
        val store = GearStore(session = session)
        val cueJson = """{"id":1,"category":"cue","status":1,"unlisted":false,"house":false,"brand_name":"Alpha","model_name":"A-100","cue_style":"pool","roles":[],"created_at":""}"""
        server.stub("GET", "/api/gear/mine", StubHttpServer.json("""{"success":true,"message":"ok","max_items":30,"items":[$cueJson],"defaults":[]}"""))
        server.stub("POST", "/api/gear/default/set", StubHttpServer.json("""{"success":true,"message":"ok"}"""))

        val model = GearIndexModel(session = session, store = store)
        model.onAppear()

        assertFalse(model.isInitialLoading)
        assertEquals("1/30", model.countText)
        assertNull(model.failure)

        val row = model.defaultsView.first { it.gameType == 3 }
        val err = model.setDefault(row = row, slot = GearSlot.CUE, itemId = 1L)
        assertNull(err)
        assertEquals(1L, model.defaultsView.first { it.gameType == 3 }.cue?.id)

        // 已有数据时强制刷新失败，保留已有数据并展示顶部刷新失败横幅
        server.stub("GET", "/api/gear/mine", StubHttpServer.raw("error", status = 503))
        model.retry()
        assertNotNull(model.data)
        assertNull(model.failure)
        assertNotNull(model.refreshFailure)
    }

    @Test
    fun addModelRestrictsCategoriesDeduplicatesHouseAndCreatesItem() = runTest {
        val session = restoredSession()
        val store = GearStore(session = session)
        server.stub("GET", "/api/gear/mine", StubHttpServer.json("""{"success":true,"message":"ok","max_items":30,"items":[],"defaults":[]}"""))
        store.load()

        // 选择模式传入 cue 应回落到 tip
        val pickModel = GearAddModel(session = session, store = store, requestedCategory = "cue", isPick = true, pickToken = "t1")
        assertEquals(GearCategory.TIP, pickModel.category)

        // 添加模式传入 chalk 应回落到 cue
        val addModel = GearAddModel(session = session, store = store, requestedCategory = "chalk", isPick = false, pickToken = null)
        assertEquals(GearCategory.CUE, addModel.category)

        server.stub("GET", "/api/gear/catalog/brands", StubHttpServer.json("""{"success":true,"message":"ok","list":[{"id":1,"name":"Alpha"}]}"""))
        server.stub("GET", "/api/gear/catalog/products") { req ->
            if (req.query["house"] == "true") {
                StubHttpServer.json("""{"success":true,"message":"ok","total":1,"list":[{"id":99,"category":"cue","brand_id":0,"brand_name":"","name":"球房公杆","house":true,"roles":[]}]}""")
            } else {
                StubHttpServer.json("""{"success":true,"message":"ok","total":2,"list":[{"id":99,"category":"cue","brand_id":0,"brand_name":"","name":"球房公杆","house":true,"roles":[]},{"id":10,"category":"cue","brand_id":1,"brand_name":"Alpha","name":"A-100","house":false,"cue_style":"pool","roles":[]}]}""")
            }
        }
        val createdJson = """{"id":501,"category":"cue","status":1,"unlisted":false,"house":false,"brand_name":"Alpha","model_name":"A-100","cue_style":"pool","roles":[],"created_at":""}"""
        server.stub("POST", "/api/gear/item/create", StubHttpServer.json("""{"success":true,"message":"ok","item":$createdJson}"""))

        addModel.start()
        assertEquals(1, addModel.brands.size)
        assertEquals(99L, addModel.houseProduct?.id)
        // 无关键词与品牌筛选时，公杆不重复出现在普通列表中
        assertEquals(listOf(10L), addModel.products.map { it.id })

        val outcome = addModel.create(GearProductInfo(id = 10L, category = "cue", name = "A-100"))
        assertEquals(GearAddModel.CreateOutcome.Created(501L), outcome)
        assertEquals(listOf(501L), store.peek()?.items?.map { it.id })
        assertTrue(store.consumeJustAdded(501L))

        // 未收录型号校验失败不发请求
        addModel.toggleUnlisted()
        val invalid = addModel.submitUnlisted()
        assertEquals(GearAddModel.CreateOutcome.Failed("请填写型号名称"), invalid)
        assertEquals(1, server.requestCount("/api/gear/item/create"))
    }

    @Test
    fun itemModelConsumesJustAddedAndUpdatesPartsMainRetireAndDelete() = runTest {
        val session = restoredSession()
        val store = GearStore(session = session)
        val activeCueJson = """{"id":10,"category":"cue","status":1,"unlisted":false,"house":false,"brand_name":"Alpha","model_name":"A-100","cue_style":"pool","roles":[],"created_at":""}"""
        val withTipJson = """{"id":10,"category":"cue","status":1,"unlisted":false,"house":false,"brand_name":"Alpha","model_name":"A-100","cue_style":"pool","roles":[],"tip_product":{"id":20,"category":"tip","brand_id":2,"brand_name":"Kamui","name":"Clear S","house":false,"roles":[]},"created_at":""}"""
        val retiredJson = """{"id":10,"category":"cue","status":2,"unlisted":false,"house":false,"brand_name":"Alpha","model_name":"A-100","cue_style":"pool","roles":[],"created_at":""}"""

        server.stub("GET", "/api/gear/mine", StubHttpServer.json("""{"success":true,"message":"ok","max_items":30,"items":[$activeCueJson],"defaults":[]}"""))
        server.stub("POST", "/api/gear/item/update") { req ->
            val body = req.bodyJson
            if (body.has("status") && body.getInt("status") == 2) {
                StubHttpServer.json("""{"success":true,"message":"ok","item":$retiredJson}""")
            } else {
                StubHttpServer.json("""{"success":true,"message":"ok","item":$withTipJson}""")
            }
        }
        server.stub("POST", "/api/gear/default/set", StubHttpServer.json("""{"success":true,"message":"ok"}"""))
        server.stub("POST", "/api/gear/item/delete", StubHttpServer.json("""{"success":true,"message":"ok"}"""))

        store.markJustAdded(10L)
        val model = GearItemModel(session = session, store = store, itemId = 10L)
        model.onAppear()

        assertTrue(model.justAdded)
        assertEquals(4, model.mainRows.size)

        val tipOutcome = model.setPart(GearCategory.TIP, GearProductInfo(id = 20L, category = "tip", brandName = "Kamui", name = "Clear S"))
        assertTrue(tipOutcome.succeeded)
        assertEquals("Kamui Clear S", model.parts.first { it.category == GearCategory.TIP }.text)

        val mainRow = model.mainRows.first { it.gameType == 3 }
        val mainOutcome = model.toggleMain(mainRow)
        assertEquals("已设为中式八球主力", mainOutcome.message)
        assertTrue(model.mainRows.first { it.gameType == 3 }.active)

        val retireOutcome = model.toggleRetire()
        assertEquals("已退役", retireOutcome.message)
        assertTrue(model.retired)
        assertTrue(model.mainRows.isEmpty())

        val deleteOutcome = model.delete()
        assertTrue(deleteOutcome.succeeded)
        assertNull(model.item)
    }

    @Test
    fun friendModelFormatsTitleHandlesNotFriendAndHidesEmptyMainRows() = runTest {
        val session = restoredSession()
        val taModel = GearFriendModel(session = session, userId = 88L, ownerName = "  ")
        assertEquals("TA 的装备", taModel.ownerTitle)

        val namedModel = GearFriendModel(session = session, userId = 88L, ownerName = "阿杰")
        assertEquals("阿杰的装备", namedModel.ownerTitle)

        server.stub("GET", "/api/gear/user", StubHttpServer.json("""{"success":false,"reason":"not_friend","message":"非好友"}"""))
        namedModel.load()
        assertEquals("仅好友可以查看", namedModel.failure?.title)
        assertFalse(namedModel.failure?.retryable ?: true)

        val invalidIdModel = GearFriendModel(session = session, userId = 0L, ownerName = "阿杰")
        invalidIdModel.load()
        assertEquals("用户不存在", invalidIdModel.failure?.title)
        assertFalse(invalidIdModel.failure?.retryable ?: true)

        val cueJson = """{"id":1,"category":"cue","status":1,"unlisted":false,"house":false,"brand_name":"Alpha","model_name":"A-100","cue_style":"pool","roles":[],"created_at":""}"""
        server.stub("GET", "/api/gear/user", StubHttpServer.json("""{"success":true,"message":"ok","items":[$cueJson],"defaults":[]}"""))
        namedModel.load()
        assertNull(namedModel.failure)
        assertEquals(1, namedModel.items.size)
        assertTrue("未设置任何主力时隐藏主力块", namedModel.mainRows.isEmpty())
    }
}
