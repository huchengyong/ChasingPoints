package cn.dianzaozao.zhuifen.features.match.start

/**
 * 确认页的两种模式：扫码开局与扫码执裁。
 */
enum class ScanConfirmMode(val rawValue: String) {
    START("start"),
    REFEREE("referee"),
}

/**
 * 相机扫码失败的原因；文案与小程序 `match-scan.js` 及 iOS `ScanFailure` 逐字一致。
 */
sealed interface ScanFailure {
    data object PermissionDenied : ScanFailure
    data object Unsupported : ScanFailure
    data class Failed(val reason: String? = null) : ScanFailure

    val message: String?
        get() = when (this) {
            PermissionDenied -> "需要相机权限才能扫码"
            Unsupported -> "当前端暂不支持扫码"
            is Failed -> reason?.takeIf { it.isNotEmpty() }
        }
}

/**
 * 相机一端的原始结果；解析与接口请求由 `QuickScanFlow` 统一完成。
 */
sealed interface ScanOutcome {
    data class Scanned(val rawValue: String) : ScanOutcome
    data object Cancelled : ScanOutcome
    data object Unsupported : ScanOutcome
    data class Failure(val failure: ScanFailure) : ScanOutcome
}

/**
 * 扫码页的界面状态。
 */
enum class QrScannerState {
    PREPARING,
    SCANNING,
    PERMISSION_DENIED,
    UNSUPPORTED,
}
