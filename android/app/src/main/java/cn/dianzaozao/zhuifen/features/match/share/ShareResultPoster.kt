package cn.dianzaozao.zhuifen.features.match.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 会员模板配色，逐项对齐 `uniapp/utils/posterGenerator.js` 的 `MEMBER_POSTER_THEMES`
 * 与 iOS `SharePosterTheme`。
 */
data class SharePosterTheme(
    val backgroundTop: Int,
    val backgroundBottom: Int,
    val card: Int,
    val cardOpacity: Double,
    val glowPrimary: Int,
    val glowPrimaryOpacity: Double,
    val glowSecondary: Int,
    val glowSecondaryOpacity: Double,
    val title: Int,
    val subtitle: Int,
    val chipBackground: Int,
    val chipBackgroundOpacity: Double,
    val chipText: Int,
    val brand: Int,
    val footnote: Int,
) {
    companion object {
        fun resolve(tier: String?): SharePosterTheme = when (tier) {
            "advanced" -> SharePosterTheme(
                backgroundTop = 0x2E2209,
                backgroundBottom = 0x141109,
                card = 0x241A08,
                cardOpacity = 0.78,
                glowPrimary = 0xF0C542,
                glowPrimaryOpacity = 0.20,
                glowSecondary = 0xE0AE12,
                glowSecondaryOpacity = 0.10,
                title = 0xF5CF5A,
                subtitle = 0xE2D3A5,
                chipBackground = 0xF0C542,
                chipBackgroundOpacity = 0.20,
                chipText = 0xF5CF5A,
                brand = 0xF5CF5A,
                footnote = 0xA89A74,
            )
            "premium" -> SharePosterTheme(
                backgroundTop = 0x3C2B08,
                backgroundBottom = 0x8F6507,
                card = 0x140E04,
                cardOpacity = 0.72,
                glowPrimary = 0xFDE9A6,
                glowPrimaryOpacity = 0.18,
                glowSecondary = 0xFDE9A6,
                glowSecondaryOpacity = 0.10,
                title = 0xFDE9A6,
                subtitle = 0xF0DEB0,
                chipBackground = 0xFDE9A6,
                chipBackgroundOpacity = 0.20,
                chipText = 0xFDE9A6,
                brand = 0xFDE9A6,
                footnote = 0xD9C48A,
            )
            else -> SharePosterTheme(
                backgroundTop = 0x1E180D,
                backgroundBottom = 0x141109,
                card = 0x1E180D,
                cardOpacity = 0.78,
                glowPrimary = 0xE0AE12,
                glowPrimaryOpacity = 0.14,
                glowSecondary = 0xE0AE12,
                glowSecondaryOpacity = 0.08,
                title = 0xF0C542,
                subtitle = 0xD7C89B,
                chipBackground = 0xE0AE12,
                chipBackgroundOpacity = 0.16,
                chipText = 0xF0C542,
                brand = 0xF0C542,
                footnote = 0x9F926E,
            )
        }
    }
}

private data class SharePosterTone(
    val accent: Int,
    val soft: Int,
) {
    companion object {
        fun resolve(tone: String?): SharePosterTone = when (tone) {
            "gold" -> SharePosterTone(accent = rgb(0xF59E0B), soft = rgba(0xF59E0B, 0.18))
            "emerald", "green" -> SharePosterTone(accent = rgb(0x10B981), soft = rgba(0x10B981, 0.16))
            "red" -> SharePosterTone(accent = rgb(0xEF4444), soft = rgba(0xEF4444, 0.16))
            "purple" -> SharePosterTone(accent = rgb(0x8B5CF6), soft = rgba(0x8B5CF6, 0.16))
            "orange" -> SharePosterTone(accent = rgb(0xF97316), soft = rgba(0xF97316, 0.16))
            "cyan" -> SharePosterTone(accent = rgb(0x06B6D4), soft = rgba(0x06B6D4, 0.16))
            "slate" -> SharePosterTone(accent = rgb(0x94A3B8), soft = rgba(0x94A3B8, 0.16))
            else -> SharePosterTone(accent = rgb(0x3B82F6), soft = rgba(0x3B82F6, 0.16))
        }
    }
}

private data class SharePosterBadgeStyle(
    val fill: Int,
    val gradientStart: Int?,
    val gradientEnd: Int?,
    val stroke: Int,
    val text: Int,
) {
    companion object {
        fun resolve(tier: String): SharePosterBadgeStyle = when (tier) {
            "advanced" -> SharePosterBadgeStyle(
                fill = rgb(0xD9A617),
                gradientStart = rgb(0xD9A617),
                gradientEnd = rgb(0xBB8400),
                stroke = rgba(0xBB8400, 0.60),
                text = Color.WHITE,
            )
            "premium" -> SharePosterBadgeStyle(
                fill = rgb(0x3C2B08),
                gradientStart = rgb(0x3C2B08),
                gradientEnd = rgb(0x6B4A07),
                stroke = rgb(0xC69200),
                text = rgb(0xF0C542),
            )
            else -> SharePosterBadgeStyle(
                fill = rgba(0xE0AE12, 0.22),
                gradientStart = null,
                gradientEnd = null,
                stroke = rgb(0xE0AE12),
                text = rgb(0xF0C542),
            )
        }
    }
}

/**
 * 战绩海报离屏高清渲染器（逻辑画布 750 × `payload.height`，支持标准模板 + 3 档 VIP 会员模板），
 * 1:1 复刻 `uniapp/utils/posterGenerator.js` 的 `drawMatchPoster` 与 iOS `ShareResultPoster.swift`。
 */
object ShareResultPosterRenderer {
    const val WIDTH: Int = ShareResultRules.CANVAS_WIDTH
    private const val CARD_LEFT: Float = 60f
    private const val CARD_WIDTH: Float = 305f
    private const val CARD_HEIGHT: Float = 146f
    private const val CARD_GAP: Float = 20f
    private const val AVATAR_CENTER_Y: Float = 322f
    private const val FRAME_RATIO: Float = 156f / 96f

    fun renderBitmap(
        payload: SharePosterPayload,
        qrBitmap: Bitmap?,
        assets: SharePosterAssets = SharePosterAssets.EMPTY,
        scale: Float = 1f,
    ): Bitmap {
        val logicalHeight = payload.height
        val safeScale = scale.coerceAtLeast(0.5f)
        val pixelWidth = (WIDTH * safeScale).roundToInt().coerceAtLeast(1)
        val pixelHeight = (logicalHeight * safeScale).roundToInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(pixelWidth, pixelHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (safeScale != 1f) {
            canvas.scale(safeScale, safeScale)
        }

        val theme = if (payload.isMember) SharePosterTheme.resolve(payload.myIdentity.tier) else null
        val dy = payload.headerExtra

        // 1. 对角渐变背景
        val bgTop = if (theme != null) rgb(theme.backgroundTop) else rgb(0x0F172A)
        val bgBottom = if (theme != null) rgb(theme.backgroundBottom) else rgb(0x111827)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                WIDTH.toFloat(),
                logicalHeight,
                bgTop,
                bgBottom,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), logicalHeight, bgPaint)

        // 2. 右上与左中柔光圆
        val glowPrimaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (theme != null) {
                rgba(theme.glowPrimary, theme.glowPrimaryOpacity)
            } else {
                rgba(0x3B82F6, 0.12)
            }
        }
        canvas.drawCircle(640f, 110f, 180f, glowPrimaryPaint)

        val glowSecondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (theme != null) {
                rgba(theme.glowSecondary, theme.glowSecondaryOpacity)
            } else {
                rgba(0x10B981, 0.10)
            }
        }
        canvas.drawCircle(80f, 220f, 140f, glowSecondaryPaint)

        // 3. 顶部标题与球种副标题
        drawBaselineCenteredText(
            canvas = canvas,
            text = ShareResultRules.HEADER_TITLE,
            centerX = 375f,
            baseline = 84f,
            textSize = 30f,
            color = if (theme != null) rgb(theme.title) else rgb(0xCBD5E1),
        )
        drawBaselineCenteredText(
            canvas = canvas,
            text = payload.gameTypeName,
            centerX = 375f,
            baseline = 126f,
            textSize = 24f,
            color = if (theme != null) rgb(theme.subtitle) else rgb(0x94A3B8),
        )

        // 4. 主比分卡片
        val scoreCardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (theme != null) {
                rgba(theme.card, theme.cardOpacity)
            } else {
                rgba(0x0F172A, 0.72)
            }
        }
        canvas.drawRoundRect(
            RectF(40f, 170f, 710f, 470f + dy),
            32f,
            32f,
            scoreCardPaint,
        )

        // 5. 左上结果胶囊
        val resultBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = rgba(0xFFFFFF, 0.08)
        }
        canvas.drawRoundRect(RectF(60f, 194f, 192f, 242f), 24f, 24f, resultBgPaint)
        drawCenteredBoxText(
            canvas = canvas,
            text = payload.resultText,
            centerX = 126f,
            centerY = 218f,
            textSize = 24f,
            color = resultColor(payload.resultText),
        )

        // 6. 右上排位变化 / 练习赛胶囊
        val chipTextColor = if (theme != null) rgb(theme.chipText) else rgb(0x93C5FD)
        val chipTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f
            color = chipTextColor
            textAlign = Paint.Align.CENTER
        }
        val chipWidth = max(112f, chipTextPaint.measureText(payload.rankChangeLabel) + 32f)
        val chipRight = 670f
        val chipLeft = chipRight - chipWidth
        val chipBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (theme != null) {
                rgba(theme.chipBackground, theme.chipBackgroundOpacity)
            } else {
                rgba(0x3B82F6, 0.14)
            }
        }
        canvas.drawRoundRect(RectF(chipLeft, 194f, chipRight, 242f), 24f, 24f, chipBgPaint)
        drawVerticallyCenteredText(
            canvas = canvas,
            text = payload.rankChangeLabel,
            centerX = (chipLeft + chipRight) / 2f,
            centerY = 218f,
            paint = chipTextPaint,
        )

        // 7. 会员头部头像行或标准模板对手 VIP 徽章
        if (payload.isMember) {
            drawAvatar(
                canvas = canvas,
                bitmap = assets.myAvatar,
                name = payload.myName,
                centerX = 156f,
                centerY = AVATAR_CENTER_Y,
                radius = ShareResultRules.MEMBER_AVATAR_RADIUS,
            )
            if (assets.frame != null) {
                val frameSize = (ShareResultRules.MEMBER_AVATAR_RADIUS * 2f * FRAME_RATIO).roundToInt().toFloat()
                drawFitBitmap(
                    canvas = canvas,
                    bitmap = assets.frame,
                    dst = RectF(
                        156f - frameSize / 2f,
                        AVATAR_CENTER_Y - frameSize / 2f,
                        156f + frameSize / 2f,
                        AVATAR_CENTER_Y + frameSize / 2f,
                    ),
                )
            }
            drawVipBadge(
                canvas = canvas,
                badge = SharePosterBadge(
                    text = payload.myIdentity.badgeText,
                    tier = payload.myIdentity.tier,
                ),
                centerX = 156f,
                centerY = 372f,
                scale = 1f,
            )
            drawAvatar(
                canvas = canvas,
                bitmap = assets.opponentAvatar,
                name = payload.opponentName,
                centerX = 594f,
                centerY = AVATAR_CENTER_Y,
                radius = ShareResultRules.MEMBER_AVATAR_RADIUS,
            )
            if (payload.opponentBadge != null) {
                drawVipBadge(
                    canvas = canvas,
                    badge = payload.opponentBadge,
                    centerX = 594f,
                    centerY = 372f,
                    scale = 1f,
                )
            }
        } else if (payload.opponentBadge != null) {
            drawVipBadge(
                canvas = canvas,
                badge = payload.opponentBadge,
                centerX = 594f,
                centerY = 264f,
                scale = 0.85f,
            )
        }

        // 8. 双方姓名
        drawBaselineCenteredText(
            canvas = canvas,
            text = payload.myName,
            centerX = 156f,
            baseline = 306f + dy,
            textSize = 28f,
            color = rgb(0xF8FAFC),
        )
        drawBaselineCenteredText(
            canvas = canvas,
            text = payload.opponentName,
            centerX = 594f,
            baseline = 306f + dy,
            textSize = 28f,
            color = rgb(0xF8FAFC),
        )

        // 9. 大比分行
        drawBaselineCenteredText(
            canvas = canvas,
            text = ShareResultRules.scoreText(payload.myScore),
            centerX = 172f,
            baseline = 392f + dy,
            textSize = 86f,
            color = rgb(0xF8FAFC),
        )
        drawBaselineCenteredText(
            canvas = canvas,
            text = ":",
            centerX = 375f,
            baseline = 382f + dy,
            textSize = 42f,
            color = rgb(0x64748B),
        )
        drawBaselineCenteredText(
            canvas = canvas,
            text = ShareResultRules.scoreText(payload.opponentScore),
            centerX = 578f,
            baseline = 392f + dy,
            textSize = 86f,
            color = rgb(0xF8FAFC),
        )

        // 10. 得分标签与卡片底部分割线
        val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f
            color = rgb(0x94A3B8)
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(ShareResultRules.MY_SCORE_LABEL, 100f, 438f + dy, captionPaint)
        canvas.drawText(ShareResultRules.OPPONENT_SCORE_LABEL, 514f, 438f + dy, captionPaint)

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = rgba(0xFFFFFF, 0.08)
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }
        canvas.drawLine(70f, 452f + dy, 680f, 452f + dy, dividerPaint)

        // 11. 对局时间与口径说明
        val metaLeftPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f
            color = rgb(0xCBD5E1)
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(
            ShareResultRules.matchTimeText(payload.matchTime),
            80f,
            510f + dy,
            metaLeftPaint,
        )
        val metaRightPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f
            color = rgb(0xCBD5E1)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(
            ShareResultRules.SUMMARY_NOTE,
            670f,
            510f + dy,
            metaRightPaint,
        )

        // 12. 本场亮点
        drawSectionHeader(
            canvas = canvas,
            title = ShareResultRules.HIGHLIGHTS_TITLE,
            subtitle = ShareResultRules.highlightsSubtitle(payload.gameTypeName),
            baselineY = 572f + dy,
        )
        if (payload.highlights.isEmpty()) {
            val emptyBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = rgba(0xFFFFFF, 0.05)
            }
            canvas.drawRoundRect(
                RectF(60f, 628f + dy, 690f, 628f + dy + CARD_HEIGHT),
                24f,
                24f,
                emptyBgPaint,
            )
            drawBaselineCenteredText(
                canvas = canvas,
                text = ShareResultRules.EMPTY_HIGHLIGHTS,
                centerX = 375f,
                baseline = 710f + dy,
                textSize = 24f,
                color = rgb(0x94A3B8),
            )
        } else {
            payload.highlights.forEachIndexed { index, card ->
                val col = index % 2
                val row = index / 2
                val left = CARD_LEFT + col * (CARD_WIDTH + CARD_GAP)
                val top = 628f + dy + row * 170f
                drawSummaryCard(canvas = canvas, card = card, left = left, top = top)
            }
        }

        // 13. 本场数据
        drawSectionHeader(
            canvas = canvas,
            title = ShareResultRules.STATS_TITLE,
            subtitle = ShareResultRules.STATS_SUBTITLE,
            baselineY = payload.statsTop,
        )
        payload.stats.forEachIndexed { index, card ->
            val col = index % 2
            val row = index / 2
            val left = CARD_LEFT + col * (CARD_WIDTH + CARD_GAP)
            val top = payload.statsTop + 56f + row * 170f
            drawSummaryCard(canvas = canvas, card = card, left = left, top = top)
        }

        // 14. 底部二维码区
        if (qrBitmap != null) {
            val qrBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            val qrTop = logicalHeight - 216f
            canvas.drawRect(60f, qrTop, 180f, qrTop + 120f, qrBgPaint)

            val qrDrawPaint = Paint().apply {
                isFilterBitmap = false
                isDither = false
            }
            canvas.drawBitmap(
                qrBitmap,
                Rect(0, 0, qrBitmap.width, qrBitmap.height),
                RectF(66f, qrTop + 6f, 174f, qrTop + 114f),
                qrDrawPaint,
            )

            val qrCaptionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 22f
                color = rgb(0xCBD5E1)
                textAlign = Paint.Align.LEFT
            }
            canvas.drawText(payload.qrCaption, 204f, logicalHeight - 176f, qrCaptionPaint)

            val qrHintPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 18f
                color = rgb(0x64748B)
                textAlign = Paint.Align.LEFT
            }
            canvas.drawText(ShareResultRules.QR_HINT, 204f, logicalHeight - 140f, qrHintPaint)
        }

        // 15. 底部品牌与免责说明
        drawBaselineCenteredText(
            canvas = canvas,
            text = ShareResultRules.BRAND,
            centerX = 375f,
            baseline = logicalHeight - 92f,
            textSize = 30f,
            color = if (theme != null) rgb(theme.brand) else rgb(0x60A5FA),
        )
        drawBaselineCenteredText(
            canvas = canvas,
            text = ShareResultRules.FOOTNOTE,
            centerX = 375f,
            baseline = logicalHeight - 54f,
            textSize = 20f,
            color = if (theme != null) rgb(theme.footnote) else rgb(0x64748B),
        )

        return bitmap
    }

    private fun resultColor(resultText: String): Int = when (resultText) {
        "胜利" -> rgb(0x22C55E)
        "失利" -> rgb(0xF97316)
        else -> rgb(0xCBD5E1)
    }

    private fun drawSectionHeader(
        canvas: Canvas,
        title: String,
        subtitle: String,
        baselineY: Float,
    ) {
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 30f
            color = rgb(0xF8FAFC)
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(title, 60f, baselineY, titlePaint)

        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f
            color = rgb(0x94A3B8)
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(subtitle, 60f, baselineY + 34f, subtitlePaint)
    }

    private fun drawSummaryCard(
        canvas: Canvas,
        card: SharePosterCard,
        left: Float,
        top: Float,
    ) {
        val tone = SharePosterTone.resolve(card.tone)
        val rect = RectF(left, top, left + CARD_WIDTH, top + CARD_HEIGHT)
        val clipPath = Path().apply {
            addRoundRect(rect, 24f, 24f, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(clipPath)

        val softPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone.soft }
        canvas.drawRect(rect, softPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone.accent }
        canvas.drawRect(left, top, left + 10f, top + CARD_HEIGHT, accentPaint)

        val maxTextWidth = 257f
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f
            color = rgb(0x94A3B8)
        }
        val labelText = TextUtils.ellipsize(card.label, labelPaint, maxTextWidth, TextUtils.TruncateAt.END).toString()
        canvas.drawText(labelText, left + 28f, top + 42f, labelPaint)

        val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 34f
            color = rgb(0xF8FAFC)
        }
        val valueText = TextUtils.ellipsize(card.value, valuePaint, maxTextWidth, TextUtils.TruncateAt.END).toString()
        canvas.drawText(valueText, left + 28f, top + 94f, valuePaint)

        val desc = card.desc
        if (!desc.isNullOrEmpty()) {
            val descPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 18f
                color = rgb(0xCBD5E1)
            }
            val descText = TextUtils.ellipsize(desc, descPaint, maxTextWidth, TextUtils.TruncateAt.END).toString()
            canvas.drawText(descText, left + 28f, top + 132f, descPaint)
        }

        canvas.restore()
    }

    private fun drawAvatar(
        canvas: Canvas,
        bitmap: Bitmap?,
        name: String,
        centerX: Float,
        centerY: Float,
        radius: Float,
    ) {
        val clipPath = Path().apply {
            addCircle(centerX, centerY, radius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)
        if (bitmap != null) {
            val srcSize = min(bitmap.width, bitmap.height)
            val srcLeft = (bitmap.width - srcSize) / 2
            val srcTop = (bitmap.height - srcSize) / 2
            val src = Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize)
            val dst = RectF(centerX - radius, centerY - radius, centerX + radius, centerY + radius)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bitmap, src, dst, paint)
        } else {
            val fallbackBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = rgba(0xFFFFFF, 0.14)
            }
            canvas.drawCircle(centerX, centerY, radius, fallbackBg)

            val initial = firstCharacter(name)
            drawCenteredBoxText(
                canvas = canvas,
                text = initial,
                centerX = centerX,
                centerY = centerY,
                textSize = 44f,
                color = rgb(0xF8FAFC),
            )
        }
        canvas.restore()
    }

    private fun drawFitBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        dst: RectF,
    ) {
        if (bitmap.width <= 0 || bitmap.height <= 0) return
        val scale = min(dst.width() / bitmap.width.toFloat(), dst.height() / bitmap.height.toFloat())
        val drawW = bitmap.width * scale
        val drawH = bitmap.height * scale
        val left = dst.centerX() - drawW / 2f
        val top = dst.centerY() - drawH / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(
            bitmap,
            Rect(0, 0, bitmap.width, bitmap.height),
            RectF(left, top, left + drawW, top + drawH),
            paint,
        )
    }

    private fun drawVipBadge(
        canvas: Canvas,
        badge: SharePosterBadge,
        centerX: Float,
        centerY: Float,
        scale: Float,
    ) {
        val badgeStyle = SharePosterBadgeStyle.resolve(badge.tier)
        val width = (88f * scale).roundToInt().toFloat()
        val height = (34f * scale).roundToInt().toFloat()
        val rect = RectF(
            centerX - width / 2f,
            centerY - height / 2f,
            centerX + width / 2f,
            centerY + height / 2f,
        )
        val radius = height / 2f

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            if (badgeStyle.gradientStart != null && badgeStyle.gradientEnd != null) {
                shader = LinearGradient(
                    rect.left,
                    rect.top,
                    rect.right,
                    rect.bottom,
                    badgeStyle.gradientStart,
                    badgeStyle.gradientEnd,
                    Shader.TileMode.CLAMP,
                )
            } else {
                color = badgeStyle.fill
            }
        }
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = badgeStyle.stroke
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = (22f * scale).roundToInt().toFloat()
            color = badgeStyle.text
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        drawVerticallyCenteredText(
            canvas = canvas,
            text = badge.text,
            centerX = centerX,
            centerY = centerY,
            paint = textPaint,
        )
    }

    private fun drawBaselineCenteredText(
        canvas: Canvas,
        text: String,
        centerX: Float,
        baseline: Float,
        textSize: Float,
        color: Int,
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            this.color = color
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(text, centerX, baseline, paint)
    }

    private fun drawCenteredBoxText(
        canvas: Canvas,
        text: String,
        centerX: Float,
        centerY: Float,
        textSize: Float,
        color: Int,
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            this.color = color
            textAlign = Paint.Align.CENTER
        }
        drawVerticallyCenteredText(canvas = canvas, text = text, centerX = centerX, centerY = centerY, paint = paint)
    }

    private fun drawVerticallyCenteredText(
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

    private fun firstCharacter(text: String): String {
        if (text.isEmpty()) return ""
        val endOffset = text.offsetByCodePoints(0, 1)
        return text.substring(0, endOffset)
    }
}

/** 战绩海报预览组件：按海报真实比例展示高清离屏位图。 */
@Composable
fun ShareResultPosterPreview(
    bitmap: Bitmap,
    modifier: Modifier = Modifier,
) {
    val ratio = if (bitmap.width > 0 && bitmap.height > 0) {
        bitmap.width.toFloat() / bitmap.height.toFloat()
    } else {
        ShareResultPosterRenderer.WIDTH.toFloat() / 1320f
    }
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "战绩海报",
        contentScale = ContentScale.Fit,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .shadow(elevation = 8.dp, shape = RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp)),
    )
}

private fun rgb(hex: Int): Int = (0xFF shl 24) or (hex and 0x00FFFFFF)

private fun rgba(hex: Int, alpha: Double): Int {
    val a = (alpha.coerceIn(0.0, 1.0) * 255.0).roundToInt()
    return (a shl 24) or (hex and 0x00FFFFFF)
}
