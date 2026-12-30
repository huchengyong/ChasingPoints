package cn.dianzaozao.zhuifen.features.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

/** 同意框里的收集摘要；须与隐私政策第一节一致，改政策时一起改。 */
private val consentSummary = listOf(
    "收集的信息" to listOf(
        "手机号、昵称、头像：登录和展示账号",
        "比分、对手、好友、约球和装备记录：记分和战绩",
        "你提交的球馆信息、凭证图片和反馈",
        "IP 地址、应用版本号、网络状态：连接服务和账号安全",
    ),
    "权限（用到时才申请，可拒绝）" to listOf(
        "相机：扫描匹配码和裁判码",
        "位置：查找附近球馆、到店签到核对与添加球馆时定位",
        "相册：不申请权限，只读取你选中的图片",
    ),
)

/** 未勾选协议时点主按钮弹出的底部确认层，对应 `agreementConsentSheet.vue` 与 iOS `AgreementConsentSheet.swift`。 */
@Composable
fun AgreementConsentSheet(
    onAgree: () -> Unit,
    onDecline: () -> Unit,
    onOpenUserAgreement: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDecline,
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(palette.card)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(palette.textMuted.copy(alpha = 0.35f)),
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "请阅读并同意以下条款",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(8.dp))

            // 只有说明部分可滚动，小屏或大字体时链接和按钮仍留在底部。
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "继续使用前，请先阅读并同意《用户协议》和《隐私政策》。",
                    fontSize = 13.5.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.subtle)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    consentSummary.forEachIndexed { index, (title, lines) ->
                        if (index > 0) Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                        )
                        lines.forEach { line ->
                            Text(text = line, fontSize = 12.5.sp, color = palette.textSecondary)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "用户协议",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.brandStrong,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onOpenUserAgreement)
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                )
                Text(
                    text = "和",
                    fontSize = 13.sp,
                    color = palette.textMuted,
                )
                Text(
                    text = "隐私政策",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.brandStrong,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onOpenPrivacyPolicy)
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        brush = Brush.linearGradient(
                            colors = listOf(palette.gradientStart, palette.gradientEnd),
                            start = Offset.Zero,
                            end = Offset.Infinite,
                        ),
                    )
                    .clickable(role = Role.Button, onClick = onAgree),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "同意并继续",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.onPrimary,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onDecline),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "暂不同意",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textMuted,
                )
            }
        }
    }
}

/** 欢迎页与登录页共用的协议勾选行。 */
@Composable
fun AgreementConsentRow(
    hasAgreed: Boolean,
    isDisabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(4.dp)

    Row(
        modifier = modifier
            .alpha(if (isDisabled) 0.5f else 1f)
            .semantics(mergeDescendants = true) {
                contentDescription = "我已阅读并同意用户协议和隐私政策"
                stateDescription = if (hasAgreed) "已同意" else "未同意"
            }
            .clickable(
                enabled = !isDisabled,
                role = Role.Checkbox,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            )
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(shape)
                .background(if (hasAgreed) AppTheme.primary else palette.card)
                .border(
                    width = 1.dp,
                    color = if (hasAgreed) AppTheme.primary else palette.brandStrong,
                    shape = shape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (hasAgreed) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Text(
            text = "我已阅读并同意",
            fontSize = 11.5.sp,
            color = palette.textMuted,
        )
    }
}
