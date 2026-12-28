package cn.dianzaozao.zhuifen

import androidx.compose.ui.test.junit4.createComposeRule
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.InMemoryGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.agreement.AgreementContent
import cn.dianzaozao.zhuifen.features.agreement.AgreementScreen
import cn.dianzaozao.zhuifen.features.auth.LoginScreen
import cn.dianzaozao.zhuifen.features.entry.InMemoryEntryFunnelAgreementStore
import cn.dianzaozao.zhuifen.features.entry.WelcomeScreen
import cn.dianzaozao.zhuifen.features.help.FeedbackScreen
import cn.dianzaozao.zhuifen.features.profile.InMemoryFloatRewardSnoozeStore
import cn.dianzaozao.zhuifen.features.profile.MyPageModel
import cn.dianzaozao.zhuifen.features.profile.MyPageScreen
import cn.dianzaozao.zhuifen.features.profile.NicknameEditScreen
import cn.dianzaozao.zhuifen.features.profile.ProfileEditScreen
import cn.dianzaozao.zhuifen.features.settings.NotificationPreferencesModel
import cn.dianzaozao.zhuifen.features.settings.NotificationSettingsScreen
import cn.dianzaozao.zhuifen.features.settings.PrivacySettingsModel
import cn.dianzaozao.zhuifen.features.settings.SettingsScreen
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 1 全部核心页面的亮 / 暗双主题 JVM 快照测试，生成 PNG 到 `app/build/outputs/snapshots/`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class Phase1SnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val noopUploader = object : QiniuUploading {
        override suspend fun upload(
            data: ByteArray,
            uploadUrl: String,
            token: String,
            key: String,
        ): String = key
    }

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
    fun welcomeSnapshots() {
        val agreementStore = InMemoryEntryFunnelAgreementStore()
        captureLightAndDarkSnapshots(composeRule, "Welcome") {
            WelcomeScreen(
                onOpenLogin = {},
                onBrowse = {},
                onOpenUserAgreement = {},
                onOpenPrivacyPolicy = {},
                agreementStore = agreementStore,
            )
        }
    }

    @Test
    fun loginSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = server.makeSession(InMemoryCredentialStore())
            val toast = ToastCenter(scope)
            val agreementStore = InMemoryEntryFunnelAgreementStore()
            captureLightAndDarkSnapshots(composeRule, "Login") {
                LoginScreen(
                    session = session,
                    agreementStore = agreementStore,
                    toast = toast,
                    onLoginSuccess = {},
                    onOpenUserAgreement = {},
                    onOpenPrivacyPolicy = {},
                    onBack = {},
                )
            }
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun agreementSnapshots() {
        captureLightAndDarkSnapshots(composeRule, "Agreement") {
            AgreementScreen(
                document = AgreementContent.userAgreement,
                onBack = {},
            )
        }
    }

    @Test
    fun collectedInfoListSnapshots() {
        captureLightAndDarkSnapshots(composeRule, "CollectedInfoList") {
            AgreementScreen(
                document = AgreementContent.collectedInfoList,
                onBack = {},
            )
        }
    }

    @Test
    fun thirdPartySharingListSnapshots() {
        captureLightAndDarkSnapshots(composeRule, "ThirdPartySharingList") {
            AgreementScreen(
                document = AgreementContent.thirdPartySharingList,
                onBack = {},
            )
        }
    }

    @Test
    fun myPageGuestSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = server.makeSession(InMemoryCredentialStore())
            val activity = ActivityStore(session)
            val navigator = AppNavigator()
            val toast = ToastCenter(scope)
            val gameTypePreference = InMemoryGameTypePreferenceStore()
            captureLightAndDarkSnapshots(composeRule, "MyPage_Guest") {
                MyPageScreen(
                    session = session,
                    activity = activity,
                    navigator = navigator,
                    toast = toast,
                    gameTypePreference = gameTypePreference,
                )
            }
            assertEquals("访客模式不发起业务读取", 0, server.requests.size)
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun myPageSignedInSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = restoredSession(server, userId = 8801L, nickname = "阿追")
            server.stub(
                "GET",
                "/api/user/overview",
                StubHttpServer.json(
                    """
                    {
                      "success": true,
                      "stats": {
                        "success": true,
                        "total_matches": 86,
                        "wins": 51,
                        "losses": 35,
                        "win_rate": 59.3,
                        "max_win_streak": 7
                      },
                      "reputation": {
                        "success": true,
                        "score": 100,
                        "status": "good",
                        "status_text": "良好"
                      },
                      "member_status": {
                        "success": true,
                        "is_active": true,
                        "current_time": "2026-07-20 12:00:00",
                        "plan_code": "monthly",
                        "plan_name": "月卡",
                        "member_expires_at": "2099-08-01 12:00:00",
                        "growth_level": 3
                      },
                      "favorite_venue_reward": {
                        "success": true,
                        "enabled": true,
                        "popup_enabled": true,
                        "reward_days": 30,
                        "new_user_window_days": 7,
                        "status": "pending_review",
                        "submitted_venue_name": "南山台球会"
                      }
                    }
                    """.trimIndent(),
                ),
            )
            server.stub(
                "GET",
                "/api/rank/infos",
                StubHttpServer.json(
                    """
                    {
                      "success": true,
                      "rank_infos": [
                        {
                          "game_type": 3,
                          "rank_info": {
                            "level": 3,
                            "name": "黄金",
                            "icon": "/static/images/ranks/rank_gold.png",
                            "rank_score": 1320,
                            "total_wins": 30,
                            "total_losses": 10,
                            "max_streak": 6,
                            "next_level": 4,
                            "next_name": "铂金",
                            "next_score": 1500,
                            "progress": 64
                          }
                        },
                        {
                          "game_type": 2,
                          "rank_info": {
                            "level": 2,
                            "name": "白银",
                            "icon": "/static/images/ranks/rank_silver.png",
                            "rank_score": 900,
                            "total_wins": 8,
                            "total_losses": 6,
                            "max_streak": 3,
                            "next_level": 3,
                            "next_name": "黄金",
                            "next_score": 1000,
                            "progress": 45
                          }
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
            )

            val gameTypePreference = InMemoryGameTypePreferenceStore(mapOf(8801L to 3))
            val model = MyPageModel(
                session = session,
                preference = gameTypePreference,
                snoozeStore = InMemoryFloatRewardSnoozeStore(),
            )
            runBlocking { model.onAppear() }
            assertEquals(1, server.requestCount("/api/user/overview"))
            assertEquals(1, server.requestCount("/api/rank/infos"))

            val activity = ActivityStore(session)
            val navigator = AppNavigator()
            val toast = ToastCenter(scope)
            captureLightAndDarkSnapshots(composeRule, "MyPage_SignedIn") {
                MyPageScreen(
                    session = session,
                    activity = activity,
                    navigator = navigator,
                    toast = toast,
                    gameTypePreference = gameTypePreference,
                    model = model,
                )
            }
            assertEquals(1, server.requestCount("/api/user/overview"))
            assertEquals(1, server.requestCount("/api/rank/infos"))
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun profileEditSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = restoredSession(server, userId = 8801L, nickname = "阿追")
            val toast = ToastCenter(scope)
            captureLightAndDarkSnapshots(composeRule, "ProfileEdit") {
                ProfileEditScreen(
                    session = session,
                    uploader = noopUploader,
                    toast = toast,
                    onOpenEditNickname = {},
                    onBack = {},
                )
            }
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun nicknameEditSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = restoredSession(server, userId = 8801L, nickname = "阿追")
            val toast = ToastCenter(scope)
            captureLightAndDarkSnapshots(composeRule, "NicknameEdit") {
                NicknameEditScreen(
                    session = session,
                    toast = toast,
                    onBack = {},
                )
            }
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun settingsSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = restoredSession(server, userId = 8801L, nickname = "阿追")
            server.stub(
                "GET",
                "/api/user/privacy",
                StubHttpServer.json("""{"success":true,"hide_match_record":true,"friends_only_challenges":false}"""),
            )
            val privacyModel = PrivacySettingsModel(session)
            runBlocking { privacyModel.load() }
            assertEquals(PrivacySettingsModel.Phase.READY, privacyModel.phase)

            val toast = ToastCenter(scope)
            val gameTypePreference = InMemoryGameTypePreferenceStore(mapOf(8801L to 3))
            captureLightAndDarkSnapshots(composeRule, "Settings") {
                SettingsScreen(
                    session = session,
                    themeMode = ThemeMode.SYSTEM,
                    onThemeModeChange = {},
                    gameTypePreference = gameTypePreference,
                    toast = toast,
                    onOpenNotificationSettings = {},
                    onOpenBlacklist = {},
                    onOpenFeedback = {},
                    onOpenUserAgreement = {},
                    onOpenPrivacyPolicy = {},
                    onOpenCollectedInfo = {},
                    onOpenThirdPartySharing = {},
                    onOpenLogin = {},
                    onBack = {},
                    privacyModel = privacyModel,
                )
            }
            assertEquals(1, server.requestCount("/api/user/privacy"))
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun notificationSettingsSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = restoredSession(server, userId = 8801L, nickname = "阿追")
            server.stub(
                "GET",
                "/api/notification/preferences",
                StubHttpServer.json(
                    """
                    {
                      "success": true,
                      "match_result_enabled": true,
                      "friend_request_enabled": true,
                      "challenge_enabled": false,
                      "tournament_enabled": true,
                      "follow_enabled": true
                    }
                    """.trimIndent(),
                ),
            )
            val model = NotificationPreferencesModel(session)
            runBlocking { model.load() }
            assertEquals(NotificationPreferencesModel.Phase.READY, model.phase)

            val toast = ToastCenter(scope)
            captureLightAndDarkSnapshots(composeRule, "NotificationSettings") {
                NotificationSettingsScreen(
                    session = session,
                    toast = toast,
                    onBack = {},
                    model = model,
                )
            }
            assertEquals(1, server.requestCount("/api/notification/preferences"))
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun feedbackSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = server.makeSession(InMemoryCredentialStore())
            val toast = ToastCenter(scope)
            captureLightAndDarkSnapshots(composeRule, "Feedback") {
                FeedbackScreen(
                    session = session,
                    toast = toast,
                    initialContent = "建议增加更多球馆信息与对局复盘入口。",
                    onBack = {},
                    onOpenLogin = {},
                )
            }
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }
}
