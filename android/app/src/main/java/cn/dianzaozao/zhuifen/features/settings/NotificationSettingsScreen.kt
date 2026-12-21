package cn.dianzaozao.zhuifen.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 通知管理页，1:1 复刻 `iOS/iOS/Features/Settings/NotificationSettingsView.swift`。
 */
@Composable
fun NotificationSettingsScreen(
    session: SessionStore,
    toast: ToastCenter,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    model: NotificationPreferencesModel? = null,
) {
    val palette = LocalAppPalette.current
    val activeModel = remember(session, model) {
        model ?: NotificationPreferencesModel(session = session)
    }
    val state by activeModel.state.collectAsState()
    val identity by session.identity.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(activeModel) {
        if (activeModel.phase == NotificationPreferencesModel.Phase.IDLE) {
            activeModel.load()
        }
    }

    var observedIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(identity) {
        if (identity != observedIdentity) {
            observedIdentity = identity
            activeModel.identityChanged()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .navigationBarsPadding(),
    ) {
        SettingsTopBar(title = "通知管理", onBack = onBack)

        when (state.phase) {
            NotificationPreferencesModel.Phase.IDLE,
            NotificationPreferencesModel.Phase.LOADING,
            -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = AppTheme.primary)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "正在加载通知偏好…",
                        fontSize = 14.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            NotificationPreferencesModel.Phase.FAILED -> {
                val feedback = state.failure?.feedback(resource = "通知偏好")
                    ?: LoadFailure.Feedback(
                        title = "通知偏好加载失败",
                        description = "请稍后重试",
                        actionText = "重试",
                        retryable = true,
                    )
                StateMessageView(
                    icon = Icons.Rounded.WarningAmber,
                    title = feedback.title,
                    detail = feedback.description,
                    actionTitle = feedback.actionText,
                    onAction = {
                        if (!feedback.retryable) {
                            onBack()
                        } else {
                            scope.launch { activeModel.retry() }
                        }
                    },
                )
            }

            NotificationPreferencesModel.Phase.READY -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        val visible = activeModel.visiblePreferences
                        visible.forEachIndexed { index, preference ->
                            if (index > 0) {
                                SettingsDivider()
                            }
                            val isOn = state.preferences.valueFor(preference)
                            NotificationPreferenceRow(
                                preference = preference,
                                isOn = isOn,
                                isSaving = state.isSaving,
                                onToggle = {
                                    if (!state.isSaving) {
                                        scope.launch {
                                            val message = activeModel.toggle(preference, !isOn)
                                            if (message != null) {
                                                toast.show(message)
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }

                    Text(
                        text = "同时作用于消息中心与推送；关闭后仅影响新消息，历史消息保留",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationPreferenceRow(
    preference: NotificationPreferencesModel.Preference,
    isOn: Boolean,
    isSaving: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .semantics(mergeDescendants = true) {
                stateDescription = if (isOn) "已开启" else "已关闭"
            }
            .clickable(
                enabled = !isSaving,
                role = Role.Switch,
                onClick = onToggle,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsLabel(
            icon = preferenceIcon(preference),
            title = preference.title,
            modifier = Modifier.weight(1f),
        )
        SettingsSwitch(
            isOn = isOn,
            enabled = !isSaving,
        )
    }
}

private fun preferenceIcon(
    preference: NotificationPreferencesModel.Preference,
): ImageVector = when (preference) {
    NotificationPreferencesModel.Preference.MATCH_RESULT -> Icons.Rounded.EmojiEvents
    NotificationPreferencesModel.Preference.FRIEND_REQUEST -> Icons.Rounded.Group
    NotificationPreferencesModel.Preference.CHALLENGE -> Icons.Rounded.EventAvailable
    NotificationPreferencesModel.Preference.TOURNAMENT -> Icons.Rounded.CalendarMonth
    NotificationPreferencesModel.Preference.FOLLOW -> Icons.Rounded.Star
}
