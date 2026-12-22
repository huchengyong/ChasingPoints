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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 注销账号两步弹层弹窗封装，提交中禁止取消关闭。
 */
@Composable
fun DeleteAccountDialog(
    model: DeleteAccountModel,
    toast: ToastCenter,
    onClose: () -> Unit,
) {
    val state by model.state.collectAsState()
    Dialog(
        onDismissRequest = {
            if (model.close()) {
                onClose()
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !state.isSubmitting,
            dismissOnClickOutside = !state.isSubmitting,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            DeleteAccountDialogContent(
                model = model,
                toast = toast,
                onClose = {
                    if (model.close()) {
                        onClose()
                    }
                },
            )
        }
    }
}

/**
 * 注销账号两步弹层主体内容，可嵌入 [DeleteAccountDialog] 或在快照测试中独立渲染。
 */
@Composable
fun DeleteAccountDialogContent(
    model: DeleteAccountModel,
    toast: ToastCenter,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val state by model.state.collectAsState()
    val scope = rememberCoroutineScope()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
        ) {
            Text(
                text = if (state.step == DeleteAccountModel.Step.WARNING) "注销账号" else "身份复核",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (state.step == DeleteAccountModel.Step.WARNING) {
                Text(
                    text = "注销后，账号资料、认证关联和社交数据会被删除；必要的历史比赛会匿名保留。此操作不可恢复。",
                    fontSize = 14.sp,
                    color = palette.textSecondary,
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AppSecondaryButton(
                        text = "取消",
                        onClick = onClose,
                        modifier = Modifier.weight(1f),
                    )
                    DangerFilledButton(
                        text = "我已知晓，继续",
                        onClick = { model.continueToVerify() },
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                val hasBoundPhone = model.hasBoundPhone
                Text(
                    text = if (hasBoundPhone) {
                        "请输入已绑定的完整手机号并完成注销验证码验证。"
                    } else {
                        "当前账号未绑定手机号，请通过「帮助、投诉与举报」或联系客服（service@dianzaozao.com）完成注销。"
                    },
                    fontSize = 14.sp,
                    color = palette.textSecondary,
                )

                if (hasBoundPhone) {
                    Spacer(modifier = Modifier.height(14.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LabeledWarmInput(
                            label = "手机号",
                            value = state.phone,
                            placeholder = "已绑定的完整手机号",
                            enabled = !state.isSubmitting,
                            onValueChange = { model.updatePhone(it) },
                        )

                        LabeledWarmInput(
                            label = "验证码",
                            value = state.smsCode,
                            placeholder = "注销验证码",
                            enabled = !state.isSubmitting,
                            onValueChange = { model.updateSmsCode(it) },
                            trailing = {
                                val canSend = !state.isSendingSms && !state.isSubmitting
                                Text(
                                    text = if (state.isSendingSms) "发送中…" else "获取验证码",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.brandStrong,
                                    modifier = Modifier
                                        .alpha(if (canSend) 1f else 0.5f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = canSend) {
                                            scope.launch {
                                                val message = model.sendSms()
                                                if (message != null) {
                                                    toast.show(message)
                                                }
                                            }
                                        }
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                )
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AppSecondaryButton(
                        text = if (hasBoundPhone) "取消" else "知道了",
                        onClick = onClose,
                        enabled = !state.isSubmitting,
                        modifier = Modifier.weight(1f),
                    )
                    if (hasBoundPhone) {
                        DangerFilledButton(
                            text = if (state.isSubmitting) "处理中…" else "确认注销",
                            enabled = !state.isSubmitting,
                            onClick = {
                                scope.launch {
                                    when (val result = model.submit()) {
                                        DeleteAccountModel.SubmitResult.Success -> {
                                            onClose()
                                            toast.show("账号已注销")
                                        }
                                        is DeleteAccountModel.SubmitResult.Failure -> {
                                            toast.show(result.message)
                                        }
                                        DeleteAccountModel.SubmitResult.Ignored -> Unit
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledWarmInput(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalAppPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = palette.textSecondary,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.subtle)
                .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 15.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 15.sp,
                        color = palette.textPrimary,
                    ),
                    cursorBrush = SolidColor(AppTheme.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (trailing != null) {
                trailing()
            }
        }
    }
}

/** 实心破坏性确认按钮（DESIGN.md 9.1：`danger-solid` 底 + 白字）。 */
@Composable
private fun DangerFilledButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp,
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = AppTheme.danger,
            contentColor = Color.White,
            disabledContainerColor = AppTheme.danger,
            disabledContentColor = Color.White,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        modifier = modifier
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.5f),
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
