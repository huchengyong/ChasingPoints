package cn.dianzaozao.zhuifen.features.match.share

import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.platform.PosterExporter
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 战绩海报页，1:1 复刻小程序 `subPages/match/shareResult.vue` 与 iOS `ShareResultView.swift`。
 * 支持标准模板与 3 档 VIP 会员模板预览、保存相册（MediaStore 分区存储）与系统分享（FileProvider）。
 */
@Composable
fun ShareResultScreen(
    session: SessionStore,
    matchId: Long,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: ShareResultModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val identity by session.identity.collectAsState()

    val resolvedModel = remember(model, session, matchId, context) {
        model ?: ShareResultModel(session = session, matchId = matchId, context = context.applicationContext)
    }
    val uiState by resolvedModel.state.collectAsState()
    var isExporting by remember { mutableStateOf(false) }

    LaunchedEffect(resolvedModel, identity) {
        if (resolvedModel.skipAutoLoad) return@LaunchedEffect
        resolvedModel.load()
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
                    text = "战绩海报",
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

        // 中央内容区
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            when (uiState.phase) {
                ShareResultModel.Phase.LOADING -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            color = AppTheme.primary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = "生成海报中...",
                            fontSize = 14.sp,
                            color = palette.textSecondary,
                        )
                    }
                }

                ShareResultModel.Phase.READY -> {
                    val bitmap = uiState.posterBitmap
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (bitmap != null) {
                            ShareResultPosterPreview(bitmap = bitmap)
                        }
                    }
                }

                ShareResultModel.Phase.FAILED -> {
                    Text(
                        text = "海报生成失败",
                        fontSize = 14.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        }

        // 底部操作栏
        HorizontalDivider(thickness = 1.dp, color = palette.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.card)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppPrimaryButton(
                onClick = {
                    val bitmap = uiState.posterBitmap
                    if (bitmap == null) {
                        toast.show("海报未生成")
                        return@AppPrimaryButton
                    }
                    if (isExporting) return@AppPrimaryButton
                    isExporting = true
                    scope.launch {
                        try {
                            val result = PosterExporter.saveToGallery(
                                context = context,
                                bitmap = bitmap,
                                displayName = "zhuifen_match_${matchId.toString()}",
                            )
                            result.fold(
                                onSuccess = { toast.show("保存成功") },
                                onFailure = { error ->
                                    val detail = error.message?.takeIf { it.contains("保存失败") } ?: "保存失败"
                                    toast.show(detail)
                                },
                            )
                        } finally {
                            isExporting = false
                        }
                    }
                },
                enabled = !isExporting,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "保存到相册",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            val shareBitmap = uiState.posterBitmap
            AppSecondaryButton(
                onClick = {
                    if (shareBitmap == null || isExporting) return@AppSecondaryButton
                    isExporting = true
                    scope.launch {
                        try {
                            val result = PosterExporter.shareBitmap(
                                context = context,
                                bitmap = shareBitmap,
                                fileName = "zhuifen_match_${matchId.toString()}",
                                title = "战绩海报",
                            )
                            result.onFailure { error ->
                                toast.show(error.message ?: "分享失败")
                            }
                        } finally {
                            isExporting = false
                        }
                    }
                },
                enabled = shareBitmap != null && !isExporting,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "分享",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
