package cn.dianzaozao.zhuifen.features.settings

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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacySettingsModelTest {

    private suspend fun restoredSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        assertTrue(session.currentIdentity != null)
        return session
    }

    @Test
    fun loadReadsBothPrivacySwitches() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"hide_match_record":true,"friends_only_challenges":true}"""),
            )
            val model = PrivacySettingsModel(session)

            model.load()

            assertEquals(PrivacySettingsModel.Phase.READY, model.phase)
            assertTrue(model.hideMatchRecord)
            assertTrue(model.friendsOnlyChallenges)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun loadFailureThenRetry() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/user/privacy", StubHttpServer.raw("service unavailable", 503))
            val model = PrivacySettingsModel(session)

            model.load()
            assertEquals(PrivacySettingsModel.Phase.FAILED, model.phase)

            server.stub(
                "GET",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"hide_match_record":false,"friends_only_challenges":true}"""),
            )
            model.load(force = true)

            assertEquals(PrivacySettingsModel.Phase.READY, model.phase)
            assertFalse(model.hideMatchRecord)
            assertTrue(model.friendsOnlyChallenges)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun hideMatchUpdatesOptimisticallyAndUsesServerValue() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"hide_match_record":false,"friends_only_challenges":false}"""),
            )
            val gate = CountDownLatch(1)
            server.stub("POST", "/api/user/privacy") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"message":"","hide_match_record":true,"friends_only_challenges":false}""")
            }
            val model = PrivacySettingsModel(session)
            model.load()

            val toggle = async(Dispatchers.Default) { model.toggleHideMatch() }
            waitUntil { server.requestCount("/api/user/privacy") == 2 }
            assertTrue("隐藏战绩应先乐观更新", model.hideMatchRecord)

            gate.countDown()
            val message = toggle.await()

            assertEquals("已隐藏战绩", message)
            assertTrue(model.hideMatchRecord)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun hideMatchSuccessFollowsServerValue() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"hide_match_record":false,"friends_only_challenges":false}"""),
            )
            server.stub(
                "POST",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"message":"","hide_match_record":false,"friends_only_challenges":false}"""),
            )
            val model = PrivacySettingsModel(session)
            model.load()

            val message = model.toggleHideMatch()

            assertEquals("已公开战绩", message)
            assertFalse(model.hideMatchRecord)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun hideMatchFailureRollsBack() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"hide_match_record":false,"friends_only_challenges":false}"""),
            )
            server.stub("POST", "/api/user/privacy", StubHttpServer.raw("service unavailable", 503))
            val model = PrivacySettingsModel(session)
            model.load()

            val message = model.toggleHideMatch()

            assertEquals("服务暂时不可用，请稍后重试", message)
            assertFalse(model.hideMatchRecord)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun friendsOnlyDoesNotUpdateOptimistically() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"hide_match_record":false,"friends_only_challenges":false}"""),
            )
            val gate = CountDownLatch(1)
            server.stub("POST", "/api/user/privacy") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"message":"","hide_match_record":false,"friends_only_challenges":true}""")
            }
            val model = PrivacySettingsModel(session)
            model.load()

            val toggle = async(Dispatchers.Default) { model.toggleFriendsOnlyChallenges() }
            waitUntil { server.requestCount("/api/user/privacy") == 2 }
            assertFalse("仅允许好友约球不应乐观更新", model.friendsOnlyChallenges)

            gate.countDown()
            val message = toggle.await()

            assertEquals("已开启仅好友约球", message)
            assertTrue(model.friendsOnlyChallenges)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun requestsOnlyContainModifiedField() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"hide_match_record":false,"friends_only_challenges":false}"""),
            )
            server.stub("POST", "/api/user/privacy") { request ->
                if (request.bodyJson.has("hide_match_record")) {
                    StubHttpServer.json("""{"success":true,"message":"","hide_match_record":true,"friends_only_challenges":false}""")
                } else {
                    StubHttpServer.json("""{"success":true,"message":"","hide_match_record":true,"friends_only_challenges":true}""")
                }
            }
            val model = PrivacySettingsModel(session)
            model.load()

            model.toggleHideMatch()
            model.toggleFriendsOnlyChallenges()

            val posts = server.requests("/api/user/privacy").filter { it.method == "POST" }
            assertEquals(2, posts.size)
            assertEquals(listOf("hide_match_record"), posts[0].bodyJson.keys().asSequence().toList().sorted())
            assertEquals(listOf("friends_only_challenges"), posts[1].bodyJson.keys().asSequence().toList().sorted())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun repeatedTapWhileSavingSendsOnlyOneRequest() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"hide_match_record":false,"friends_only_challenges":false}"""),
            )
            val gate = CountDownLatch(1)
            server.stub("POST", "/api/user/privacy") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"message":"","hide_match_record":true,"friends_only_challenges":false}""")
            }
            val model = PrivacySettingsModel(session)
            model.load()

            val first = async(Dispatchers.Default) { model.toggleHideMatch() }
            waitUntil { server.requestCount("/api/user/privacy") == 2 }
            val second = model.toggleHideMatch()
            assertNull(second)

            gate.countDown()
            first.await()

            val posts = server.requests("/api/user/privacy").filter { it.method == "POST" }
            assertEquals(1, posts.size)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun lateResultAfterLogoutDoesNotChangeState() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"hide_match_record":false,"friends_only_challenges":false}"""),
            )
            val gate = CountDownLatch(1)
            server.stub("POST", "/api/user/privacy") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"message":"","hide_match_record":true,"friends_only_challenges":true}""")
            }
            val model = PrivacySettingsModel(session)
            model.load()

            val toggle = async(Dispatchers.Default) { model.toggleHideMatch() }
            waitUntil { server.requestCount("/api/user/privacy") == 2 }
            session.logout()
            model.identityChanged()
            gate.countDown()

            val message = toggle.await()

            assertNull(message)
            assertEquals(PrivacySettingsModel.Phase.IDLE, model.phase)
            assertFalse(model.hideMatchRecord)
            assertFalse(model.friendsOnlyChallenges)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun privacyAccessibilityValueMatchesPhaseAndSwitchState() {
        assertEquals("读取中", privacyAccessibilityValue(PrivacySettingsModel.Phase.IDLE, false))
        assertEquals("读取中", privacyAccessibilityValue(PrivacySettingsModel.Phase.LOADING, true))
        assertEquals("读取失败", privacyAccessibilityValue(PrivacySettingsModel.Phase.FAILED, false))
        assertEquals("读取失败", privacyAccessibilityValue(PrivacySettingsModel.Phase.FAILED, true))
        assertEquals("已开启", privacyAccessibilityValue(PrivacySettingsModel.Phase.READY, true))
        assertEquals("已关闭", privacyAccessibilityValue(PrivacySettingsModel.Phase.READY, false))
    }
}
