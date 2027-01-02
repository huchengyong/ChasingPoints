import Foundation

/// 球馆详情的展示与分享规则，对应小程序 `utils/venue-detail.js` 与 `utils/share-card.js`。
enum VenueDetailRules {
    struct Highlight: Equatable, Identifiable {
        let key: String
        let label: String
        var id: String { key }
    }

    static func hasValidCoordinate(_ venue: VenueInfo) -> Bool {
        venue.latitude.isFinite && venue.longitude.isFinite && venue.latitude != 0 && venue.longitude != 0
    }

    static func regionText(for venue: VenueInfo) -> String {
        let city = venue.city.trimmingCharacters(in: .whitespacesAndNewlines)
        let district = venue.district.trimmingCharacters(in: .whitespacesAndNewlines)
        if !city.isEmpty, !district.isEmpty, city != district {
            return "\(city) · \(district)"
        }
        return !city.isEmpty ? city : district
    }

    static func fullAddress(for venue: VenueInfo) -> String {
        let city = venue.city.trimmingCharacters(in: .whitespacesAndNewlines)
        let district = venue.district.trimmingCharacters(in: .whitespacesAndNewlines)
        let address = venue.address.trimmingCharacters(in: .whitespacesAndNewlines)
        if address.isEmpty {
            return city + (district != city ? district : "")
        }
        var parts: [String] = []
        if !city.isEmpty, !address.hasPrefix(city) {
            parts.append(city)
        }
        if !district.isEmpty, district != city, !address.contains(district) {
            parts.append(district)
        }
        parts.append(address)
        return parts.joined()
    }

    static func highlights(for venue: VenueInfo) -> [Highlight] {
        var items: [Highlight] = []
        if venue.tableCount > 0 {
            items.append(Highlight(key: "tables", label: "\(String(venue.tableCount)) 台球桌"))
        }
        let price = venue.priceRange.trimmingCharacters(in: .whitespacesAndNewlines)
        if !price.isEmpty {
            items.append(Highlight(key: "price", label: price))
        }
        let hours = venue.businessHours.trimmingCharacters(in: .whitespacesAndNewlines)
        if !hours.isEmpty {
            items.append(Highlight(key: "hours", label: hours))
        }
        return items
    }

    static func feedbackPrefill(for venue: VenueInfo) -> String {
        let name = venue.name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { return "" }
        return "【球馆信息纠错】球馆：\(name)\n需更正的内容："
    }

    static func reportPrefill(for venue: VenueInfo) -> String {
        let name = venue.name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { return "【球馆举报】\n举报原因：" }
        return "【球馆举报】球馆：\(name)\n举报原因："
    }

    static func feedbackRoute(for venue: VenueInfo) -> AppRoute {
        .feedback(
            prefill: feedbackPrefill(for: venue),
            category: .feedback,
            target: .venue(venue.id)
        )
    }

    static func reportRoute(for venue: VenueInfo) -> AppRoute {
        .feedback(
            prefill: reportPrefill(for: venue),
            category: .report,
            target: .venue(venue.id)
        )
    }

    static func shareText(for venue: VenueInfo) -> String {
        let name = venue.name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { return "追分 · 发现身边好球馆" }
        let region = regionText(for: venue)
        let address = fullAddress(for: venue)
        var lines: [String] = [region.isEmpty ? name : "\(name)（\(region)）"]
        if !address.isEmpty {
            lines.append("地址：\(address)")
        }
        let hours = venue.businessHours.trimmingCharacters(in: .whitespacesAndNewlines)
        if !hours.isEmpty {
            lines.append("营业时间：\(hours)")
        }
        return lines.joined(separator: "\n")
    }
}
