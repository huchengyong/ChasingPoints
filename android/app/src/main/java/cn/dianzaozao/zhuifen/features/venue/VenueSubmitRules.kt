package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueReward
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import kotlinx.serialization.Serializable

data class VenueRegionSelection(
    val areaIds: List<Long>,
    val regionText: String,
    val city: String,
    val district: String,
)

/** 添加球馆表单，对应 `submit.vue` 与 iOS `VenueSubmitForm`。 */
data class VenueSubmitForm(
    val name: String = "",
    val regionText: String = "",
    val areaIds: List<Long> = emptyList(),
    val city: String = "",
    val district: String = "",
    val address: String = "",
)

/** 只提交后端 `CreateVenueReq` 接收的字段；到店提交时携带坐标并标记 `on_site: true`。 */
@Serializable
data class VenueSubmitPayload(
    val name: String,
    val city: String,
    val district: String,
    val address: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val onSite: Boolean? = null,
)

data class VenueSubmitIntro(
    val title: String,
    val desc: String,
)

data class VenueSubmitBarCopy(
    val title: String,
    val tip: String,
)

/** 1:1 迁移小程序 `utils/venue-submit.js` 与 iOS `VenueSubmitRules.swift` 的纯规则。 */
object VenueSubmitRules {
    /** 球馆坐标取提交人的当前位置，误差过大会让后来的人在店里也签不了到（签到限 300 米）。 */
    const val MAX_VENUE_LOCATION_ERROR_METERS: Double = 100.0

    private val REGION_SUFFIXES = listOf(
        "特别行政区", "维吾尔自治区", "壮族自治区", "回族自治区",
        "自治区", "自治州", "地区", "省", "市", "盟", "区", "县",
    )

    fun regionSelection(path: List<VenueAreaOption>): VenueRegionSelection {
        val normalized = path.filter { trim(it.name).isNotEmpty() }
        val names = normalized.map { trim(it.name) }
        return VenueRegionSelection(
            areaIds = normalized.map { it.areaId }.filter { it > 0L },
            regionText = names.joinToString(" "),
            city = if (names.size > 1) names[1] else "",
            district = if (names.size > 2) names[2] else "",
        )
    }

    fun normalizeRegionName(name: String): String {
        val trimmed = trim(name)
        if (trimmed.isEmpty()) return ""
        for (suffix in REGION_SUFFIXES) {
            if (trimmed.endsWith(suffix) && trimmed.length > suffix.length) {
                return trimmed.dropLast(suffix.length)
            }
        }
        return trimmed
    }

    fun findRegionOptionIndex(options: List<VenueAreaOption>, name: String): Int? {
        val target = trim(name)
        if (target.isEmpty()) return null

        val exactIndex = options.indexOfFirst { it.areaId > 0L && trim(it.name) == target }
        if (exactIndex >= 0) return exactIndex

        val normalizedTarget = normalizeRegionName(target)
        if (normalizedTarget.isEmpty()) return null

        val normalizedIndex = options.indexOfFirst {
            it.areaId > 0L && normalizeRegionName(it.name) == normalizedTarget
        }
        return normalizedIndex.takeIf { it >= 0 }
    }

    /** 高德对直辖市返回空 city，而 `dou_area` 二级为「北京市」，所以 city 为空时用省名匹配城市。 */
    suspend fun resolveRegionIndexesByNames(
        province: String,
        city: String,
        district: String,
        loadOptions: suspend (Long) -> List<VenueAreaOption>,
    ): List<Int>? {
        val provinces = loadOptions(0L)
        val provinceIndex = findRegionOptionIndex(provinces, province) ?: return null

        val cities = loadOptions(provinces[provinceIndex].areaId)
        val cityTarget = trim(city).ifEmpty { trim(province) }
        val cityIndex = findRegionOptionIndex(cities, cityTarget) ?: return null

        val districts = loadOptions(cities[cityIndex].areaId)
        val hasValidDistrict = districts.any { it.areaId > 0L }
        if (!hasValidDistrict) {
            return listOf(provinceIndex, cityIndex, 0)
        }

        val districtIndex = findRegionOptionIndex(districts, district) ?: return null
        return listOf(provinceIndex, cityIndex, districtIndex)
    }

    fun payload(
        form: VenueSubmitForm,
        onSiteLocation: Coordinate? = null,
    ): VenueSubmitPayload {
        val validCoord = onSiteLocation?.takeIf {
            it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude != 0.0 && it.longitude != 0.0
        }
        return VenueSubmitPayload(
            name = trim(form.name),
            city = trim(form.city),
            district = trim(form.district),
            address = trim(form.address),
            latitude = validCoord?.latitude,
            longitude = validCoord?.longitude,
            onSite = if (validCoord != null) true else null,
        )
    }

    /** 只有常玩球馆奖励可领取时才提 VIP，否则只说明普通审核流程。 */
    fun resolveIntro(rewardStatus: FavoriteVenueRewardStatus?): VenueSubmitIntro {
        val duration = FavoriteVenueReward.formatDuration(
            rewardDays = FavoriteVenueReward.rewardDays(rewardStatus),
        )
        val requirement = "请在球馆里提交，你当时的位置会保存为球馆坐标"
        if (FavoriteVenueReward.isClaimable(rewardStatus)) {
            return VenueSubmitIntro(
                title = "免费领取 $duration",
                desc = "${requirement}，审核通过后会自动发放VIP。虚假信息将不予通过。",
            )
        }
        return VenueSubmitIntro(
            title = "",
            desc = "${requirement}，审核通过后会展示给附近球友。虚假信息将不予通过。",
        )
    }

    @Suppress("UNUSED_PARAMETER")
    fun resolveBarCopy(
        missingRequiredLabels: List<String>,
        rewardStatus: FavoriteVenueRewardStatus?,
    ): VenueSubmitBarCopy {
        if (missingRequiredLabels.isNotEmpty()) {
            return VenueSubmitBarCopy(
                title = "未填：${missingRequiredLabels.joinToString("、")}",
                tip = "",
            )
        }
        return VenueSubmitBarCopy(title = "", tip = "")
    }

    private fun trim(value: String): String = value.trim()
}
