import Foundation

struct VenueRegionSelection: Equatable {
    let areaIds: [Int64]
    let regionText: String
    let city: String
    let district: String
}

struct PickedLocation: Equatable {
    let latitude: Double
    let longitude: Double
    let name: String
    let address: String
}

struct AddressRegionResolution: Equatable {
    let indexes: [Int]?
    let partialIndexes: [Int]?
    let districts: [VenueAreaOption]
    let matchedPrefixes: [String]
    let remainingAddress: String
}

struct ResolvedLocationRegion: Equatable {
    let indexes: [Int]
    let matchedPrefixes: [String]
}

/// 上传球馆表单，对应 submit.vue 的 `form`。
struct VenueSubmitForm: Equatable {
    var name = ""
    var regionText = ""
    var areaIds: [Int64] = []
    var city = ""
    var district = ""
    var address = ""
    var location: PickedLocation?
}

/// 只提交后端 `CreateVenueReq` 接收的字段；未选点时坐标不编码。
struct VenueSubmitPayload: Encodable, Equatable {
    let name: String
    let city: String
    let district: String
    let address: String
    let latitude: Double?
    let longitude: Double?
}

struct VenueSubmitIntro: Equatable {
    let title: String
    let desc: String
    let sectionTip: String
}

struct VenueSubmitBarCopy: Equatable {
    let title: String
    let tip: String
}

/// 迁移小程序 `utils/venue-submit.js` 的纯规则。
enum VenueSubmitRules {
    static func regionSelection(_ path: [VenueAreaOption]) -> VenueRegionSelection {
        let normalized = path.filter { !trim($0.name).isEmpty }
        let names = normalized.map { trim($0.name) }
        return VenueRegionSelection(
            areaIds: normalized.map(\.areaId).filter { $0 > 0 },
            regionText: names.joined(separator: " "),
            city: names.count > 1 ? names[1] : "",
            district: names.count > 2 ? names[2] : ""
        )
    }

    /// 与小程序一致：经纬度必须有限且都非 0。
    static func normalizePickedLocation(
        latitude: Double?,
        longitude: Double?,
        name: String = "",
        address: String = ""
    ) -> PickedLocation? {
        guard let latitude, let longitude,
              latitude.isFinite, longitude.isFinite,
              latitude != 0, longitude != 0 else { return nil }
        return PickedLocation(
            latitude: latitude,
            longitude: longitude,
            name: trim(name),
            address: trim(address)
        )
    }

    static func stripCountryPrefix(_ address: String) -> String {
        let source = trim(address)
        guard let range = source.range(of: #"^(?:中华人民共和国|中国)\s*"#, options: .regularExpression) else {
            return source
        }
        return trim(String(source[range.upperBound...]))
    }

    static func normalizeRegionName(_ name: String) -> String {
        let trimmed = trim(name)
        guard !trimmed.isEmpty else { return "" }
        for suffix in regionSuffixes {
            if trimmed.hasSuffix(suffix), trimmed.count > suffix.count {
                return String(trimmed.dropLast(suffix.count))
            }
        }
        return trimmed
    }

    static func findRegionOptionIndex(_ options: [VenueAreaOption], name: String) -> Int? {
        let target = trim(name)
        guard !target.isEmpty else { return nil }

        if let exactIndex = options.firstIndex(where: { $0.areaId > 0 && trim($0.name) == target }) {
            return exactIndex
        }

        let normalizedTarget = normalizeRegionName(target)
        guard !normalizedTarget.isEmpty else { return nil }

        return options.firstIndex(where: {
            $0.areaId > 0 && normalizeRegionName($0.name) == normalizedTarget
        })
    }

    /// 高德对直辖市返回空 city，而 dou_area 二级为「北京市」，所以 city 为空时用省名匹配城市。
    static func resolveRegionIndexesByNames(
        province: String,
        city: String,
        district: String,
        loadOptions: @escaping (Int64) async throws -> [VenueAreaOption]
    ) async throws -> [Int]? {
        let provinces = try await loadOptions(0)
        guard let provinceIndex = findRegionOptionIndex(provinces, name: province) else { return nil }

        let cities = try await loadOptions(provinces[provinceIndex].areaId)
        let cityTarget = trim(city).isEmpty ? trim(province) : trim(city)
        guard let cityIndex = findRegionOptionIndex(cities, name: cityTarget) else { return nil }

        let districts = try await loadOptions(cities[cityIndex].areaId)
        let hasValidDistrict = districts.contains { $0.areaId > 0 }
        if !hasValidDistrict {
            return [provinceIndex, cityIndex, 0]
        }

        guard let districtIndex = findRegionOptionIndex(districts, name: district) else { return nil }
        return [provinceIndex, cityIndex, districtIndex]
    }

    static func shouldAutoFillValue(current: String, lastAutoFilled: String) -> Bool {
        let cleanCurrent = trim(current)
        if cleanCurrent.isEmpty { return true }
        let cleanLast = trim(lastAutoFilled)
        return !cleanLast.isEmpty && cleanCurrent == cleanLast
    }

    static func resolvePickedDetailAddress(
        _ picked: PickedLocation,
        regionNames: [String],
        extraPrefixes: [String] = []
    ) -> String {
        let rawAddress = stripCountryPrefix(picked.address)
        guard !rawAddress.isEmpty else { return "" }

        let prefixes = uniqueTrimmed(regionNames + extraPrefixes)
        if prefixes.isEmpty { return rawAddress }

        let stripped = stripRegionPrefix(rawAddress, regionNames: prefixes)
        if !stripped.isEmpty { return stripped }
        let fallbackName = trim(picked.name)
        return fallbackName.isEmpty ? rawAddress : fallbackName
    }

    static func resolveRegionFromAddress(
        _ address: String,
        loadOptions: @escaping (Int64) async throws -> [VenueAreaOption]
    ) async throws -> AddressRegionResolution? {
        let cleaned = stripCountryPrefix(address)
        guard !cleaned.isEmpty else { return nil }

        let provinces = try await loadOptions(0)
        guard let provinceMatch = matchRegionOptionPrefix(
            cleaned,
            options: provinces,
            suffixVariants: provinceSuffixVariants,
            allowBareRoot: true
        ) else {
            return nil
        }

        var rest = trim(String(cleaned.dropFirst(provinceMatch.matchedText.count)))
        var matchedPrefixes = [provinceMatch.option.name, provinceMatch.matchedText]

        let cities = try await loadOptions(provinceMatch.option.areaId)
        let cityMatch = matchRegionOptionPrefix(
            rest,
            options: cities,
            suffixVariants: citySuffixVariants,
            allowBareRoot: true
        )

        let cityIndex: Int
        let cityOption: VenueAreaOption
        if let cityMatch {
            cityIndex = cityMatch.index
            cityOption = cityMatch.option
            rest = trim(String(rest.dropFirst(cityMatch.matchedText.count)))
            matchedPrefixes.append(contentsOf: [cityOption.name, cityMatch.matchedText])
        } else {
            guard let fallbackIndex = findRegionOptionIndex(cities, name: provinceMatch.option.name) else {
                return nil
            }
            cityIndex = fallbackIndex
            cityOption = cities[fallbackIndex]
            matchedPrefixes.append(cityOption.name)
            if rest.hasPrefix("市辖区") {
                rest = trim(String(rest.dropFirst("市辖区".count)))
                matchedPrefixes.append("市辖区")
            }
        }

        let districts = try await loadOptions(cityOption.areaId)
        let hasValidDistrict = districts.contains { $0.areaId > 0 }
        if !hasValidDistrict {
            return AddressRegionResolution(
                indexes: [provinceMatch.index, cityIndex, 0],
                partialIndexes: nil,
                districts: [],
                matchedPrefixes: uniqueTrimmed(matchedPrefixes),
                remainingAddress: ""
            )
        }

        if let districtMatch = matchRegionOptionPrefix(
            rest,
            options: districts,
            suffixVariants: districtSuffixVariants,
            allowBareRoot: false
        ) {
            matchedPrefixes.append(contentsOf: [districtMatch.option.name, districtMatch.matchedText])
            return AddressRegionResolution(
                indexes: [provinceMatch.index, cityIndex, districtMatch.index],
                partialIndexes: nil,
                districts: [],
                matchedPrefixes: uniqueTrimmed(matchedPrefixes),
                remainingAddress: ""
            )
        }

        return AddressRegionResolution(
            indexes: nil,
            partialIndexes: [provinceMatch.index, cityIndex],
            districts: districts,
            matchedPrefixes: uniqueTrimmed(matchedPrefixes),
            remainingAddress: rest
        )
    }

    static func resolveLocationRegion(
        address: String,
        latitude: Double?,
        longitude: Double?,
        loadOptions: @escaping (Int64) async throws -> [VenueAreaOption],
        reverseGeocode: ((Coordinate) async -> VenueReverseRegion?)?
    ) async -> ResolvedLocationRegion? {
        do {
            var addressResult: AddressRegionResolution?
            if !trim(address).isEmpty {
                addressResult = try await resolveRegionFromAddress(address, loadOptions: loadOptions)
                if let indexes = addressResult?.indexes {
                    return ResolvedLocationRegion(
                        indexes: indexes,
                        matchedPrefixes: addressResult?.matchedPrefixes ?? []
                    )
                }
            }

            var geoRes: VenueReverseRegion?
            if let coords = normalizePickedLocation(latitude: latitude, longitude: longitude),
               let reverseGeocode {
                geoRes = await reverseGeocode(Coordinate(latitude: coords.latitude, longitude: coords.longitude))
                if let geo = geoRes {
                    if let indexes = try await resolveRegionIndexesByNames(
                        province: geo.province,
                        city: geo.city,
                        district: geo.district,
                        loadOptions: loadOptions
                    ) {
                        return ResolvedLocationRegion(
                            indexes: indexes,
                            matchedPrefixes: uniqueTrimmed([geo.province, geo.city, geo.district])
                        )
                    }

                    if !trim(geo.district).isEmpty {
                        let provinces = try await loadOptions(0)
                        if let provinceIndex = findRegionOptionIndex(provinces, name: geo.province) {
                            let cities = try await loadOptions(provinces[provinceIndex].areaId)
                            let cityTarget = trim(geo.city).isEmpty ? geo.province : geo.city
                            if let cityIndex = findRegionOptionIndex(cities, name: cityTarget) {
                                let districts = try await loadOptions(cities[cityIndex].areaId)
                                if let otherIndex = findOtherDistrictIndex(districts) {
                                    return ResolvedLocationRegion(
                                        indexes: [provinceIndex, cityIndex, otherIndex],
                                        matchedPrefixes: uniqueTrimmed([
                                            provinces[provinceIndex].name,
                                            cities[cityIndex].name,
                                            geo.province,
                                            geo.city,
                                            geo.district,
                                        ])
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if let partial = addressResult?.partialIndexes,
               partial.count >= 2,
               let otherIndex = findOtherDistrictIndex(addressResult?.districts ?? []),
               (!trim(geoRes?.district ?? "").isEmpty || hasExplicitDistrictToken(addressResult?.remainingAddress ?? "")) {
                return ResolvedLocationRegion(
                    indexes: [partial[0], partial[1], otherIndex],
                    matchedPrefixes: addressResult?.matchedPrefixes ?? []
                )
            }

            return nil
        } catch {
            return nil
        }
    }

    /// 与小程序一致：按长度从长到短逐个去掉地址开头的地区名，每项只去一次。
    static func stripRegionPrefix(_ address: String, regionNames: [String]) -> String {
        var rest = stripCountryPrefix(address)
        var seen = Set<String>()
        let unique = regionNames.map { trim($0) }.filter { !$0.isEmpty && seen.insert($0).inserted }
        var candidates = unique.enumerated()
            .sorted { lhs, rhs in
                lhs.element.count == rhs.element.count
                    ? lhs.offset < rhs.offset
                    : lhs.element.count > rhs.element.count
            }
            .map(\.element)

        while !candidates.isEmpty {
            guard let prefix = candidates.first(where: { rest.hasPrefix($0) }) else { break }
            rest = String(rest.dropFirst(prefix.count))
            candidates.removeAll { $0 == prefix }
        }
        return trim(rest)
    }

    static func payload(_ form: VenueSubmitForm) -> VenueSubmitPayload {
        let location = form.location.flatMap {
            normalizePickedLocation(
                latitude: $0.latitude,
                longitude: $0.longitude,
                name: $0.name,
                address: $0.address
            )
        }
        return VenueSubmitPayload(
            name: trim(form.name),
            city: trim(form.city),
            district: trim(form.district),
            address: trim(form.address),
            latitude: location?.latitude,
            longitude: location?.longitude
        )
    }

    /// 只有常玩球馆奖励可领取时才提 VIP，否则只说明普通审核流程。
    static func resolveIntro(_ rewardStatus: FavoriteVenueRewardStatus?) -> VenueSubmitIntro {
        let duration = FavoriteVenueReward.formatDuration(rewardDays: FavoriteVenueReward.rewardDays(rewardStatus))
        if FavoriteVenueReward.isClaimable(rewardStatus) {
            return VenueSubmitIntro(
                title: "免费领取 \(duration)",
                desc: "填写球馆真实的位置信息，审核通过后会自动发放VIP。虚假信息将不予通过。",
                sectionTip: "请填写球馆名称、地区和详细地址，审核通过后会自动发放VIP。"
            )
        }
        return VenueSubmitIntro(
            title: "提交常去球馆",
            desc: "填写球馆真实的位置信息，审核通过后会展示给附近球友。虚假信息将不予通过。",
            sectionTip: "请填写球馆名称、地区和详细地址，审核通过后会展示给附近球友。"
        )
    }

    static func resolveBarCopy(
        missingRequiredLabels: [String],
        rewardStatus: FavoriteVenueRewardStatus?
    ) -> VenueSubmitBarCopy {
        if !missingRequiredLabels.isEmpty {
            return VenueSubmitBarCopy(
                title: "还有 \(missingRequiredLabels.count) 项未填写",
                tip: "请先填写：\(missingRequiredLabels.joined(separator: "、"))"
            )
        }
        let tip = FavoriteVenueReward.isClaimable(rewardStatus)
            ? "首次有效补充并审核通过，送 \(FavoriteVenueReward.formatDuration(rewardDays: FavoriteVenueReward.rewardDays(rewardStatus)))。"
            : "审核通过后会展示给附近球友。"
        return VenueSubmitBarCopy(title: "确认常玩球馆后提交", tip: tip)
    }

    private static let regionSuffixes = [
        "特别行政区", "维吾尔自治区", "壮族自治区", "回族自治区",
        "自治区", "自治州", "地区", "省", "市", "盟", "区", "县",
    ]
    private static let provinceSuffixVariants = [
        "特别行政区", "维吾尔自治区", "壮族自治区", "回族自治区", "自治区", "省", "市",
    ]
    private static let citySuffixVariants = ["自治州", "地区", "市", "盟", "州"]
    private static let districtSuffixVariants = ["自治县", "新区", "林区", "区", "县", "市", "旗"]

    private struct RegionPrefixMatch {
        let index: Int
        let option: VenueAreaOption
        let matchedText: String
        let priority: Int
    }

    private static func matchRegionOptionPrefix(
        _ text: String,
        options: [VenueAreaOption],
        suffixVariants: [String],
        allowBareRoot: Bool
    ) -> RegionPrefixMatch? {
        let source = trim(text)
        guard !source.isEmpty else { return nil }

        var matches: [RegionPrefixMatch] = []
        for (index, option) in options.enumerated() {
            let exactName = trim(option.name)
            guard option.areaId > 0, !exactName.isEmpty else { continue }

            var candidates: [(text: String, priority: Int)] = [(exactName, 3)]
            var seen: Set<String> = [exactName]
            let root = normalizeRegionName(exactName)

            if !root.isEmpty {
                for suffix in suffixVariants {
                    let variant = "\(root)\(suffix)"
                    if seen.insert(variant).inserted {
                        candidates.append((variant, 2))
                    }
                }
                if allowBareRoot, root.count >= 2, seen.insert(root).inserted {
                    candidates.append((root, 1))
                }
            }

            for candidate in candidates where source.hasPrefix(candidate.text) {
                matches.append(RegionPrefixMatch(
                    index: index,
                    option: option,
                    matchedText: candidate.text,
                    priority: candidate.priority
                ))
            }
        }

        return matches.sorted { lhs, rhs in
            if lhs.matchedText.count != rhs.matchedText.count {
                return lhs.matchedText.count > rhs.matchedText.count
            }
            if lhs.priority != rhs.priority {
                return lhs.priority > rhs.priority
            }
            return lhs.index < rhs.index
        }.first
    }

    private static func findOtherDistrictIndex(_ districts: [VenueAreaOption]) -> Int? {
        districts.firstIndex {
            $0.areaId > 0 && ["其它区", "其他区"].contains(trim($0.name))
        }
    }

    private static func hasExplicitDistrictToken(_ text: String) -> Bool {
        trim(text).range(
            of: #"^[\u{4e00}-\u{9fa5}]{1,8}(?:自治县|新区|林区|区|县|市|旗)"#,
            options: .regularExpression
        ) != nil
    }

    private static func uniqueTrimmed(_ items: [String]) -> [String] {
        var seen = Set<String>()
        var result: [String] = []
        for item in items {
            let clean = trim(item)
            if !clean.isEmpty, seen.insert(clean).inserted {
                result.append(clean)
            }
        }
        return result
    }

    private static func trim(_ value: String) -> String {
        value.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
