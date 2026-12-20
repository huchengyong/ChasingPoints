package cn.dianzaozao.zhuifen.features.vitalitychase

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import java.time.Instant

/**
 * 战报/详情内嵌的活力与追分值核验卡片判断规则，1:1 复刻 `MatchVitalityChaseCardView.swift`。
 */
object MatchVitalityChaseCardRules {
    fun shouldShow(
        viewerRole: String?,
        vitalityChange: Int?,
        vitalityReason: String?,
        chasePoints: MatchChasePointsInfo?,
    ): Boolean = viewerRole != "referee" &&
        (chasePoints != null || !vitalityReason.isNullOrEmpty() || (vitalityChange ?: 0) != 0)

    fun unearnedReasonLabel(chasePoints: MatchChasePointsInfo): String {
        if (chasePoints.points > 0 || (chasePoints.status.isNotEmpty() && chasePoints.status != "none")) {
            return ""
        }
        return VitalityChaseRules.chaseReasonLabel(chasePoints.reasonCode)
    }

    fun allowsVoucherUpload(
        chasePoints: MatchChasePointsInfo,
        isSpectating: Boolean,
        now: Instant = Instant.now(),
    ): Boolean = !isSpectating && VitalityChaseRules.canUploadVoucher(
        status = chasePoints.status,
        deadlineIso = chasePoints.uploadDeadlineAt,
        now = now,
    )
}

/**
 * 活力值变化与追分值核验卡片，供对局详情与战报页复用，对应 `MatchVitalityChaseCardView.swift`。
 */
@Composable
fun MatchVitalityChaseCard(
    vitalityChange: Int?,
    vitalityReason: String?,
    chasePoints: MatchChasePointsInfo?,
    onUploadVoucher: () -> Unit,
    onOpenVitalityRules: () -> Unit,
    modifier: Modifier = Modifier,
    isSpectating: Boolean = false,
    contentPadding: Dp = 20.dp,
    showsBorder: Boolean = false,
) {
    val palette = LocalAppPalette.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.card,
        border = if (showsBorder) BorderStroke(1.dp, palette.border) else null,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "活力与追分值",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onOpenVitalityRules)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "规则说明",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.subtle)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "活力变化",
                        fontSize = 11.sp,
                        color = palette.textSecondary,
                    )
                    val vChange = vitalityChange ?: 0
                    val vColor = when {
                        vChange < 0 -> AppTheme.warning
                        vChange > 0 -> palette.success
                        else -> palette.textPrimary
                    }
                    Text(
                        text = VitalityChaseRules.vitalityReasonLabel(vitalityReason, change = vChange),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = vColor,
                    )
                }

                if (chasePoints != null) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.subtle)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "追分值状态",
                            fontSize = 11.sp,
                            color = palette.textSecondary,
                        )
                        val statusLabel = VitalityChaseRules.chaseStatusLabel(chasePoints.status)
                        val statusColor = when (chasePoints.status) {
                            "approved" -> palette.success
                            "pending_voucher", "rejected" -> AppTheme.warning
                            else -> palette.textPrimary
                        }
                        Text(
                            text = if (chasePoints.points > 0) {
                                "+${chasePoints.points.toString()} ($statusLabel)"
                            } else {
                                statusLabel
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                        )
                    }
                }
            }

            if (chasePoints != null) {
                val before = chasePoints.chaseLineBefore
                val after = chasePoints.chaseLineAfter
                if (before != null && after != null && (before > 0 || after > 0)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "追分线变化",
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${before.toString()} → ${after.toString()}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                    }
                }

                val reasonText = MatchVitalityChaseCardRules.unearnedReasonLabel(chasePoints)
                if (reasonText.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "未获得原因",
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = reasonText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                    }
                }

                val canUpload = MatchVitalityChaseCardRules.allowsVoucherUpload(
                    chasePoints = chasePoints,
                    isSpectating = isSpectating,
                )
                if (canUpload) {
                    val countdown = VitalityChaseRules.formatVoucherCountdown(chasePoints.uploadDeadlineAt)
                    if (countdown.isNotEmpty()) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "核验倒计时",
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = countdown,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppTheme.warning,
                            )
                        }
                    }
                }

                val rejectReason = chasePoints.rejectReason
                if (!rejectReason.isNullOrEmpty()) {
                    Text(
                        text = "驳回原因：$rejectReason",
                        fontSize = 12.sp,
                        color = AppTheme.warning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AppTheme.warning.copy(alpha = 0.12f))
                            .padding(8.dp),
                    )
                }

                if (canUpload) {
                    AppPrimaryButton(
                        text = if (chasePoints.status == "rejected") "重新提交开台凭证" else "上传开台凭证激活追分值",
                        onClick = onUploadVoucher,
                    )
                }
            }
        }
    }
}
