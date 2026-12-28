package cn.dianzaozao.zhuifen.features.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.InMemoryGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.ChasingPointsTheme
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** 备案号须对所有人可见（含访客），并能打开工信部备案系统核对。 */
    @Test
    fun guestsCanSeeTheIcpRecordAndOpenTheOfficialQuerySite() {
        val server = StubHttpServer()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val opened = mutableListOf<String>()
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        try {
            val session = server.makeSession(InMemoryCredentialStore())
            composeRule.setContent {
                CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                    ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                        SettingsScreen(
                            session = session,
                            themeMode = ThemeMode.LIGHT,
                            onThemeModeChange = {},
                            gameTypePreference = InMemoryGameTypePreferenceStore(),
                            toast = ToastCenter(scope),
                            onOpenNotificationSettings = {},
                            onOpenBlacklist = {},
                            onOpenFeedback = {},
                            onOpenUserAgreement = {},
                            onOpenPrivacyPolicy = {},
                            onOpenCollectedInfo = {},
                            onOpenThirdPartySharing = {},
                            onOpenLogin = {},
                            onBack = {},
                        )
                    }
                }
            }

            composeRule.onNodeWithText("沪ICP备2021037913号-12A").performScrollTo().assertIsDisplayed().performClick()
            assertEquals(listOf("https://beian.miit.gov.cn/"), opened)
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    /** 应用商店要求两份清单放在二级菜单里，访客也能打开。 */
    @Test
    fun guestsCanOpenBothPersonalInfoListsFromSettings() {
        val server = StubHttpServer()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val opened = mutableListOf<String>()
        try {
            val session = server.makeSession(InMemoryCredentialStore())
            composeRule.setContent {
                ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                    SettingsScreen(
                        session = session,
                        themeMode = ThemeMode.LIGHT,
                        onThemeModeChange = {},
                        gameTypePreference = InMemoryGameTypePreferenceStore(),
                        toast = ToastCenter(scope),
                        onOpenNotificationSettings = {},
                        onOpenBlacklist = {},
                        onOpenFeedback = {},
                        onOpenUserAgreement = {},
                        onOpenPrivacyPolicy = {},
                        onOpenCollectedInfo = { opened += "collected" },
                        onOpenThirdPartySharing = { opened += "shared" },
                        onOpenLogin = {},
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithText("已收集个人信息清单").performScrollTo().performClick()
            composeRule.onNodeWithText("与第三方共享个人信息清单").performScrollTo().performClick()
            assertEquals(listOf("collected", "shared"), opened)
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }
}
