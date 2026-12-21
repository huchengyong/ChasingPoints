package cn.dianzaozao.zhuifen.features.profile

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MatchQRCodeModelTest {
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
    fun loadRendersTheScannableMatrix() = runBlocking(Dispatchers.Default) {
        val session = makeQrCodeSession()
        server.stub("GET", "/api/match/qrcode", StubHttpServer.json(ProfileFixtures.matchQrCodeJson()))
        val model = MatchQRCodeModel(session = session)

        model.load()

        val ready = model.phase as? MatchQRCodeModel.Phase.Ready
        assertTrue("期望二维码生成成功，实际为 ${model.phase}", ready != null)
        assertTrue((ready?.width ?: 0) > 0)
        assertEquals("https://zhuifen.cn/invite?code=ABC123", model.qrcodeData)
        assertNull(model.inviteCode)
        assertEquals(1, server.requestCount("/api/match/qrcode"))
    }

    @Test
    fun loadExtractsInviteCodeFromEntryLink() = runBlocking(Dispatchers.Default) {
        val session = makeQrCodeSession()
        server.stub(
            "GET",
            "/api/match/qrcode",
            StubHttpServer.json(
                ProfileFixtures.matchQrCodeJson(qrcodeData = "https://www.zhuifen.cn/go/?j=AbCdEf123456"),
            ),
        )
        val model = MatchQRCodeModel(session = session)

        model.load()

        assertEquals("https://www.zhuifen.cn/go/?j=AbCdEf123456", model.qrcodeData)
        assertEquals("AbCdEf123456", model.inviteCode)
        assertEquals("AbCdEf123456", MatchInviteCodeExtractor.extractInviteCode("AbCdEf123456"))
        assertNull(MatchInviteCodeExtractor.extractInviteCode("https://www.zhuifen.cn/go/?j=AbCdEf123456&m=99"))
    }

    @Test
    fun emptyContentFails() = runBlocking(Dispatchers.Default) {
        val session = makeQrCodeSession()
        server.stub(
            "GET",
            "/api/match/qrcode",
            StubHttpServer.json(ProfileFixtures.matchQrCodeJson(qrcodeData = "")),
        )
        val model = MatchQRCodeModel(session = session)

        model.load()

        assertEquals(MatchQRCodeModel.Phase.Failed, model.phase)
    }

    @Test
    fun requestFailureFails() = runBlocking(Dispatchers.Default) {
        val session = makeQrCodeSession()
        server.stub("GET", "/api/match/qrcode", StubHttpServer.raw("service down", 503))
        val model = MatchQRCodeModel(session = session)

        model.load()

        assertEquals(MatchQRCodeModel.Phase.Failed, model.phase)
    }

    @Test
    fun resetDropsLateResultAndKeepsInitialPhase() = runBlocking(Dispatchers.Default) {
        val session = makeQrCodeSession()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/match/qrcode") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(ProfileFixtures.matchQrCodeJson())
        }
        val model = MatchQRCodeModel(session = session)

        val load = async { model.load() }
        waitUntil { server.requestCount("/api/match/qrcode") == 1 }

        model.reset()
        gate.countDown()
        load.await()

        assertEquals("关闭弹层后到达的二维码必须丢弃", MatchQRCodeModel.Phase.Loading, model.phase)
        assertEquals("", model.qrcodeData)
        assertNull(model.inviteCode)
    }

    @Test
    fun retrySucceedsAfterFailure() = runBlocking(Dispatchers.Default) {
        val session = makeQrCodeSession()
        server.stub("GET", "/api/match/qrcode", StubHttpServer.raw("service down", 503))
        val model = MatchQRCodeModel(session = session)

        model.load()
        assertEquals(MatchQRCodeModel.Phase.Failed, model.phase)

        server.stub("GET", "/api/match/qrcode", StubHttpServer.json(ProfileFixtures.matchQrCodeJson()))
        model.load()

        assertTrue("重试后应生成二维码，实际为 ${model.phase}", model.phase is MatchQRCodeModel.Phase.Ready)
        assertEquals(2, server.requestCount("/api/match/qrcode"))
    }

    @Test
    fun autoJoinTriggersOnceWhenNewMatchStartsWhileModalVisible() {
        val tracker = MatchQRCodeAutoJoinTracker(initialMatchId = null)

        assertNull(tracker.onCurrentMatchChanged(null))
        assertNull(tracker.onCurrentMatchChanged(0L))
        assertEquals(99L, tracker.onCurrentMatchChanged(99L))
        // 已触发一次后，同一对局或后续变化不得重复跳转。
        assertNull(tracker.onCurrentMatchChanged(99L))
        assertNull(tracker.onCurrentMatchChanged(100L))
    }

    @Test
    fun autoJoinIgnoresInitialMatchAndTriggersOnlyForDifferentNewMatch() {
        val tracker = MatchQRCodeAutoJoinTracker(initialMatchId = 42L)

        // 弹窗打开前已经存在的同场对局不误跳。
        assertNull(tracker.onCurrentMatchChanged(42L))
        // 新的对局 ID 到达时仅触发一次。
        assertEquals(99L, tracker.onCurrentMatchChanged(99L))
        assertNull(tracker.onCurrentMatchChanged(99L))
    }

    @Test
    fun autoJoinDoesNotTriggerAfterModalDismissed() {
        val tracker = MatchQRCodeAutoJoinTracker(initialMatchId = null)

        tracker.onDismissed()

        assertNull(tracker.onCurrentMatchChanged(99L))
    }

    private fun makeQrCodeSession(): SessionStore =
        server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
}
