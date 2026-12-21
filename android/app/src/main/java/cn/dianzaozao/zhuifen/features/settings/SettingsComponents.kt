package cn.dianzaozao.zhuifen.features.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

/**
 * 设置类页面共用的顶部导航栏，与 Phase 0 占位页与全应用子页风格统一。
 */
@Composable
fun SettingsTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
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
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
    }
}

/**
 * 设置类页面图标徽章（32dp 圆角方形底 + 图标），对应 iOS `SettingsIconBadge`。
 */
@Composable
fun SettingsIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = AppTheme.primary,
    background: Color? = null,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(background ?: palette.brandTint)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * 设置类页面标签行（图标 + 标题 + 可选副标题），对应 iOS `SettingsLabel`。
 */
@Composable
fun SettingsLabel(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tint: Color = AppTheme.primary,
    badgeBackground: Color? = null,
    titleColor: Color? = null,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconBadge(
            icon = icon,
            tint = tint,
            background = badgeBackground,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                color = titleColor ?: palette.textPrimary,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

/**
 * 右侧指示箭头，对应 iOS `SettingsChevron`。
 */
@Composable
fun SettingsChevron(
    modifier: Modifier = Modifier,
    color: Color? = null,
) {
    val palette = LocalAppPalette.current
    Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = color ?: palette.textMuted,
        modifier = modifier
            .size(18.dp)
            .clearAndSetSemantics {},
    )
}

/**
 * 仅展示开关状态的视觉组件（44dp × 26dp），点击交互由整行处理，对应 iOS `SettingsSwitch`。
 */
@Composable
fun SettingsSwitch(
    isOn: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalAppPalette.current
    val knobOffsetX by animateDpAsState(
        targetValue = if (isOn) 18.dp else 0.dp,
        animationSpec = tween(durationMillis = 200),
        label = "settings_switch_offset",
    )

    Box(
        modifier = modifier
            .size(width = 44.dp, height = 26.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .clip(CircleShape)
            .background(if (isOn) AppTheme.primary else palette.border)
            .padding(2.dp)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = knobOffsetX)
                .size(22.dp)
                .shadow(elevation = 2.dp, shape = CircleShape)
                .background(Color.White, CircleShape),
        )
    }
}

/**
 * 卡片内部分割线（左侧缩进 58dp 对齐标题），对应 iOS `SettingsDivider`。
 */
@Composable
fun SettingsDivider(
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    HorizontalDivider(
        modifier = modifier.padding(start = 58.dp),
        thickness = 1.dp,
        color = palette.border,
    )
}
