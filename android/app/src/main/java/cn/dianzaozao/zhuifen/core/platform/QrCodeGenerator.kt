package cn.dianzaozao.zhuifen.core.platform

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * 二维码生成工具（ZXing 纠错级别 M、纯白背景与纯黑模块），对应 iOS `QRCodeImage`。
 */
object QrCodeGenerator {

    fun encodeMatrix(content: String, sizePx: Int = 512): Array<BooleanArray>? {
        if (content.isEmpty() || sizePx <= 0) return null
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
        )
        val bitMatrix = runCatching {
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        }.getOrNull() ?: return null

        val width = bitMatrix.width
        val height = bitMatrix.height
        return Array(height) { y ->
            BooleanArray(width) { x -> bitMatrix.get(x, y) }
        }
    }

    fun generateBitmap(content: String, sizePx: Int = 512): Bitmap? {
        val matrix = encodeMatrix(content = content, sizePx = sizePx) ?: return null
        val height = matrix.size
        val width = matrix.firstOrNull()?.size ?: return null
        if (width <= 0 || height <= 0) return null

        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val row = matrix[y]
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (row[x]) Color.BLACK else Color.WHITE
            }
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return bitmap
    }
}
