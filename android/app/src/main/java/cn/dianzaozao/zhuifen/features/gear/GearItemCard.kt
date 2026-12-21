package cn.dianzaozao.zhuifen.features.gear

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

/**
 * 装备卡片：图、名称、副标题、主力标签，以及球杆当前的皮头与巧克。
 * 对应 iOS `GearItemCard.swift`。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GearItemCard(
    item: GearItemInfo,
    badges: List<String> = emptyList(),
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val retired = item.status == GearItemStatus.RETIRED.rawValue
    val subtitle = GearDisplayRules.itemSubtitle(item)
    val partsLine = buildList {
        item.tipProduct?.let { add("皮头 ${GearDisplayRules.productTitle(it)}") }
        item.chalkProduct?.let { add("巧克 ${GearDisplayRules.productTitle(it)}") }
    }.joinToString(" · ")
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (retired) 0.72f else 1f)
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {},
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp),
        ) {
            GearImageView(
                source = GearImageSource.fromItem(item),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp),
            )
            if (retired) {
                Text(
                    text = "已退役",
                    fontSize = 10.sp,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(palette.card)
                        .border(1.dp, palette.border, CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = GearDisplayRules.itemTitle(item),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = palette.textMuted,
                )
            }
            if (badges.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 5.dp),
                ) {
                    badges.forEach { badge ->
                        Text(
                            text = badge,
                            fontSize = 10.sp,
                            color = palette.brandStrong,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.brandTint)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (partsLine.isNotEmpty()) {
                Text(
                    text = partsLine,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
        }
    }
}
