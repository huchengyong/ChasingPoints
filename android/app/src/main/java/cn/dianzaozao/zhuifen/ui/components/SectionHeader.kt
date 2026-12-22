package cn.dianzaozao.zhuifen.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

/**
 * 区块标题行：标题 + 可选小字说明 + 可选右侧「更多」，对应 iOS SectionHeader.swift。
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    moreTitle: String? = null,
    onMoreClick: (() -> Unit)? = null,
) {
    val palette = LocalAppPalette.current

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            modifier = Modifier.alignByBaseline(),
        )
        if (!caption.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = caption,
                fontSize = 13.sp,
                color = palette.textSecondary,
                modifier = Modifier.alignByBaseline(),
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        if (!moreTitle.isNullOrBlank() && onMoreClick != null) {
            Text(
                text = moreTitle,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
                modifier = Modifier
                    .alignByBaseline()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onMoreClick)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}
