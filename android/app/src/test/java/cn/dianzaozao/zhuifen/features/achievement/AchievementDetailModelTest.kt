package cn.dianzaozao.zhuifen.features.achievement

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AchievementDetailModelTest {
    private val path = "/api/achievement/detail"

    @Test
    fun loadRequestsAchievementAndExposesDisplayValues() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.unlockedDetailJson()))
            val model = AchievementDetailModel(session = session, achievementId = 7L)

            model.loadIfNeeded()

            assertTrue(model.hasLoaded)
            assertFalse(model.isInitialLoading)
            assertNull(model.failure)
            assertEquals("十胜起步", model.achievement?.name)
            assertEquals(100, model.progressPercent)
            assertEquals("10 / 10", model.progressText)
            assertEquals("胜场", model.categoryLabel)
            assertEquals("通用", model.gameTypeLabel)
            assertEquals(Icons.Rounded.EmojiEvents, model.categoryIcon)
            assertFalse(model.dismissesOnError)
            assertEquals("7", server.requests(path).first().query["achievement_id"])
            assertEquals(AuthFixtures.OLD_ACCESS, server.requests(path).first().bearerToken)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun lockedAchievementShowsPartialProgressAndFallbackEmoji() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.lockedDetailJson()))
            val model = AchievementDetailModel(session = session, achievementId = 8L)

            model.loadIfNeeded()

            assertEquals(false, model.achievement?.unlocked)
            assertEquals(33, model.progressPercent)
            assertEquals("1 / 3", model.progressText)
            assertEquals("连胜", model.categoryLabel)
            assertEquals(Icons.Rounded.LocalFireDepartment, model.categoryIcon)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun missingAchievementFailsThenRetryLoadsContent() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.missingDetailJson()))
            val model = AchievementDetailModel(session = session, achievementId = 99L)

            model.loadIfNeeded()

            assertFalse(model.hasLoaded)
            assertTrue(model.isInitialError)
            assertNotNull(model.failure)
            assertFalse("业务失败可以重试", model.dismissesOnError)

            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.lockedDetailJson()))
            model.retry()

            assertTrue(model.hasLoaded)
            assertNull(model.failure)
            assertFalse(model.isInitialError)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun permissionFailureDismissesInsteadOfRetrying() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub(
                "GET",
                path,
                StubHttpServer.json("""{"success":false,"message":"暂无权限"}""", status = 403),
            )
            val model = AchievementDetailModel(session = session, achievementId = 7L)

            model.loadIfNeeded()

            assertTrue(model.dismissesOnError)
            assertEquals("返回", model.failureFeedback?.actionText)
            assertEquals(LoadFailure.Category.PERMISSION, model.failure?.category)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun guestDoesNotRequest() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeGuestSession(server)
            val model = AchievementDetailModel(session = session, achievementId = 7L)

            model.loadIfNeeded()

            assertTrue(server.requests.isEmpty())
            assertFalse(model.hasLoaded)
            assertFalse(model.isInitialLoading)
            assertFalse(model.isInitialError)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun identityChangeClearsDetail() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", path, StubHttpServer.json(AchievementTestFixtures.unlockedDetailJson()))
            val model = AchievementDetailModel(session = session, achievementId = 7L)
            model.loadIfNeeded()
            assertTrue(model.hasLoaded)

            session.logout()
            model.syncIdentity()

            assertFalse(model.hasLoaded)
            assertNull(model.failure)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun preloadedFactorySkipsNetworkCalls() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            val def = AchievementDef(
                id = 7L,
                key = "wins_10",
                name = "十胜起步",
                category = "wins",
                threshold = 10,
                progress = 10,
                unlocked = true,
                unlockedAt = "2026-08-12 10:00:00",
            )
            val model = AchievementDetailModel.preloaded(
                session = session,
                achievementId = 7L,
                achievement = def,
            )
            model.loadIfNeeded()

            assertTrue(model.hasLoaded)
            assertEquals(100, model.progressPercent)
            assertEquals(0, server.requestCount(path))
        } finally {
            server.shutdown()
        }
    }
}
