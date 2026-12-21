package cn.dianzaozao.zhuifen.features.vitalitychase

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.profile.UserOverview
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VitalityChaseModelsTest {

    private suspend fun restoredSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        assertNotNull(session.currentIdentity)
        return session
    }

    @Test
    fun decodesOverviewAndReusableVoucherPayloads() {
        val json = ApiClient.defaultJson()

        val overviewJson = """
            {
              "vitality": {
                "gate_enabled": true,
                "current_vitality": 2,
                "max_vitality": 3,
                "has_available_revive_card": true,
                "available_revive_cards": 1,
                "checkin_today_done": false,
                "checkin_streak_days": 2,
                "checkin_target_days": 3,
                "next_refill_at": "2026-12-10T00:00:00+08:00"
              },
              "chase_points": {
                "enabled": true,
                "available_points": 320,
                "pending_points": 45,
                "frozen": false
              }
            }
        """.trimIndent()
        val overview = json.decodeFromString(UserOverview.serializer(), overviewJson)
        assertEquals(2, overview.vitality?.currentVitality)
        assertEquals(320, overview.chasePoints?.availablePoints)
        assertEquals(45, overview.chasePoints?.pendingPoints)

        val reusableJson = """
            {
              "success": true,
              "list": [
                {
                  "id": 18,
                  "biz_date": "2026-12-10",
                  "venue_id": 10,
                  "venue_name": "星牌球馆",
                  "order_no": "ORD-18",
                  "image_urls": ["https://cdn.zhuifen.cn/v18.jpg"],
                  "status": "pending",
                  "created_at": "2026-12-10T10:00:00+08:00"
                }
              ]
            }
        """.trimIndent()
        val reusable = json.decodeFromString(ReusableVouchersResponse.serializer(), reusableJson)
        assertEquals(18L, reusable.list.first().id)
        assertEquals("星牌球馆", reusable.list.first().venueName)
    }

    @Test
    fun vitalityAndChaseModelsFetchActionsAndIsolateByAccount() = runBlocking {
        val server = StubHttpServer()
        try {
            server.stub(
                "GET",
                "/api/vitality/status",
                StubHttpServer.json(
                    """
                    {
                      "success": true,
                      "gate_enabled": true,
                      "current_vitality": 0,
                      "max_vitality": 3,
                      "next_refill_at": "2026-12-10T00:00:00+08:00",
                      "is_member": true,
                      "member_daily_card_enabled": true,
                      "member_daily_card_claimed": false,
                      "has_available_revive_card": true,
                      "available_revive_cards": 1,
                      "cards": [
                        {
                          "id": 10,
                          "card_type": "member_daily",
                          "source_key": "2026-12-09",
                          "status": "available",
                          "expires_at": "2026-12-09T23:59:59+08:00"
                        }
                      ],
                      "checkin_today_done": false,
                      "checkin_streak_days": 1,
                      "checkin_target_days": 3,
                      "checkin_card_valid_days": 7
                    }
                    """.trimIndent(),
                ),
            )
            server.stub(
                "GET",
                "/api/vitality/logs",
                StubHttpServer.json(
                    """
                    {
                      "success": true,
                      "total": 1,
                      "page": 1,
                      "page_size": 20,
                      "list": [
                        {
                          "id": 1,
                          "biz_type": "match_loss",
                          "change_amount": -1,
                          "balance_after": 0,
                          "remark": "排位负扣活力",
                          "biz_date": "2026-12-09",
                          "created_at": "2026-12-09T10:00:00+08:00"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
            )
            server.stub(
                "POST",
                "/api/vitality/revive",
                StubHttpServer.json(
                    """{"success":true,"message":"活力已回满","current_vitality":3,"max_vitality":3,"used_card_id":10,"used_card_type":"member_daily"}""",
                ),
            )
            server.stub(
                "GET",
                "/api/chase-points/account",
                StubHttpServer.json(
                    """
                    {
                      "success": true,
                      "enabled": true,
                      "available_points": 500,
                      "pending_points": 45,
                      "frozen": false,
                      "current_season_id": 1,
                      "current_season_name": "S12",
                      "watermarks": [
                        {
                          "game_type": 3,
                          "game_type_name": "中式八球",
                          "baseline_score": 1250,
                          "watermark_score": 1450,
                          "current_score": 1410,
                          "gap": 40
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
            )
            server.stub(
                "GET",
                "/api/chase-points/redeem/tiers",
                StubHttpServer.json(
                    """
                    {
                      "success": true,
                      "available_points": 500,
                      "frozen": false,
                      "tiers": [
                        {
                          "code": "vip_7d",
                          "name": "7天会员",
                          "points_cost": 300,
                          "member_days": 7,
                          "enabled": true
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
            )
            server.stub(
                "GET",
                "/api/chase-points/logs",
                StubHttpServer.json("""{"success":true,"total":0,"page":1,"page_size":20,"list":[]}"""),
            )
            server.stub(
                "GET",
                "/api/chase-points/redemptions",
                StubHttpServer.json("""{"success":true,"total":0,"page":1,"page_size":20,"list":[]}"""),
            )
            server.stub(
                "POST",
                "/api/chase-points/redeem",
                StubHttpServer.json("""{"success":true,"message":"兑换成功","redemption_id":99,"points_cost":300,"member_days":7,"available_after":200}"""),
            )

            val session = restoredSession(server)
            val vitalityModel = VitalityCenterModel(session)
            vitalityModel.syncIdentityAndLoad()
            assertEquals(0, vitalityModel.status?.currentVitality)
            assertEquals(1, vitalityModel.availableCards.size)
            assertEquals(1, vitalityModel.logs.size)

            vitalityModel.useReviveCard(vitalityModel.availableCards.first())
            assertEquals("活力已回满", vitalityModel.toastMessage)
            assertEquals(1, server.requestCount("/api/vitality/revive"))

            val chaseModel = ChasePointsModel(session)
            chaseModel.syncIdentityAndLoad()
            assertEquals(500, chaseModel.account?.availablePoints)
            assertEquals("vip_7d", chaseModel.tiers.first().code)
            assertTrue(chaseModel.canRedeem(chaseModel.tiers.first()))

            val redeemed = chaseModel.redeem(chaseModel.tiers.first())
            assertTrue(redeemed)
            assertEquals("兑换成功", chaseModel.toastMessage)
            assertEquals(1, server.requestCount("/api/chase-points/redeem"))

            // 登出后自动清空原账号缓存，防止数据串号
            session.logout()
            vitalityModel.syncIdentityAndLoad()
            chaseModel.syncIdentityAndLoad()
            assertNull(vitalityModel.status)
            assertTrue(vitalityModel.logs.isEmpty())
            assertNull(chaseModel.account)
            assertTrue(chaseModel.tiers.isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun vitalityAndChaseModelsExposeErrorAndLoadingFlagsWithoutFakeData() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/vitality/status", StubHttpServer.raw("service unavailable", 503))
            server.stub("GET", "/api/vitality/logs", StubHttpServer.json("""{"success":true,"total":0,"page":1,"page_size":20,"list":[]}"""))
            server.stub("GET", "/api/chase-points/account", StubHttpServer.raw("service unavailable", 503))
            server.stub("GET", "/api/chase-points/redeem/tiers", StubHttpServer.json("""{"success":true,"available_points":0,"frozen":false,"tiers":[]}"""))
            server.stub("GET", "/api/chase-points/logs", StubHttpServer.json("""{"success":true,"total":0,"page":1,"page_size":20,"list":[]}"""))
            server.stub("GET", "/api/chase-points/redemptions", StubHttpServer.json("""{"success":true,"total":0,"page":1,"page_size":20,"list":[]}"""))

            val vitalityModel = VitalityCenterModel(session)
            vitalityModel.syncIdentityAndLoad()
            assertNull(vitalityModel.status)
            assertNotNull(vitalityModel.errorMessage)
            assertFalse(vitalityModel.isLoading)
            assertFalse(vitalityModel.isLoadingLogs)

            val chaseModel = ChasePointsModel(session)
            chaseModel.syncIdentityAndLoad()
            assertNull(chaseModel.account)
            assertNotNull(chaseModel.errorMessage)
            assertFalse(chaseModel.isLoading)
            assertFalse(chaseModel.isLoadingRecords)

            // 加载阶段中 isLoading / isLoadingLogs 为 true，防止视图误显示空态文案
            val gate = CountDownLatch(1)
            server.stub("GET", "/api/vitality/status") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(
                    """
                    {
                      "success": true,
                      "gate_enabled": true,
                      "current_vitality": 3,
                      "max_vitality": 3,
                      "next_refill_at": "",
                      "is_member": false,
                      "member_daily_card_enabled": true,
                      "member_daily_card_claimed": false,
                      "has_available_revive_card": false,
                      "available_revive_cards": 0,
                      "cards": [],
                      "checkin_today_done": false,
                      "checkin_streak_days": 0,
                      "checkin_target_days": 3,
                      "checkin_card_valid_days": 7
                    }
                    """.trimIndent(),
                )
            }
            val reloadJob = async(Dispatchers.Default) { vitalityModel.refresh() }
            waitUntil { vitalityModel.isLoadingLogs }
            assertTrue(vitalityModel.isLoading)
            assertTrue(vitalityModel.isLoadingLogs)
            gate.countDown()
            reloadJob.await()
            assertFalse(vitalityModel.isLoading)
            assertFalse(vitalityModel.isLoadingLogs)
            assertNotNull(vitalityModel.status)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun voucherUploaderUploadsUpToThreeImagesAndValidatesEmptyInput() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val identity = session.currentIdentity!!
            server.stub(
                "GET",
                "/api/user/upload-token",
                StubHttpServer.json(
                    """
                    {
                      "success": true,
                      "upload_token": "tok-1",
                      "key": "",
                      "upload_url": "https://up-z2.qiniup.com",
                      "domain": "https://cdn.zhuifen.cn"
                    }
                    """.trimIndent(),
                ),
            )

            val uploadedKeys = mutableListOf<String>()
            val fakeQiniu = object : QiniuUploading {
                override suspend fun upload(
                    data: ByteArray,
                    uploadUrl: String,
                    token: String,
                    key: String,
                ): String {
                    assertEquals("tok-1", token)
                    assertEquals("https://up-z2.qiniup.com", uploadUrl)
                    uploadedKeys.add(key)
                    return key
                }
            }

            val voucherUploader = VoucherUploader(
                session = session,
                uploader = fakeQiniu,
                now = { Instant.ofEpochSecond(1_700_000_000L) },
                imageEncoder = { it },
            )

            // 传入 4 张，最多截断上传 3 张
            val urls = voucherUploader.uploadImages(
                rawImagesData = listOf(
                    byteArrayOf(1, 2),
                    byteArrayOf(3, 4),
                    byteArrayOf(5, 6),
                    byteArrayOf(7, 8),
                ),
                identity = identity,
                userId = 88L,
            )
            assertEquals(3, urls.size)
            assertEquals("https://cdn.zhuifen.cn/table-vouchers/88/1700000000_0.jpg", urls[0])
            assertEquals("https://cdn.zhuifen.cn/table-vouchers/88/1700000000_2.jpg", urls[2])
            assertEquals(3, uploadedKeys.size)
            val tokenQuery = server.requests("/api/user/upload-token").first().query
            assertEquals("table_voucher", tokenQuery["scene"])
            assertEquals("jpg", tokenQuery["file_ext"])

            // 空列表直接报业务错
            val emptyError = runCatching {
                voucherUploader.uploadImages(emptyList(), identity = identity, userId = 88L)
            }.exceptionOrNull()
            assertTrue(emptyError is ApiError)
            assertEquals("请至少选择一张开台凭证截图", emptyError?.message)
        } finally {
            server.shutdown()
        }
    }
}
