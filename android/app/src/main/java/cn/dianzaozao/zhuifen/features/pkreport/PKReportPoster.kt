package cn.dianzaozao.zhuifen.features.pkreport

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/**
 * PK 报表高清 PNG 离屏渲染器（750×1080），布局、文案与配色 1:1 复刻 `uniapp/utils/posterGenerator.js`
 * 与 iOS `PKReportPoster.swift`，可在真机导出与纯 JVM/Robolectric 快照测试中产出像素一致的海报。
 */
object PKReportPosterRenderer {
    const val WIDTH: Int = 750
    const val HEIGHT: Int = 1080

    private const val BG_TOP: Int = 0xFF1E180D.toInt()
    private const val BG_BOTTOM: Int = 0xFF141109.toInt()
    private const val TITLE_COLOR: Int = 0xFFD7C89B.toInt()
    private const val HINT_COLOR: Int = 0xFF9F926E.toInt()
    private const val WIN_GREEN: Int = 0xFF22C55E.toInt()
    private const val SCORE_WHITE: Int = 0xFFF8FAFC.toInt()
    private const val SUMMARY_TITLE_COLOR: Int = 0xFFF0C542.toInt()
    private const val METRICS_BG: Int = 0x14FFFFFF // white @ 8%
    private const val SUMMARY_BG: Int = 0x1FE0AE12 // #E0AE12 @ 12%

    fun renderBitmap(
        payload: PKPosterPayload,
        qrBitmap: Bitmap?,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 1. 暖黑渐变背景
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                HEIGHT.toFloat(),
                BG_TOP,
                BG_BOTTOM,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        // 2. 顶部标题与球种副标题
        drawCenteredText(
            canvas = canvas,
            text = "追分 · PK 报表",
            centerX = WIDTH / 2f,
            centerY = 86f,
            textSize = 28f,
            color = TITLE_COLOR,
        )
        drawCenteredText(
            canvas = canvas,
            text = payload.gameTypeLabel,
            centerX = WIDTH / 2f,
            centerY = 132f,
            textSize = 22f,
            color = HINT_COLOR,
        )

        // 3. 右上角二维码及文案
        if (qrBitmap != null) {
            val qrBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            val qrRect = RectF(596f, 28f, 596f + 108f, 28f + 108f)
            canvas.drawRoundRect(qrRect, 8f, 8f, qrBgPaint)

            val qrDrawPaint = Paint().apply {
                isFilterBitmap = false
                isDither = false
            }
            val srcRect = Rect(0, 0, qrBitmap.width, qrBitmap.height)
            val dstRect = RectF(600f, 32f, 596f + 104f, 28f + 104f)
            canvas.drawBitmap(qrBitmap, srcRect, dstRect, qrDrawPaint)

            val qrLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 18f
                color = TITLE_COLOR
                textAlign = Paint.Align.CENTER
            }
            drawCenteredBaseline(canvas, "扫码打开追分", 596f + 54f, 162f, qrLabelPaint)
        }

        // 4. 双方姓名
        drawEllipsizedCenteredText(
            canvas = canvas,
            text = payload.myName,
            centerX = 190f,
            centerY = 250f,
            maxWidth = 260f,
            textSize = 28f,
            color = Color.WHITE,
            bold = false,
        )
        drawEllipsizedCenteredText(
            canvas = canvas,
            text = payload.opponentName,
            centerX = 560f,
            centerY = 250f,
            maxWidth = 260f,
            textSize = 28f,
            color = Color.WHITE,
            bold = false,
        )

        // 5. 大比分行
        drawCenteredText(
            canvas = canvas,
            text = payload.myWins.toString(),
            centerX = 190f,
            centerY = 380f,
            textSize = 80f,
            color = WIN_GREEN,
            bold = true,
        )
        drawCenteredText(
            canvas = canvas,
            text = ":",
            centerX = 375f,
            centerY = 368f,
            textSize = 42f,
            color = HINT_COLOR,
            bold = true,
        )
        drawCenteredText(
            canvas = canvas,
            text = payload.opponentWins.toString(),
            centerX = 560f,
            centerY = 380f,
            textSize = 80f,
            color = SCORE_WHITE,
            bold = true,
        )

        drawCenteredText(
            canvas = canvas,
            text = "历史交锋胜场",
            centerX = WIDTH / 2f,
            centerY = 430f,
            textSize = 24f,
            color = TITLE_COLOR,
        )

        // 6. 2×2 核心指标卡片（中心 375, 625，尺寸 630×250 -> x: 60..690, y: 500..750）
        val metricsRect = RectF(60f, 500f, 690f, 750f)
        val metricsBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = METRICS_BG }
        canvas.drawRoundRect(metricsRect, 24f, 24f, metricsBgPaint)

        drawMetric(canvas, left = 110f, top = 532f, label = "总场次", value = payload.totalMatches.toString())
        drawMetric(canvas, left = 395f, top = 532f, label = "我的胜率", value = payload.winRateLabel)
        drawMetric(canvas, left = 110f, top = 642f, label = "平均分差", value = payload.avgScoreDiffLabel)
        drawMetric(canvas, left = 395f, top = 642f, label = "最长连胜", value = payload.maxWinStreak.toString())

        // 7. 系统结论卡片（中心 375, 880，尺寸 630×180 -> x: 60..690, y: 790..970）
        val summaryRect = RectF(60f, 790f, 690f, 970f)
        val summaryBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SUMMARY_BG }
        canvas.drawRoundRect(summaryRect, 24f, 24f, summaryBgPaint)

        val summaryTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f
            color = SUMMARY_TITLE_COLOR
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("系统结论", 100f, 836f, summaryTitlePaint)

        val summaryBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 28f
            color = Color.WHITE
        }
        val summaryLayout = StaticLayout.Builder
            .obtain(payload.summaryText, 0, payload.summaryText.length, summaryBodyPaint, 550)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(6f, 1.0f)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(100f, 858f)
        summaryLayout.draw(canvas)
        canvas.restore()

        // 8. 底部免责说明
        drawCenteredText(
            canvas = canvas,
            text = "仅统计真实线下对局，不代表线上比赛结果",
            centerX = WIDTH / 2f,
            centerY = 1018f,
            textSize = 22f,
            color = TITLE_COLOR,
        )

        return bitmap
    }

    private fun drawMetric(
        canvas: Canvas,
        left: Float,
        top: Float,
        label: String,
        value: String,
    ) {
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f
            color = TITLE_COLOR
        }
        val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 36f
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(label, left, top + 20f, labelPaint)
        canvas.drawText(value, left, top + 68f, valuePaint)
    }

    private fun drawCenteredText(
        canvas: Canvas,
        text: String,
        centerX: Float,
        centerY: Float,
        textSize: Float,
        color: Int,
        bold: Boolean = false,
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            this.color = color
            textAlign = Paint.Align.CENTER
            if (bold) {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        }
        drawCenteredBaseline(canvas, text, centerX, centerY, paint)
    }

    private fun drawEllipsizedCenteredText(
        canvas: Canvas,
        text: String,
        centerX: Float,
        centerY: Float,
        maxWidth: Float,
        textSize: Float,
        color: Int,
        bold: Boolean = false,
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            this.color = color
            textAlign = Paint.Align.CENTER
            if (bold) {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        }
        val ellipsized = TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString()
        drawCenteredBaseline(canvas, ellipsized, centerX, centerY, paint)
    }

    private fun drawCenteredBaseline(
        canvas: Canvas,
        text: String,
        centerX: Float,
        centerY: Float,
        paint: Paint,
    ) {
        val fm = paint.fontMetrics
        val baseline = centerY - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, centerX, baseline, paint)
    }
}

/** 在 PK 报表页内展示高清 750×1080 比例的 PK 海报预览。 */
@Composable
fun PKReportPosterPreview(
    bitmap: Bitmap,
    modifier: Modifier = Modifier,
) {
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "PK 报表海报",
        contentScale = ContentScale.Fit,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(PKReportPosterRenderer.WIDTH.toFloat() / PKReportPosterRenderer.HEIGHT.toFloat())
            .clip(RoundedCornerShape(12.dp)),
    )
}
