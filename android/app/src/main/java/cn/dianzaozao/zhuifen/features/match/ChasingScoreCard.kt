package cn.dianzaozao.zhuifen.features.match

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.features.match.rules.ChasingScoreEventView
import cn.dianzaozao.zhuifen.features.match.rules.ChasingScoreRow
import cn.dianzaozao.zhuifen.features.match.rules.ChasingScoreView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

/**
 * 九球追分双方对照表与得分明细，1:1 复刻 iOS `ChasingScoreCard.swift`；`view` 已按查看者视角换边。
 */
@Composable
fun ChasingScoreCard(
    view: ChasingScoreView,
    modifier: Modifier = Modifier,
    showEvents: Boolean = true,
) {
    val palette = LocalAppPalette.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "得分构成",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = view.leftLabel,
                fontSize = 11.sp,
                color = palette.textMuted,
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "项目",
                fontSize = 11.sp,
                color = palette.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = view.rightLabel,
                fontSize = 11.sp,
                color = palette.textMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            view.rows.forEach { row ->
                ChasingScoreTableRow(
                    row = row,
                    leftLabel = view.leftLabel,
                    rightLabel = view.rightLabel,
                )
            }
        }

        if (view.notice.isNotEmpty()) {
            Text(
                text = view.notice,
                fontSize = 11.sp,
                color = palette.textSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.brandTint)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }

        if (showEvents) {
            Text(
                text = "得分明细",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                modifier = Modifier.padding(top = 4.dp),
            )

            if (view.events.isEmpty()) {
                if (view.available) {
                    Text(
                        text = "暂无记分",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    view.events.forEach { event ->
                        ChasingScoreEventRow(event = event)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChasingScoreTableRow(
    row: ChasingScoreRow,
    leftLabel: String,
    rightLabel: String,
) {
    val palette = LocalAppPalette.current
    val isTotal = row.key == "score"
    val valueStyle = TextStyle(fontFeatureSettings = "tnum")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (isTotal) palette.brandTint else Color.Transparent)
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .clearAndSetSemantics {
                contentDescription = "${row.label}：$leftLabel ${row.left}，$rightLabel ${row.right}"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.left,
            fontSize = if (isTotal) 18.sp else 15.sp,
            fontWeight = if (isTotal) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (isTotal) palette.brandStrong else palette.textPrimary,
            style = valueStyle,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = row.label,
            fontSize = 12.sp,
            fontWeight = if (isTotal) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isTotal) palette.textPrimary else palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = row.right,
            fontSize = if (isTotal) 18.sp else 15.sp,
            fontWeight = if (isTotal) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (isTotal) palette.brandStrong else palette.textPrimary,
            style = valueStyle,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ChasingScoreEventRow(
    event: ChasingScoreEventView,
) {
    val palette = LocalAppPalette.current
    val isFoul = event.kind == "foul"
    val accent = when {
        isFoul -> AppTheme.warning
        event.side == "left" -> palette.brandStrong
        else -> palette.textMuted
    }
    val pointsColor = when {
        isFoul -> AppTheme.warning
        event.side == "left" -> palette.brandStrong
        else -> palette.textSecondary
    }
    val backgroundColor = if (isFoul) AppTheme.warning.copy(alpha = 0.10f) else palette.subtle
    val tnumStyle = TextStyle(fontFeatureSettings = "tnum")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(6.dp))
            .background(backgroundColor)
            .padding(end = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .padding(vertical = 6.dp)
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(accent),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = event.desc,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Text(
                text = event.pointsText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = pointsColor,
                style = tnumStyle,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = event.scoreText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                style = tnumStyle,
            )
            if (event.timeText.isNotEmpty()) {
                Text(
                    text = event.timeText,
                    fontSize = 10.sp,
                    color = palette.textMuted,
                    style = tnumStyle,
                )
            }
        }
    }
}
