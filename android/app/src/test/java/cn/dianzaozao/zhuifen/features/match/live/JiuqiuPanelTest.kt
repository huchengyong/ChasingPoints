package cn.dianzaozao.zhuifen.features.match.live

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import cn.dianzaozao.zhuifen.SNAPSHOT_DEVICE_QUALIFIERS
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.features.match.rules.LiveMatchSnapshot
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.ChasingPointsTheme
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 九球追分记分区：在真实页面上逐块点按，核对提交给服务端的内容。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class JiuqiuPanelTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var hostView: View

    @Test
    fun everyAreaOfTheDialRecordsWhatItShows() = checkDial()

    /** 窄屏整体缩小后，可点区域仍与画面一致，且不超出屏幕。 */
    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun theDialShrinksAndStaysTappableOnNarrowScreens() = checkDial()

    private fun checkDial() = withPage(viewerRole = "player1") { server ->
        // 位置是按钮外框内的比例；点到哪一块由画面上的形状决定，不由外框决定。
        tap(NORMAL, 0.5f, 0.06f)
        assertEquals("normal 4 2", server.lastWin(count = 1))
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, shadowOf(hostView).lastHapticFeedbackPerformed())
        tap(SMALL_GOLD, 0.8f, 0.1f)
        assertEquals("small_gold 7 2", server.lastWin(count = 2))
        tap(BIG_GOLD, 0.2f, 0.9f)
        assertEquals("big_gold 10 2", server.lastWin(count = 3))
        tap(SMALL_GOLD, 0.95f, 0.5f)
        assertEquals("半环外框里露出来的是 9 号球", "normal 4 2", server.lastWin(count = 4))

        // 圆环外的四角、球与半环之间的缝不记分。
        tap(SMALL_GOLD, 0.05f, 0.05f)
        tap(BIG_GOLD, 0.95f, 0.95f)
        tap(SMALL_GOLD, 0.435f, 0.5f)
        assertEquals(4, server.requestCount(ROUND_END))

        tap(FOUL, 0.5f, 0.5f)
        assertEquals(2, server.requests(FOUL_PATH).single().bodyJson.getInt("actor"))
        composeRule.onNodeWithText("撤销上一次").performScrollTo().performTouchInput {
            down(center)
            up()
        }
        composeRule.waitUntil(5_000) { server.requestCount("/api/match/undo") == 1 }

        // 拨盘按屏宽缩放过，各节点的 dp 单位不同，这里按像素比较。
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val foul = composeRule.onNodeWithContentDescription(FOUL).fetchSemanticsNode().boundsInRoot
        val ring = composeRule.onNodeWithContentDescription(SMALL_GOLD).fetchSemanticsNode().boundsInRoot
        assertTrue("拨盘不应超出屏幕：$ring $foul", foul.right < root.right && ring.left > root.left)
        assertEquals("犯规按钮与圆环底部对齐", ring.bottom, foul.bottom, 1f)

        // 旧版的说明文字、副标题和底部撤销都不再出现。
        listOf("记分操作", "撤销", "最近操作", "邀请裁判扫码").forEach {
            composeRule.onAllNodesWithText(it).assertCountEquals(0)
        }
    }

    @Test
    fun theRefereeRecordsEitherPlayer() = withPage(viewerRole = "referee") { server ->
        var wins = 0
        listOf("选手1" to 1, "选手2" to 2).forEach { (label, actor) ->
            listOf("普胜，加 4 分" to "normal 4", "小金，加 7 分" to "small_gold 7", "大金，加 10 分" to "big_gold 10")
                .forEach { (name, expected) ->
                    tap("$label$name", 0.5f, 0.5f)
                    wins += 1
                    assertEquals("$expected $actor", server.lastWin(count = wins))
                }
            tap("${label}犯规，选手${3 - actor}加 1 分", 0.5f, 0.5f)
            assertEquals(actor, server.requests(FOUL_PATH).last().bodyJson.getInt("actor"))
        }
        assertEquals(2, server.requestCount(FOUL_PATH))
    }

    @Test
    fun undoOnlyAppearsOnceSomeoneHasScored() = withPage(viewerRole = "player1", myScore = 0, opponentScore = 0) {
        composeRule.onNodeWithContentDescription(NORMAL).assertExists()
        composeRule.onAllNodesWithText("撤销上一次").assertCountEquals(0)
    }

    private fun tap(label: String, x: Float, y: Float) {
        composeRule.onNodeWithContentDescription(label).performScrollTo().performTouchInput {
            down(Offset(width * x, height * y))
            up()
        }
        composeRule.waitForIdle()
        composeRule.waitUntil(5_000) { !model.isSyncing }
    }

    /** 最近一次赢球请求，格式为「类型 分值 得分方」。 */
    private fun StubHttpServer.lastWin(count: Int): String {
        composeRule.waitUntil(5_000) { requestCount(ROUND_END) == count }
        val body = requests(ROUND_END).last().bodyJson
        return "${body.getString("win_type")} ${body.getInt("score")} ${body.getInt("winner")}"
    }

    private lateinit var model: LiveMatchModel

    private fun withPage(
        viewerRole: String,
        myScore: Int = 23,
        opponentScore: Int = 18,
        block: (StubHttpServer) -> Unit,
    ) {
        val server = StubHttpServer()
        val toastScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
            listOf(ROUND_END, FOUL_PATH, "/api/match/undo").forEach {
                server.stub("POST", it, StubHttpServer.json("""{"success":true}"""))
            }
            val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
            runBlocking { session.restore() }
            model = LiveMatchModel.preloaded(
                session = session,
                matchId = 88L,
                snapshot = LiveMatchSnapshot(
                    id = 88L,
                    gameType = 2,
                    gameTypeName = "九球追分",
                    matchMode = "practice",
                    status = 1,
                    serverRevision = 7L,
                    isPlayer1 = true,
                    viewerRole = viewerRole,
                    refereeBound = viewerRole == "referee",
                    canScore = true,
                    canUndo = true,
                    canFinish = true,
                    finishState = "none",
                    myScore = myScore,
                    opponentScore = opponentScore,
                    player1Score = myScore,
                    player2Score = opponentScore,
                    myName = "小周",
                    opponentName = "老王",
                ),
                entry = LiveMatchEntry.PARTICIPANT,
            )
            composeRule.setContent {
                hostView = LocalView.current
                ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                    LiveMatchScreen(
                        session = session,
                        activity = ActivityStore(session = session),
                        navigator = AppNavigator(),
                        toast = ToastCenter(scope = toastScope),
                        matchId = 88L,
                        onBack = {},
                        model = model,
                    )
                }
            }
            composeRule.waitForIdle()
            block(server)
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    private companion object {
        const val ROUND_END = "/api/match/round/end"
        const val FOUL_PATH = "/api/match/foul"
        const val NORMAL = "对手普胜，加 4 分"
        const val SMALL_GOLD = "对手小金，加 7 分"
        const val BIG_GOLD = "对手大金，加 10 分"
        const val FOUL = "对手犯规，我方加 1 分"
    }
}
