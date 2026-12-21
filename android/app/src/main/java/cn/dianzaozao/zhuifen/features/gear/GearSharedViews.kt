package cn.dianzaozao.zhuifen.features.gear

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

@Composable
internal fun GearTopBar(
    title: String,
    onBack: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = palette.textPrimary,
                )
            }
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
    }
}

/** 装备图：优先目录图，加载失败回退按类别的默认图，离线或加载中保持柔和占位。 */
@Composable
fun GearImageView(
    source: GearImageSource,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val urls = GearDisplayRules.image(source)
    val categoryBadge = GearCategory.fromRawValue(source.category)?.label ?: "装备"

    Box(
        modifier = modifier.background(palette.subtle),
        contentAlignment = Alignment.Center,
    ) {
        val fallbackPlaceholder: @Composable () -> Unit = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Category,
                    contentDescription = null,
                    tint = palette.textMuted.copy(alpha = 0.55f),
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = categoryBadge,
                    fontSize = 10.sp,
                    color = palette.textMuted.copy(alpha = 0.75f),
                    maxLines = 1,
                )
            }
        }

        if (urls.src != null) {
            RemoteImage(
                url = urls.src,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                placeholder = {
                    if (urls.fallback != null && urls.fallback != urls.src) {
                        RemoteImage(
                            url = urls.fallback,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                            placeholder = fallbackPlaceholder,
                        )
                    } else {
                        fallbackPlaceholder()
                    }
                },
            )
        } else if (urls.fallback != null) {
            RemoteImage(
                url = urls.fallback,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                placeholder = fallbackPlaceholder,
            )
        } else {
            fallbackPlaceholder()
        }
    }
}

/** 选中态使用 `AppTheme.primary` + `AppTheme.onPrimary` 保证 DESIGN.md AA 对比度（≥ 4.5:1）。 */
@Composable
fun GearChip(
    title: String,
    isActive: Boolean = false,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val bgColor = if (isActive) AppTheme.primary else palette.subtle
    val borderColor = if (isActive) AppTheme.primary else palette.border
    val textColor = if (isActive) AppTheme.onPrimary else palette.textSecondary

    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
        color = textColor,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(bgColor)
            .border(1.dp, borderColor, CircleShape)
            .then(
                if (onClick != null) {
                    Modifier
                        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                        .semantics { selected = isActive }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

@Composable
fun GearCardHead(
    title: String,
    caption: String? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
            modifier = Modifier.alignByBaseline(),
        )
        Spacer(modifier = Modifier.weight(1f))
        if (!caption.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = caption,
                fontSize = 11.sp,
                color = palette.textMuted,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

/** 有数据时刷新失败：保留内容，顶部提示并允许重试。 */
@Composable
fun GearRefreshBanner(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(AppTheme.danger.copy(alpha = 0.1f))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            fontSize = 12.sp,
            color = palette.danger,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "重试",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.danger,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onRetry)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun GearNoticeCard(
    title: String? = null,
    text: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.subtle)
            .border(1.dp, palette.border, shape)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
        }
        Text(
            text = text,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = palette.textSecondary,
        )
    }
}
