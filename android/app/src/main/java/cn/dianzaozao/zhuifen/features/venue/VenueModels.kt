package cn.dianzaozao.zhuifen.features.venue

import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** 球馆公开信息，字段与 `backend/chasing_points.api` 的 `VenueInfo` 及 iOS `VenueModels.swift` 对齐。 */
@Serializable
data class VenueInfo(
    val id: Long = 0L,
    val name: String = "",
    val address: String = "",
    val city: String = "",
    val district: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val phone: String = "",
    val images: List<String> = emptyList(),
    val businessHours: String = "",
    val tableCount: Int = 0,
    val priceRange: String = "",
    val description: String = "",
    /** 列表与附近接口按距离排序时返回；为 `omitempty`，可能缺省。 */
    val distance: Double? = null,
    val checkinCount: Int = 0,
    val status: Int = 0,
)

@Serializable
data class VenueRecentCheckin(
    val userId: Long = 0L,
    val nickname: String = "",
    val avatar: String = "",
    val vipLevel: Int? = null,
    val checkedInAt: String = "",
) {
    val id: Long
        get() = userId
}

data class VenueDetailPayload(
    val venue: VenueInfo,
    val hasCheckedIn: Boolean,
    val recentCheckins: List<VenueRecentCheckin>,
)

/** 省 / 市 / 区选项，`areaId` 为 0 表示占位项。 */
@Serializable
data class VenueAreaOption(
    val areaId: Long = 0L,
    val parentId: Long = 0L,
    val name: String = "",
) {
    val id: Long
        get() = areaId

    companion object {
        fun placeholder(name: String): VenueAreaOption =
            VenueAreaOption(areaId = 0L, parentId = 0L, name = name)
    }
}

data class VenuePage(
    val items: List<VenueInfo>,
    val total: Int,
)

data class VenueCreateResult(
    val venueId: Long,
    val message: String,
)

@Serializable
data class VenueReverseRegion(
    val province: String = "",
    val city: String = "",
    val district: String = "",
)

object VenueDistance {
    /** 与小程序 `formatDistance` 及 iOS 一致：不足 1 公里取整米数，否则保留一位小数。 */
    fun format(meters: Double): String {
        if (!meters.isFinite()) return ""
        if (meters < 1000.0) {
            return "${meters.roundToInt()}m"
        }
        return String.format(Locale.US, "%.1fkm", meters / 1000.0)
    }

    /** 小程序以真值判断是否展示距离，0 表示没有距离信息。 */
    fun isVisible(meters: Double?): Boolean =
        meters != null && meters.isFinite() && meters > 0.0
}
