package cn.dianzaozao.zhuifen.features.match.start

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 基于 ZXing 的离线二维码解码器（零 GMS），可独立在 JVM 单测中调用。
 */
internal class QrCodeDecoder {
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.CHARACTER_SET to "UTF-8",
            ),
        )
    }

    /**
     * 从紧密排列的灰度（Y 平面）字节数组解码二维码文本；未识别返回 `null`。
     */
    fun decodeLuminance(
        luminance: ByteArray,
        width: Int,
        height: Int,
    ): String? {
        if (width <= 0 || height <= 0 || luminance.size < width * height) return null
        return try {
            val source = PlanarYUVLuminanceSource(
                luminance,
                width,
                height,
                0,
                0,
                width,
                height,
                false,
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            reader.decodeWithState(bitmap).text?.takeIf { it.isNotEmpty() }
        } catch (_: NotFoundException) {
            null
        } catch (_: Throwable) {
            null
        } finally {
            reader.reset()
        }
    }

    companion object {
        /** 按行剥离 `rowStride` 填充，生成紧密的 `width * height` Y 平面灰度缓冲区。 */
        fun extractTightLuminance(
            buffer: ByteBuffer,
            width: Int,
            height: Int,
            rowStride: Int,
        ): ByteArray {
            val data = ByteArray(width * height)
            val dup = buffer.duplicate()
            dup.rewind()
            if (rowStride == width) {
                dup.get(data, 0, minOf(data.size, dup.remaining()))
                return data
            }
            val rowBuffer = ByteArray(rowStride)
            for (row in 0 until height) {
                val remaining = dup.remaining()
                if (remaining <= 0) break
                val toRead = if (row == height - 1) minOf(width, remaining) else minOf(rowStride, remaining)
                dup.get(rowBuffer, 0, toRead)
                val copyLen = minOf(width, toRead)
                System.arraycopy(rowBuffer, 0, data, row * width, copyLen)
            }
            return data
        }
    }
}

/**
 * CameraX `ImageAnalysis.Analyzer`：仅解码二维码，命中首个结果后原子封口并停止后续回调。
 */
internal class QrCodeFrameAnalyzer(
    private val onCodeDetected: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val decoder = QrCodeDecoder()
    private val delivered = AtomicBoolean(false)

    override fun analyze(image: ImageProxy) {
        try {
            if (delivered.get()) return
            val yPlane = image.planes.firstOrNull() ?: return
            val luminance = QrCodeDecoder.extractTightLuminance(
                buffer = yPlane.buffer,
                width = image.width,
                height = image.height,
                rowStride = yPlane.rowStride,
            )
            val decoded = decoder.decodeLuminance(
                luminance = luminance,
                width = image.width,
                height = image.height,
            )
            if (!decoded.isNullOrEmpty() && delivered.compareAndSet(false, true)) {
                onCodeDetected(decoded)
            }
        } finally {
            image.close()
        }
    }
}
