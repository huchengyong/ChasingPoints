import XCTest
@testable import iOS

final class VenueDetailRulesTests: XCTestCase {
    private func makeVenue(
        id: Int64 = 7,
        name: String = "星轨台球",
        address: String = "科苑路 8 号",
        city: String = "深圳市",
        district: String = "南山区",
        latitude: Double = 22.54,
        longitude: Double = 113.91,
        businessHours: String = "10:00-02:00",
        tableCount: Int = 18,
        priceRange: String = "38-68 元/小时"
    ) -> VenueInfo {
        VenueInfo(
            id: id,
            name: name,
            address: address,
            city: city,
            district: district,
            latitude: latitude,
            longitude: longitude,
            phone: "",
            images: [],
            businessHours: businessHours,
            tableCount: tableCount,
            priceRange: priceRange,
            description: "",
            distance: nil,
            checkinCount: 0,
            status: 1
        )
    }

    func testRegionAndFullAddressAvoidRedundancy() {
        XCTAssertEqual(VenueDetailRules.regionText(for: makeVenue()), "深圳市 · 南山区")
        XCTAssertEqual(VenueDetailRules.regionText(for: makeVenue(city: "上海市", district: "上海市")), "上海市")
        XCTAssertEqual(VenueDetailRules.fullAddress(for: makeVenue()), "深圳市南山区科苑路 8 号")
        XCTAssertEqual(
            VenueDetailRules.fullAddress(for: makeVenue(address: "深圳市南山区科苑路 8 号")),
            "深圳市南山区科苑路 8 号"
        )
    }

    func testHighlightsOmitEmptyFields() {
        let empty = makeVenue(businessHours: "", tableCount: 0, priceRange: "")
        XCTAssertTrue(VenueDetailRules.highlights(for: empty).isEmpty)

        let rich = makeVenue()
        XCTAssertEqual(
            VenueDetailRules.highlights(for: rich).map(\.label),
            ["18 台球桌", "38-68 元/小时", "10:00-02:00"]
        )
    }

    func testCoordinateValidationShareAndFeedbackPrefill() {
        XCTAssertTrue(VenueDetailRules.hasValidCoordinate(makeVenue()))
        XCTAssertFalse(VenueDetailRules.hasValidCoordinate(makeVenue(latitude: 0, longitude: 113.91)))

        let venue = makeVenue()
        XCTAssertEqual(VenueDetailRules.feedbackPrefill(for: venue), "【球馆信息纠错】球馆：星轨台球\n需更正的内容：")
        XCTAssertFalse(VenueDetailRules.feedbackPrefill(for: venue).contains("ID:"))
        XCTAssertEqual(VenueDetailRules.reportPrefill(for: venue), "【球馆举报】球馆：星轨台球\n举报原因：")
        XCTAssertEqual(
            VenueDetailRules.feedbackRoute(for: venue),
            .feedback(prefill: "【球馆信息纠错】球馆：星轨台球\n需更正的内容：", category: .feedback, target: .venue(7))
        )
        XCTAssertEqual(
            VenueDetailRules.reportRoute(for: venue),
            .feedback(prefill: "【球馆举报】球馆：星轨台球\n举报原因：", category: .report, target: .venue(7))
        )
        let share = VenueDetailRules.shareText(for: venue)
        XCTAssertTrue(share.contains("星轨台球（深圳市 · 南山区）"))
        XCTAssertTrue(share.contains("地址：深圳市南山区科苑路 8 号"))
    }
}
