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

class NotificationPreferencesModelTest {

    private suspend fun restoredSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        assertTrue(session.currentIdentity != null)
        return session
    }

    private fun preferencesJson(
        matchResult: Boolean = true,
        friendRequest: Boolean = true,
        challenge: Boolean = true,
        tournament: Boolean = true,
        follow: Boolean = true,
    ): String = """{"success":true,"match_result_enabled":$matchResult,"friend_request_enabled":$friendRequest,"challenge_enabled":$challenge,"tournament_enabled":$tournament,"follow_enabled":$follow}"""

    @Test
    fun loadReadsPreferences() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/notification/preferences",
                StubHttpServer.json(
                    preferencesJson(
                        matchResult = false,
                        friendRequest = true,
                        challenge = false,
                        tournament = true,
                        follow = false,
                    ),
                ),
            )
            val model = NotificationPreferencesModel(session)

            model.load()

            assertEquals(NotificationPreferencesModel.Phase.READY, model.phase)
            assertFalse(model.preferences.matchResult)
            assertTrue(model.preferences.friendRequest)
            assertFalse(model.preferences.challenge)
            assertTrue(model.preferences.tournament)
            assertFalse(model.preferences.follow)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun toggleSubmitsAllFiveFieldsAndUsesServerResponse() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/notification/preferences", StubHttpServer.json(preferencesJson()))
            server.stub(
                "POST",
                "/api/notification/preferences",
                StubHttpServer.json(
                    preferencesJson(
                        matchResult = true,
                        friendRequest = false,
                        challenge = true,
                        tournament = true,
                        follow = true,
                    ),
                ),
            )
            val model = NotificationPreferencesModel(session)
            model.load()

            val message = model.toggle(NotificationPreferencesModel.Preference.FRIEND_REQUEST, false)

            assertNull(message)
            assertFalse(model.preferences.friendRequest)
            val post = server.requests("/api/notification/preferences").first { it.method == "POST" }
            val keys = post.bodyJson.keys().asSequence().toList().sorted()
            assertEquals(
                listOf(
                    "challenge_enabled",
                    "follow_enabled",
                    "friend_request_enabled",
                    "match_result_enabled",
                    "tournament_enabled",
                ),
                keys,
            )
            assertFalse(post.bodyJson.getBoolean("friend_request_enabled"))
            assertTrue(post.bodyJson.getBoolean("match_result_enabled"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun failureRollsBackToPreviousPreferences() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/notification/preferences", StubHttpServer.json(preferencesJson()))
            server.stub("POST", "/api/notification/preferences", StubHttpServer.raw("service unavailable", 503))
            val model = NotificationPreferencesModel(session)
            model.load()

            val message = model.toggle(NotificationPreferencesModel.Preference.CHALLENGE, false)

            assertEquals("保存失败，请重试", message)
            assertTrue(model.preferences.challenge)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun savingDisablesRepeatedToggles() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/notification/preferences", StubHttpServer.json(preferencesJson()))
            val gate = CountDownLatch(1)
            server.stub("POST", "/api/notification/preferences") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(preferencesJson(tournament = false))
            }
            val model = NotificationPreferencesModel(session)
            model.load()

            val first = async(Dispatchers.Default) {
                model.toggle(NotificationPreferencesModel.Preference.TOURNAMENT, false)
            }
            waitUntil { server.requestCount("/api/notification/preferences") == 2 }
            assertTrue(model.isSaving)

            val second = model.toggle(NotificationPreferencesModel.Preference.MATCH_RESULT, false)
            assertNull(second)

            gate.countDown()
            first.await()

            val posts = server.requests("/api/notification/preferences").filter { it.method == "POST" }
            assertEquals(1, posts.size)
            assertFalse(model.preferences.tournament)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun complianceModeFiltersFollowPreference() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = server.makeSession()
            val compliantModel = NotificationPreferencesModel(session)
            assertFalse(compliantModel.showFollowPreference)
            assertEquals(
                listOf(
                    NotificationPreferencesModel.Preference.MATCH_RESULT,
                    NotificationPreferencesModel.Preference.FRIEND_REQUEST,
                    NotificationPreferencesModel.Preference.CHALLENGE,
                    NotificationPreferencesModel.Preference.TOURNAMENT,
                ),
                compliantModel.visiblePreferences,
            )

            val fullModel = NotificationPreferencesModel(session, showFollowPreference = true)
            assertEquals(5, fullModel.visiblePreferences.size)
            assertTrue(fullModel.visiblePreferences.contains(NotificationPreferencesModel.Preference.FOLLOW))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun identityChangedResetsOnLogoutAndReloadsOnNewIdentity() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/notification/preferences", StubHttpServer.json(preferencesJson(matchResult = false)))
            val model = NotificationPreferencesModel(session)
            model.load()
            assertEquals(NotificationPreferencesModel.Phase.READY, model.phase)
            assertFalse(model.preferences.matchResult)

            session.logout()
            model.identityChanged()
            assertEquals(NotificationPreferencesModel.Phase.IDLE, model.phase)
            assertTrue(model.preferences.matchResult)
        } finally {
            server.shutdown()
        }
    }
}
