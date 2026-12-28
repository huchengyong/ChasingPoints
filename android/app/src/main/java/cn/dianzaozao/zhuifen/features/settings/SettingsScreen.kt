package cn.dianzaozao.zhuifen.features.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.GameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import kotlinx.coroutines.launch

/**
 * 隐私开关行的无障碍状态值，与 iOS `SettingsView.privacyAccessibilityValue` 保持一致。
 */
fun privacyAccessibilityValue(
    phase: PrivacySettingsModel.Phase,
    isOn: Boolean,
): String = when (phase) {
    PrivacySettingsModel.Phase.READY -> if (isOn) "已开启" else "已关闭"
    PrivacySettingsModel.Phase.IDLE,
    PrivacySettingsModel.Phase.LOADING,
    -> "读取中"
    PrivacySettingsModel.Phase.FAILED -> "读取失败"
}

/**
 * 设置页，1:1 复刻 `iOS/iOS/SettingsView.swift`。访客仍可使用外观主题与协议/帮助入口。
 */
@Composable
fun SettingsScreen(
    session: SessionStore,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    gameTypePreference: GameTypePreferenceStore,
    toast: ToastCenter,
    onOpenNotificationSettings: () -> Unit,
    onOpenBlacklist: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenUserAgreement: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenCollectedInfo: () -> Unit,
    onOpenThirdPartySharing: () -> Unit,
    onOpenLogin: () -> Unit,
    onBack: () -> Unit,
    privacyModel: PrivacySettingsModel? = null,
    deleteAccountModel: DeleteAccountModel? = null,
) {
    val palette = LocalAppPalette.current
    val identity by session.identity.collectAsState()
    val user by session.user.collectAsState()
    val isSignedIn = identity != null
    val activeUserId = user?.id ?: identity?.userId

    val privacy = remember(session, privacyModel) {
        privacyModel ?: PrivacySettingsModel(session = session)
    }
    val deleteAccount = remember(session, deleteAccountModel) {
        deleteAccountModel ?: DeleteAccountModel(session = session)
    }
    val privacyState by privacy.state.collectAsState()
    val scope = rememberCoroutineScope()

    var showLogoutConfirm by remember { mutableStateOf(false) }
    var showDeleteAccount by remember { mutableStateOf(false) }
    var defaultGameType by remember(activeUserId) {
        mutableIntStateOf(
            if (activeUserId != null) gameTypePreference.read(activeUserId) else 0,
        )
    }

    LaunchedEffect(privacy, isSignedIn) {
        if (isSignedIn && privacy.phase == PrivacySettingsModel.Phase.IDLE) {
            privacy.load()
        }
    }

    var observedIdentity by remember(privacy) { mutableStateOf(identity) }
    LaunchedEffect(identity) {
        if (identity != observedIdentity) {
            observedIdentity = identity
            defaultGameType = identity?.userId?.let { gameTypePreference.read(it) } ?: 0
            privacy.identityChanged()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.page)
            .navigationBarsPadding(),
    ) {
        SettingsTopBar(title = "设置", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 偏好卡片：主题模式、常用球种（已登录）、通知管理（已登录）
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                ThemeModeRow(
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                )

                if (isSignedIn) {
                    SettingsDivider()
                    GameTypePreferenceRow(
                        selectedGameType = defaultGameType,
                        onSelect = { value ->
                            val uid = activeUserId ?: return@GameTypePreferenceRow
                            val saved = gameTypePreference.save(uid, value)
                            defaultGameType = saved
                            toast.show(if (saved > 0) "常用球种已更新" else "已改为每次询问")
                        },
                    )
                    SettingsDivider()
                    SettingsNavigationRow(
                        title = "通知管理",
                        icon = Icons.Rounded.Notifications,
                        onClick = onOpenNotificationSettings,
                    )
                }
            }

            // 隐私与关系卡片（已登录）
            if (isSignedIn) {
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    PrivacyToggleRow(
                        title = "隐藏战绩",
                        subtitle = "开启后，他人在公开场景看不到你的战绩",
                        icon = Icons.Rounded.Lock,
                        phase = privacyState.phase,
                        isOn = privacyState.hideMatchRecord,
                        isSaving = privacyState.isSavingHideMatch,
                        onClick = {
                            scope.launch {
                                val message = privacy.toggleHideMatch()
                                if (message != null) {
                                    toast.show(message)
                                }
                            }
                        },
                    )
                    SettingsDivider()
                    PrivacyToggleRow(
                        title = "仅允许好友约球",
                        subtitle = null,
                        icon = Icons.Rounded.Group,
                        phase = privacyState.phase,
                        isOn = privacyState.friendsOnlyChallenges,
                        isSaving = privacyState.isSavingFriendsOnly,
                        onClick = {
                            scope.launch {
                                val message = privacy.toggleFriendsOnlyChallenges()
                                if (message != null) {
                                    toast.show(message)
                                }
                            }
                        },
                    )
                    SettingsDivider()
                    SettingsNavigationRow(
                        title = "黑名单",
                        icon = Icons.Rounded.PersonOff,
                        onClick = onOpenBlacklist,
                    )
                }
            }

            // 协议与帮助卡片（访客可用）
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                SettingsNavigationRow(
                    title = "隐私政策",
                    icon = Icons.Rounded.PrivacyTip,
                    onClick = onOpenPrivacyPolicy,
                )
                SettingsDivider()
                SettingsNavigationRow(
                    title = "用户协议",
                    icon = Icons.Rounded.Description,
                    onClick = onOpenUserAgreement,
                )
                SettingsDivider()
                SettingsNavigationRow(
                    title = "已收集个人信息清单",
                    icon = Icons.AutoMirrored.Rounded.ListAlt,
                    onClick = onOpenCollectedInfo,
                )
                SettingsDivider()
                SettingsNavigationRow(
                    title = "与第三方共享个人信息清单",
                    icon = Icons.Rounded.Share,
                    onClick = onOpenThirdPartySharing,
                )
                SettingsDivider()
                SettingsNavigationRow(
                    title = "帮助、投诉与举报",
                    icon = Icons.AutoMirrored.Rounded.HelpOutline,
                    onClick = onOpenFeedback,
                )
            }

            // 账号注销卡片（已登录）
            if (isSignedIn) {
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clickable {
                                deleteAccount.open()
                                showDeleteAccount = true
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsLabel(
                            icon = Icons.Rounded.DeleteOutline,
                            title = "注销账号",
                            subtitle = "删除个人资料与关系，此操作不可恢复",
                            tint = palette.danger,
                            badgeBackground = AppTheme.danger.copy(
                                alpha = if (palette.isDark) 0.18f else 0.12f,
                            ),
                            titleColor = palette.danger,
                            modifier = Modifier.weight(1f),
                        )
                        SettingsChevron(color = palette.danger)
                    }
                }

                // 退出登录按钮
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppTheme.danger.copy(alpha = 0.08f))
                        .clickable(role = Role.Button) {
                            showLogoutConfirm = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "退出登录",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.danger,
                    )
                }
            }

            IcpRecordLink(modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }

    if (showDeleteAccount) {
        DeleteAccountDialog(
            model = deleteAccount,
            toast = toast,
            onClose = { showDeleteAccount = false },
        )
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text("确认退出登录？") },
            text = { Text("退出后需重新登录，主题偏好会保留") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutConfirm = false
                        session.logout()
                        onBack()
                        toast.show("已退出登录")
                    },
                ) {
                    Text(
                        text = "退出登录",
                        color = palette.danger,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text(
                        text = "取消",
                        color = palette.textSecondary,
                    )
                }
            },
        )
    }
}

/** App 备案号，点按打开工信部备案系统供公众核对。 */
@Composable
private fun IcpRecordLink(modifier: Modifier = Modifier) {
    val palette = LocalAppPalette.current
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button) {
                runCatching { uriHandler.openUri("https://${AppConfiguration.ICP_QUERY_HOST}/") }
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = AppConfiguration.ICP_RECORD_NUMBER,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
        Text(
            text = AppConfiguration.ICP_QUERY_HOST,
            fontSize = 12.sp,
            color = palette.brandStrong,
        )
    }
}

@Composable
private fun ThemeModeRow(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsLabel(
            icon = Icons.Rounded.Contrast,
            title = "主题模式",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.subtle)
                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ThemeMode.entries.forEach { mode ->
                val isSelected = mode == themeMode
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSelected) AppTheme.primary else palette.subtle,
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .semantics { selected = isSelected }
                        .clickable(role = Role.RadioButton) {
                            onThemeModeChange(mode)
                        },
                ) {
                    Text(
                        text = mode.title,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) AppTheme.onPrimary else palette.textSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GameTypePreferenceRow(
    selectedGameType: Int,
    onSelect: (Int) -> Unit,
) {
    val options: List<Pair<Int, String>> = remember {
        buildList {
            add(0 to "每次询问")
            GameTypeCatalog.ordered.forEach { add(it.value to it.label) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SettingsLabel(
            icon = Icons.Rounded.Flag,
            title = "常用球种",
            subtitle = "「我的」段位卡优先展示，发起对局时自动预选",
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { (value, label) ->
                        GameTypeOptionChip(
                            label = label,
                            isSelected = selectedGameType == value,
                            onClick = { onSelect(value) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun GameTypeOptionChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Surface(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .semantics { selected = isSelected }
            .clickable(role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(17.dp),
        color = if (isSelected) palette.brandTint else palette.subtle,
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) AppTheme.primary.copy(alpha = 0.42f) else palette.border,
        ),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isSelected) palette.brandStrong else palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingsNavigationRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsLabel(
            icon = icon,
            title = title,
            subtitle = subtitle,
            modifier = Modifier.weight(1f),
        )
        SettingsChevron()
    }
}

@Composable
private fun PrivacyToggleRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    phase: PrivacySettingsModel.Phase,
    isOn: Boolean,
    isSaving: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .semantics(mergeDescendants = true) {
                stateDescription = privacyAccessibilityValue(phase = phase, isOn = isOn)
            }
            .clickable(
                enabled = !isSaving,
                role = Role.Switch,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsLabel(
            icon = icon,
            title = title,
            subtitle = subtitle,
            tint = palette.brandStrong,
            modifier = Modifier.weight(1f),
        )
        when (phase) {
            PrivacySettingsModel.Phase.READY -> {
                SettingsSwitch(
                    isOn = isOn,
                    enabled = !isSaving,
                )
            }
            PrivacySettingsModel.Phase.IDLE,
            PrivacySettingsModel.Phase.LOADING,
            -> {
                Text(
                    text = "读取中…",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
            PrivacySettingsModel.Phase.FAILED -> {
                Text(
                    text = "读取失败，点击重试",
                    fontSize = 12.sp,
                    color = palette.danger,
                )
            }
        }
    }
}
