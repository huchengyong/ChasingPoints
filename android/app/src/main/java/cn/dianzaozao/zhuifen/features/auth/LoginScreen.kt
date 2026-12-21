package cn.dianzaozao.zhuifen.features.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.entry.AgreementConsentRow
import cn.dianzaozao.zhuifen.features.entry.AgreementConsentSheet
import cn.dianzaozao.zhuifen.features.entry.EntryFunnelAgreementStore
import cn.dianzaozao.zhuifen.features.entry.WelcomeBrandRow
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 手机号短信登录页，1:1 复刻 iOS `LoginView.swift`。 */
@Composable
fun LoginScreen(
    session: SessionStore,
    agreementStore: EntryFunnelAgreementStore,
    toast: ToastCenter,
    onLoginSuccess: () -> Unit,
    onOpenUserAgreement: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onBack: () -> Unit,
    model: LoginModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val resolvedModel = remember(model, session, agreementStore) {
        model ?: LoginModel(session = session, agreementStore = agreementStore)
    }
    val state by resolvedModel.state.collectAsState()

    // 保留 toast 引用以符合页面导出契约，并在需要时扩展提示。
    @Suppress("UNUSED_EXPRESSION")
    toast

    LaunchedEffect(state.countdownSeconds > 0) {
        while (resolvedModel.state.value.countdownSeconds > 0) {
            delay(250L)
            resolvedModel.tickCountdown()
        }
    }

    LaunchedEffect(state.isAuthenticating) {
        while (resolvedModel.state.value.isAuthenticating) {
            delay(200L)
            resolvedModel.tickAuthFeedback()
        }
    }

    DisposableEffect(resolvedModel) {
        onDispose {
            resolvedModel.onDispose()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.card)
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        enabled = !state.isAuthenticating,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = palette.textPrimary,
                        )
                    }
                    Text(
                        text = "登录",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = palette.border)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 440.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    WelcomeBrandRow()

                    Spacer(modifier = Modifier.height(28.dp))

                    Text(
                        text = "手机号登录",
                        fontSize = 25.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(7.dp))
                    Text(
                        text = "未注册手机号验证后将自动创建账号",
                        fontSize = 12.5.sp,
                        color = palette.textSecondary,
                    )

                    Spacer(modifier = Modifier.height(26.dp))

                    PhoneFieldSection(
                        phone = state.phone,
                        phoneError = state.phoneError,
                        enabled = !state.isBusy,
                        onPhoneChange = resolvedModel::updatePhone,
                    )

                    Spacer(modifier = Modifier.height(13.dp))

                    CodeFieldSection(
                        code = state.code,
                        codeError = state.codeError,
                        enabled = !state.isBusy,
                        canSend = state.canRequestSms,
                        sendCodeText = state.sendCodeText,
                        onCodeChange = resolvedModel::updateCode,
                        onRequestSms = {
                            focusManager.clearFocus()
                            scope.launch { resolvedModel.sendCode() }
                        },
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AgreementConsentRow(
                            hasAgreed = state.hasAgreed,
                            isDisabled = state.isAuthenticating,
                            onToggle = resolvedModel::toggleAgreement,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .alpha(if (state.isAuthenticating) 0.5f else 1f)
                                .padding(vertical = 8.dp),
                        ) {
                            Text(
                                text = "《用户协议》",
                                fontSize = 11.5.sp,
                                color = palette.brandStrong,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable(enabled = !state.isAuthenticating, onClick = onOpenUserAgreement)
                                    .padding(horizontal = 2.dp, vertical = 4.dp),
                            )
                            Text(
                                text = "和",
                                fontSize = 11.5.sp,
                                color = palette.textMuted,
                            )
                            Text(
                                text = "《隐私政策》",
                                fontSize = 11.5.sp,
                                color = palette.brandStrong,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable(enabled = !state.isAuthenticating, onClick = onOpenPrivacyPolicy)
                                    .padding(horizontal = 2.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .alpha(if (state.canSubmit) 1f else 0.5f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                brush = Brush.linearGradient(
                                    colors = listOf(palette.gradientStart, palette.gradientEnd),
                                    start = Offset.Zero,
                                    end = Offset.Infinite,
                                ),
                            )
                            .clickable(
                                enabled = state.canSubmit,
                                role = Role.Button,
                                onClick = {
                                    focusManager.clearFocus()
                                    scope.launch {
                                        if (resolvedModel.submitLogin()) {
                                            onLoginSuccess()
                                        }
                                    }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = state.buttonText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppTheme.onPrimary,
                        )
                    }

                    if (state.authFeedback.visible) {
                        Spacer(modifier = Modifier.height(9.dp))
                        val feedbackShape = RoundedCornerShape(10.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(feedbackShape)
                                .background(if (state.isSlow) palette.brandTint else palette.subtle)
                                .border(
                                    width = 1.dp,
                                    color = palette.brandStrong.copy(alpha = if (state.isSlow) 0.5f else 0.24f),
                                    shape = feedbackShape,
                                )
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(AppTheme.primary),
                            )
                            Text(
                                text = state.authFeedback.message,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.brandStrong,
                            )
                        }
                    }

                    val feedbackMessage = state.message
                    if (!feedbackMessage.isNullOrEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = feedbackMessage,
                            fontSize = 12.sp,
                            color = if (state.isError) palette.danger else palette.textSecondary,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
        }

        if (state.isAgreementSheetPresented) {
            AgreementConsentSheet(
                onAgree = {
                    scope.launch {
                        if (resolvedModel.acceptAgreementAndLogin()) {
                            onLoginSuccess()
                        }
                    }
                },
                onDecline = resolvedModel::dismissAgreementSheet,
                onOpenUserAgreement = onOpenUserAgreement,
                onOpenPrivacyPolicy = onOpenPrivacyPolicy,
            )
        }
    }
}

@Composable
private fun PhoneFieldSection(
    phone: String,
    phoneError: String,
    enabled: Boolean,
    onPhoneChange: (String) -> Unit,
) {
    val palette = LocalAppPalette.current
    val fieldShape = RoundedCornerShape(12.dp)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "手机号",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textSecondary,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(fieldShape)
                .background(palette.subtle)
                .border(
                    width = 1.dp,
                    color = if (phoneError.isEmpty()) palette.border else palette.danger,
                    shape = fieldShape,
                )
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "+86",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(palette.border),
            )
            BasicTextField(
                value = phone,
                onValueChange = onPhoneChange,
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 14.sp,
                    color = palette.textPrimary,
                ),
                cursorBrush = SolidColor(palette.brandStrong),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (phone.isEmpty()) {
                            Text(
                                text = "请输入手机号",
                                fontSize = 14.sp,
                                color = palette.textMuted,
                            )
                        }
                        innerTextField()
                    }
                },
            )
        }

        if (phoneError.isNotEmpty()) {
            Text(
                text = phoneError,
                fontSize = 11.sp,
                color = palette.danger,
                modifier = Modifier.padding(start = 3.dp),
            )
        }
    }
}

@Composable
private fun CodeFieldSection(
    code: String,
    codeError: String,
    enabled: Boolean,
    canSend: Boolean,
    sendCodeText: String,
    onCodeChange: (String) -> Unit,
    onRequestSms: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val fieldShape = RoundedCornerShape(12.dp)
    val pillShape = RoundedCornerShape(9.dp)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "短信验证码",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textSecondary,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(fieldShape)
                .background(palette.subtle)
                .border(
                    width = 1.dp,
                    color = if (codeError.isEmpty()) palette.border else palette.danger,
                    shape = fieldShape,
                )
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = code,
                onValueChange = onCodeChange,
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 14.sp,
                    color = palette.textPrimary,
                ),
                cursorBrush = SolidColor(palette.brandStrong),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (code.isEmpty()) {
                            Text(
                                text = "请输入6位验证码",
                                fontSize = 14.sp,
                                color = palette.textMuted,
                            )
                        }
                        innerTextField()
                    }
                },
            )

            Box(
                modifier = Modifier
                    .height(32.dp)
                    .alpha(if (canSend) 1f else 0.5f)
                    .clip(pillShape)
                    .background(palette.brandTint)
                    .clickable(
                        enabled = canSend,
                        role = Role.Button,
                        onClick = onRequestSms,
                    )
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = sendCodeText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.brandStrong,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        if (codeError.isNotEmpty()) {
            Text(
                text = codeError,
                fontSize = 11.sp,
                color = palette.danger,
                modifier = Modifier.padding(start = 3.dp),
            )
        }
    }
}
