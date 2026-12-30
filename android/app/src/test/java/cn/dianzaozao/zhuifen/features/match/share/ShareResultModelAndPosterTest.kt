package cn.dianzaozao.zhuifen.features.match.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.platform.QrCodeGenerator
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.EntryLink
import cn.dianzaozao.zhuifen.features.match.rules.MatchSummaryItem
import java.util.Collections
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 战绩海报读取模型、会员远程素材并行下载/降级与 750px 离屏 Bitmap 渲染测试，
 * 1:1 复刻 iOS `ShareResultTests.swift` 读取与位图部分。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ShareResultModelAndPosterTest {

    private fun pixelBitmap(color: Int = Color.BLUE): Bitmap =
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
        }

    private suspend fun restoredSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun shareJson(
        myName: String = "我",
        myAvatar: String = "",
        myScore: Int = 7,
        myVipLevel: Int = 0,
        myRankLevel: Int = 0,
        opponentName: String = "对手",
        opponentAvatar: String = "",
        opponentScore: Int = 5,
        opponentVipLevel: Int = 0,
    ): String = JSONObject().apply {
        put("success", true)
        put(
            "data",
            JSONObject().apply {
                put("match_id", 42L)
                put("game_type", 3)
                put("game_type_name", "中式八球")
                put("my_name", myName)
                put("my_avatar", myAvatar)
                put("my_score", myScore)
                put("opponent_name", opponentName)
                put("opponent_avatar", opponentAvatar)
                put("opponent_score", opponentScore)
                put("my_vip_level", myVipLevel)
                put("opponent_vip_level", opponentVipLevel)
                put("my_rank_level", myRankLevel)
                put("opponent_rank_level", 0)
                put("result", "胜利")
                put("match_time", "2026/11/10 20:00")
                put("rank_change", 2)
                put("visibility", "public")
                put("match_mode", "ranked")
                put(
                    "summary_highlights",
                    JSONArray().put(
                        JSONObject().apply {
                            put("label", "清台")
                            put("value", "1 次")
                        },
                    ),
                )
                put(
                    "summary_stats",
                    JSONArray().put(
                        JSONObject().apply {
                            put("label", "进球")
                            put("value", "7")
                        },
                    ),
                )
            },
        )
    }.toString()

    @Test
    fun loadRendersPosterFromShareResponse() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/share/match",
                StubHttpServer.json(
                    shareJson(
                        myName = "阿豪",
                        myScore = 9,
                        opponentName = "阿杰",
                        opponentScore = 4,
                        opponentVipLevel = 5,
                    ),
                ),
            )
            var rendered: SharePosterPayload? = null
            val model = ShareResultModel(
                session = session,
                matchId = 42L,
                api = ShareResultApi(session),
                loadImage = { null },
                render = { payload, _ ->
                    rendered = payload
                    pixelBitmap()
                },
            )

            model.load()

            assertEquals(ShareResultModel.Phase.READY, model.phase)
            assertEquals("阿豪", model.payload?.myName)
            assertEquals(SharePosterBadge(text = "VIP5", tier = "premium"), model.payload?.opponentBadge)
            assertEquals(model.payload, rendered)
            assertNotNull(model.posterBitmap)
            val request = server.requests("/api/share/match").single()
            assertEquals("42", request.query["match_id"])
            assertNotNull(request.bearerToken)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun loadFailureFallsBackToPosterInsteadOfErrorPage() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/share/match", StubHttpServer.raw("down", status = 503))
            val model = ShareResultModel(
                session = session,
                matchId = 42L,
                api = ShareResultApi(session),
                loadImage = { null },
                render = { _, _ -> pixelBitmap() },
            )

            model.load()

            assertEquals(ShareResultModel.Phase.READY, model.phase)
            assertEquals("中式八球", model.payload?.gameTypeName)
            assertEquals(0, model.payload?.myScore)
            assertEquals(EntryLink.BASE, model.payload?.qrURL)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun businessFailureAlsoFallsBackToPoster() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/share/match",
                StubHttpServer.json("""{"success":false,"message":"无权查看该对局"}"""),
            )
            val model = ShareResultModel(
                session = session,
                matchId = 42L,
                api = ShareResultApi(session),
                loadImage = { null },
                render = { _, _ -> pixelBitmap() },
            )

            model.load()

            assertEquals(ShareResultModel.Phase.READY, model.phase)
            assertEquals("我", model.payload?.myName)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun renderFailureIsTheOnlyPathToFailedState() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/share/match", StubHttpServer.json(shareJson()))
            val model = ShareResultModel(
                session = session,
                matchId = 42L,
                api = ShareResultApi(session),
                loadImage = { null },
                render = { _, _ -> null },
            )

            model.load()

            assertEquals(ShareResultModel.Phase.FAILED, model.phase)
            assertNotNull(model.payload)
            assertNull(model.posterBitmap)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun memberPosterDownloadsAvatarFrameAndOpponentAvatar() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/share/match",
                StubHttpServer.json(
                    shareJson(
                        myAvatar = "https://img.example/me.png",
                        myVipLevel = 3,
                        myRankLevel = 3,
                        opponentAvatar = "https://img.example/op.png",
                    ),
                ),
            )
            val requested = Collections.synchronizedList(mutableListOf<String>())
            var loadedAssets: SharePosterAssets? = null
            val model = ShareResultModel(
                session = session,
                matchId = 42L,
                api = ShareResultApi(session),
                loadImage = { url ->
                    requested.add(url)
                    pixelBitmap()
                },
                fallbackAvatar = { pixelBitmap(Color.GRAY) },
                render = { _, assets ->
                    loadedAssets = assets
                    pixelBitmap()
                },
            )

            model.load()

            assertEquals(ShareResultModel.Phase.READY, model.phase)
            assertEquals(
                setOf(
                    "https://img.example/me.png",
                    "https://img.example/op.png",
                    "https://cdn.zhuifen.cn/static/images/avatar-frames/frame_gold.png",
                ),
                requested.toSet(),
            )
            assertEquals(3, requested.size)
            assertNotNull(loadedAssets?.myAvatar)
            assertNotNull(loadedAssets?.opponentAvatar)
            assertNotNull(loadedAssets?.frame)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun memberPosterStillRendersWhenImagesCannotBeDownloaded() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/share/match",
                StubHttpServer.json(
                    shareJson(
                        myAvatar = "https://img.example/me.png",
                        myVipLevel = 5,
                        myRankLevel = 2,
                        opponentAvatar = "https://img.example/op.png",
                    ),
                ),
            )
            var loadedAssets: SharePosterAssets? = null
            val fallback = pixelBitmap(Color.DKGRAY)
            val model = ShareResultModel(
                session = session,
                matchId = 42L,
                api = ShareResultApi(session),
                loadImage = { null },
                fallbackAvatar = { fallback },
                render = { _, assets ->
                    loadedAssets = assets
                    pixelBitmap()
                },
            )

            model.load()

            assertEquals(ShareResultModel.Phase.READY, model.phase)
            assertNotNull(model.posterBitmap)
            assertNotNull(loadedAssets?.myAvatar)
            assertNotNull(loadedAssets?.opponentAvatar)
            assertNull(loadedAssets?.frame)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun nonMemberPosterSkipsRemoteImages() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/share/match", StubHttpServer.json(shareJson()))
            val requested = Collections.synchronizedList(mutableListOf<String>())
            var loadedAssets: SharePosterAssets? = null
            val model = ShareResultModel(
                session = session,
                matchId = 42L,
                api = ShareResultApi(session),
                loadImage = { url ->
                    requested.add(url)
                    pixelBitmap()
                },
                render = { _, assets ->
                    loadedAssets = assets
                    pixelBitmap()
                },
            )

            model.load()

            assertEquals(ShareResultModel.Phase.READY, model.phase)
            assertTrue(requested.isEmpty())
            assertNull(loadedAssets?.myAvatar)
            assertNull(loadedAssets?.opponentAvatar)
            assertNull(loadedAssets?.frame)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun lateResponseDroppedWhenSessionChangesDuringLoad() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            server.stub("GET", "/api/share/match") {
                started.complete(Unit)
                runBlocking { gate.await() }
                StubHttpServer.json(shareJson())
            }
            val model = ShareResultModel(
                session = session,
                matchId = 42L,
                api = ShareResultApi(session),
                render = { _, _ -> pixelBitmap() },
            )

            val job = async { model.load() }
            started.await()
            session.logout()
            gate.complete(Unit)
            job.await()

            assertEquals(ShareResultModel.Phase.LOADING, model.phase)
            assertNull(model.posterBitmap)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun posterRendersStandardAndAllThreeMemberTiersAtExactCanvasDimensions() {
        val standardPayload = ShareResultRules.payload(
            ShareResultData(
                matchId = 42L,
                gameType = 3,
                gameTypeName = "中式八球",
                myName = "阿豪",
                myScore = 9,
                opponentName = "阿杰",
                opponentScore = 4,
                opponentVipLevel = 3,
                result = "胜利",
                matchTime = "2026/11/10 20:00",
                rankChange = 3,
                visibility = "public",
                matchMode = "ranked",
                summaryHighlights = listOf(
                    MatchSummaryItem("连下三局", "3", "从 3:4 追到 6:4", "gold"),
                    MatchSummaryItem("清台", "1", "关键第八局", "purple"),
                ),
                summaryStats = listOf(
                    MatchSummaryItem("进球数", "41"),
                    MatchSummaryItem("成功率", "86%", tone = "cyan"),
                ),
            ),
        )
        val qr = QrCodeGenerator.generateBitmap(standardPayload.qrURL, sizePx = 120)
        assertNotNull(qr)

        val standardBitmap = ShareResultPosterRenderer.renderBitmap(
            payload = standardPayload,
            qrBitmap = qr,
        )
        assertEquals(750, standardBitmap.width)
        assertEquals(standardPayload.height.roundToInt(), standardBitmap.height)
        // 普通用户海报上下两端都是暖黑底，不再是藏青。
        for (y in listOf(10, standardBitmap.height - 10)) {
            val base = standardBitmap.getPixel(10, y)
            assertEquals(255, Color.alpha(base))
            assertTrue("y=$y 应为暖黑", Color.red(base) > Color.blue(base))
        }
        // 二维码区域白底与背景有明显像素差
        val qrTopY = (standardPayload.height - 216f).roundToInt() + 2
        assertEquals(Color.WHITE, standardBitmap.getPixel(62, qrTopY))

        // 验证 2x 缩放输出 1500px 宽
        val hdBitmap = ShareResultPosterRenderer.renderBitmap(
            payload = standardPayload,
            qrBitmap = null,
            scale = 2f,
        )
        assertEquals(1500, hdBitmap.width)
        assertEquals((standardPayload.height * 2f).roundToInt(), hdBitmap.height)

        // 验证 3 档 VIP 会员模板（VIP1 standard / VIP3 advanced / VIP5 premium）均正确渲染
        val avatar = Bitmap.createBitmap(88, 88, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(0, 150, 136))
        }
        val frame = Bitmap.createBitmap(143, 143, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(224, 174, 18)
                style = Paint.Style.STROKE
                strokeWidth = 10f
            }
            c.drawCircle(71.5f, 71.5f, 60f, p)
        }
        val assets = SharePosterAssets(myAvatar = avatar, opponentAvatar = avatar, frame = frame)
        val topPixels = listOf(1, 3, 5).map { vip ->
            val memberPayload = ShareResultRules.payload(
                ShareResultData(
                    matchId = 42L,
                    gameType = 3,
                    gameTypeName = "中式八球",
                    myName = "阿豪",
                    myScore = 9,
                    opponentName = "阿杰",
                    opponentScore = 4,
                    myVipLevel = vip,
                    myRankLevel = 4,
                    opponentVipLevel = 5,
                    result = "胜利",
                    matchTime = "2026/11/10 20:00",
                    rankChange = 3,
                    visibility = "public",
                    matchMode = "ranked",
                ),
            )
            val bmp = ShareResultPosterRenderer.renderBitmap(
                payload = memberPayload,
                qrBitmap = qr,
                assets = assets,
            )
            assertEquals(750, bmp.width)
            assertEquals(memberPayload.height.roundToInt(), bmp.height)
            bmp.getPixel(5, 5)
        }
        // 三档 VIP 顶部背景渐变色互不相同
        assertEquals(3, topPixels.toSet().size)
    }
}
