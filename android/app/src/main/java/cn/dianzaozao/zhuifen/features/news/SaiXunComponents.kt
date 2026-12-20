package cn.dianzaozao.zhuifen.features.news

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.R
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

/** 赛讯列表与详情共用的状态徽标，1:1 对齐 iOS `SaiXunComponents.swift`。 */
@Composable
fun SaiXunStatusBadge(
    tone: SaiXunStatusTone,
    label: String,
    showDot: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val (foreground, background) = badgeColors(tone, palette)

    Row(
        modifier = modifier
            .height(20.dp)
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showDot) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(foreground),
            )
        }
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun badgeColors(tone: SaiXunStatusTone, palette: AppPalette): Pair<Color, Color> {
    val tint = if (palette.isDark) 0.16f else 0.12f
    return when (tone) {
        SaiXunStatusTone.LIVE -> palette.success to palette.success.copy(alpha = tint)
        SaiXunStatusTone.UPCOMING -> palette.info to palette.info.copy(alpha = tint)
        SaiXunStatusTone.ENDED -> palette.textMuted to palette.subtle
        SaiXunStatusTone.CANCELED -> palette.danger to palette.danger.copy(alpha = tint)
    }
}

/** 国旗：英格兰 / 苏格兰 / 威尔士 / 北爱尔兰用本地 drawable，其余用 emoji。 */
@Composable
fun SaiXunFlagView(
    flag: SaiXunFlag,
    modifier: Modifier = Modifier,
) {
    when (flag.type) {
        SaiXunFlag.Kind.IMAGE -> {
            val resId = flagDrawableRes(flag.value)
            if (resId != null) {
                Image(
                    painter = painterResource(id = resId),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = modifier.size(width = 16.dp, height = 11.dp),
                )
            }
        }

        SaiXunFlag.Kind.EMOJI -> {
            Text(
                text = flag.value,
                fontSize = 13.sp,
                modifier = modifier,
            )
        }

        SaiXunFlag.Kind.NONE -> Unit
    }
}

@DrawableRes
internal fun flagDrawableRes(path: String): Int? = when (path) {
    "/static/flags/eng.png" -> R.drawable.flag_eng
    "/static/flags/sco.png" -> R.drawable.flag_sco
    "/static/flags/wls.png" -> R.drawable.flag_wls
    "/static/flags/nir.png" -> R.drawable.flag_nir
    else -> null
}

/** 球员头像：远程头像；官方球员缺头像时用 WST 剪影占位；其他用默认球头像。 */
@Composable
fun SaiXunPlayerAvatar(
    source: SaiXunImageSource,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(palette.subtle)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.TopCenter,
    ) {
        when (source) {
            is SaiXunImageSource.Remote -> {
                RemoteImage(
                    url = source.url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            SaiXunImageSource.OfficialPlayerPlaceholder -> {
                Image(
                    painter = painterResource(id = R.drawable.wst_player_placeholder),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            SaiXunImageSource.DefaultAvatar -> {
                Image(
                    painter = painterResource(id = R.drawable.default_avatar_01),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
