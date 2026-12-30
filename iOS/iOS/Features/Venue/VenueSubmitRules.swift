import Foundation

struct VenueRegionSelection: Equatable {
    let areaIds: [Int64]
    let regionText: String
    let city: String
    let district: String
}

/// 添加球馆表单，对应 submit.vue 的 `form`。
struct VenueSubmitForm: Equatable {
    var name = ""
    var regionText = ""
    var areaIds: [Int64] = []
    var city = ""
    var district = ""
    var address = ""
}

/// 只提交后端 `CreateVenueReq` 接收的字段；到店提交时携带坐标并标记 `on_site: true`。
struct VenueSubmitPayload: Encodable, Equatable {
    let name: String
    let city: String
    let district: String
    let address: String
    let latitude: Double?
    let longitude: Double?
    let onSite: Bool?
}

struct VenueSubmitIntro: Equatable {
    let title: String
    let desc: String
}

struct VenueSubmitBarCopy: Equatable {
    let title: String
    let tip: String
}

/// 迁移小程序 `utils/venue-submit.js` 的纯规则。
enum VenueSubmitRules {
    /// 球馆坐标取提交人的当前位置，误差过大会让后来的人在店里也签不了到（签到限 300 米）。
    static let maxLocationErrorMeters: Double = 100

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

    static func payload(_ form: VenueSubmitForm, onSiteLocation: Coordinate? = nil) -> VenueSubmitPayload {
        let validCoord = onSiteLocation.flatMap { coord -> Coordinate? in
            coord.latitude.isFinite && coord.longitude.isFinite && coord.latitude != 0 && coord.longitude != 0
                ? coord
                : nil
        }
        return VenueSubmitPayload(
            name: trim(form.name),
            city: trim(form.city),
            district: trim(form.district),
            address: trim(form.address),
            latitude: validCoord?.latitude,
            longitude: validCoord?.longitude,
            onSite: validCoord == nil ? nil : true
        )
    }

    /// 只有常玩球馆奖励可领取时才提 VIP，否则只说明普通审核流程。
    static func resolveIntro(_ rewardStatus: FavoriteVenueRewardStatus?) -> VenueSubmitIntro {
        let duration = FavoriteVenueReward.formatDuration(rewardDays: FavoriteVenueReward.rewardDays(rewardStatus))
        let requirement = "请在球馆里提交，你当时的位置会保存为球馆坐标"
        if FavoriteVenueReward.isClaimable(rewardStatus) {
            return VenueSubmitIntro(
                title: "免费领取 \(duration)",
                desc: "\(requirement)，审核通过后会自动发放VIP。虚假信息将不予通过。"
            )
        }
        return VenueSubmitIntro(
            title: "",
            desc: "\(requirement)，审核通过后会展示给附近球友。虚假信息将不予通过。"
        )
    }

    static func resolveBarCopy(
        missingRequiredLabels: [String],
        rewardStatus: FavoriteVenueRewardStatus?
    ) -> VenueSubmitBarCopy {
        if !missingRequiredLabels.isEmpty {
            return VenueSubmitBarCopy(
                title: "未填：\(missingRequiredLabels.joined(separator: "、"))",
                tip: ""
            )
        }
        return VenueSubmitBarCopy(title: "", tip: "")
    }

    private static let regionSuffixes = [
        "特别行政区", "维吾尔自治区", "壮族自治区", "回族自治区",
        "自治区", "自治州", "地区", "省", "市", "盟", "区", "县",
    ]

    private static func trim(_ value: String) -> String {
        value.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
