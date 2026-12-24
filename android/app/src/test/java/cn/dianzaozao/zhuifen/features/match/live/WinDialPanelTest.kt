package cn.dianzaozao.zhuifen.features.match.live

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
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

/** 九球追分、中式八球与美式九球的记分区：在真实页面上逐块点按，核对提交给服务端的内容。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class WinDialPanelTest {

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

        // 说明文字、副标题和底部撤销都不出现。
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

    @Test
    fun everyAreaOfThePoolDialRecordsHowTheFrameWasWon() = checkPoolDial(3, "接清" to "continue_clear", "炸清" to "break_clear")

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun thePoolDialStaysTappableOnNarrowScreens() = checkPoolDial(4, "小金" to "small_gold", "大金" to "big_gold")

    private fun checkPoolDial(gameType: Int, left: Pair<String, String>, right: Pair<String, String>) =
        withPage(viewerRole = "player1", gameType = gameType, matchFormat = "race_to", targetWins = 65) { server ->
            tap("对手普胜，赢下本局", 0.5f, 0.06f)
            assertEquals("normal 1 2", server.lastWin(count = 1))
            tap("对手${left.first}，赢下本局", 0.8f, 0.1f)
            assertEquals("${left.second} 1 2", server.lastWin(count = 2))
            tap("对手${right.first}，赢下本局", 0.2f, 0.9f)
            assertEquals("${right.second} 1 2", server.lastWin(count = 3))

            composeRule.onNodeWithText("撤销上一局").performScrollTo().performTouchInput {
                down(center)
                up()
            }
            composeRule.waitUntil(5_000) { server.requestCount("/api/match/undo") == 1 }

            composeRule.onNodeWithContentDescription("我方 23 局").assertExists()
            composeRule.onNodeWithContentDescription("对手 18 局").assertExists()
            // 中八和美九不记犯规，也没有旧版的说明文字。
            composeRule.onAllNodesWithContentDescription(FOUL).assertCountEquals(0)
            listOf("记分操作", "撤销", "最近操作", "对局赛制").forEach {
                composeRule.onAllNodesWithText(it).assertCountEquals(0)
            }
        }

    @Test
    fun thePoolRefereeRecordsEitherPlayer() =
        withPage(viewerRole = "referee", gameType = 3, matchFormat = "free") { server ->
            var wins = 0
            listOf("选手1" to 1, "选手2" to 2).forEach { (label, actor) ->
                listOf("普胜" to "normal", "接清" to "continue_clear", "炸清" to "break_clear").forEach { (name, type) ->
                    tap("$label$name，赢下本局", 0.5f, 0.5f)
                    wins += 1
                    assertEquals("$type 1 $actor", server.lastWin(count = wins))
                }
            }
            composeRule.onAllNodesWithText("犯规 · 对方 +1").assertCountEquals(0)
        }

    /** 记下就会结束整场的一局：先不提交，可以改选或取消，滑到底才记。 */
    @Test
    fun theFrameThatEndsTheMatchIsOnlySentAfterAFullSlide() = withPage(
        viewerRole = "player1",
        gameType = 3,
        myScore = 4,
        opponentScore = 6,
        matchFormat = "race_to",
        targetWins = 7,
    ) { server ->
        val normal = "对手普胜，赢下本局"
        val breakClear = "对手炸清，赢下本局"
        val slider = "结束对局 4 : 7，结束后立即结算，不能撤销"
        composeRule.onAllNodesWithContentDescription(slider).assertCountEquals(0)

        tap(normal, 0.5f, 0.5f)
        assertEquals("选中最后一局时也有反馈", HapticFeedbackConstants.VIRTUAL_KEY, shadowOf(hostView).lastHapticFeedbackPerformed())
        composeRule.onNodeWithContentDescription(normal).assertIsSelected()
        composeRule.onNodeWithText("滑动结束 4 : 7 ››").assertExists()

        composeRule.onNodeWithContentDescription("取消，先不记这一局").performClick()
        composeRule.onAllNodesWithContentDescription(slider).assertCountEquals(0)

        tap(normal, 0.5f, 0.5f)
        // 半环外框的正中被球挡住，点右下角。
        tap(breakClear, 0.2f, 0.9f)
        composeRule.onNodeWithContentDescription(breakClear).assertIsSelected()

        composeRule.onNodeWithContentDescription(slider).performTouchInput {
            swipe(start = Offset(height / 2f, centerY), end = Offset(width * 0.6f, centerY))
        }
        composeRule.waitForIdle()
        assertEquals("没滑到底不提交", 0, server.requestCount(ROUND_END))

        composeRule.onNodeWithContentDescription(slider).performTouchInput {
            swipe(start = Offset(height / 2f, centerY), end = Offset(width.toFloat(), centerY))
        }
        assertEquals("break_clear 1 2", server.lastWin(count = 1))
    }

    /** 首局前点赛制胶囊改赛制；滚轮停在哪一行就保存哪一个目标。 */
    @Test
    fun theFormatPillOpensAWheelThatSetsTheTarget() = withPage(
        viewerRole = "player1",
        gameType = 4,
        myScore = 0,
        opponentScore = 0,
        matchFormat = "free",
        canChangeMatchFormat = true,
    ) { server ->
        // 胶囊只有 26dp 高，上下各多出一截可点区域。
        composeRule.onNodeWithContentDescription("对局赛制：自由局数，修改").performTouchInput {
            down(Offset(centerX, -8.dp.toPx()))
            up()
        }
        composeRule.onNodeWithText("不预设胜局，最多进行129局，允许平局").assertExists()
        composeRule.onAllNodesWithContentDescription("对手普胜，赢下本局").assertCountEquals(0)

        composeRule.onNodeWithText("抢 N 局制").performClick()
        val wheel = composeRule.onNodeWithContentDescription("目标局数")
        composeRule.onNodeWithText("先达到10胜，最多可能进行19局").assertExists()

        wheel.performTouchInput {
            swipe(start = Offset(centerX, centerY), end = Offset(centerX, centerY - 88.dp.toPx() - viewConfiguration.touchSlop), durationMillis = 1_000)
        }
        composeRule.waitForIdle()
        assertEquals("往上推两行", 12, model.draftTargetWins)

        wheel.performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
        composeRule.waitForIdle()
        assertEquals("读屏可以直接调节", 7, model.draftTargetWins)
        composeRule.onNodeWithText("先达到7胜，最多可能进行13局").assertExists()

        composeRule.onNodeWithText("保存赛制").performClick()
        composeRule.waitUntil(5_000) { server.requestCount(FORMAT_PATH) == 1 }
        val body = server.requests(FORMAT_PATH).single().bodyJson
        assertEquals("race_to 7", "${body.getString("match_format")} ${body.getInt("target_wins")}")
        composeRule.waitUntil(5_000) { !model.isFormatEditorShown }
        composeRule.onNodeWithContentDescription("对手普胜，赢下本局").assertExists()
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
        gameType: Int = 2,
        matchFormat: String? = null,
        targetWins: Int = 0,
        canChangeMatchFormat: Boolean = false,
        block: (StubHttpServer) -> Unit,
    ) {
        val server = StubHttpServer()
        val toastScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
            listOf(ROUND_END, FOUL_PATH, FORMAT_PATH, "/api/match/undo").forEach {
                server.stub("POST", it, StubHttpServer.json("""{"success":true}"""))
            }
            val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
            runBlocking { session.restore() }
            model = LiveMatchModel.preloaded(
                session = session,
                matchId = 88L,
                snapshot = LiveMatchSnapshot(
                    id = 88L,
                    gameType = gameType,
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
                    matchFormat = matchFormat,
                    targetWins = targetWins,
                    canChangeMatchFormat = canChangeMatchFormat,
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
        const val FORMAT_PATH = "/api/match/format"
        const val NORMAL = "对手普胜，加 4 分"
        const val SMALL_GOLD = "对手小金，加 7 分"
        const val BIG_GOLD = "对手大金，加 10 分"
        const val FOUL = "对手犯规，我方加 1 分"
    }
}
