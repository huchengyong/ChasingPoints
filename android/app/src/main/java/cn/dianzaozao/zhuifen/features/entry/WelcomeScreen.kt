package cn.dianzaozao.zhuifen.features.entry

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.R
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

private data class WelcomePreviewStat(
    val icon: ImageVector,
    val title: String,
    val value: String,
    val detail: String,
)

private val WelcomePreviewStats = listOf(
    WelcomePreviewStat(
        icon = Icons.Rounded.EmojiEvents,
        title = "今日战绩",
        value = "12 胜 5 负",
        detail = "最近 7 天稳定输出",
    ),
    WelcomePreviewStat(
        icon = Icons.Rounded.LocalFireDepartment,
        title = "精彩战报",
        value = "3 份",
        detail = "刚结束的强强对局",
    ),
    WelcomePreviewStat(
        icon = Icons.Rounded.Group,
        title = "常约对手",
        value = "8 位",
        detail = "常一起较量的球友",
    ),
)

private enum class WelcomeConsentAction {
    LOGIN,
    BROWSE,
}

/** 首次启动的欢迎页，对应 `pages/welcome/index.vue` 与 iOS `WelcomeView.swift`。 */
@Composable
fun WelcomeScreen(
    onOpenLogin: () -> Unit,
    onBrowse: () -> Unit,
    onOpenUserAgreement: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    agreementStore: EntryFunnelAgreementStore? = null,
    agreementModel: EntryAgreementModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val resolvedModel = remember(agreementModel, agreementStore) {
        agreementModel ?: EntryAgreementModel(agreementStore ?: InMemoryEntryFunnelAgreementStore())
    }
    val agreementState by resolvedModel.state.collectAsState()
    var pendingConsentAction by remember { mutableStateOf<WelcomeConsentAction?>(null) }

    // 首次打开即弹协议确认（国内安卓商店要求首次运行时弹窗提示）；仅安卓有，小程序与 iOS 仍在点按钮时弹。
    LaunchedEffect(resolvedModel) {
        if (!resolvedModel.hasAgreed) resolvedModel.requestConsent()
    }

    fun handlePrimary() {
        when (EntryFunnelRules.welcomePrimaryOutcome(isAgreed = agreementState.hasAgreed)) {
            EntryFunnelRules.WelcomePrimaryOutcome.SHOW_AGREEMENT_SHEET -> {
                pendingConsentAction = WelcomeConsentAction.LOGIN
                resolvedModel.requestConsent()
            }
            EntryFunnelRules.WelcomePrimaryOutcome.OPEN_LOGIN -> {
                resolvedModel.markWelcomeViewed()
                onOpenLogin()
            }
        }
    }

    fun handleAgreementAccepted() {
        resolvedModel.accept()
        // 首次打开时自动弹出的那次没有后续动作，只记录同意，停在欢迎页。
        val action = pendingConsentAction ?: return
        pendingConsentAction = null
        resolvedModel.markWelcomeViewed()
        when (action) {
            WelcomeConsentAction.BROWSE -> {
                resolvedModel.deactivate(current = EntryFunnelPage.WELCOME, remaining = emptyList())
                onBrowse()
            }
            WelcomeConsentAction.LOGIN -> onOpenLogin()
        }
    }

    fun handleBrowse() {
        when (EntryFunnelRules.welcomeBrowseOutcome(isAgreed = agreementState.hasAgreed)) {
            EntryFunnelRules.WelcomeBrowseOutcome.SHOW_AGREEMENT_SHEET -> {
                pendingConsentAction = WelcomeConsentAction.BROWSE
                resolvedModel.requestConsent()
            }
            EntryFunnelRules.WelcomeBrowseOutcome.BROWSE -> {
                resolvedModel.markWelcomeViewed()
                resolvedModel.deactivate(current = EntryFunnelPage.WELCOME, remaining = emptyList())
                onBrowse()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(palette.subtle, palette.page),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                WelcomeBrandRow()

                Spacer(modifier = Modifier.height(20.dp))

                WelcomeHeroSection()

                Spacer(modifier = Modifier.height(16.dp))

                WelcomePreviewCard()

                Spacer(modifier = Modifier.height(18.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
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
                            .clickable(role = Role.Button, onClick = ::handlePrimary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = EntryFunnelRules.welcomeActions.primaryText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppTheme.onPrimary,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = ::handleBrowse),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = EntryFunnelRules.welcomeActions.tertiaryText,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textMuted,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AgreementConsentRow(
                        hasAgreed = agreementState.hasAgreed,
                        isDisabled = false,
                        onToggle = { resolvedModel.toggle() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 8.dp),
                    ) {
                        Text(
                            text = "《用户协议》",
                            fontSize = 11.5.sp,
                            color = palette.brandStrong,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onOpenUserAgreement)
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
                                .clickable(onClick = onOpenPrivacyPolicy)
                                .padding(horizontal = 2.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        if (agreementState.isSheetPresented) {
            AgreementConsentSheet(
                onAgree = ::handleAgreementAccepted,
                onDecline = {
                    pendingConsentAction = null
                    resolvedModel.closeSheet()
                },
                onOpenUserAgreement = onOpenUserAgreement,
                onOpenPrivacyPolicy = onOpenPrivacyPolicy,
            )
        }
    }
}

@Composable
internal fun WelcomeBrandRow(modifier: Modifier = Modifier) {
    val palette = LocalAppPalette.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(id = R.drawable.brand_logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp)),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "追分竞技",
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = palette.textPrimary,
            )
            Text(
                text = "ZHUIFEN",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 3.sp,
                color = palette.textMuted,
            )
        }
    }
}

@Composable
private fun WelcomeHeroSection() {
    val palette = LocalAppPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "台球竞技记录",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = palette.brandStrong,
        )
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = "每一杆，\n都值得被记录",
            fontSize = 27.sp,
            lineHeight = 35.sp,
            fontWeight = FontWeight.ExtraBold,
            color = palette.textPrimary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "记录战绩、生成战报，\n找到真正旗鼓相当的对手。",
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = palette.textSecondary,
        )
    }
}

@Composable
private fun WelcomePreviewCard() {
    val palette = LocalAppPalette.current
    val cardShape = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clearAndSetSemantics {},
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(palette.card)
                .border(width = 1.dp, color = palette.border, shape = cardShape)
                .padding(horizontal = 14.dp),
        ) {
            WelcomePreviewStats.forEachIndexed { index, stat ->
                if (index > 0) {
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 15.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(palette.brandTint),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = stat.icon,
                            contentDescription = null,
                            tint = palette.brandStrong,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stat.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = stat.detail,
                            fontSize = 11.sp,
                            color = palette.textMuted,
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = stat.value,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                    )
                }
            }
        }

        Text(
            text = "示例数据",
            fontSize = 10.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            color = palette.brandStrong,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-14).dp, y = (-10).dp)
                .clip(CircleShape)
                .background(palette.card)
                .border(width = 1.dp, color = palette.brandStrong.copy(alpha = 0.35f), shape = CircleShape)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
