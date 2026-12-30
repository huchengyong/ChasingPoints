import Foundation
import XCTest
@testable import iOS

@MainActor
final class VenueSubmitRulesTests: XCTestCase {
    func testBuildVenueSubmitPayloadOnlyKeepsBasicVenueFields() throws {
        var form = VenueSubmitForm()
        form.name = "  星轨台球  "
        form.city = " 深圳 "
        form.district = " 南山区 "
        form.address = " 科苑路 8 号 "

        let payload = VenueSubmitRules.payload(form)

        XCTAssertEqual(payload, VenueSubmitPayload(
            name: "星轨台球",
            city: "深圳",
            district: "南山区",
            address: "科苑路 8 号",
            latitude: nil,
            longitude: nil,
            onSite: nil
        ))

        let object = try XCTUnwrap(
            JSONSerialization.jsonObject(with: JSONEncoder().encode(payload)) as? [String: Any]
        )
        XCTAssertEqual(Set(object.keys), ["name", "city", "district", "address"])
    }

    func testBuildVenueSubmitPayloadMarksCoordinatesAsOnSite() {
        var form = VenueSubmitForm()
        form.name = "星轨台球"
        form.city = "上海市"
        form.district = "浦东新区"
        form.address = "世纪大道 100 号"

        XCTAssertEqual(
            VenueSubmitRules.payload(form, onSiteLocation: Coordinate(latitude: 31.234583, longitude: 121.507572)),
            VenueSubmitPayload(
                name: "星轨台球",
                city: "上海市",
                district: "浦东新区",
                address: "世纪大道 100 号",
                latitude: 31.234583,
                longitude: 121.507572,
                onSite: true
            )
        )
    }

    func testBuildVenueSubmitPayloadDropsInvalidOnSiteCoordinates() {
        let base = VenueSubmitPayload(
            name: "星轨台球",
            city: "上海市",
            district: "浦东新区",
            address: "世纪大道 100 号",
            latitude: nil,
            longitude: nil,
            onSite: nil
        )
        var form = VenueSubmitForm()
        form.name = "星轨台球"
        form.city = "上海市"
        form.district = "浦东新区"
        form.address = "世纪大道 100 号"

        XCTAssertEqual(VenueSubmitRules.payload(form, onSiteLocation: Coordinate(latitude: 0, longitude: 0)), base)
        XCTAssertEqual(VenueSubmitRules.payload(form, onSiteLocation: Coordinate(latitude: .nan, longitude: 121.5)), base)
        XCTAssertEqual(VenueSubmitRules.payload(form, onSiteLocation: Coordinate(latitude: 31.2, longitude: .infinity)), base)
    }

    func testResolveBarCopyGuidesMissingFieldsAndOmitsDuplicateRewardTip() {
        XCTAssertEqual(
            VenueSubmitRules.resolveBarCopy(
                missingRequiredLabels: [],
                rewardStatus: rewardStatus(enabled: true, rewardDays: 30, status: "not_started")
            ),
            VenueSubmitBarCopy(title: "", tip: "")
        )
        XCTAssertEqual(
            VenueSubmitRules.resolveBarCopy(
                missingRequiredLabels: ["球馆名称", "详细地址"],
                rewardStatus: rewardStatus(enabled: true, rewardDays: 30)
            ),
            VenueSubmitBarCopy(title: "未填：球馆名称、详细地址", tip: "")
        )
    }

    func testResolveIntroAlwaysExplainsOnSiteRequirementAndMentionsVIPOnlyWhenClaimable() {
        let claimable = VenueSubmitRules.resolveIntro(rewardStatus(enabled: true, rewardDays: 14, status: "not_started"))
        XCTAssertEqual(claimable.title, "免费领取 14 天VIP")
        XCTAssertTrue(claimable.desc.hasPrefix("请在球馆里提交，你当时的位置会保存为球馆坐标，审核通过后会自动发放VIP"))

        let granted = VenueSubmitRules.resolveIntro(rewardStatus(enabled: true, rewardDays: 30, status: "reward_granted"))
        XCTAssertEqual(granted.title, "")
        XCTAssertTrue(granted.desc.hasPrefix("请在球馆里提交，你当时的位置会保存为球馆坐标，审核通过后会展示给附近球友"))
        XCTAssertFalse(granted.desc.contains("VIP"))
    }

    func testBuildVenueRegionSelectionMapsPathIntoDisplayAndPayloadFields() {
        let selection = VenueSubmitRules.regionSelection([
            VenueAreaOption(areaId: 19, parentId: 0, name: "广东省"),
            VenueAreaOption(areaId: 321, parentId: 19, name: "深圳市"),
            VenueAreaOption(areaId: 2723, parentId: 321, name: "南山区"),
        ])

        XCTAssertEqual(selection, VenueRegionSelection(
            areaIds: [19, 321, 2723],
            regionText: "广东省 深圳市 南山区",
            city: "深圳市",
            district: "南山区"
        ))
    }

    func testNormalizeRegionNameStripsAdministrativeSuffixesOnce() {
        XCTAssertEqual(VenueSubmitRules.normalizeRegionName(" 广东省 "), "广东")
        XCTAssertEqual(VenueSubmitRules.normalizeRegionName("广西壮族自治区"), "广西")
        XCTAssertEqual(VenueSubmitRules.normalizeRegionName("香港特别行政区"), "香港")
        XCTAssertEqual(VenueSubmitRules.normalizeRegionName("延边朝鲜族自治州"), "延边朝鲜族")
        XCTAssertEqual(VenueSubmitRules.normalizeRegionName("市"), "市")
    }

    func testFindRegionOptionIndexMatchesExactThenNormalized() {
        let options = [
            VenueAreaOption(areaId: 0, parentId: 0, name: "暂无数据"),
            VenueAreaOption(areaId: 1, parentId: 0, name: "北京"),
            VenueAreaOption(areaId: 19, parentId: 0, name: "广东省"),
        ]

        XCTAssertNil(VenueSubmitRules.findRegionOptionIndex(options, name: "暂无数据"))
        XCTAssertEqual(VenueSubmitRules.findRegionOptionIndex(options, name: "北京"), 1)
        XCTAssertEqual(VenueSubmitRules.findRegionOptionIndex(options, name: "北京市"), 1)
        XCTAssertEqual(VenueSubmitRules.findRegionOptionIndex(options, name: "广东"), 2)
    }

    func testResolveRegionIndexesByNamesHandlesMunicipalityProvinceAndNoDistrict() async throws {
        let areaTree: [Int64: [VenueAreaOption]] = [
            0: [
                VenueAreaOption(areaId: 1, parentId: 0, name: "北京"),
                VenueAreaOption(areaId: 19, parentId: 0, name: "广东省"),
            ],
            1: [VenueAreaOption(areaId: 36, parentId: 1, name: "北京市")],
            36: [
                VenueAreaOption(areaId: 37, parentId: 36, name: "东城区"),
                VenueAreaOption(areaId: 38, parentId: 36, name: "朝阳区"),
            ],
            19: [
                VenueAreaOption(areaId: 231, parentId: 19, name: "深圳市"),
                VenueAreaOption(areaId: 246, parentId: 19, name: "东莞市"),
            ],
            231: [
                VenueAreaOption(areaId: 2100, parentId: 231, name: "罗湖区"),
                VenueAreaOption(areaId: 2101, parentId: 231, name: "南山区"),
            ],
            246: [VenueAreaOption.placeholder("暂无下级地区")],
        ]
        let loadOptions: (Int64) async throws -> [VenueAreaOption] = { areaTree[$0] ?? [] }

        let beijing = try await VenueSubmitRules.resolveRegionIndexesByNames(
            province: "北京市",
            city: "",
            district: "东城区",
            loadOptions: loadOptions
        )
        XCTAssertEqual(beijing, [0, 0, 0])

        let dongguan = try await VenueSubmitRules.resolveRegionIndexesByNames(
            province: "广东省",
            city: "东莞市",
            district: "南城街道",
            loadOptions: loadOptions
        )
        XCTAssertEqual(dongguan, [1, 1, 0])
    }

    private func rewardStatus(
        enabled: Bool,
        rewardDays: Int,
        status: String = "not_started"
    ) -> FavoriteVenueRewardStatus {
        FavoriteVenueRewardStatus(
            success: true,
            enabled: enabled,
            popupEnabled: true,
            rewardDays: rewardDays,
            newUserWindowDays: 7,
            status: status,
            memberExpiresAt: nil,
            submittedVenueId: nil,
            submittedVenueName: nil,
            rejectReason: nil
        )
    }
}
