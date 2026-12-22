package cn.dianzaozao.zhuifen.features.match.start

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 离线 ZXing 二维码解码器单测：验证标准 Y 平面与带行填充（rowStride > width）都能正确离线解码。
 */
class QrCodeDecoderTest {
    private val decoder = QrCodeDecoder()

    @Test
    fun decodesTightlyPackedInviteLinkQrCode() {
        val expected = "https://www.zhuifen.cn/go/?i=Ab3dEf6hIj9k"
        val (luma, width, height) = encodeQrToLuma(expected, size = 240, rowStride = 240)

        val decoded = decoder.decodeLuminance(
            luminance = luma,
            width = width,
            height = height,
        )

        assertEquals(expected, decoded)
    }

    @Test
    fun decodesPaddedRowStrideRefereeQrCodeViaExtractTightLuminance() {
        val expected = """{"type":"match_referee","match_id":77,"join_token":"ref-secret"}"""
        val size = 260
        val paddedStride = size + 32
        val (paddedLuma, width, height) = encodeQrToLuma(expected, size = size, rowStride = paddedStride)

        val tight = QrCodeDecoder.extractTightLuminance(
            buffer = ByteBuffer.wrap(paddedLuma),
            width = width,
            height = height,
            rowStride = paddedStride,
        )

        val decoded = decoder.decodeLuminance(
            luminance = tight,
            width = width,
            height = height,
        )

        assertEquals(expected, decoded)
    }

    @Test
    fun returnsNullForInvalidDimensionsOrNoise() {
        assertNull(decoder.decodeLuminance(ByteArray(0), width = 0, height = 0))
        assertNull(decoder.decodeLuminance(ByteArray(10), width = 10, height = 10))

        val blank = ByteArray(160 * 160) { 0xFF.toByte() }
        assertNull(decoder.decodeLuminance(blank, width = 160, height = 160))
    }

    private fun encodeQrToLuma(
        content: String,
        size: Int,
        rowStride: Int,
    ): Triple<ByteArray, Int, Int> {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 2,
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        val buffer = ByteArray(rowStride * size) { 0xFF.toByte() }
        for (y in 0 until size) {
            val rowOffset = y * rowStride
            for (x in 0 until size) {
                buffer[rowOffset + x] = if (matrix.get(x, y)) 0x00.toByte() else 0xFF.toByte()
            }
        }
        return Triple(buffer, size, size)
    }
}
