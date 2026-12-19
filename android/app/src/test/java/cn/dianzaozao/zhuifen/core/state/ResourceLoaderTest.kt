package cn.dianzaozao.zhuifen.core.state

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ResourceLoaderTest {
    private lateinit var server: StubHttpServer

    @Serializable
    private data class ResourceValue(
        val value: Int,
    )

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeSignedInSession(): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun makeLoader(
        session: SessionStore,
        nowMs: () -> Long = System::currentTimeMillis,
    ): ResourceLoader<Int> = ResourceLoader(session = session, nowMs = nowMs) {
        session.authorizedRequest<ResourceValue>("/api/resource").value
    }

    @Test
    fun firstLoadRequestsOnceAndLoadedDoesNotRequestAgain() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", "/api/resource", StubHttpServer.json("""{"success":true,"value":7}"""))
        val loader = makeLoader(session)

        loader.loadIfNeeded()

        assertEquals(ResourceLoader.Phase.Loaded(7), loader.state.value.phase)
        assertEquals(7, loader.value)
        assertFalse(loader.isLoading)

        loader.loadIfNeeded()
        loader.loadIfNeeded()

        assertEquals(1, server.requestCount("/api/resource"))
    }

    @Test
    fun signedInWithoutIdentityStaysIdleAndAnyoneAccessLoadsAsGuest() = runBlocking(Dispatchers.Default) {
        val guestSession = server.makeSession(credentialStore = InMemoryCredentialStore(null))
        val signedLoader = makeLoader(guestSession)

        signedLoader.loadIfNeeded()
        assertEquals(0, server.requestCount("/api/resource"))
        assertEquals(ResourceLoader.Phase.Idle, signedLoader.state.value.phase)

        server.stub("GET", "/api/public", StubHttpServer.json("""{"success":true,"value":3}"""))
        val publicLoader = ResourceLoader(session = guestSession, access = ResourceLoader.Access.ANYONE) {
            guestSession.optionalAuthRequest<ResourceValue>("/api/public").value
        }

        publicLoader.loadIfNeeded()
        assertEquals(ResourceLoader.Phase.Loaded(3), publicLoader.state.value.phase)
        assertEquals(1, server.requestCount("/api/public"))
        assertNull(server.requests("/api/public").first().bearerToken)
    }

    @Test
    fun lateResultAfterLogoutIsDiscarded() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/resource") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json("""{"success":true,"value":1}""")
        }
        val loader = makeLoader(session)

        val job = launch { loader.loadIfNeeded() }
        waitUntil { server.requestCount("/api/resource") == 1 }
        session.logout()
        gate.countDown()
        job.join()

        assertNull("退出后旧账号的结果不得写入", loader.value)
        assertFalse(loader.state.value.phase is ResourceLoader.Phase.Loaded)

        loader.syncIdentity()
        assertEquals(ResourceLoader.Phase.Idle, loader.state.value.phase)
        loader.loadIfNeeded()
        assertEquals(1, server.requestCount("/api/resource"))
    }

    @Test
    fun firstLoadFailureSetsCategoryAndRetryClearsIt() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", "/api/resource", StubHttpServer.raw("service down", status = 503))
        val loader = makeLoader(session)

        loader.loadIfNeeded()

        assertEquals(ResourceLoader.Phase.Failed("服务暂时不可用，请稍后重试"), loader.state.value.phase)
        assertEquals(LoadFailure.Category.SERVER, loader.state.value.failure?.category)

        server.stub("GET", "/api/resource", StubHttpServer.json("""{"success":true,"value":9}"""))
        loader.retry()

        assertEquals(ResourceLoader.Phase.Loaded(9), loader.state.value.phase)
        assertNull(loader.state.value.failure)
        assertEquals(2, server.requestCount("/api/resource"))
    }

    @Test
    fun refreshFailureKeepsValueWithRefreshErrorAndInvalidateRetriesAfterFailure() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", "/api/resource", StubHttpServer.json("""{"success":true,"value":1}"""))
        val loader = makeLoader(session)
        loader.loadIfNeeded()

        loader.invalidate()
        server.stub("GET", "/api/resource", StubHttpServer.raw("service down", status = 503))
        loader.loadIfNeeded()

        assertEquals(ResourceLoader.Phase.Loaded(1), loader.state.value.phase)
        assertEquals("服务暂时不可用，请稍后重试", loader.state.value.refreshError)
        assertNull("刷新失败只记 refreshError", loader.state.value.failure)
        assertFalse(loader.state.value.isRefreshing)

        server.stub("GET", "/api/resource", StubHttpServer.json("""{"success":true,"value":2}"""))
        loader.loadIfNeeded()

        assertEquals(ResourceLoader.Phase.Loaded(2), loader.state.value.phase)
        assertNull(loader.state.value.refreshError)
        assertEquals(3, server.requestCount("/api/resource"))
    }

    @Test
    fun canceledFirstLoadReturnsToIdleAndAllowsImmediateRestart() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val shouldCancel = AtomicInteger(1)
        val directCancelLoader = ResourceLoader(session = session) {
            if (shouldCancel.getAndSet(0) == 1) {
                throw ApiError(message = "请求已取消", kind = ApiError.Kind.CANCELED)
            }
            5
        }

        directCancelLoader.loadIfNeeded()
        assertEquals(ResourceLoader.Phase.Idle, directCancelLoader.state.value.phase)
        assertNull(directCancelLoader.failureMessage)

        directCancelLoader.loadIfNeeded()
        assertEquals(ResourceLoader.Phase.Loaded(5), directCancelLoader.state.value.phase)

        // 前一次首次加载协程已取消但尚未 unwind 完毕时，重入 loadIfNeeded 必须立即重新请求。
        val firstGate = CountDownLatch(1)
        val attempts = AtomicInteger(0)
        val restartLoader = ResourceLoader(session = session) {
            if (attempts.incrementAndGet() == 1) {
                withContext(Dispatchers.IO) {
                    firstGate.await(5, TimeUnit.SECONDS)
                }
                throw CancellationException("canceled")
            }
            42
        }

        val first = launch { restartLoader.loadIfNeeded() }
        waitUntil { attempts.get() == 1 && restartLoader.isLoading }

        first.cancel()
        val second = launch { restartLoader.loadIfNeeded() }
        second.join()
        assertEquals(ResourceLoader.Phase.Loaded(42), restartLoader.state.value.phase)

        firstGate.countDown()
        first.join()
        assertEquals(ResourceLoader.Phase.Loaded(42), restartLoader.state.value.phase)
    }

    @Test
    fun onlyLatestRequestResultIsAccepted() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val firstGate = CountDownLatch(1)
        val secondGate = CountDownLatch(1)
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/resource") {
            if (attempts.incrementAndGet() == 1) {
                firstGate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"value":1}""")
            } else {
                secondGate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"value":2}""")
            }
        }
        val loader = makeLoader(session)

        val first = launch { loader.loadIfNeeded() }
        waitUntil { server.requestCount("/api/resource") == 1 }
        val second = launch { loader.refresh() }
        waitUntil { server.requestCount("/api/resource") == 2 }

        secondGate.countDown()
        second.join()
        assertEquals(ResourceLoader.Phase.Loaded(2), loader.state.value.phase)

        firstGate.countDown()
        first.join()
        assertEquals(ResourceLoader.Phase.Loaded(2), loader.state.value.phase)
    }

    @Test
    fun maxAgeMsSkipsWithinWindowRefreshesAfterAndNullNeverExpires() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val clock = AtomicLong(1_700_000_000_000L)
        server.stub("GET", "/api/resource", StubHttpServer.json("""{"success":true,"value":1}"""))
        val loader = makeLoader(session, nowMs = clock::get)

        loader.loadIfNeeded(maxAgeMs = 60_000L)
        clock.addAndGet(59_000L)
        loader.loadIfNeeded(maxAgeMs = 60_000L)
        assertEquals(1, server.requestCount("/api/resource"))

        val gate = CountDownLatch(1)
        server.stub("GET", "/api/resource") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json("""{"success":true,"value":2}""")
        }
        clock.addAndGet(2_000L)
        val reload = launch { loader.loadIfNeeded(maxAgeMs = 60_000L) }
        waitUntil { server.requestCount("/api/resource") == 2 }

        assertEquals(ResourceLoader.Phase.Loaded(1), loader.state.value.phase)
        assertTrue(loader.state.value.isRefreshing)

        gate.countDown()
        reload.join()
        assertEquals(ResourceLoader.Phase.Loaded(2), loader.state.value.phase)

        clock.addAndGet(30_000L)
        loader.loadIfNeeded(maxAgeMs = 60_000L)
        assertEquals(2, server.requestCount("/api/resource"))

        clock.addAndGet(10L * 24 * 60 * 60 * 1000)
        loader.loadIfNeeded(maxAgeMs = null)
        assertEquals(2, server.requestCount("/api/resource"))
    }
}
