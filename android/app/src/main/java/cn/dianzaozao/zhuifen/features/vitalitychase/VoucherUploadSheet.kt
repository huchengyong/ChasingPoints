package cn.dianzaozao.zhuifen.features.vitalitychase

import android.graphics.BitmapFactory
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.QiniuUploader
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 上传开台凭证弹窗封装，对应 `iOS/iOS/Features/VitalityChase/VoucherUploadSheet.swift`。
 */
@Composable
fun VoucherUploadSheet(
    session: SessionStore,
    matchId: Long,
    toast: ToastCenter,
    onSubmitted: () -> Unit,
    onDismiss: () -> Unit,
    uploader: QiniuUploading = QiniuUploader(),
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        VoucherUploadSheetContent(
            session = session,
            matchId = matchId,
            toast = toast,
            onSubmitted = onSubmitted,
            onDismiss = onDismiss,
            uploader = uploader,
        )
    }
}

/**
 * 上传开台凭证主体内容，可嵌入弹窗或独立渲染于快照测试。
 */
@Composable
fun VoucherUploadSheetContent(
    session: SessionStore,
    matchId: Long,
    toast: ToastCenter,
    onSubmitted: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    uploader: QiniuUploading = QiniuUploader(),
    initialReusableList: List<ReusableVoucherItem>? = null,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = remember(session) { VitalityChaseApi(session) }
    val voucherUploader = remember(session, uploader) {
        VoucherUploader(session = session, uploader = uploader, api = api)
    }

    var reusableList by remember(initialReusableList) {
        mutableStateOf(initialReusableList.orEmpty())
    }
    var loadingReusable by remember(initialReusableList) {
        mutableStateOf(initialReusableList == null)
    }
    var selectedImagesData by remember { mutableStateOf<List<ByteArray>>(emptyList()) }
    var venueName by remember { mutableStateOf("") }
    var orderNo by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var inlineErrorMessage by remember { mutableStateOf<String?>(null) }

    val registryOwner = LocalActivityResultRegistryOwner.current
    val pickImagesLauncher = if (registryOwner != null) {
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 3),
        ) { uris ->
            if (uris.isNotEmpty()) {
                scope.launch {
                    val bytesList = withContext(Dispatchers.IO) {
                        uris.take(3).mapNotNull { uri ->
                            runCatching {
                                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            }.getOrNull()?.takeIf { it.isNotEmpty() }
                        }
                    }
                    selectedImagesData = bytesList
                }
            }
        }
    } else {
        null
    }

    LaunchedEffect(matchId, initialReusableList) {
        if (initialReusableList != null) return@LaunchedEffect
        loadingReusable = true
        val trimmedVenue = venueName.trim()
        reusableList = runCatching {
            api.fetchReusableVouchers(
                matchId = matchId,
                venueName = trimmedVenue.ifEmpty { null },
            ).list
        }.getOrDefault(emptyList())
        loadingReusable = false
    }

    fun reuseVoucher(item: ReusableVoucherItem) {
        if (submitting) return
        scope.launch {
            inlineErrorMessage = null
            submitting = true
            try {
                val trimmedVenue = venueName.trim()
                val resp = api.submitVoucher(
                    SubmitChaseVoucherRequest(
                        matchId = matchId,
                        reuseVoucherId = item.id,
                        venueName = trimmedVenue.ifEmpty { null },
                    ),
                )
                if (resp.success) {
                    toast.show(resp.message.ifEmpty { "凭证已关联" })
                    onSubmitted()
                    onDismiss()
                } else {
                    inlineErrorMessage = resp.message.ifEmpty { "复用凭证失败" }
                }
            } catch (error: Throwable) {
                inlineErrorMessage = (error as? ApiError)?.message ?: "复用凭证失败"
            } finally {
                submitting = false
            }
        }
    }

    fun submitNewVoucher() {
        val identity = session.currentIdentity ?: return
        val user = session.user.value ?: return
        if (submitting || selectedImagesData.isEmpty()) return
        scope.launch {
            inlineErrorMessage = null
            submitting = true
            try {
                val urls = voucherUploader.uploadImages(
                    rawImagesData = selectedImagesData,
                    identity = identity,
                    userId = user.id,
                )
                val trimmedVenue = venueName.trim()
                val trimmedOrder = orderNo.trim()
                val resp = api.submitVoucher(
                    SubmitChaseVoucherRequest(
                        matchId = matchId,
                        venueName = trimmedVenue.ifEmpty { null },
                        orderNo = trimmedOrder.ifEmpty { null },
                        imageUrls = urls,
                    ),
                )
                if (resp.success) {
                    toast.show(resp.message.ifEmpty { "凭证已提交审核" })
                    onSubmitted()
                    onDismiss()
                } else {
                    inlineErrorMessage = resp.message.ifEmpty { "上传失败，请重试" }
                }
            } catch (error: Throwable) {
                inlineErrorMessage = (error as? ApiError)?.message ?: "上传失败，请重试"
            } finally {
                submitting = false
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .navigationBarsPadding(),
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
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = palette.textPrimary,
                    )
                }
                Text(
                    text = "上传开台凭证",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
            }
            HorizontalDivider(thickness = 1.dp, color = palette.border)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val errorText = inlineErrorMessage
            if (errorText != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppTheme.danger.copy(alpha = 0.12f))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = palette.danger,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = errorText,
                        fontSize = 13.sp,
                        color = palette.danger,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Text(
                text = "上传真实球馆付费开台订单截图（1–3 张），审核通过后即可兑换会员天数。",
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = palette.textSecondary,
            )

            if (loadingReusable) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        color = AppTheme.primary,
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "查找可复用凭证…",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                    )
                }
            } else if (reusableList.isNotEmpty()) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "同场馆 6 小时内可复用凭证（点击直接关联）",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                        )
                        reusableList.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.subtle)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = item.venueName.ifEmpty { "球馆开台订单" },
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary,
                                    )
                                    val orderLabel = if (item.orderNo.isEmpty()) {
                                        "凭证 #${item.id.toString()}"
                                    } else {
                                        "订单号 ${item.orderNo}"
                                    }
                                    val statusLabel = if (item.status == "approved") "已通过" else "待审核"
                                    Text(
                                        text = "$orderLabel · $statusLabel",
                                        fontSize = 12.sp,
                                        color = palette.textSecondary,
                                    )
                                }
                                Text(
                                    text = "直接关联",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.brandStrong,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !submitting) { reuseVoucher(item) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "上传新截图 (${selectedImagesData.size.toString()}/3)",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "选择图片",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !submitting, role = Role.Button) {
                                    pickImagesLauncher?.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly,
                                        ),
                                    )
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }

                    if (selectedImagesData.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            selectedImagesData.forEachIndexed { idx, bytes ->
                                val bitmap = remember(bytes) {
                                    runCatching {
                                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                    }.getOrNull()
                                }
                                Box(modifier = Modifier.size(78.dp)) {
                                    if (bitmap != null) {
                                        Image(
                                            bitmap = bitmap,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp)),
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(palette.subtle),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 4.dp, y = (-4).dp)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.65f))
                                            .clickable {
                                                selectedImagesData = selectedImagesData.filterIndexed { i, _ -> i != idx }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "删除图片",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    VoucherInputField(
                        value = venueName,
                        onValueChange = { venueName = it },
                        placeholder = "球馆名称（选填）",
                        enabled = !submitting,
                    )
                    VoucherInputField(
                        value = orderNo,
                        onValueChange = { orderNo = it },
                        placeholder = "订单号（选填，便于加快审核）",
                        enabled = !submitting,
                    )
                }
            }

            AppPrimaryButton(
                text = if (submitting) "提交中..." else "提交审核",
                enabled = !submitting && selectedImagesData.isNotEmpty(),
                onClick = ::submitNewVoucher,
            )
        }
    }
}

@Composable
private fun VoucherInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.subtle)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                fontSize = 14.sp,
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
                fontSize = 14.sp,
                color = palette.textPrimary,
            ),
            cursorBrush = SolidColor(AppTheme.primary),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
