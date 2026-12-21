package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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

class GearStoreTest {

    private lateinit var server: StubHttpServer
    private val clock = AtomicLong(1_700_000_000_000L)
    private val minePath = "/api/gear/mine"

    @Before
    fun setUp() {
        server = StubHttpServer()
        clock.set(1_700_000_000_000L)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun makeStore(): Pair<GearStore, SessionStore> {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        runBlocking { session.restore() }
        assertNotNull(session.currentIdentity)
        val store = GearStore(session = session, nowMs = { clock.get() })
        return store to session
    }

    @Test
    fun firstLoadFetchesOnceAndTtlReusesCache() = runTest {
        server.stub("GET", minePath, StubHttpServer.json(mineJson(message = "first")))
        val (store, _) = makeStore()

        val first = store.load()
        clock.addAndGet(GearStore.TTL_MS - 1L)
        val again = store.load()

        assertEquals("first", first?.message)
        assertEquals(first, again)
        assertEquals(1, server.requestCount(minePath))
        assertEquals("first", store.peek()?.message)
    }

    @Test
    fun expiredOrForcedOrInvalidatedEntryFetchesAgain() = runTest {
        server.stub("GET", minePath, StubHttpServer.json(mineJson(message = "call-1")))
        val (store, _) = makeStore()
        store.load()

        clock.addAndGet(GearStore.TTL_MS)
        server.stub("GET", minePath, StubHttpServer.json(mineJson(message = "call-2")))
        assertEquals("call-2", store.load()?.message)
        assertEquals(2, server.requestCount(minePath))

        server.stub("GET", minePath, StubHttpServer.json(mineJson(message = "call-3")))
        assertEquals("call-3", store.load(force = true)?.message)
        assertEquals(3, server.requestCount(minePath))

        store.markDirty()
        server.stub("GET", minePath, StubHttpServer.json(mineJson(message = "call-4")))
        assertEquals("call-4", store.load()?.message)
        assertEquals(4, server.requestCount(minePath))
    }

    @Test
    fun concurrentReadsShareSingleRequest() = runBlocking {
        val gate = CountDownLatch(1)
        server.stub("GET", minePath) {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(mineJson(message = "shared"))
        }
        val (store, _) = makeStore()

        val reads = (0 until 3).map { async(Dispatchers.IO) { store.load() } }
        waitUntil { server.requestCount(minePath) == 1 }
        gate.countDown()
        val results = reads.awaitAll()

        assertTrue(results.all { it?.message == "shared" })
        assertEquals(1, server.requestCount(minePath))
    }

    @Test
    fun writeDuringReadIsNotHiddenByOlderResponse() = runBlocking {
        val counter = AtomicInteger(0)
        val gates = listOf(CountDownLatch(1), CountDownLatch(1))
        val messages = listOf("before-write", "after-write")
        server.stub("GET", minePath) {
            val idx = counter.getAndIncrement()
            gates[idx].await(5, TimeUnit.SECONDS)
            StubHttpServer.json(mineJson(message = messages[idx]))
        }
        val (store, _) = makeStore()

        val stale = async(Dispatchers.IO) { store.load() }
        waitUntil { server.requestCount(minePath) == 1 }
        store.invalidate()
        val fresh = async(Dispatchers.IO) { store.load() }
        waitUntil { server.requestCount(minePath) == 2 }

        gates[1].countDown()
        assertEquals("after-write", fresh.await()?.message)

        gates[0].countDown()
        assertEquals("旧响应必须交回最新结果", "after-write", stale.await()?.message)
        assertEquals("after-write", store.peek()?.message)
    }

    @Test
    fun switchingAccountsClearsCacheAndDropsLateResponse() = runBlocking {
        val gate = CountDownLatch(1)
        val counter = AtomicInteger(0)
        server.stub("GET", minePath) {
            if (counter.incrementAndGet() == 1) {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(mineJson(message = "old-account"))
            } else {
                StubHttpServer.json(mineJson(message = "new-account"))
            }
        }
        val (store, session) = makeStore()

        val late = async(Dispatchers.IO) { store.load() }
        waitUntil { server.requestCount(minePath) == 1 }

        session.logout()
        store.syncIdentity()
        assertNull(store.peek())

        server.stub(
            "POST",
            "/api/auth/login",
            StubHttpServer.json(
                AuthFixtures.loginResponseJson(
                    access = "second-access",
                    refresh = "second-refresh",
                    userJson = AuthFixtures.userInfoJson(id = 2L, nickname = "另一个人"),
                ),
            ),
        )
        session.login(phone = AuthFixtures.PHONE, code = "123456")

        assertEquals("new-account", store.load()?.message)
        gate.countDown()
        assertNull("旧账号的迟到响应必须丢弃", late.await())
        assertEquals("new-account", store.peek()?.message)
        assertEquals(2, server.requestCount(minePath))
    }

    @Test
    fun localMutationsJustAddedAndPickHandoverWorkAsExpected() = runTest {
        server.stub("GET", minePath, StubHttpServer.json(mineJson(itemsJson = """[{"id":1,"category":"cue","status":1,"unlisted":false,"house":false,"brand_name":"Alpha","model_name":"A-1","cue_style":"pool","roles":[],"created_at":""}]""", defaultsJson = """[{"game_type":3,"slot":"cue","item_id":1}]""")))
        val (store, _) = makeStore()
        store.load()

        val created = GearItemInfo(id = 2L, category = "cue", status = 1, brandName = "Beta", modelName = "B-2")
        store.applyCreated(created)
        assertEquals(listOf(1L, 2L), store.peek()?.items?.map { it.id })

        store.applyDefault(gameType = 3, slot = GearSlot.CUE, itemId = 2L)
        assertEquals(2L, store.peek()?.defaults?.firstOrNull { it.gameType == 3 }?.itemId)

        // 退役自动取消主力
        store.applyUpdated(created.copy(status = GearItemStatus.RETIRED.rawValue))
        assertTrue(store.peek()?.defaults?.none { it.itemId == 2L } == true)

        store.applyDeleted(1L)
        assertEquals(listOf(2L), store.peek()?.items?.map { it.id })

        store.markJustAdded(2L)
        assertFalse(store.consumeJustAdded(1L))
        assertTrue(store.consumeJustAdded(2L))
        assertFalse(store.consumeJustAdded(2L))

        var picked: GearProductInfo? = null
        store.beginPick("tok-1") { picked = it }
        store.finishPick("wrong", GearProductInfo(id = 99L, name = "Wrong"))
        assertNull(picked)
        store.finishPick("tok-1", GearProductInfo(id = 77L, name = "Kamui"))
        assertEquals(77L, picked?.id)

        var canceledCalled = false
        store.beginPick("tok-2") { canceledCalled = true }
        store.cancelPick("tok-2")
        store.finishPick("tok-2", null)
        assertFalse(canceledCalled)
    }

    private fun mineJson(
        message: String = "ok",
        itemsJson: String = "[]",
        defaultsJson: String = "[]",
    ): String = """{"success":true,"message":"$message","max_items":30,"items":$itemsJson,"defaults":$defaultsJson}"""
}
