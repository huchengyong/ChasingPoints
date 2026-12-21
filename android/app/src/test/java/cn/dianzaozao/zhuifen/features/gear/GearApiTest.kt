package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.GearCreateRequest
import cn.dianzaozao.zhuifen.core.domain.GearMatchPayload
import cn.dianzaozao.zhuifen.core.domain.GearUpdateRequest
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

class GearApiTest {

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
    fun catalogBrandsAndProductsEncodeOnlyNonEmptyFilters() = runTest {
        val session = restoredSession()
        val api = GearApi(session)
        server.stub(
            "GET",
            "/api/gear/catalog/brands",
            StubHttpServer.json("""{"success":true,"message":"ok","list":[{"id":1,"name":"Alpha"}]}"""),
        )
        server.stub(
            "GET",
            "/api/gear/catalog/products",
            StubHttpServer.json("""{"success":true,"message":"ok","total":1,"list":[{"id":10,"category":"cue","brand_id":1,"brand_name":"Alpha","name":"A-1","house":false,"roles":[]}]}"""),
        )

        val brands = api.brands(GearCategory.CUE)
        assertEquals(listOf("Alpha"), brands.map { it.name })
        assertEquals(mapOf("category" to "cue"), server.requests("/api/gear/catalog/brands").first().query)

        api.products(category = GearCategory.CUE, brandId = 0L, keyword = "   ", house = false, page = 1)
        assertEquals(
            mapOf("category" to "cue", "page" to "1", "page_size" to "20"),
            server.requests("/api/gear/catalog/products").first().query,
        )

        api.products(category = GearCategory.CHALK, brandId = 5L, keyword = " Taom ", house = true, page = 2, pageSize = 10)
        assertEquals(
            mapOf(
                "category" to "chalk",
                "brand_id" to "5",
                "keyword" to "Taom",
                "house" to "true",
                "page" to "2",
                "page_size" to "10",
            ),
            server.requests("/api/gear/catalog/products").last().query,
        )
    }

    @Test
    fun crudDefaultUserAndMatchEndpointsUseAgreedPathsAndSnakeCaseBodies() = runTest {
        val session = restoredSession()
        val api = GearApi(session)
        val itemJson = """{"id":101,"category":"cue","status":1,"unlisted":false,"house":false,"brand_name":"Alpha","model_name":"A-1","cue_style":"pool","roles":[],"created_at":"2026-10-01T10:00:00Z"}"""

        server.stub("POST", "/api/gear/item/create", StubHttpServer.json("""{"success":true,"message":"ok","item":$itemJson}"""))
        server.stub("POST", "/api/gear/item/update", StubHttpServer.json("""{"success":true,"message":"ok","item":$itemJson}"""))
        server.stub("POST", "/api/gear/item/delete", StubHttpServer.json("""{"success":true,"message":"ok"}"""))
        server.stub("POST", "/api/gear/default/set", StubHttpServer.json("""{"success":true,"message":"ok"}"""))
        server.stub("GET", "/api/gear/user", StubHttpServer.json("""{"success":true,"message":"ok","items":[$itemJson],"defaults":[]}"""))
        server.stub("GET", "/api/gear/match", StubHttpServer.json("""{"success":true,"message":"ok","match_id":55,"game_type":3,"supports_break":true,"editable":true}"""))
        server.stub("POST", "/api/gear/match/update", StubHttpServer.json("""{"success":true,"message":"ok","match_id":55,"editable":true}"""))

        val created = api.create(GearCreateRequest(category = "cue", productId = 10L))
        assertEquals(101L, created?.id)
        val createBody = server.requests("/api/gear/item/create").first().bodyJson
        assertEquals("cue", createBody.getString("category"))
        assertEquals(10L, createBody.getLong("product_id"))

        api.update(GearUpdateRequest(itemId = 101L, updateTip = true, tipProductId = 20L))
        val updateBody = server.requests("/api/gear/item/update").first().bodyJson
        assertEquals(101L, updateBody.getLong("item_id"))
        assertTrue(updateBody.getBoolean("update_tip"))
        assertEquals(20L, updateBody.getLong("tip_product_id"))
        assertFalse(updateBody.has("status"))

        api.setDefault(gameType = 3, slot = GearSlot.BREAK, itemId = 101L)
        val defaultBody = server.requests("/api/gear/default/set").first().bodyJson
        assertEquals(3, defaultBody.getInt("game_type"))
        assertEquals("break", defaultBody.getString("slot"))
        assertEquals(101L, defaultBody.getLong("item_id"))

        api.delete(itemId = 101L)
        assertEquals(101L, server.requests("/api/gear/item/delete").first().bodyJson.getLong("item_id"))

        val friendGear = api.userGear(userId = 88L)
        assertEquals(listOf(101L), friendGear.items.map { it.id })
        assertEquals("88", server.requests("/api/gear/user").first().query["user_id"])

        val matchGear = api.match(matchId = 55L)
        assertEquals(55L, matchGear.matchId)
        assertNull(matchGear.reason)

        api.updateMatch(GearMatchPayload(matchId = 55L, cueItemId = 101L, tipProductId = 20L, chalkProductId = 30L, breakItemId = 0L))
        val matchUpdateBody = server.requests("/api/gear/match/update").first().bodyJson
        assertEquals(55L, matchUpdateBody.getLong("match_id"))
        assertEquals(101L, matchUpdateBody.getLong("cue_item_id"))
    }
}
