package cn.dianzaozao.zhuifen.features.profile

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionError
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ProfileApiTest {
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
    fun overviewReturnsEverySuccessfulSection() = runBlocking(Dispatchers.Default) {
        val session = makeProfileSession()
        server.stub(
            "GET",
            "/api/user/overview",
            StubHttpServer.json(
                ProfileFixtures.overviewJson(
                    stats = ProfileFixtures.userStatsJson(),
                    reputation = ProfileFixtures.reputationJson(),
                    memberStatus = ProfileFixtures.memberStatusJson(
                        growthLevel = 3,
                        growthPoints = 78,
                        todayGrowthCount = 3,
                    ),
                    favoriteVenueReward = ProfileFixtures.favoriteVenueRewardJson(
                        popupEnabled = false,
                        submittedVenueName = "南山台球会",
                    ),
                    vitality = ProfileFixtures.vitalityJson(),
                    chasePoints = ProfileFixtures.chasePointsJson(),
                ),
            ),
        )

        val overview = ProfileApi(session).overview()

        assertEquals(86, overview.availableStats?.totalMatches)
        assertEquals(51, overview.availableStats?.wins)
        assertEquals(35, overview.availableStats?.losses)
        assertEquals(59.3, overview.availableStats?.winRate ?: 0.0, 0.0001)
        assertEquals(7, overview.availableStats?.maxWinStreak)
        assertEquals("良好", overview.availableReputation?.statusText)
        assertEquals("monthly", overview.availableMemberStatus?.planCode)
        assertEquals(3, overview.availableMemberStatus?.growthLevel)
        assertEquals(78, overview.availableMemberStatus?.growthPoints)
        assertEquals(3, overview.availableMemberStatus?.todayGrowthCount)
        assertEquals(30, overview.availableFavoriteVenueReward?.rewardDays)
        assertEquals(false, overview.availableFavoriteVenueReward?.popupEnabled)
        assertEquals("南山台球会", overview.availableFavoriteVenueReward?.submittedVenueName)
        assertEquals("not_started", overview.availableFavoriteVenueReward?.status)
        assertEquals(8, overview.vitality?.currentVitality)
        assertEquals(1280, overview.chasePoints?.availablePoints)
        assertEquals(AuthFixtures.OLD_ACCESS, server.requests("/api/user/overview").first().bearerToken)
    }

    @Test
    fun overviewDropsFailedAndMissingSectionsWithoutAffectingOthers() = runBlocking(Dispatchers.Default) {
        val session = makeProfileSession()
        server.stub(
            "GET",
            "/api/user/overview",
            StubHttpServer.json(
                ProfileFixtures.overviewJson(
                    stats = ProfileFixtures.userStatsJson(success = true),
                    reputation = ProfileFixtures.reputationJson(success = false),
                    memberStatus = JSONObject.NULL,
                    favoriteVenueReward = ProfileFixtures.favoriteVenueRewardJson(success = false),
                ),
            ),
        )

        val overview = ProfileApi(session).overview()

        assertNotNull("成功的分区不受其他分区影响", overview.availableStats)
        assertNotNull("失败但存在的分区仍保留原始响应", overview.reputation)
        assertNull(overview.availableReputation)
        assertNull(overview.availableMemberStatus)
        assertNull(overview.availableFavoriteVenueReward)
    }

    @Test
    fun overviewTopLevelFailureThrows() = runBlocking(Dispatchers.Default) {
        val session = makeProfileSession()
        server.stub(
            "GET",
            "/api/user/overview",
            StubHttpServer.json("""{"success":false,"message":"读取失败"}"""),
        )

        try {
            ProfileApi(session).overview()
            fail("顶层 success=false 应当抛错")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("读取失败", error.message)
        }
    }

    @Test
    fun rankInfosKeepOnlySupportedGameTypesWithRankInfo() = runBlocking(Dispatchers.Default) {
        val session = makeProfileSession()
        server.stub(
            "GET",
            "/api/rank/infos",
            StubHttpServer.json(
                ProfileFixtures.rankInfosJson(
                    listOf(
                        ProfileFixtures.rankInfoItemJson(1, ProfileFixtures.rankInfoJson(level = 2)),
                        ProfileFixtures.rankInfoItemJson(2, null),
                        ProfileFixtures.rankInfoItemJson(
                            3,
                            ProfileFixtures.rankInfoJson(level = 4, placementRemaining = 2),
                        ),
                        ProfileFixtures.rankInfoItemJson(4, ProfileFixtures.rankInfoJson(level = 1)),
                        ProfileFixtures.rankInfoItemJson(5, ProfileFixtures.rankInfoJson(level = 6)),
                        ProfileFixtures.rankInfoItemJson(0, ProfileFixtures.rankInfoJson(level = 6)),
                    ),
                ),
            ),
        )

        val map = ProfileApi(session).rankInfos()

        assertEquals(listOf(1, 3, 4), map.keys.sorted())
        assertEquals(2, map[1]?.level)
        assertEquals(4, map[3]?.level)
        assertEquals(2, map[3]?.placementRemaining)
        assertNull("旧服务端不返回 placement_remaining", map[1]?.placementRemaining)
        assertEquals(AuthFixtures.OLD_ACCESS, server.requests("/api/rank/infos").first().bearerToken)
    }

    @Test
    fun rankInfosEmptyListReturnsEmptyMap() = runBlocking(Dispatchers.Default) {
        val session = makeProfileSession()
        server.stub(
            "GET",
            "/api/rank/infos",
            StubHttpServer.json(ProfileFixtures.rankInfosJson(emptyList())),
        )

        val map = ProfileApi(session).rankInfos()
        assertTrue(map.isEmpty())
    }

    @Test
    fun matchQrCodeReturnsContentAndDropsInviteToken() = runBlocking(Dispatchers.Default) {
        val session = makeProfileSession()
        server.stub(
            "GET",
            "/api/match/qrcode",
            StubHttpServer.json(ProfileFixtures.matchQrCodeJson()),
        )

        val code = ProfileApi(session).matchQRCode()

        assertEquals("https://zhuifen.cn/invite?code=ABC123", code.qrcodeData)
        assertEquals(300L, code.expiresInSeconds)
        assertEquals(AuthFixtures.OLD_ACCESS, server.requests("/api/match/qrcode").first().bearerToken)
    }

    @Test
    fun matchQrCodeEmptyContentThrows() = runBlocking(Dispatchers.Default) {
        val session = makeProfileSession()
        server.stub(
            "GET",
            "/api/match/qrcode",
            StubHttpServer.json(ProfileFixtures.matchQrCodeJson(qrcodeData = "")),
        )

        try {
            ProfileApi(session).matchQRCode()
            fail("空二维码正文应当抛错")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.INVALID_RESPONSE, error.kind)
            assertEquals("二维码加载失败", error.message)
        }
    }

    @Test
    fun uploadTokenEncodesFileExtQuery() = runBlocking(Dispatchers.Default) {
        val session = makeProfileSession()
        server.stub(
            "GET",
            "/api/user/upload-token",
            StubHttpServer.json(
                """{"success":true,"message":"","upload_token":"tok","key":"avatars/1/a.jpg","upload_url":"https://up.test/","domain":"https://cdn.test/"}""",
            ),
        )

        val resp = ProfileApi(session).uploadToken(fileExt = ".jpg")

        assertEquals("tok", resp.uploadToken)
        assertEquals("avatars/1/a.jpg", resp.key)
        assertEquals("https://up.test/", resp.uploadUrl)
        assertEquals("https://cdn.test/", resp.domain)
        val req = server.requests("/api/user/upload-token").first()
        assertEquals(".jpg", req.query["file_ext"])
        assertEquals(AuthFixtures.OLD_ACCESS, req.bearerToken)
    }

    @Test
    fun signedOutReadsThrowWithoutAnyRequest() = runBlocking(Dispatchers.Default) {
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(null))
        val api = ProfileApi(session)

        assertSignedOut { api.overview() }
        assertSignedOut { api.rankInfos() }
        assertSignedOut { api.matchQRCode() }
        assertSignedOut { api.uploadToken() }

        assertEquals(0, server.requestCount("/api/user/overview"))
        assertEquals(0, server.requestCount("/api/rank/infos"))
        assertEquals(0, server.requestCount("/api/match/qrcode"))
        assertEquals(0, server.requestCount("/api/user/upload-token"))
    }

    private fun makeProfileSession(): SessionStore =
        server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))

    private suspend fun assertSignedOut(block: suspend () -> Unit) {
        try {
            block()
            fail("未登录时不应成功")
        } catch (error: SessionError) {
            assertEquals("登录状态已变更", error.message)
        }
    }
}
