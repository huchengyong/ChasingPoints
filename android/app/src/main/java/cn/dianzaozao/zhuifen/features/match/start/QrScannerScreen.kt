package cn.dianzaozao.zhuifen.features.match.start

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import java.util.concurrent.Executors

/**
 * 相机扫码页（CameraX + ZXing，零 GMS）：只识别二维码，扫到首个结果就停止并只回调一次。
 * 传 `previewState != null` 时不初始化相机与权限请求，专供 JVM 快照与预览稳定渲染。
 */
@Composable
fun QrScannerScreen(
    previewState: QrScannerState? = null,
    initialManualEntry: Boolean = false,
    onResult: (ScanOutcome) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showingManualEntry by remember(initialManualEntry) { mutableStateOf(initialManualEntry) }
    var state by remember(previewState, initialManualEntry) {
        mutableStateOf(
            previewState ?: if (initialManualEntry) QrScannerState.SCANNING else QrScannerState.PREPARING,
        )
    }
    var manualCode by remember { mutableStateOf("") }
    var isTorchOn by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var permissionRequested by remember { mutableStateOf(false) }
    var resultDelivered by remember { mutableStateOf(false) }

    val deliverOnce: (ScanOutcome) -> Unit = { outcome ->
        if (!resultDelivered) {
            resultDelivered = true
            onResult(outcome)
        }
    }

    if (previewState == null && !showingManualEntry) {
        CameraPermissionEffect(
            permissionRequested = permissionRequested,
            onMarkPermissionRequested = { permissionRequested = true },
            onStateChange = { state = it },
        )
    }

    val submitManualCode: () -> Unit = {
        val value = manualCode.trim()
        if (value.isNotEmpty()) {
            deliverOnce(ScanOutcome.Scanned(value))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        when (state) {
            QrScannerState.PREPARING -> {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            QrScannerState.SCANNING -> {
                if (showingManualEntry) {
                    ScannerStateBlock(
                        title = "手动输入匹配码",
                        detail = "无法扫码时，可输入对方 12 位匹配码或二维码内容。",
                        actionTitle = "返回扫码",
                        showsManualInput = true,
                        manualCode = manualCode,
                        onManualCodeChange = { manualCode = it },
                        onSubmitManual = submitManualCode,
                        secondaryActionTitle = "关闭",
                        onSecondaryAction = { deliverOnce(ScanOutcome.Cancelled) },
                        onAction = {
                            showingManualEntry = false
                            if (previewState == null) {
                                state = QrScannerState.PREPARING
                                permissionRequested = false
                            }
                        },
                    )
                } else {
                    if (previewState == null) {
                        CameraXPreviewSurface(
                            onCodeDetected = { code -> deliverOnce(ScanOutcome.Scanned(code)) },
                            onCameraBound = { camera -> boundCamera = camera },
                            onUnsupported = { state = QrScannerState.UNSUPPORTED },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF101012)),
                        )
                    }

                    ScannerViewfinderOverlay(modifier = Modifier.align(Alignment.Center))

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ScannerTopBar(
                            isTorchOn = isTorchOn,
                            onClose = { deliverOnce(ScanOutcome.Cancelled) },
                            onToggleTorch = {
                                val camera = boundCamera
                                if (camera != null && camera.cameraInfo.hasFlashUnit()) {
                                    val next = !isTorchOn
                                    camera.cameraControl.enableTorch(next)
                                    isTorchOn = next
                                } else {
                                    isTorchOn = !isTorchOn
                                }
                            },
                        )

                        Spacer(modifier = Modifier.weight(1f))

                        Surface(
                            modifier = Modifier
                                .padding(bottom = 36.dp)
                                .height(40.dp)
                                .clip(CircleShape)
                                .clickable {
                                    isTorchOn = false
                                    boundCamera?.cameraControl?.enableTorch(false)
                                    showingManualEntry = true
                                },
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            shadowElevation = 0.dp,
                            tonalElevation = 0.dp,
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 18.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "无法扫码？手动输入匹配码",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            QrScannerState.PERMISSION_DENIED -> {
                ScannerStateBlock(
                    title = "需要相机权限才能扫码",
                    detail = "请到系统设置中开启相机权限，或直接输入匹配码。",
                    actionTitle = "去设置",
                    showsManualInput = true,
                    manualCode = manualCode,
                    onManualCodeChange = { manualCode = it },
                    onSubmitManual = submitManualCode,
                    secondaryActionTitle = "关闭",
                    onSecondaryAction = { deliverOnce(ScanOutcome.Cancelled) },
                    onAction = { openAppSettings(context) },
                )
            }

            QrScannerState.UNSUPPORTED -> {
                ScannerStateBlock(
                    title = "当前端暂不支持扫码",
                    detail = "可直接输入对方的 12 位匹配码或二维码内容发起对局。",
                    actionTitle = "关闭",
                    showsManualInput = true,
                    manualCode = manualCode,
                    onManualCodeChange = { manualCode = it },
                    onSubmitManual = submitManualCode,
                    onAction = { deliverOnce(ScanOutcome.Cancelled) },
                )
            }
        }
    }
}

@Composable
private fun ScannerTopBar(
    isTorchOn: Boolean,
    onClose: () -> Unit,
    onToggleTorch: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                .clickable(onClick = onClose)
                .semantics { contentDescription = "关闭" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                .clickable(onClick = onToggleTorch)
                .semantics { contentDescription = if (isTorchOn) "关闭手电筒" else "打开手电筒" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isTorchOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                contentDescription = null,
                tint = if (isTorchOn) Color(0xFFF0C542) else Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ScannerViewfinderOverlay(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.clearAndSetSemantics {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(
            modifier = Modifier
                .size(240.dp)
                .border(width = 2.dp, color = Color.White, shape = RoundedCornerShape(18.dp)),
        )
        Text(
            text = "将二维码放入框内",
            fontSize = 14.sp,
            color = Color.White.copy(alpha = 0.85f),
        )
    }
}

@Composable
private fun ScannerStateBlock(
    title: String,
    detail: String,
    actionTitle: String,
    showsManualInput: Boolean,
    manualCode: String,
    onManualCodeChange: (String) -> Unit,
    onSubmitManual: () -> Unit,
    secondaryActionTitle: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    onAction: () -> Unit,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.CameraAlt,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.65f),
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = detail,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = Color.White.copy(alpha = 0.74f),
            textAlign = TextAlign.Center,
        )

        if (showsManualInput) {
            Spacer(modifier = Modifier.height(16.dp))
            ManualCodeInputBlock(
                manualCode = manualCode,
                onValueChange = onManualCodeChange,
                onPaste = {
                    val pasted = clipboard.getText()?.text?.trim().orEmpty()
                    if (pasted.isNotEmpty()) {
                        onManualCodeChange(pasted)
                    }
                },
                onSubmit = onSubmitManual,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        AppPillButton(
            text = actionTitle,
            onClick = onAction,
        )

        if (!secondaryActionTitle.isNullOrEmpty() && onSecondaryAction != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = secondaryActionTitle,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.80f),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onSecondaryAction)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ManualCodeInputBlock(
    manualCode: String,
    onValueChange: (String) -> Unit,
    onPaste: () -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (manualCode.isEmpty()) {
                        Text(
                            text = "输入12位匹配码或二维码内容",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.58f),
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = manualCode,
                        onValueChange = onValueChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 14.sp,
                            color = Color.White,
                        ),
                        cursorBrush = SolidColor(AppTheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "输入匹配码或二维码内容" },
                    )
                }

                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f))
                        .clickable(onClick = onPaste)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "粘贴",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF0C542),
                    )
                }
            }
        }

        AppPillButton(
            text = "确认匹配",
            enabled = manualCode.trim().isNotEmpty(),
            onClick = onSubmit,
        )
    }
}

@Composable
private fun CameraXPreviewSurface(
    onCodeDetected: (String) -> Unit,
    onCameraBound: (Camera?) -> Unit,
    onUnsupported: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(lifecycleOwner, previewView) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var cameraProvider: ProcessCameraProvider? = null
        var disposed = false

        providerFuture.addListener(
            {
                if (disposed) return@addListener
                try {
                    val provider = providerFuture.get()
                    if (disposed) return@addListener
                    cameraProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also {
                            it.setAnalyzer(
                                analysisExecutor,
                                QrCodeFrameAnalyzer { code ->
                                    mainExecutor.execute { onCodeDetected(code) }
                                },
                            )
                        }
                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                    onCameraBound(camera)
                } catch (_: Throwable) {
                    if (!disposed) {
                        onUnsupported()
                    }
                }
            },
            mainExecutor,
        )

        onDispose {
            disposed = true
            runCatching { cameraProvider?.unbindAll() }
            onCameraBound(null)
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}

private fun hasAnyCamera(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

/**
 * 仅在真机扫码模式下组合，确保 `previewState != null` 快照渲染不依赖 `LocalActivityResultRegistryOwner`。
 */
@Composable
private fun CameraPermissionEffect(
    permissionRequested: Boolean,
    onMarkPermissionRequested: () -> Unit,
    onStateChange: (QrScannerState) -> Unit,
) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onStateChange(if (hasAnyCamera(context)) QrScannerState.SCANNING else QrScannerState.UNSUPPORTED)
        } else {
            onStateChange(QrScannerState.PERMISSION_DENIED)
        }
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        when {
            granted -> {
                onStateChange(if (hasAnyCamera(context)) QrScannerState.SCANNING else QrScannerState.UNSUPPORTED)
            }
            !permissionRequested -> {
                onMarkPermissionRequested()
                onStateChange(QrScannerState.PREPARING)
                permissionLauncher.launch(Manifest.permission.CAMERA)
            }
            else -> {
                onStateChange(QrScannerState.PERMISSION_DENIED)
            }
        }
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}
