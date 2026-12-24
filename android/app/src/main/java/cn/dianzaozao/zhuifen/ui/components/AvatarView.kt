package cn.dianzaozao.zhuifen.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.R
import cn.dianzaozao.zhuifen.core.domain.DefaultAvatar
import cn.dianzaozao.zhuifen.core.domain.MemberAvatarMetrics
import cn.dianzaozao.zhuifen.core.domain.MemberIdentity
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

/**
 * 按 userId 取 1–15 号默认台球头像资源 ID。
 */
@DrawableRes
fun defaultAvatarDrawableRes(userId: Long): Int = when (DefaultAvatar.ballNumber(userId)) {
    1 -> R.drawable.default_avatar_01
    2 -> R.drawable.default_avatar_02
    3 -> R.drawable.default_avatar_03
    4 -> R.drawable.default_avatar_04
    5 -> R.drawable.default_avatar_05
    6 -> R.drawable.default_avatar_06
    7 -> R.drawable.default_avatar_07
    8 -> R.drawable.default_avatar_08
    9 -> R.drawable.default_avatar_09
    10 -> R.drawable.default_avatar_10
    11 -> R.drawable.default_avatar_11
    12 -> R.drawable.default_avatar_12
    13 -> R.drawable.default_avatar_13
    14 -> R.drawable.default_avatar_14
    15 -> R.drawable.default_avatar_15
    else -> R.drawable.default_avatar_01
}

/**
 * 普通头像：默认使用按 userId 映射的 1–15 号球头像兜底，有 http(s) 地址时叠加远程图片。
 */
@Composable
fun AvatarView(
    avatar: String,
    userId: Long,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = defaultAvatarDrawableRes(userId)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (normalizeRemoteImageUrl(avatar) != null) {
            RemoteImage(
                url = avatar,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * 会员身份头像：头像 + 允许溢出的段位头像框 + VIP 档位徽章（standard / advanced / premium），
 * 完整复刻 iOS `MemberAvatarView.swift`。
 *
 * `badgeBelow`：标识贴着含头像框的布局盒底边，不压住头像；用于头像较小的位置。
 */
@Composable
fun MemberAvatarView(
    avatar: String,
    userId: Long,
    modifier: Modifier = Modifier,
    vipLevel: Int = 0,
    rankLevel: Int = 0,
    size: Dp = 48.dp,
    reserveFrame: Boolean = false,
    fitFrame: Boolean = false,
    showBadge: Boolean = true,
    badgeBelow: Boolean = false,
) {
    val palette = LocalAppPalette.current
    val identity = MemberIdentity.resolve(vipLevel = vipLevel, rankLevel = rankLevel)
    val metrics = MemberAvatarMetrics.resolve(
        size = size.value,
        reserveFrame = reserveFrame,
        fitFrame = fitFrame,
        hasFrame = identity.frameUrl != null,
    )
    val shouldShowBadge = showBadge && identity.showBadge
    val badgeInset = if (badgeBelow) (metrics.boxSize - metrics.avatarSize) / 2 else 0f

    Box(
        modifier = modifier
            .size(metrics.boxSize.dp)
            .clearAndSetSemantics {
                if (shouldShowBadge) {
                    contentDescription = "VIP${identity.vipLevel} 会员"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // 内部按头像尺寸定位，头像框与底部徽章均允许溢出布局盒且不裁剪。
        Box(
            modifier = Modifier.requiredSize(metrics.avatarSize.dp),
            contentAlignment = Alignment.Center,
        ) {
            AvatarView(
                avatar = avatar,
                userId = userId,
                size = metrics.avatarSize.dp,
            )

            val frameUrl = identity.frameUrl
            if (frameUrl != null) {
                RemoteImage(
                    url = frameUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.requiredSize(metrics.frameSize.dp),
                )
            }

            if (shouldShowBadge) {
                MemberVipBadge(
                    text = identity.badgeText,
                    tier = identity.tier,
                    fontSizeSp = metrics.badgeFontSize,
                    heightDp = metrics.badgeHeight,
                    paddingXDp = metrics.badgePaddingX,
                    palette = palette,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = (metrics.badgeHeight * 0.35f + badgeInset).dp),
                )
            }
        }
    }
}

private object MemberBadgeColors {
    val standardBorder = Color(0xFFE0AE12).copy(alpha = 0.55f)
    val standardTint = Color(0xFFE0AE12).copy(alpha = 0.14f)

    val advancedText = Color.White
    val advancedBorder = Color(0xFFBB8400).copy(alpha = 0.60f)
    val advancedStart = Color(0xFFD9A617)
    val advancedEnd = Color(0xFFBB8400)

    val premiumText = Color(0xFFF0C542)
    val premiumBorder = Color(0xFFC69200)
    val premiumStart = Color(0xFF3C2B08)
    val premiumEnd = Color(0xFF6B4A07)
}

@Composable
private fun MemberVipBadge(
    text: String,
    tier: String,
    fontSizeSp: Float,
    heightDp: Float,
    paddingXDp: Float,
    palette: AppPalette,
    modifier: Modifier = Modifier,
) {
    val textColor = when (tier) {
        "advanced" -> MemberBadgeColors.advancedText
        "premium" -> MemberBadgeColors.premiumText
        else -> palette.brandStrong
    }
    val borderColor = when (tier) {
        "advanced" -> MemberBadgeColors.advancedBorder
        "premium" -> MemberBadgeColors.premiumBorder
        else -> MemberBadgeColors.standardBorder
    }

    val backgroundModifier = when (tier) {
        "advanced" -> Modifier.background(
            brush = Brush.linearGradient(
                colors = listOf(MemberBadgeColors.advancedStart, MemberBadgeColors.advancedEnd),
                start = Offset.Zero,
                end = Offset.Infinite,
            ),
            shape = CircleShape,
        )
        "premium" -> Modifier.background(
            brush = Brush.linearGradient(
                colors = listOf(MemberBadgeColors.premiumStart, MemberBadgeColors.premiumEnd),
                start = Offset.Zero,
                end = Offset.Infinite,
            ),
            shape = CircleShape,
        )
        else -> Modifier
            .background(color = palette.card, shape = CircleShape)
            .background(color = MemberBadgeColors.standardTint, shape = CircleShape)
    }

    Box(
        modifier = modifier
            .wrapContentWidth(unbounded = true)
            .height(heightDp.dp)
            .then(backgroundModifier)
            .border(width = 1.dp, color = borderColor, shape = CircleShape)
            .padding(horizontal = paddingXDp.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = fontSizeSp.sp,
            lineHeight = fontSizeSp.sp,
            fontWeight = FontWeight.ExtraBold,
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}
