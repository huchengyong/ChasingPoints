package cn.dianzaozao.zhuifen.features.achievement

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AchievementApiTest {
    @Test
    fun honorWallBuildsBoundedQueryWithUserAndSeasonContext() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", "/api/achievement/honor-wall", StubHttpServer.json(AchievementTestFixtures.honorWallJson()))
            val api = AchievementApi(session)

            val response = api.honorWall(
                userId = 18L,
                gameType = 4,
                historySeasonId = 3L,
                historyPage = 2,
                historyPageSize = 10,
            )

            assertTrue(response.success)
            val request = server.requests("/api/achievement/honor-wall").first()
            assertEquals("18", request.query["user_id"])
            assertEquals("4", request.query["game_type"])
            assertEquals("3", request.query["history_season_id"])
            assertEquals("2", request.query["history_page"])
            assertEquals("10", request.query["history_page_size"])
            assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun honorWallOmitsOptionalContextWhenAbsent() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", "/api/achievement/honor-wall", StubHttpServer.json(AchievementTestFixtures.emptyHonorWallJson()))
            val api = AchievementApi(session)

            api.honorWall(gameType = 3, historySeasonId = 0L, historyPage = 1)

            val request = server.requests("/api/achievement/honor-wall").first()
            assertNull(request.query["user_id"])
            assertNull(request.query["history_season_id"])
            assertEquals("3", request.query["game_type"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun detailTitlesEquipAndNotificationRequests() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub("GET", "/api/achievement/detail", StubHttpServer.json(AchievementTestFixtures.unlockedDetailJson()))
            server.stub("GET", "/api/achievement/titles", StubHttpServer.json(AchievementTestFixtures.titlesResponseJson()))
            server.stub("POST", "/api/achievement/title/equip", StubHttpServer.json(AchievementTestFixtures.commonJson()))
            server.stub(
                "GET",
                "/api/notification/list",
                StubHttpServer.json(
                    AchievementTestFixtures.notificationListJson(listOf(AchievementTestFixtures.notificationJson(id = 2L))),
                ),
            )
            server.stub("POST", "/api/notification/read", StubHttpServer.json(AchievementTestFixtures.commonJson()))
            val api = AchievementApi(session)

            val detail = api.detail(achievementId = 7L)
            assertEquals(7L, detail.achievement?.id)
            assertEquals("7", server.requests("/api/achievement/detail").first().query["achievement_id"])

            val titles = api.titles()
            assertEquals(listOf(2L, 3L), titles.list.map { it.id })

            api.equipTitle(titleId = 3L, equip = true)
            val equipBody = server.requests("/api/achievement/title/equip").first().bodyJson
            assertEquals(3L, equipBody.getLong("title_id"))
            assertEquals(true, equipBody.getBoolean("equip"))

            val notifications = api.latestSeasonRolloverNotifications()
            assertEquals(listOf(2L), notifications.map { it.id })
            val listRequest = server.requests("/api/notification/list").first()
            assertEquals("1", listRequest.query["page"])
            assertEquals("10", listRequest.query["page_size"])
            assertEquals("season_rollover", listRequest.query["type"])

            api.markNotificationRead(notificationId = 2L)
            assertEquals(2L, server.requests("/api/notification/read").first().bodyJson.getLong("notification_id"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun equipFailureSurfacesServerMessage() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = AchievementTestFixtures.makeRestoredSession(server)
            server.stub(
                "POST",
                "/api/achievement/title/equip",
                StubHttpServer.json("""{"success":false,"message":"称号不存在"}"""),
            )
            val api = AchievementApi(session)

            try {
                api.equipTitle(titleId = 3L, equip = false)
                fail("业务失败应抛出错误")
            } catch (error: Throwable) {
                assertEquals("称号不存在", error.message)
            }
        } finally {
            server.shutdown()
        }
    }
}
