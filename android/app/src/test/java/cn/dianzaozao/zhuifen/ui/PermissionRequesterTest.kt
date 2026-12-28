package cn.dianzaozao.zhuifen.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import cn.dianzaozao.zhuifen.features.match.start.QrScannerScreen
import cn.dianzaozao.zhuifen.ui.components.PermissionPurpose
import cn.dianzaozao.zhuifen.ui.components.PermissionRequester
import cn.dianzaozao.zhuifen.ui.components.rememberPermissionRequester
import cn.dianzaozao.zhuifen.ui.theme.ChasingPointsTheme
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 授权流程：先说明用途再弹系统授权框，只有系统不再弹框时才去应用设置。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PermissionRequesterTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val application: Application get() = RuntimeEnvironment.getApplication()
    private val results = mutableListOf<Boolean>()
    private lateinit var requester: PermissionRequester

    /** 系统授权框被请求的次数，以及每次弹出时用户（或系统）的反应。 */
    private var systemPrompts = 0
    private var onSystemPrompt: () -> Unit = {}

    @Test
    fun firstRequestExplainsThenAsksTheSystemInsteadOfOpeningSettings() {
        showRequester()
        request()

        composeRule.onNodeWithText(PermissionPurpose.NEARBY_VENUES.message).assertExists()
        assertEquals("说明用途前不能弹系统授权框", 0, systemPrompts)

        onSystemPrompt = { deny(canAskAgain = true) }
        tap("继续")

        assertEquals(1, systemPrompts)
        assertEquals(listOf(false), results)
        assertNull("第一次拒绝后不能跳到系统设置", nextSettingsIntent())
    }

    @Test
    fun grantingReportsSuccessAndLaterRequestsSkipTheExplanation() {
        showRequester()
        onSystemPrompt = {
            shadowOf(application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        request()
        tap("继续")
        assertEquals("只给大致位置也算已授权", listOf(true), results)

        request()
        composeRule.onAllNodesWithText("继续").assertCountEquals(0)
        assertEquals(listOf(true, true), results)
        assertEquals(1, systemPrompts)
        assertFalse(requester.wasDeclined)
    }

    @Test
    fun settingsOpenOnlyWhenTheSystemStopsAsking() {
        showRequester()
        onSystemPrompt = { deny(canAskAgain = true) }
        request()
        tap("继续")

        // 第二次拒绝后系统不再弹框；这次是用户刚做的选择，不跳设置。
        onSystemPrompt = { deny(canAskAgain = false) }
        request()
        tap("继续")
        assertNull(nextSettingsIntent())

        request()
        tap("继续")
        assertEquals("package:${application.packageName}", nextSettingsIntent()?.dataString)
    }

    @Test
    fun decliningTheExplanationNeverReachesTheSystemPrompt() {
        showRequester()
        request()
        tap("暂不")

        assertEquals(0, systemPrompts)
        assertEquals(listOf(false), results)
        assertTrue(requester.wasDeclined)

        // 之后主动点击仍能走到系统授权框。
        onSystemPrompt = { deny(canAskAgain = true) }
        request()
        tap("继续")
        assertEquals(1, systemPrompts)
        assertNull(nextSettingsIntent())
    }

    @Test
    fun scannerAsksOnceAndWaitsForTheUserAfterARefusal() {
        val visit = mutableIntStateOf(0)
        setContent {
            key(visit.intValue) { QrScannerScreen(onResult = {}) }
        }
        composeRule.onNodeWithText(PermissionPurpose.SCAN.message).assertExists()
        tap("暂不")
        composeRule.onNodeWithText("需要相机权限才能扫码").assertExists()

        // 再次进入扫码不自动弹出，点「去开启」才重新申请。
        composeRule.runOnIdle { visit.intValue += 1 }
        composeRule.onNodeWithText("需要相机权限才能扫码").assertExists()
        composeRule.onAllNodesWithText(PermissionPurpose.SCAN.message).assertCountEquals(0)

        onSystemPrompt = { deny(canAskAgain = true) }
        tap("去开启")
        tap("继续")
        assertEquals(1, systemPrompts)
        assertNull(nextSettingsIntent())
    }

    // MARK: - 支架

    private fun showRequester() = setContent {
        requester = rememberPermissionRequester(PermissionPurpose.NEARBY_VENUES) { results += it }
    }

    private fun setContent(content: @Composable () -> Unit) {
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                systemPrompts += 1
                onSystemPrompt()
                dispatchResult(requestCode, emptyMap<String, Boolean>())
            }
        }
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                ChasingPointsTheme(themeMode = ThemeMode.LIGHT) { content() }
            }
        }
    }

    private fun request() {
        composeRule.runOnIdle { requester.request() }
        composeRule.waitForIdle()
    }

    private fun tap(text: String) {
        composeRule.onNodeWithText(text).performClick()
        composeRule.waitForIdle()
    }

    private fun deny(canAskAgain: Boolean) {
        listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.CAMERA,
        ).forEach {
            shadowOf(application.packageManager).setShouldShowRequestPermissionRationale(it, canAskAgain)
        }
    }

    private fun nextSettingsIntent(): Intent? =
        generateSequence { shadowOf(application).nextStartedActivity }
            .firstOrNull { it.action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS }
}
