package cn.dianzaozao.zhuifen

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.InMemoryGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.linkentry.LinkEntryInviter
import cn.dianzaozao.zhuifen.features.linkentry.LinkEntryModel
import cn.dianzaozao.zhuifen.features.linkentry.LinkEntryScreen
import cn.dianzaozao.zhuifen.features.match.rules.MatchScanOpponent
import cn.dianzaozao.zhuifen.features.match.rules.MatchSummaryItem
import cn.dianzaozao.zhuifen.features.match.share.SharePosterAssets
import cn.dianzaozao.zhuifen.features.match.share.SharePosterImageDownloader
import cn.dianzaozao.zhuifen.features.match.share.ShareResultData
import cn.dianzaozao.zhuifen.features.match.share.ShareResultModel
import cn.dianzaozao.zhuifen.features.match.share.ShareResultRules
import cn.dianzaozao.zhuifen.features.match.share.ShareResultScreen
import cn.dianzaozao.zhuifen.features.match.start.OpponentCandidate
import cn.dianzaozao.zhuifen.features.match.start.OpponentSelectorModel
import cn.dianzaozao.zhuifen.features.match.start.OpponentSelectorScreen
import cn.dianzaozao.zhuifen.features.match.start.QrScannerScreen
import cn.dianzaozao.zhuifen.features.match.start.QrScannerState
import cn.dianzaozao.zhuifen.features.match.start.QuickScanFlow
import cn.dianzaozao.zhuifen.features.match.start.ScanConfirmModel
import cn.dianzaozao.zhuifen.features.match.start.ScanConfirmScreen
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 5A 全部 7 组页面的亮 / 暗双主题 JVM 快照测试，生成 14 张 PNG 至 `app/build/outputs/snapshots/`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class Phase5ASnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun newToastScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private fun restoredSession(
        server: StubHttpServer,
        userId: Long = 8801L,
        nickname: String = "阿追",
    ): SessionStore {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json(
                AuthFixtures.userInfoResponseJson(
                    AuthFixtures.userInfoJson(id = userId, nickname = nickname),
                ),
            ),
        )
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        runBlocking { session.restore() }
        assertNotNull(session.currentIdentity)
        return session
    }

    @Test
    fun qrScannerScanningSnapshots() {
        captureLightAndDarkSnapshots(composeRule, "QrScanner_Scanning") {
            QrScannerScreen(
                previewState = QrScannerState.SCANNING,
                initialManualEntry = false,
                onResult = {},
            )
        }
    }

    @Test
    fun qrScannerManualSnapshots() {
        captureLightAndDarkSnapshots(composeRule, "QrScanner_Manual") {
            QrScannerScreen(
                previewState = QrScannerState.SCANNING,
                initialManualEntry = true,
                onResult = {},
            )
        }
    }

    @Test
    fun opponentSelectorSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val quickScan = QuickScanFlow(session = session)
            val navigator = AppNavigator()
            val toast = ToastCenter(scope = toastScope)
            val opponents = listOf(
                OpponentCandidate(
                    userId = 8802L,
                    name = "林教练",
                    avatar = "",
                    rankName = "黄金 II",
                    source = "friend",
                    lastMatchAt = "2026-12-10 17:20:00",
                ),
                OpponentCandidate(
                    userId = 8803L,
                    name = "陈清台",
                    avatar = "",
                    rankName = "铂金 I",
                    source = "friend",
                    lastMatchAt = "2026-12-09 21:05:00",
                ),
                OpponentCandidate(
                    userId = 8804L,
                    name = "周斯诺",
                    avatar = "",
                    rankName = "白银 III",
                    source = "friend",
                    lastMatchAt = "2026-12-08 19:40:00",
                ),
                OpponentCandidate(
                    userId = 8805L,
                    name = "球房老王",
                    avatar = "",
                    rankName = "黄金 I",
                    source = "recent",
                    lastMatchAt = "2026-12-10 15:10:00",
                ),
                OpponentCandidate(
                    userId = 8806L,
                    name = "九球小飞",
                    avatar = "",
                    rankName = "青铜 I",
                    source = "recent",
                    lastMatchAt = "2026-12-07 20:30:00",
                ),
            )
            val model = OpponentSelectorModel.preloaded(
                session = session,
                opponents = opponents,
            )

            captureLightAndDarkSnapshots(composeRule, "OpponentSelector") {
                OpponentSelectorScreen(
                    session = session,
                    quickScan = quickScan,
                    navigator = navigator,
                    toast = toast,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun scanConfirmSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val activity = ActivityStore(session = session)
            val quickScan = QuickScanFlow(session = session)
            val gameTypePreference = InMemoryGameTypePreferenceStore()
            val navigator = AppNavigator()
            val toast = ToastCenter(scope = toastScope)
            val model = ScanConfirmModel.preloadedStart(
                session = session,
                opponent = MatchScanOpponent(
                    id = 8802L,
                    nickname = "林教练",
                    avatar = "",
                ),
                gameType = 3,
                defaultGameType = 3,
                modeIndex = 0,
                vitalityGateEnabled = true,
            )

            captureLightAndDarkSnapshots(composeRule, "ScanConfirm") {
                ScanConfirmScreen(
                    session = session,
                    quickScan = quickScan,
                    activity = activity,
                    gameTypePreference = gameTypePreference,
                    navigator = navigator,
                    toast = toast,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun linkEntrySnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = server.makeSession(InMemoryCredentialStore())
            val quickScan = QuickScanFlow(session = session)
            val navigator = AppNavigator()
            val toast = ToastCenter(scope = toastScope)
            val model = LinkEntryModel.preloaded(
                stage = LinkEntryModel.Stage.PREVIEW,
                inviter = LinkEntryInviter(name = "阿豪", avatar = ""),
                expiresAt = "2026-12-10T10:15:00Z",
                previewNow = Instant.parse("2026-12-10T10:00:30Z"),
            )

            captureLightAndDarkSnapshots(composeRule, "LinkEntry") {
                LinkEntryScreen(
                    session = session,
                    url = "https://www.zhuifen.cn/go/?i=ABCD1234EF56",
                    quickScan = quickScan,
                    navigator = navigator,
                    toast = toast,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun shareResultStandardSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val toast = ToastCenter(scope = toastScope)
            val payload = ShareResultRules.payload(
                from = ShareResultData(
                    matchId = 5001L,
                    gameType = 3,
                    gameTypeName = "中式八球",
                    myName = "阿追",
                    myAvatar = "",
                    myScore = 7,
                    opponentName = "林教练",
                    opponentAvatar = "",
                    opponentScore = 4,
                    myVipLevel = 0,
                    opponentVipLevel = 0,
                    myRankLevel = 3,
                    opponentRankLevel = 3,
                    result = "胜利",
                    matchTime = "2026-12-10 18:20:00",
                    rankChange = 24,
                    visibility = "public",
                    matchMode = "ranked",
                    summaryHighlights = listOf(
                        MatchSummaryItem(
                            label = "炸清",
                            value = "2 局",
                            desc = "开球后一杆清台",
                            tone = "gold",
                        ),
                        MatchSummaryItem(
                            label = "最长连胜",
                            value = "4 局",
                            desc = "第 5 至 8 局连续拿下",
                            tone = "green",
                        ),
                    ),
                    summaryStats = listOf(
                        MatchSummaryItem(label = "总胜率", value = "63.6%", desc = "共完成 11 局"),
                        MatchSummaryItem(label = "开球胜率", value = "80.0%", desc = "5 局赢下 4 局"),
                        MatchSummaryItem(label = "清台率", value = "27.3%", desc = "炸清 2 / 接清 1"),
                        MatchSummaryItem(label = "单局均时", value = "4 分 12 秒", desc = "总耗时 46 分钟"),
                    ),
                ),
            )
            val model = ShareResultModel.preloaded(
                session = session,
                matchId = 5001L,
                payload = payload,
            )

            captureLightAndDarkSnapshots(composeRule, "ShareResult_Standard") {
                ShareResultScreen(
                    session = session,
                    matchId = 5001L,
                    toast = toast,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun shareResultMemberSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val session = restoredSession(server)
            val toast = ToastCenter(scope = toastScope)
            val payload = ShareResultRules.payload(
                from = ShareResultData(
                    matchId = 5002L,
                    gameType = 3,
                    gameTypeName = "中式八球",
                    myName = "阿追",
                    myAvatar = "",
                    myScore = 9,
                    opponentName = "陈清台",
                    opponentAvatar = "",
                    opponentScore = 6,
                    myVipLevel = 3,
                    opponentVipLevel = 2,
                    myRankLevel = 6,
                    opponentRankLevel = 5,
                    result = "胜利",
                    matchTime = "2026-12-10 20:15:00",
                    rankChange = 32,
                    visibility = "public",
                    matchMode = "ranked",
                    summaryHighlights = listOf(
                        MatchSummaryItem(
                            label = "炸清",
                            value = "3 局",
                            desc = "黄金段位强势表现",
                            tone = "gold",
                        ),
                        MatchSummaryItem(
                            label = "接清",
                            value = "2 局",
                            desc = "关键球稳定收割",
                            tone = "green",
                        ),
                    ),
                    summaryStats = listOf(
                        MatchSummaryItem(label = "总胜率", value = "60.0%", desc = "15 局拿下 9 局"),
                        MatchSummaryItem(label = "清台率", value = "33.3%", desc = "炸清 3 / 接清 2"),
                        MatchSummaryItem(label = "最长连胜", value = "5 局", desc = "下半场反超锁定胜局"),
                        MatchSummaryItem(label = "对手犯规", value = "2 次", desc = "高压防守制造失误"),
                    ),
                ),
            )
            val assets = SharePosterAssets(
                myAvatar = SharePosterImageDownloader.defaultAvatarBitmap(context, userId = 8801L),
                opponentAvatar = SharePosterImageDownloader.defaultAvatarBitmap(context, userId = 8803L),
                frame = null,
            )
            val model = ShareResultModel.preloaded(
                session = session,
                matchId = 5002L,
                payload = payload,
                assets = assets,
            )

            captureLightAndDarkSnapshots(composeRule, "ShareResult_Member") {
                ShareResultScreen(
                    session = session,
                    matchId = 5002L,
                    toast = toast,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }
}
