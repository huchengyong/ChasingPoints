package cn.dianzaozao.zhuifen.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

/** 申请系统权限的场景与对应用途说明；用途须与隐私政策「系统权限说明」一致。 */
enum class PermissionPurpose(
    val title: String,
    val message: String,
    internal val permissions: List<String>,
    /** 同一组系统权限共用拒绝记录。 */
    internal val historyKey: String,
) {
    SCAN(
        title = "开启相机权限",
        message = "用于扫描对手的匹配二维码和裁判码。不开启也可以手动输入匹配码。",
        permissions = listOf(Manifest.permission.CAMERA),
        historyKey = "camera",
    ),
    NEARBY_VENUES(
        title = "开启位置权限",
        message = "用于查找你附近的球馆。不开启也可以查看全部球馆。",
        permissions = LOCATION_PERMISSIONS,
        historyKey = "location",
    ),
    VENUE_CHECKIN(
        title = "开启位置权限",
        message = "用于核对您是否在球馆附近，签到记录不会保存您的经纬度。",
        permissions = LOCATION_PERMISSIONS,
        historyKey = "location",
    ),
    VENUE_POSITION(
        title = "开启位置权限",
        message = "用于在球馆内提交时记录当前精确位置作为球馆坐标，审核通过后随球馆信息展示。",
        permissions = LOCATION_PERMISSIONS,
        historyKey = "location",
    ),
}

private val LOCATION_PERMISSIONS = listOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

/**
 * 系统已不再弹授权框时才需要去系统设置。
 *
 * `shouldShowRequestPermissionRationale` 在「从未询问」与「永久拒绝」时都是 `false`，
 * 所以还要看以前是否拒绝过；本次刚拒绝（询问前为 `true`）时尊重用户选择，不跳设置。
 */
internal fun shouldOpenPermissionSettings(
    granted: Boolean,
    deniedBefore: Boolean,
    rationaleBefore: Boolean,
    rationaleAfter: Boolean,
): Boolean = !granted && deniedBefore && !rationaleBefore && !rationaleAfter

/** 权限申请入口，由 [rememberPermissionRequester] 创建。 */
class PermissionRequester internal constructor(
    private val checkGranted: () -> Boolean,
    private val checkDeclined: () -> Boolean,
    private val onRequest: () -> Unit,
) {
    val isGranted: Boolean get() = checkGranted()

    /** 用户拒绝过且仍未授权；此时只能由用户主动点击再申请，不自动弹出。 */
    val wasDeclined: Boolean get() = !checkGranted() && checkDeclined()

    /** 已授权时直接回调；否则依次展示用途说明、系统授权框，系统不再弹框时打开应用设置。 */
    fun request() = onRequest()
}

/**
 * 统一的授权流程：先说明用途，用户点「继续」后才弹系统授权框。
 *
 * [onResult] 在得到结论后回调一次；转到系统设置时先回调 `false`，返回前台后由页面自行复查。
 */
@Composable
fun rememberPermissionRequester(
    purpose: PermissionPurpose,
    onResult: (granted: Boolean) -> Unit,
): PermissionRequester {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val currentOnResult by rememberUpdatedState(onResult)
    val history = remember(context, purpose) { PermissionHistory(context, purpose.historyKey) }
    var isExplaining by remember(purpose) { mutableStateOf(false) }
    var rationaleBefore by remember(purpose) { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        val granted = purpose.isGranted(context)
        val opensSettings = shouldOpenPermissionSettings(
            granted = granted,
            deniedBefore = history.wasDenied,
            rationaleBefore = rationaleBefore,
            rationaleAfter = purpose.shouldShowRationale(activity),
        )
        if (granted) history.clear() else history.markDenied()
        currentOnResult(granted)
        if (opensSettings) openAppSettings(context)
    }

    if (isExplaining) {
        PermissionPurposeDialog(
            purpose = purpose,
            onContinue = {
                isExplaining = false
                rationaleBefore = purpose.shouldShowRationale(activity)
                launcher.launch(purpose.permissions.toTypedArray())
            },
            onDecline = {
                isExplaining = false
                history.markDeclined()
                currentOnResult(false)
            },
        )
    }

    return remember(context, purpose, history) {
        PermissionRequester(
            checkGranted = { purpose.isGranted(context) },
            checkDeclined = { history.wasDeclined },
            onRequest = {
                if (purpose.isGranted(context)) currentOnResult(true) else isExplaining = true
            },
        )
    }
}

@Composable
private fun PermissionPurposeDialog(
    purpose: PermissionPurpose,
    onContinue: () -> Unit,
    onDecline: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AlertDialog(
        onDismissRequest = onDecline,
        containerColor = palette.card,
        title = {
            Text(
                text = purpose.title,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
        },
        text = {
            Text(text = purpose.message, color = palette.textSecondary)
        },
        dismissButton = {
            TextButton(onClick = onDecline) {
                Text("暂不", color = palette.textSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = onContinue) {
                Text("继续", fontWeight = FontWeight.SemiBold, color = palette.brandStrong)
            }
        },
    )
}

/** 拒绝记录：区分「从未询问」与「永久拒绝」，并避免用户拒绝后自动重复弹出。授权后清空。 */
private class PermissionHistory(context: Context, private val key: String) {
    private val prefs = (context.applicationContext ?: context)
        .getSharedPreferences("permission_history", Context.MODE_PRIVATE)

    /** 在系统授权框里拒绝过。 */
    val wasDenied: Boolean get() = prefs.getBoolean("$key.denied", false)

    /** 在用途说明或系统授权框里拒绝过。 */
    val wasDeclined: Boolean get() = prefs.getBoolean("$key.declined", false)

    fun markDeclined() = prefs.edit().putBoolean("$key.declined", true).apply()

    fun markDenied() = prefs.edit()
        .putBoolean("$key.denied", true)
        .putBoolean("$key.declined", true)
        .apply()

    fun clear() = prefs.edit().remove("$key.denied").remove("$key.declined").apply()
}

/** 位置权限只给「大致位置」也算已授权。 */
private fun PermissionPurpose.isGranted(context: Context): Boolean = permissions.any {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

private fun PermissionPurpose.shouldShowRationale(activity: Activity?): Boolean =
    activity != null && permissions.any {
        ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
    }

internal fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
