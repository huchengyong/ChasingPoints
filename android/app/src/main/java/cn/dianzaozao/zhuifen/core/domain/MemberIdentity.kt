package cn.dianzaozao.zhuifen.core.domain

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object DefaultAvatar {
    /** userId 为正整数时取 ((userId - 1) % 15) + 1 号球，否则 1 号。 */
    fun ballNumber(userId: Long): Int =
        if (userId > 0L) (((userId - 1L) % 15L).toInt() + 1) else 1

    /** 返回 Android drawable 资源名，如 `"default_avatar_07"`。 */
    fun resourceName(userId: Long): String =
        String.format(Locale.US, "default_avatar_%02d", ballNumber(userId))
}

/**
 * 会员身份的展示规则：VIP 成长等级决定标识档位，该球种的当前段位决定头像框。
 * 身份只是外观，与排位分、对局权限无关。
 */
data class MemberIdentity(
    val showBadge: Boolean,
    /** 0 表示非会员。 */
    val vipLevel: Int,
    /** "standard" / "advanced" / "premium" / ""。 */
    val tier: String,
    /** 标准 / 进阶 / 尊享 / ""。 */
    val tierLabel: String,
    /** "VIP3" / ""。 */
    val badgeText: String,
    /** 段位头像框（CDN），非会员或没有段位时为 null。 */
    val frameUrl: String?,
) {
    private data class TierSpec(
        val tier: String,
        val label: String,
        val levels: IntRange,
    )

    companion object {
        private const val MAX_VIP_LEVEL = 5

        private val TIERS = listOf(
            TierSpec(tier = "standard", label = "标准", levels = 1..2),
            TierSpec(tier = "advanced", label = "进阶", levels = 3..4),
            TierSpec(tier = "premium", label = "尊享", levels = 5..5),
        )

        private val RANK_FRAME_PATHS = mapOf(
            1 to "/static/images/avatar-frames/frame_bronze.png",
            2 to "/static/images/avatar-frames/frame_silver.png",
            3 to "/static/images/avatar-frames/frame_gold.png",
            4 to "/static/images/avatar-frames/frame_platinum.png",
            5 to "/static/images/avatar-frames/frame_diamond.png",
            6 to "/static/images/avatar-frames/frame_king.png",
        )

        fun resolve(vipLevel: Int, rankLevel: Int): MemberIdentity {
            // 接口只返回有效会员的 1–5；缺失、0、非法值都按非会员处理，超出上限按最高档。
            val level = if (vipLevel < 1) 0 else min(vipLevel, MAX_VIP_LEVEL)
            val matchedTier = TIERS.firstOrNull { level in it.levels }
                ?: return MemberIdentity(
                    showBadge = false,
                    vipLevel = 0,
                    tier = "",
                    tierLabel = "",
                    badgeText = "",
                    frameUrl = null,
                )
            return MemberIdentity(
                showBadge = true,
                vipLevel = level,
                tier = matchedTier.tier,
                tierLabel = matchedTier.label,
                badgeText = "VIP$level",
                frameUrl = CdnAsset.urlFor(RANK_FRAME_PATHS[rankLevel].orEmpty()),
            )
        }
    }
}

data class MemberAvatarMetrics(
    val avatarSize: Float,
    val boxSize: Float,
    val frameSize: Float,
    val badgeFontSize: Float,
    val badgeHeight: Float,
    val badgePaddingX: Float,
) {
    companion object {
        /** 头像框素材的翼饰横向几乎铺满整图，所以框比头像大一圈。 */
        private const val FRAME_SIZE_RATIO = 156f / 96f
        private const val FRAME_BOX_RATIO = 124f / 96f
        private const val MIN_BADGE_FONT_SIZE = 9f
        private const val MAX_BADGE_FONT_SIZE = 13f

        /**
         * `size` 为头像直径（dp）。比例与小程序/iOS 一致；标识字号下限 9、上限 13。
         *
         * - 默认：布局盒就是头像本身，框图向外溢出（用于四周有空白的位置）。
         * - reserveFrame：布局盒按头像框预留，会员与非会员占位一致（用于列表行）。
         * - fitFrame：size 是含头像框的总占位。有头像框时头像缩小到框内，框图不再向外溢出。
         */
        fun resolve(
            size: Float,
            reserveFrame: Boolean = false,
            fitFrame: Boolean = false,
            hasFrame: Boolean = false,
        ): MemberAvatarMetrics {
            val requested = max(0f, size).roundToInt().toFloat()
            val fitted = fitFrame && hasFrame
            val avatarSize = if (fitted) {
                (requested / FRAME_SIZE_RATIO).roundToInt().toFloat()
            } else {
                requested
            }
            val badgeFontSize = min(
                MAX_BADGE_FONT_SIZE,
                max(MIN_BADGE_FONT_SIZE, (avatarSize * 0.22f).roundToInt().toFloat()),
            )
            val boxSize = when {
                fitted -> requested
                reserveFrame -> (avatarSize * FRAME_BOX_RATIO).roundToInt().toFloat()
                else -> avatarSize
            }
            val frameSize = if (fitted) {
                requested
            } else {
                (avatarSize * FRAME_SIZE_RATIO).roundToInt().toFloat()
            }
            return MemberAvatarMetrics(
                avatarSize = avatarSize,
                boxSize = boxSize,
                frameSize = frameSize,
                badgeFontSize = badgeFontSize,
                badgeHeight = (badgeFontSize * 1.5f).roundToInt().toFloat(),
                badgePaddingX = (badgeFontSize * 0.45f).roundToInt().toFloat(),
            )
        }
    }
}
