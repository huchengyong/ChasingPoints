package cn.dianzaozao.zhuifen.features.pkreport

import cn.dianzaozao.zhuifen.core.platform.PosterExporter
import cn.dianzaozao.zhuifen.core.platform.QrCodeGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PK 报表离屏海报渲染与导出文件名清洗测试。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PKReportPosterTest {

    @Test
    fun posterRendererProducesFixed750x1080NonBlankBitmap() {
        val payload = PKPosterPayload(
            myName = "阿追",
            opponentName = "林峰",
            myWins = 7,
            opponentWins = 5,
            totalMatches = 12,
            winRateLabel = "58%",
            avgScoreDiffLabel = "+1.8",
            maxWinStreak = 3,
            summaryText = "你对林峰略占上风 · 近 5 场 4 胜 1 负 · 当前最长连胜 3 场",
            gameTypeLabel = "中式八球",
        )
        val qr = QrCodeGenerator.generateBitmap(PKReportRules.ENTRY_LINK_BASE, sizePx = 108)
        assertNotNull(qr)

        val bitmap = PKReportPosterRenderer.renderBitmap(payload = payload, qrBitmap = qr)

        assertEquals(PKReportPosterRenderer.WIDTH, bitmap.width)
        assertEquals(PKReportPosterRenderer.HEIGHT, bitmap.height)
        // 验证渐变背景与二维码白底均已真实绘制
        assertNotEquals(0, bitmap.getPixel(10, 10))
        assertNotEquals(bitmap.getPixel(10, 10), bitmap.getPixel(610, 40))
    }

    @Test
    fun posterExporterSanitizesUnsafeFileNames() {
        assertEquals("pk_report_18.png", PosterExporter.sanitizeFileName("pk_report_18"))
        assertEquals("pk_report_18.png", PosterExporter.sanitizeFileName("../dir/pk report@18.png"))
        assertEquals("poster.png", PosterExporter.sanitizeFileName("   ///   "))
    }
}
