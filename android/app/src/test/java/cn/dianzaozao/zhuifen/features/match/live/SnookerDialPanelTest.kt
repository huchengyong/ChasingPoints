package cn.dianzaozao.zhuifen.features.match.live

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 斯诺克记分区的震动：在真实页面上操作，记分时都要轻震，不记分时不震。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class SnookerDialPanelTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var hostView: View
    private lateinit var model: LiveMatchModel

    private val lastHaptic: Int get() = shadowOf(hostView).lastHapticFeedbackPerformed()

    @Test
    fun holdingTheBallOnScoresWithAVibration() = withPage(phase = "colors", ballOn = "green", redsRemaining = 0) { server ->
        composeRule.onNodeWithContentDescription("绿球入袋", substring = true).performScrollTo().performTouchInput { longClick() }
        assertEquals("pot", server.onlyOutcome())
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, lastHaptic)
    }

    @Test
    fun holdingAMissScoresWithAVibration() = withPage(phase = "color_after_red", ballOn = "color_choice", redsRemaining = 0) { server ->
        composeRule.onNodeWithContentDescription("彩球没进").performScrollTo().performTouchInput { longClick() }
        assertEquals("no_score", server.onlyOutcome())
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, lastHaptic)
    }

    @Test
    fun holdingTheRedBeforeOneIsRecordedOnlyHintsWithoutVibration() = withPage { server ->
        composeRule.onNodeWithContentDescription("红球入袋", substring = true).performScrollTo().performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertEquals(0, server.requestCount(STROKE))
        assertEquals("只提示先记红球，不震动", NO_HAPTIC, lastHaptic)
    }

    @Test
    fun theFreeBallVibratesOnceItsResultIsPicked() = withPage(freeBall = true) { server ->
        composeRule.onNodeWithText("记录自由球").performScrollTo().performClick()
        composeRule.onNodeWithText("指定黄球为自由球").performClick()
        composeRule.waitForIdle()
        assertEquals("还没记分，不震动", NO_HAPTIC, lastHaptic)
        composeRule.onNodeWithText("仅自由球入袋").performClick()
        assertEquals("pot", server.onlyOutcome())
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, lastHaptic)
    }

    @Test
    fun theRefereeEndsAVisitWithAVibration() = withPage(viewerRole = "referee") { server ->
        composeRule.onNodeWithContentDescription("上手结束").performScrollTo().performClick()
        assertEquals("no_score", server.onlyOutcome())
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, lastHaptic)
    }

    @Test
    fun theRefereeConfirmsAFoulWithAVibration() = withPage(viewerRole = "referee", foulSheetOnly = true) { server ->
        composeRule.onNodeWithText("确认 · ", substring = true).performScrollTo().performClick()
        assertEquals("foul", server.onlyOutcome())
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, lastHaptic)
    }

    private fun StubHttpServer.onlyOutcome(): String {
        composeRule.waitUntil(5_000) { requestCount(STROKE) == 1 }
        return requests(STROKE).single().bodyJson.getString("outcome")
    }

    private fun withPage(
        viewerRole: String = "player1",
        phase: String = "red",
        ballOn: String = "red",
        redsRemaining: Int = 8,
        freeBall: Boolean = false,
        foulSheetOnly: Boolean = false,
        block: (StubHttpServer) -> Unit,
    ) {
        val server = StubHttpServer()
        val pageScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
            server.stub("POST", STROKE, StubHttpServer.json("""{"success":true}"""))
            val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
            runBlocking { session.restore() }
            model = LiveMatchModel.preloaded(
                session = session,
                matchId = 88L,
                snapshot = LiveMatchSnapshot(
                    id = 88L,
                    gameType = 1,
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
                    myScore = 0,
                    opponentScore = 0,
                    myName = "小周",
                    opponentName = "老王",
                    currentFrameStarted = true,
                    currentRound = 1,
                    snookerRulesVersion = 2,
                    snookerFormat = "free",
                    snookerPhase = phase,
                    snookerBallOn = ballOn,
                    snookerStriker = 2,
                    snookerRedsRemaining = redsRemaining,
                    snookerFreeBallAvailable = freeBall,
                ),
                entry = LiveMatchEntry.PARTICIPANT,
                isSnookerFoulEditorShown = foulSheetOnly,
            )
            composeRule.setContent {
                hostView = LocalView.current
                ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                    if (foulSheetOnly) {
                        // 底部弹层在独立窗口里，直接渲染内容才能读到它的震动。
                        val uiState by model.state.collectAsState()
                        SnookerFoulSheetContent(uiState = uiState, model = model, scope = pageScope)
                    } else {
                        LiveMatchScreen(
                            session = session,
                            activity = ActivityStore(session = session),
                            navigator = AppNavigator(),
                            toast = ToastCenter(scope = pageScope),
                            matchId = 88L,
                            onBack = {},
                            model = model,
                        )
                    }
                }
            }
            composeRule.waitForIdle()
            block(server)
        } finally {
            pageScope.cancel()
            server.shutdown()
        }
    }

    private companion object {
        const val STROKE = "/api/match/snooker/stroke"
        const val NO_HAPTIC = -1
    }
}
