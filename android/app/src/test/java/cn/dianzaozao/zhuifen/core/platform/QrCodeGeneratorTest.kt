package cn.dianzaozao.zhuifen.core.platform

import android.graphics.Color
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QrCodeGeneratorTest {

    @Test
    fun encodeMatrixAndGenerateBitmapRoundTripUtf8Content() {
        val content = "https://zhuifen.cn/invite?code=ABC123&from=我的页"

        val matrix = QrCodeGenerator.encodeMatrix(content = content, sizePx = 256)
        assertNotNull(matrix)
        assertEquals(256, matrix!!.size)
        assertEquals(256, matrix[0].size)

        val matrixPixels = IntArray(256 * 256) { index ->
            val y = index / 256
            val x = index % 256
            if (matrix[y][x]) Color.BLACK else Color.WHITE
        }
        assertEquals(content, decodeQrPixels(matrixPixels, 256, 256))

        val bitmap = QrCodeGenerator.generateBitmap(content = content, sizePx = 256)
        assertNotNull(bitmap)
        assertEquals(256, bitmap!!.width)
        assertEquals(256, bitmap.height)

        val bitmapPixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(bitmapPixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue(bitmapPixels.all { it == Color.BLACK || it == Color.WHITE })
        assertTrue(bitmapPixels.any { it == Color.BLACK })
        assertTrue(bitmapPixels.any { it == Color.WHITE })
        assertEquals(content, decodeQrPixels(bitmapPixels, bitmap.width, bitmap.height))
    }

    @Test
    fun emptyContentOrInvalidSizeReturnsNull() {
        assertNull(QrCodeGenerator.encodeMatrix(content = "", sizePx = 256))
        assertNull(QrCodeGenerator.encodeMatrix(content = "https://zhuifen.cn", sizePx = 0))
        assertNull(QrCodeGenerator.encodeMatrix(content = "https://zhuifen.cn", sizePx = -10))
        assertNull(QrCodeGenerator.generateBitmap(content = "", sizePx = 256))
        assertNull(QrCodeGenerator.generateBitmap(content = "https://zhuifen.cn", sizePx = 0))
    }

    private fun decodeQrPixels(pixels: IntArray, width: Int, height: Int): String {
        val source = RGBLuminanceSource(width, height, pixels)
        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
        val hints = mapOf(DecodeHintType.CHARACTER_SET to "UTF-8")
        return QRCodeReader().decode(binaryBitmap, hints).text
    }
}
