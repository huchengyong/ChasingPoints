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

data class PickedLocation(
    val latitude: Double,
    val longitude: Double,
    val name: String,
    val address: String,
)

data class AddressRegionResolution(
    val indexes: List<Int>?,
    val partialIndexes: List<Int>?,
    val districts: List<VenueAreaOption>,
    val matchedPrefixes: List<String>,
    val remainingAddress: String,
)

data class ResolvedLocationRegion(
    val indexes: List<Int>,
    val matchedPrefixes: List<String>,
)

/** 添加球馆表单，对应 `submit.vue` 与 iOS `VenueSubmitForm`。 */
data class VenueSubmitForm(
    val name: String = "",
    val regionText: String = "",
    val areaIds: List<Long> = emptyList(),
    val city: String = "",
    val district: String = "",
    val address: String = "",
    val location: PickedLocation? = null,
)

/** 只提交后端 `CreateVenueReq` 接收的字段；未选点时坐标为 null 不编码（`explicitNulls = false`）。 */
@Serializable
data class VenueSubmitPayload(
    val name: String,
    val city: String,
    val district: String,
    val address: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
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
    private val COUNTRY_PREFIX_REGEX = Regex("^(?:中华人民共和国|中国)\\s*")
    private val EXPLICIT_DISTRICT_REGEX = Regex("^[\\u4e00-\\u9fa5]{1,8}(?:自治县|新区|林区|区|县|市|旗)")

    private val REGION_SUFFIXES = listOf(
        "特别行政区", "维吾尔自治区", "壮族自治区", "回族自治区",
        "自治区", "自治州", "地区", "省", "市", "盟", "区", "县",
    )
    private val PROVINCE_SUFFIX_VARIANTS = listOf(
        "特别行政区", "维吾尔自治区", "壮族自治区", "回族自治区", "自治区", "省", "市",
    )
    private val CITY_SUFFIX_VARIANTS = listOf("自治州", "地区", "市", "盟", "州")
    private val DISTRICT_SUFFIX_VARIANTS = listOf("自治县", "新区", "林区", "区", "县", "市", "旗")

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

    /** 与小程序一致：经纬度必须有限且都非 0。 */
    fun normalizePickedLocation(
        latitude: Double?,
        longitude: Double?,
        name: String = "",
        address: String = "",
    ): PickedLocation? {
        if (latitude == null || longitude == null ||
            !latitude.isFinite() || !longitude.isFinite() ||
            latitude == 0.0 || longitude == 0.0
        ) {
            return null
        }
        return PickedLocation(
            latitude = latitude,
            longitude = longitude,
            name = trim(name),
            address = trim(address),
        )
    }

    fun stripCountryPrefix(address: String): String {
        val source = trim(address)
        val match = COUNTRY_PREFIX_REGEX.find(source) ?: return source
        return trim(source.substring(match.range.last + 1))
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

    fun shouldAutoFillValue(current: String, lastAutoFilled: String): Boolean {
        val cleanCurrent = trim(current)
        if (cleanCurrent.isEmpty()) return true
        val cleanLast = trim(lastAutoFilled)
        return cleanLast.isNotEmpty() && cleanCurrent == cleanLast
    }

    fun resolvePickedDetailAddress(
        picked: PickedLocation,
        regionNames: List<String>,
        extraPrefixes: List<String> = emptyList(),
    ): String {
        val rawAddress = stripCountryPrefix(picked.address)
        if (rawAddress.isEmpty()) return ""

        val prefixes = uniqueTrimmed(regionNames + extraPrefixes)
        if (prefixes.isEmpty()) return rawAddress

        val stripped = stripRegionPrefix(rawAddress, regionNames = prefixes)
        if (stripped.isNotEmpty()) return stripped
        val fallbackName = trim(picked.name)
        return fallbackName.ifEmpty { rawAddress }
    }

    suspend fun resolveRegionFromAddress(
        address: String,
        loadOptions: suspend (Long) -> List<VenueAreaOption>,
    ): AddressRegionResolution? {
        val cleaned = stripCountryPrefix(address)
        if (cleaned.isEmpty()) return null

        val provinces = loadOptions(0L)
        val provinceMatch = matchRegionOptionPrefix(
            text = cleaned,
            options = provinces,
            suffixVariants = PROVINCE_SUFFIX_VARIANTS,
            allowBareRoot = true,
        ) ?: return null

        var rest = trim(cleaned.drop(provinceMatch.matchedText.length))
        val matchedPrefixes = mutableListOf(provinceMatch.option.name, provinceMatch.matchedText)

        val cities = loadOptions(provinceMatch.option.areaId)
        val cityMatch = matchRegionOptionPrefix(
            text = rest,
            options = cities,
            suffixVariants = CITY_SUFFIX_VARIANTS,
            allowBareRoot = true,
        )

        val cityIndex: Int
        val cityOption: VenueAreaOption
        if (cityMatch != null) {
            cityIndex = cityMatch.index
            cityOption = cityMatch.option
            rest = trim(rest.drop(cityMatch.matchedText.length))
            matchedPrefixes.add(cityOption.name)
            matchedPrefixes.add(cityMatch.matchedText)
        } else {
            val fallbackIndex = findRegionOptionIndex(cities, provinceMatch.option.name) ?: return null
            cityIndex = fallbackIndex
            cityOption = cities[fallbackIndex]
            matchedPrefixes.add(cityOption.name)
            if (rest.startsWith("市辖区")) {
                rest = trim(rest.drop("市辖区".length))
                matchedPrefixes.add("市辖区")
            }
        }

        val districts = loadOptions(cityOption.areaId)
        val hasValidDistrict = districts.any { it.areaId > 0L }
        if (!hasValidDistrict) {
            return AddressRegionResolution(
                indexes = listOf(provinceMatch.index, cityIndex, 0),
                partialIndexes = null,
                districts = emptyList(),
                matchedPrefixes = uniqueTrimmed(matchedPrefixes),
                remainingAddress = "",
            )
        }

        val districtMatch = matchRegionOptionPrefix(
            text = rest,
            options = districts,
            suffixVariants = DISTRICT_SUFFIX_VARIANTS,
            allowBareRoot = false,
        )
        if (districtMatch != null) {
            matchedPrefixes.add(districtMatch.option.name)
            matchedPrefixes.add(districtMatch.matchedText)
            return AddressRegionResolution(
                indexes = listOf(provinceMatch.index, cityIndex, districtMatch.index),
                partialIndexes = null,
                districts = emptyList(),
                matchedPrefixes = uniqueTrimmed(matchedPrefixes),
                remainingAddress = "",
            )
        }

        return AddressRegionResolution(
            indexes = null,
            partialIndexes = listOf(provinceMatch.index, cityIndex),
            districts = districts,
            matchedPrefixes = uniqueTrimmed(matchedPrefixes),
            remainingAddress = rest,
        )
    }

    suspend fun resolveLocationRegion(
        address: String,
        latitude: Double?,
        longitude: Double?,
        loadOptions: suspend (Long) -> List<VenueAreaOption>,
        reverseGeocode: (suspend (Coordinate) -> VenueReverseRegion?)?,
    ): ResolvedLocationRegion? {
        return try {
            var addressResult: AddressRegionResolution? = null
            if (trim(address).isNotEmpty()) {
                addressResult = resolveRegionFromAddress(address, loadOptions)
                val indexes = addressResult?.indexes
                if (indexes != null) {
                    return ResolvedLocationRegion(
                        indexes = indexes,
                        matchedPrefixes = addressResult.matchedPrefixes,
                    )
                }
            }

            var geoRes: VenueReverseRegion? = null
            val coords = normalizePickedLocation(latitude = latitude, longitude = longitude)
            if (coords != null && reverseGeocode != null) {
                geoRes = reverseGeocode(Coordinate(latitude = coords.latitude, longitude = coords.longitude))
                if (geoRes != null) {
                    val indexes = resolveRegionIndexesByNames(
                        province = geoRes.province,
                        city = geoRes.city,
                        district = geoRes.district,
                        loadOptions = loadOptions,
                    )
                    if (indexes != null) {
                        return ResolvedLocationRegion(
                            indexes = indexes,
                            matchedPrefixes = uniqueTrimmed(listOf(geoRes.province, geoRes.city, geoRes.district)),
                        )
                    }

                    if (trim(geoRes.district).isNotEmpty()) {
                        val provinces = loadOptions(0L)
                        val provinceIndex = findRegionOptionIndex(provinces, geoRes.province)
                        if (provinceIndex != null) {
                            val cities = loadOptions(provinces[provinceIndex].areaId)
                            val cityTarget = trim(geoRes.city).ifEmpty { geoRes.province }
                            val cityIndex = findRegionOptionIndex(cities, cityTarget)
                            if (cityIndex != null) {
                                val districts = loadOptions(cities[cityIndex].areaId)
                                val otherIndex = findOtherDistrictIndex(districts)
                                if (otherIndex != null) {
                                    return ResolvedLocationRegion(
                                        indexes = listOf(provinceIndex, cityIndex, otherIndex),
                                        matchedPrefixes = uniqueTrimmed(
                                            listOf(
                                                provinces[provinceIndex].name,
                                                cities[cityIndex].name,
                                                geoRes.province,
                                                geoRes.city,
                                                geoRes.district,
                                            ),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val partial = addressResult?.partialIndexes
            if (partial != null && partial.size >= 2) {
                val otherIndex = findOtherDistrictIndex(addressResult.districts)
                if (otherIndex != null &&
                    (trim(geoRes?.district.orEmpty()).isNotEmpty() ||
                        hasExplicitDistrictToken(addressResult.remainingAddress))
                ) {
                    return ResolvedLocationRegion(
                        indexes = listOf(partial[0], partial[1], otherIndex),
                        matchedPrefixes = addressResult.matchedPrefixes,
                    )
                }
            }

            null
        } catch (_: Throwable) {
            null
        }
    }

    /** 与小程序一致：按长度从长到短逐个去掉地址开头的地区名，每项只去一次。 */
    fun stripRegionPrefix(address: String, regionNames: List<String>): String {
        var rest = stripCountryPrefix(address)
        val seen = HashSet<String>()
        val unique = regionNames.map(::trim).filter { it.isNotEmpty() && seen.add(it) }
        val candidates = unique.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<String>> { it.value.length }
                    .thenBy { it.index },
            )
            .map { it.value }
            .toMutableList()

        while (candidates.isNotEmpty()) {
            val prefix = candidates.firstOrNull { rest.startsWith(it) } ?: break
            rest = rest.drop(prefix.length)
            candidates.removeAll { it == prefix }
        }
        return trim(rest)
    }

    fun payload(form: VenueSubmitForm): VenueSubmitPayload {
        val location = form.location?.let {
            normalizePickedLocation(
                latitude = it.latitude,
                longitude = it.longitude,
                name = it.name,
                address = it.address,
            )
        }
        return VenueSubmitPayload(
            name = trim(form.name),
            city = trim(form.city),
            district = trim(form.district),
            address = trim(form.address),
            latitude = location?.latitude,
            longitude = location?.longitude,
        )
    }

    /** 只有常玩球馆奖励可领取时才提 VIP，否则只说明普通审核流程。 */
    fun resolveIntro(rewardStatus: FavoriteVenueRewardStatus?): VenueSubmitIntro {
        val duration = FavoriteVenueReward.formatDuration(
            rewardDays = FavoriteVenueReward.rewardDays(rewardStatus),
        )
        if (FavoriteVenueReward.isClaimable(rewardStatus)) {
            return VenueSubmitIntro(
                title = "免费领取 $duration",
                desc = "填写球馆真实的位置信息，审核通过后会自动发放VIP。虚假信息将不予通过。",
            )
        }
        return VenueSubmitIntro(
            title = "",
            desc = "填写球馆真实的位置信息，审核通过后会展示给附近球友。虚假信息将不予通过。",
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

    private data class RegionPrefixMatch(
        val index: Int,
        val option: VenueAreaOption,
        val matchedText: String,
        val priority: Int,
    )

    private fun matchRegionOptionPrefix(
        text: String,
        options: List<VenueAreaOption>,
        suffixVariants: List<String>,
        allowBareRoot: Boolean,
    ): RegionPrefixMatch? {
        val source = trim(text)
        if (source.isEmpty()) return null

        val matches = mutableListOf<RegionPrefixMatch>()
        for ((index, option) in options.withIndex()) {
            val exactName = trim(option.name)
            if (option.areaId <= 0L || exactName.isEmpty()) continue

            val candidates = mutableListOf(exactName to 3)
            val seen = hashSetOf(exactName)
            val root = normalizeRegionName(exactName)

            if (root.isNotEmpty()) {
                for (suffix in suffixVariants) {
                    val variant = "$root$suffix"
                    if (seen.add(variant)) {
                        candidates.add(variant to 2)
                    }
                }
                if (allowBareRoot && root.length >= 2 && seen.add(root)) {
                    candidates.add(root to 1)
                }
            }

            for ((candidateText, priority) in candidates) {
                if (source.startsWith(candidateText)) {
                    matches.add(
                        RegionPrefixMatch(
                            index = index,
                            option = option,
                            matchedText = candidateText,
                            priority = priority,
                        ),
                    )
                }
            }
        }

        return matches.minWithOrNull(
            compareByDescending<RegionPrefixMatch> { it.matchedText.length }
                .thenByDescending { it.priority }
                .thenBy { it.index },
        )
    }

    private fun findOtherDistrictIndex(districts: List<VenueAreaOption>): Int? {
        val index = districts.indexOfFirst {
            it.areaId > 0L && trim(it.name).let { n -> n == "其它区" || n == "其他区" }
        }
        return index.takeIf { it >= 0 }
    }

    private fun hasExplicitDistrictToken(text: String): Boolean =
        EXPLICIT_DISTRICT_REGEX.containsMatchIn(trim(text))

    private fun uniqueTrimmed(items: List<String>): List<String> {
        val seen = HashSet<String>()
        val result = mutableListOf<String>()
        for (item in items) {
            val clean = trim(item)
            if (clean.isNotEmpty() && seen.add(clean)) {
                result.add(clean)
            }
        }
        return result
    }

    private fun trim(value: String): String = value.trim()
}
