package cn.dianzaozao.zhuifen.app

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.R
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.SectionHeader
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.components.ToastOverlay
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode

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
 * 五个主 Tab 导航壳：首页 / 赛讯 / 扫码 / 消息 / 我的。
 * 扫码仅触发全屏占位流程而不切换 Tab；子页面压栈时隐藏底部栏并支持系统返回键退栈。
 */
@Composable
fun MainTabScaffold(
    session: SessionStore,
    activity: ActivityStore,
    navigator: AppNavigator,
    toastCenter: ToastCenter,
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val navState by navigator.state.collectAsState()
    val identity by session.identity.collectAsState()
    val expiredNotice by session.sessionExpiredNotice.collectAsState()
    val activityState by activity.state.collectAsState()

    // 退出、会话失效或切换账号时清空所有 Tab 的导航栈；从访客变为登录不清栈。
    var previousIdentity by remember { mutableStateOf(identity) }
    LaunchedEffect(identity) {
        val old = previousIdentity
        val current = identity
        previousIdentity = current
        if (old != null && (current == null || old.userId != current.userId)) {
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
                    when (navState.selectedTab) {
                        MainTab.HOME -> HomeRootPlaceholder(
                            isSignedIn = identity != null,
                            onOpenRoute = { navigator.open(it) },
                            onRequestScan = { navigator.requestScan(isSignedIn = identity != null) },
                        )
                        MainTab.NEWS -> TabRootPlaceholder(
                            title = MainTab.NEWS.title,
                            phaseSummary = "Phase 5 · 赛讯与球馆列表",
                            quickRouteTitle = "查看规则百科",
                            onQuickRoute = { navigator.open(AppRoute.RulesIndex) },
                        )
                        MainTab.MESSAGES -> TabRootPlaceholder(
                            title = MainTab.MESSAGES.title,
                            phaseSummary = "Phase 4 · 消息中心与约球通知",
                            quickRouteTitle = "查看约球列表",
                            onQuickRoute = { navigator.open(AppRoute.Challenges(ChallengeTab.RECEIVED)) },
                        )
                        MainTab.ME -> MeRootPlaceholder(
                            isSignedIn = identity != null,
                            themeMode = themeMode,
                            onSelectThemeMode = onSelectThemeMode,
                            onOpenLogin = { navigator.openLogin() },
                            onOpenSettings = { navigator.open(AppRoute.Settings) },
                        )
                        MainTab.SCAN -> Unit
                    }
                }
            }
        }

        if (navState.isScanPresented) {
            ScanPlaceholderOverlay(
                startsManual = navState.scanStartsManual,
                onDismiss = { navigator.dismissScan(clearRematch = true) },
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

@Composable
private fun HomeRootPlaceholder(
    isSignedIn: Boolean,
    onOpenRoute: (AppRoute) -> Unit,
    onRequestScan: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.brand_logo),
                contentDescription = "追分",
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp)),
                contentScale = ContentScale.Crop,
            )
            Column {
                Text(
                    text = "追分",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
                Text(
                    text = if (isSignedIn) "已登录" else "访客浏览中",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(title = "Phase 0 基础骨架")
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "主题系统、网络会话核心、56 路由注册表与 5-Tab 导航壳已就绪。",
                fontSize = 14.sp,
                color = palette.textSecondary,
            )
            Spacer(modifier = Modifier.height(16.dp))
            AppPrimaryButton(
                text = "扫码开局",
                onClick = onRequestScan,
            )
            Spacer(modifier = Modifier.height(10.dp))
            AppSecondaryButton(
                text = "排行榜",
                onClick = { onOpenRoute(AppRoute.Ranking) },
            )
        }
    }
}

@Composable
private fun TabRootPlaceholder(
    title: String,
    phaseSummary: String,
    quickRouteTitle: String,
    onQuickRoute: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = phaseSummary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Spacer(modifier = Modifier.height(12.dp))
            AppPillButton(
                text = quickRouteTitle,
                onClick = onQuickRoute,
            )
        }
    }
}

@Composable
private fun MeRootPlaceholder(
    isSignedIn: Boolean,
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = MainTab.ME.title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )

        AppCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(title = "账号")
            Spacer(modifier = Modifier.height(12.dp))
            if (isSignedIn) {
                AppSecondaryButton(
                    text = "设置",
                    onClick = onOpenSettings,
                )
            } else {
                AppPrimaryButton(
                    text = "登录",
                    onClick = onOpenLogin,
                )
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeader(title = "外观主题")
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemeMode.entries.forEach { mode ->
                    val active = mode == themeMode
                    Surface(
                        shape = CircleShape,
                        color = if (active) AppTheme.primary else palette.subtle,
                        border = if (active) null else BorderStroke(1.dp, palette.border),
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .clickable { onSelectThemeMode(mode) },
                    ) {
                        Text(
                            text = mode.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) AppTheme.onPrimary else palette.textSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanPlaceholderOverlay(
    startsManual: Boolean,
    onDismiss: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.page)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(palette.card)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = palette.textPrimary,
                )
            }
            Text(
                text = if (startsManual) "手动输入匹配码" else "扫码开局",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.QrCodeScanner,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(48.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = if (startsManual) "手动输入匹配码占位页" else "相机扫码占位页",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Phase 3 将接入 CameraX 与 ML Kit 二维码识别及匹配码输入流程。",
                fontSize = 14.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            AppPillButton(
                text = "关闭",
                onClick = onDismiss,
            )
        }
    }
}
