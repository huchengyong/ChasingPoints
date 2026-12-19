package cn.dianzaozao.zhuifen

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.MainTabScaffold
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.ChasingPointsTheme
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val deps = (application as ChasingPointsApp).dependencies

        setContent {
            val themeMode by deps.themePreference.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
            val isDark = themeMode.isDarkTheme(systemDark = isSystemInDarkTheme())
            val identity by deps.session.identity.collectAsState()
            val navigator = remember { AppNavigator() }
            val toastScope = rememberCoroutineScope()
            val toastCenter = remember(toastScope) { ToastCenter(scope = toastScope) }
            val lifecycleOwner = LocalLifecycleOwner.current

            LaunchedEffect(isDark) {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }

            // 启动时恢复本地会话凭据。
            LaunchedEffect(deps.session) {
                deps.session.restore()
            }

            // 监听会话身份变化，同步聚合活动状态并按新鲜度拉取。
            LaunchedEffect(identity) {
                deps.activity.syncIdentity()
                deps.activity.refreshIfNeeded()
            }

            // 返回前台时按 30 秒新鲜度刷新聚合活动状态。
            DisposableEffect(lifecycleOwner, deps.activity) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        lifecycleScope.launch {
                            deps.activity.refreshIfNeeded()
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            ChasingPointsTheme(themeMode = themeMode) {
                MainTabScaffold(
                    session = deps.session,
                    activity = deps.activity,
                    navigator = navigator,
                    toastCenter = toastCenter,
                    themeMode = themeMode,
                    onSelectThemeMode = { mode ->
                        lifecycleScope.launch {
                            deps.themePreference.setThemeMode(mode)
                        }
                    },
                )
            }
        }
    }
}
