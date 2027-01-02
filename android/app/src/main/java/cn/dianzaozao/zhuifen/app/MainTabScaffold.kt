package cn.dianzaozao.zhuifen.app

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.R
import cn.dianzaozao.zhuifen.core.domain.GameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.entry.EntryFunnelAgreementStore
import cn.dianzaozao.zhuifen.features.gear.GearStore
import cn.dianzaozao.zhuifen.features.home.HomeModel
import cn.dianzaozao.zhuifen.features.home.HomeScreen
import cn.dianzaozao.zhuifen.features.match.start.QrScannerScreen
import cn.dianzaozao.zhuifen.features.match.start.QuickScanFlow
import cn.dianzaozao.zhuifen.features.match.start.QuickScanResult
import cn.dianzaozao.zhuifen.features.messages.MessageCenterModel
import cn.dianzaozao.zhuifen.features.messages.MessageCenterScreen
import cn.dianzaozao.zhuifen.features.news.NewsHomeScreen
import cn.dianzaozao.zhuifen.features.news.SaiXunListModel
import cn.dianzaozao.zhuifen.features.news.WstAvatarPrefetcher
import cn.dianzaozao.zhuifen.features.profile.MyPageModel
import cn.dianzaozao.zhuifen.features.profile.MyPageScreen
import cn.dianzaozao.zhuifen.features.profile.SharedPreferencesFloatRewardSnoozeStore
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.components.ToastOverlay
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 按 Tab、选中态与亮暗模式解析底部栏图标资源，严格对齐 iOS `MainTabView.swift`。
 */
@DrawableRes
internal fun tabIconRes(
    tab: MainTab,
    selected: Boolean,
    isDark: Boolean,
): Int = when (tab) {
    MainTab.HOME -> when {
        selected -> R.drawable.tab_home_selected
        isDark -> R.drawable.tab_home_dark
        else -> R.drawable.tab_home_light
    }
    MainTab.NEWS -> when {
        selected -> R.drawable.tab_news_selected
        isDark -> R.drawable.tab_news_dark
        else -> R.drawable.tab_news_light
    }
    MainTab.SCAN -> R.drawable.tab_scan
    MainTab.MESSAGES -> when {
        selected && isDark -> R.drawable.tab_message_selected_dark
        selected -> R.drawable.tab_message_selected_light
        isDark -> R.drawable.tab_message_dark
        else -> R.drawable.tab_message_light
    }
    MainTab.ME -> when {
        selected -> R.drawable.tab_me_selected
        isDark -> R.drawable.tab_me_dark
        else -> R.drawable.tab_me_light
    }
}

/**
 * 五个主 Tab 导航壳：首页 / 赛程 / 扫码 / 消息 / 我的。
 * 扫码仅触发全屏扫码与快速开局流程而不切换 Tab；子页面压栈时隐藏底部栏并支持系统返回键退栈。
 */
@Composable
fun MainTabScaffold(
    session: SessionStore,
    activity: ActivityStore,
    gearStore: GearStore,
    locationProvider: LocationProviding,
    navigator: AppNavigator,
    toastCenter: ToastCenter,
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    qiniuUploader: QiniuUploading,
    gameTypePreference: GameTypePreferenceStore,
    entryAgreementStore: EntryFunnelAgreementStore,
    quickScanFlow: QuickScanFlow,
    wstAvatarPrefetcher: WstAvatarPrefetcher? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saveableStateHolder = rememberSaveableStateHolder()
    val navState by navigator.state.collectAsState()
    val identity by session.identity.collectAsState()
    val expiredNotice by session.sessionExpiredNotice.collectAsState()
    val activityState by activity.state.collectAsState()

    // 退出或切换账号时推进世代并清空已保存的 Tab 滚动与页面模型，避免旧用户数据残留；
    // 普通 Tab 切换与子页进出复用常驻模型与 SaveableState，保持数据与滚动位置不闪烁。
    var tabSessionEpoch by remember { mutableIntStateOf(0) }
    val homeModel = remember(session, locationProvider, tabSessionEpoch) {
        HomeModel(session = session, location = locationProvider)
    }
    val newsModel = remember(session, tabSessionEpoch) {
        SaiXunListModel(session = session)
    }
    val messageModel = remember(session, activity, tabSessionEpoch) {
        MessageCenterModel(session = session, activity = activity)
    }
    val myPageModel = remember(session, gameTypePreference, context, tabSessionEpoch) {
        MyPageModel(
            session = session,
            preference = gameTypePreference,
            snoozeStore = SharedPreferencesFloatRewardSnoozeStore(context),
        )
    }

    // 退出、会话失效或切换账号时清空所有 Tab 的导航栈与常驻状态；从访客变为登录不清栈。
    var previousIdentity by remember { mutableStateOf(identity) }
    LaunchedEffect(wstAvatarPrefetcher) {
        if (wstAvatarPrefetcher == null) return@LaunchedEffect
        delay(3_000)
        runCatching { wstAvatarPrefetcher.runIfNeeded() }
    }
    LaunchedEffect(identity) {
        val old = previousIdentity
        val current = identity
        previousIdentity = current
        if (old != null && (current == null || old.userId != current.userId)) {
            val expiredEpoch = tabSessionEpoch
            tabSessionEpoch += 1
            MainTab.entries.forEach { tab ->
                saveableStateHolder.removeState(expiredEpoch to tab)
            }
            navigator.reset()
        }
    }

    BackHandler(enabled = navState.isScanPresented || navState.canPop) {
        if (navState.isScanPresented) {
            navigator.dismissScan(clearRematch = true)
        } else {
            navigator.pop()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        val activeRoute = navState.currentRoute
        if (activeRoute != null) {
            AppRouteDestination(
                route = activeRoute,
                session = session,
                activity = activity,
                gearStore = gearStore,
                locationProvider = locationProvider,
                navigator = navigator,
                toastCenter = toastCenter,
                themeMode = themeMode,
                onSelectThemeMode = onSelectThemeMode,
                qiniuUploader = qiniuUploader,
                gameTypePreference = gameTypePreference,
                entryAgreementStore = entryAgreementStore,
                quickScanFlow = quickScanFlow,
                onBack = { navigator.pop() },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Scaffold(
                containerColor = palette.page,
                contentColor = palette.textPrimary,
                bottomBar = {
                    MainTabBottomBar(
                        selectedTab = navState.selectedTab,
                        messageBadge = activityState.messageBadge,
                        onSelectTab = { tab ->
                            navigator.select(tab, isSignedIn = identity != null)
                        },
                    )
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    saveableStateHolder.SaveableStateProvider(key = tabSessionEpoch to navState.selectedTab) {
                        when (navState.selectedTab) {
                            MainTab.HOME -> HomeScreen(
                                session = session,
                                activity = activity,
                                location = locationProvider,
                                navigator = navigator,
                                model = homeModel,
                            )
                            MainTab.NEWS -> NewsHomeScreen(
                                session = session,
                                navigator = navigator,
                                model = newsModel,
                            )
                            MainTab.MESSAGES -> MessageCenterScreen(
                                session = session,
                                activity = activity,
                                navigator = navigator,
                                toast = toastCenter,
                                model = messageModel,
                            )
                            MainTab.ME -> MyPageScreen(
                                session = session,
                                activity = activity,
                                navigator = navigator,
                                toast = toastCenter,
                                gameTypePreference = gameTypePreference,
                                model = myPageModel,
                            )
                            MainTab.SCAN -> Unit
                        }
                    }
                }
            }
        }

        if (navState.isScanPresented) {
            QrScannerScreen(
                initialManualEntry = navState.scanStartsManual,
                onResult = { outcome ->
                    // 消费并清空「再来一局」上下文后立即关闭扫码层，再按结果分流（对齐 iOS MainTabView.swift:89-158）。
                    val rematch = navigator.pendingRematch
                    navigator.dismissScan(clearRematch = true)
                    scope.launch {
                        val result = runCatching {
                            quickScanFlow.start(rematch = rematch) { outcome }
                        }.getOrNull() ?: return@launch
                        when (result) {
                            QuickScanResult.Login -> navigator.openLogin()
                            is QuickScanResult.Confirm -> navigator.open(AppRoute.ScanConfirm)
                            is QuickScanResult.Error -> toastCenter.show(result.message ?: "扫码失败")
                            QuickScanResult.Mismatch -> toastCenter.show("请扫描指定对手的匹配码")
                            is QuickScanResult.Spectate -> navigator.open(AppRoute.LiveMatch(matchId = result.matchId))
                            QuickScanResult.Busy,
                            QuickScanResult.Cancelled,
                            QuickScanResult.Stale,
                            -> Unit
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (expiredNotice != null) {
            AlertDialog(
                onDismissRequest = { session.acknowledgeSessionExpired() },
                containerColor = palette.card,
                titleContentColor = palette.textPrimary,
                textContentColor = palette.textSecondary,
                title = { Text("登录状态已失效") },
                text = { Text(expiredNotice.orEmpty().ifBlank { "请重新登录" }) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            session.acknowledgeSessionExpired()
                            navigator.openLogin()
                        },
                    ) {
                        Text(
                            text = "重新登录",
                            color = palette.brandStrong,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { session.acknowledgeSessionExpired() }) {
                        Text(
                            text = "暂不登录",
                            color = palette.textSecondary,
                        )
                    }
                },
            )
        }

        ToastOverlay(toastCenter = toastCenter)
    }
}

@Composable
private fun MainTabBottomBar(
    selectedTab: MainTab,
    messageBadge: MessageBadge,
    onSelectTab: (MainTab) -> Unit,
) {
    val palette = LocalAppPalette.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainTab.entries.forEach { tab ->
                val isSelected = tab != MainTab.SCAN && selectedTab == tab
                val iconRes = tabIconRes(
                    tab = tab,
                    selected = isSelected,
                    isDark = palette.isDark,
                )
                val badge = if (tab == MainTab.MESSAGES) messageBadge else MessageBadge.None
                val accessibilityLabel = when (badge) {
                    MessageBadge.None -> tab.title
                    MessageBadge.Dot -> "${tab.title}，有待处理事项"
                    is MessageBadge.Text -> "${tab.title}，${badge.value} 条未读"
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .semantics {
                            contentDescription = accessibilityLabel
                            selected = isSelected
                        }
                        .clickable(
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(tab) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(id = iconRes),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(if (tab == MainTab.SCAN) 28.dp else 24.dp),
                            )
                            when (badge) {
                                MessageBadge.None -> Unit
                                MessageBadge.Dot -> {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 3.dp, y = (-2).dp)
                                            .size(8.dp)
                                            .background(AppTheme.danger, CircleShape),
                                    )
                                }
                                is MessageBadge.Text -> {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 10.dp, y = (-4).dp)
                                            .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                                            .background(AppTheme.danger, CircleShape)
                                            .padding(horizontal = 4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = badge.value,
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            lineHeight = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.title,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) palette.brandStrong else palette.textMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
