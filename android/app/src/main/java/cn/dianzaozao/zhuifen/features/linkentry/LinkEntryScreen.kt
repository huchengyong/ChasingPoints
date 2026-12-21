package cn.dianzaozao.zhuifen.features.linkentry

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.MainTab
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.EntryLink
import cn.dianzaozao.zhuifen.features.match.start.QuickScanFlow
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.components.normalizeRemoteImageUrl
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 入口链接承接页，1:1 复刻小程序 `subPages/match/linkEntry.vue` 与 iOS `LinkEntryView.swift`。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun LinkEntryScreen(
    session: SessionStore,
    url: String,
    quickScan: QuickScanFlow,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: LinkEntryModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val usesInjectedModel = model != null
    val resolvedModel = remember(model, session, quickScan) {
        model ?: LinkEntryModel(session = session, quickScan = quickScan)
    }
    val uiState by resolvedModel.state.collectAsState()
    val identity by session.identity.collectAsState()
    var didStart by remember(resolvedModel) { mutableStateOf(false) }
    var lastIdentity by remember(resolvedModel) { mutableStateOf(identity) }

    fun goHome() {
        navigator.popToRoot(MainTab.HOME)
        navigator.select(MainTab.HOME, isSignedIn = true)
    }

    fun consumeConfirmation() {
        if (!resolvedModel.didConfirm) return
        resolvedModel.clearConfirmation()
        navigator.popToRoot(navigator.selectedTab)
        navigator.open(AppRoute.ScanConfirm)
    }

    LaunchedEffect(resolvedModel, url) {
        if (usesInjectedModel || resolvedModel.skipAutoStart || didStart) return@LaunchedEffect
        didStart = true
        when (val landing = LinkEntryRouting.landing(EntryLink.parse(url))) {
            is LinkEntryLanding.Invite -> {
                resolvedModel.begin(landing.code)
                consumeConfirmation()
            }
            is LinkEntryLanding.PublicMatch -> {
                navigator.popToRoot(navigator.selectedTab)
                navigator.open(AppRoute.PublicMatchDetail(matchId = landing.matchId))
            }
            LinkEntryLanding.Home -> goHome()
        }
    }

    LaunchedEffect(identity) {
        if (identity == lastIdentity) return@LaunchedEffect
        lastIdentity = identity
        if (usesInjectedModel || resolvedModel.skipAutoStart) return@LaunchedEffect
        resolvedModel.resume()
        consumeConfirmation()
    }

    LaunchedEffect(uiState.didConfirm) {
        if (uiState.didConfirm) {
            consumeConfirmation()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .navigationBarsPadding(),
    ) {
        // 顶部导航栏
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
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = palette.textPrimary,
                    )
                }
                Text(
                    text = "追分邀请",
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
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 64.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (uiState.stage) {
                LinkEntryModel.Stage.LOADING -> {
                    Column(
                        modifier = Modifier.padding(top = 120.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            color = AppTheme.primary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = "正在打开邀请…",
                            fontSize = 14.sp,
                            color = palette.textSecondary,
                        )
                    }
                }

                LinkEntryModel.Stage.EXPIRED -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 80.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "邀请已失效",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = uiState.errorMessage,
                                fontSize = 14.sp,
                                color = palette.danger,
                                textAlign = TextAlign.Center,
                            )
                        }
                        AppPrimaryButton(
                            text = "返回首页",
                            onClick = { goHome() },
                        )
                    }
                }

                LinkEntryModel.Stage.ERROR -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 80.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "暂时无法打开邀请",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = uiState.errorMessage,
                                fontSize = 14.sp,
                                color = palette.danger,
                                textAlign = TextAlign.Center,
                            )
                        }
                        AppPrimaryButton(
                            text = "重试",
                            onClick = {
                                scope.launch {
                                    resolvedModel.retry()
                                    consumeConfirmation()
                                }
                            },
                        )
                        AppSecondaryButton(
                            text = "返回首页",
                            onClick = { goHome() },
                        )
                    }
                }

                LinkEntryModel.Stage.PREVIEW -> {
                    LinkEntryPreviewContent(
                        inviter = uiState.inviter,
                        expiresAt = uiState.expiresAt,
                        fixedNow = resolvedModel.previewNow,
                        allowPeriodicRefresh = !usesInjectedModel && !resolvedModel.skipAutoStart,
                        onLogin = { navigator.open(AppRoute.Login) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LinkEntryPreviewContent(
    inviter: LinkEntryInviter,
    expiresAt: String,
    fixedNow: Instant?,
    allowPeriodicRefresh: Boolean,
    onLogin: () -> Unit,
) {
    val palette = LocalAppPalette.current
    var now by remember(expiresAt, fixedNow) { mutableStateOf(fixedNow ?: Instant.now()) }

    LaunchedEffect(expiresAt, allowPeriodicRefresh) {
        if (!allowPeriodicRefresh || expiresAt.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(30_000L)
            now = Instant.now()
        }
    }

    val remainingText = LinkEntryRules.remainingText(expiresAt = expiresAt, now = fixedNow ?: now)
    val cardShape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(palette.card)
                .border(1.dp, palette.border, cardShape)
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LinkEntryInviterAvatar(avatarUrl = inviter.avatar)
            Text(
                text = inviter.name.ifEmpty { "球友" },
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "邀请你打一局",
                fontSize = 14.sp,
                color = palette.textSecondary,
            )
            if (remainingText.isNotEmpty()) {
                Text(
                    text = remainingText,
                    fontSize = 12.sp,
                    color = palette.textMuted,
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        AppPrimaryButton(
            text = "登录并开局",
            onClick = onLogin,
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "登录后直接进入对局确认，无需再扫码",
            fontSize = 12.sp,
            color = palette.textMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun LinkEntryInviterAvatar(
    avatarUrl: String,
) {
    val palette = LocalAppPalette.current
    val validUrl = normalizeRemoteImageUrl(avatarUrl)
    Box(
        modifier = Modifier
            .size(80.dp)
            .clip(CircleShape)
            .background(palette.subtle)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        val fallback: @Composable () -> Unit = {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(32.dp),
            )
        }
        if (validUrl != null) {
            RemoteImage(
                url = validUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                placeholder = fallback,
            )
        } else {
            fallback()
        }
    }
}
