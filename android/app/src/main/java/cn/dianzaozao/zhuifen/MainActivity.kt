package cn.dianzaozao.zhuifen

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.MainTabScaffold
import cn.dianzaozao.zhuifen.features.agreement.AgreementContent
import cn.dianzaozao.zhuifen.features.agreement.AgreementScreen
import cn.dianzaozao.zhuifen.features.entry.EntryFunnelRules
import cn.dianzaozao.zhuifen.features.entry.WelcomeScreen
import cn.dianzaozao.zhuifen.features.linkentry.LinkEntryRouting
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.ChasingPointsTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val pendingEntryUrl = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            dispatchEntryIntent(intent)
        }

        val deps = (application as ChasingPointsApp).dependencies

        setContent {
            val themeMode by deps.themePreference.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
            val isDark = themeMode.isDarkTheme(systemDark = isSystemInDarkTheme())
            val identity by deps.session.identity.collectAsState()
            val entryUrl by pendingEntryUrl.collectAsState()
            val navigator = remember { AppNavigator() }
            val toastScope = rememberCoroutineScope()
            val toastCenter = remember(toastScope) { ToastCenter(scope = toastScope) }
            val lifecycleOwner = LocalLifecycleOwner.current

            var isSessionRestored by remember { mutableStateOf(false) }
            var isWelcomePresented by remember {
                mutableStateOf(
                    EntryFunnelRules.shouldShowWelcome(
                        hasViewed = deps.entryAgreementStore.hasViewedWelcome(),
                        isSignedIn = deps.session.currentIdentity != null,
                    ),
                )
            }
            var welcomeAgreementRoute by remember { mutableStateOf<AppRoute?>(null) }
            val canEnterMainApp = EntryFunnelRules.canMountMainApp(
                isSessionRestored = isSessionRestored,
                isWelcomePresented = isWelcomePresented,
            )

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

            // 等启动恢复结束后再决定是否展示首次欢迎页，已登录用户跳过欢迎页（对齐 iOS ContentView.swift）。
            LaunchedEffect(deps.session) {
                deps.session.restore()
                deps.session.isRestoring.first { !it }
                isWelcomePresented = EntryFunnelRules.shouldShowWelcome(
                    hasViewed = deps.entryAgreementStore.hasViewedWelcome(),
                    isSignedIn = deps.session.currentIdentity != null,
                )
                isSessionRestored = true
            }

            // 仅在完成隐私同意且离开欢迎页后才启动网络监听与业务请求（国内安卓商店合规要求）。
            LaunchedEffect(deps.realtime, canEnterMainApp) {
                if (canEnterMainApp) {
                    deps.realtime.startNetworkMonitoring(deps.networkMonitor)
                }
            }

            // 监听会话身份变化，同步聚合活动状态、装备缓存、扫码交接与实时通道，并按新鲜度拉取活动数据。
            LaunchedEffect(identity, canEnterMainApp) {
                if (!canEnterMainApp) return@LaunchedEffect
                deps.activity.syncIdentity()
                deps.gearStore.syncIdentity()
                deps.quickScanFlow.syncIdentity()
                deps.realtime.handleIdentityChange()
                deps.activity.refreshIfNeeded()
            }

            // 只有入口链接会改变页面；其他链接交给系统默认处理（对齐 iOSApp.swift:74-87）。
            LaunchedEffect(entryUrl, canEnterMainApp) {
                if (!canEnterMainApp) return@LaunchedEffect
                val url = entryUrl ?: return@LaunchedEffect
                pendingEntryUrl.value = null
                val route = LinkEntryRouting.route(url) ?: return@LaunchedEffect
                navigator.open(route)
            }

            // 监听前后台生命周期：未同意隐私政策前不触发实时连接与数据刷新。
            DisposableEffect(lifecycleOwner, deps.activity, deps.realtime, canEnterMainApp) {
                val observer = LifecycleEventObserver { _, event ->
                    if (!canEnterMainApp) return@LifecycleEventObserver
                    when (event) {
                        Lifecycle.Event.ON_START -> {
                            deps.realtime.setForeground(true)
                        }
                        Lifecycle.Event.ON_RESUME -> {
                            lifecycleScope.launch {
                                deps.activity.refreshIfNeeded()
                            }
                        }
                        Lifecycle.Event.ON_STOP -> {
                            deps.realtime.setForeground(false)
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            ChasingPointsTheme(themeMode = themeMode) {
                val palette = LocalAppPalette.current
                Box(modifier = Modifier.fillMaxSize()) {
                    if (canEnterMainApp) {
                        MainTabScaffold(
                            session = deps.session,
                            activity = deps.activity,
                            gearStore = deps.gearStore,
                            locationProvider = deps.locationProvider,
                            navigator = navigator,
                            toastCenter = toastCenter,
                            themeMode = themeMode,
                            onSelectThemeMode = { mode ->
                                lifecycleScope.launch {
                                    deps.themePreference.setThemeMode(mode)
                                }
                            },
                            qiniuUploader = deps.qiniuUploader,
                            gameTypePreference = deps.gameTypePreference,
                            entryAgreementStore = deps.entryAgreementStore,
                            quickScanFlow = deps.quickScanFlow,
                            wstAvatarPrefetcher = deps.wstAvatarPrefetcher,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.page),
                        )
                    }

                    if (isWelcomePresented) {
                        BackHandler(enabled = true) {
                            if (welcomeAgreementRoute != null) {
                                welcomeAgreementRoute = null
                            } else {
                                finish()
                            }
                        }

                        WelcomeScreen(
                            onOpenLogin = {
                                deps.entryAgreementStore.markWelcomeViewed()
                                welcomeAgreementRoute = null
                                isWelcomePresented = false
                                navigator.openLogin()
                            },
                            onBrowse = {
                                deps.entryAgreementStore.markWelcomeViewed()
                                welcomeAgreementRoute = null
                                isWelcomePresented = false
                            },
                            onOpenUserAgreement = {
                                welcomeAgreementRoute = AppRoute.UserAgreement
                            },
                            onOpenPrivacyPolicy = {
                                welcomeAgreementRoute = AppRoute.PrivacyPolicy
                            },
                            agreementStore = deps.entryAgreementStore,
                            modifier = Modifier.fillMaxSize(),
                        )

                        // 欢迎页内打开用户协议 / 隐私政策时叠在欢迎层之上，返回后不丢失欢迎层状态。
                        when (welcomeAgreementRoute) {
                            AppRoute.UserAgreement -> {
                                AgreementScreen(
                                    document = AgreementContent.userAgreement,
                                    onBack = { welcomeAgreementRoute = null },
                                )
                            }
                            AppRoute.PrivacyPolicy -> {
                                AgreementScreen(
                                    document = AgreementContent.privacyPolicy,
                                    onBack = { welcomeAgreementRoute = null },
                                )
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchEntryIntent(intent)
    }

    private fun dispatchEntryIntent(intent: Intent?) {
        val url = intent?.dataString?.takeIf { it.isNotEmpty() } ?: return
        pendingEntryUrl.value = url
    }
}
