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
            longitude: nil
        ))

        let object = try XCTUnwrap(
            JSONSerialization.jsonObject(with: JSONEncoder().encode(payload)) as? [String: Any]
        )
        XCTAssertEqual(Set(object.keys), ["name", "city", "district", "address"])
    }

    func testBuildVenueSubmitPayloadAddsPickedCoordinatesWhenLocationIsValid() {
        var form = VenueSubmitForm()
        form.name = "星轨台球"
        form.city = "上海市"
        form.district = "浦东新区"
        form.address = "世纪大道 100 号"
        form.location = PickedLocation(
            latitude: 31.234583,
            longitude: 121.507572,
            name: "星轨台球",
            address: "上海市浦东新区世纪大道100号"
        )

        XCTAssertEqual(VenueSubmitRules.payload(form), VenueSubmitPayload(
            name: "星轨台球",
            city: "上海市",
            district: "浦东新区",
            address: "世纪大道 100 号",
            latitude: 31.234583,
            longitude: 121.507572
        ))
    }

    func testBuildVenueSubmitPayloadDropsInvalidPickedCoordinates() {
        let base = VenueSubmitPayload(
            name: "星轨台球",
            city: "上海市",
            district: "浦东新区",
            address: "世纪大道 100 号",
            latitude: nil,
            longitude: nil
        )

        var form = VenueSubmitForm()
        form.name = "星轨台球"
        form.city = "上海市"
        form.district = "浦东新区"
        form.address = "世纪大道 100 号"

        XCTAssertEqual(VenueSubmitRules.payload(form), base)

        form.location = PickedLocation(latitude: 0, longitude: 0, name: "", address: "")
        XCTAssertEqual(VenueSubmitRules.payload(form), base)

        form.location = PickedLocation(latitude: .nan, longitude: 121.5, name: "", address: "")
        XCTAssertEqual(VenueSubmitRules.payload(form), base)

        form.location = PickedLocation(latitude: 31.2, longitude: .infinity, name: "", address: "")
        XCTAssertEqual(VenueSubmitRules.payload(form), base)
    }

    func testNormalizePickedLocationOnlyKeepsFiniteNonZeroCoordinates() {
        XCTAssertEqual(
            VenueSubmitRules.normalizePickedLocation(
                latitude: 31.234583,
                longitude: 121.507572,
                name: " 星轨台球 ",
                address: " 世纪大道100号 "
            ),
            PickedLocation(latitude: 31.234583, longitude: 121.507572, name: "星轨台球", address: "世纪大道100号")
        )

        XCTAssertNil(VenueSubmitRules.normalizePickedLocation(latitude: nil, longitude: nil))
        XCTAssertNil(VenueSubmitRules.normalizePickedLocation(latitude: 0, longitude: 121.5))
        XCTAssertNil(VenueSubmitRules.normalizePickedLocation(latitude: 31.2, longitude: 0))
        XCTAssertNil(VenueSubmitRules.normalizePickedLocation(latitude: .nan, longitude: 121.5))
    }

    func testStripRegionPrefixRemovesLeadingRegionNamesOnceEach() {
        XCTAssertEqual(
            VenueSubmitRules.stripRegionPrefix("上海市浦东新区世纪大道100号", regionNames: ["上海市", "上海市", "浦东新区"]),
            "世纪大道100号"
        )
        XCTAssertEqual(
            VenueSubmitRules.stripRegionPrefix("广东省深圳市南山区科苑路8号", regionNames: ["广东省", "深圳市", "南山区"]),
            "科苑路8号"
        )
        XCTAssertEqual(
            VenueSubmitRules.stripRegionPrefix("科苑路8号", regionNames: ["广东省", "深圳市", "南山区"]),
            "科苑路8号"
        )
    }

    func testStripRegionPrefixPrefersLongerRegionNamesForMunicipalities() {
        let shanghai = ["上海", "上海市", "浦东新区"]
        let beijing = ["北京", "北京市", "朝阳区"]

        XCTAssertEqual(
            VenueSubmitRules.stripRegionPrefix("上海市浦东新区世纪大道100号", regionNames: shanghai),
            "世纪大道100号"
        )
        XCTAssertEqual(
            VenueSubmitRules.stripRegionPrefix("北京市朝阳区建国路88号", regionNames: beijing),
            "建国路88号"
        )
        XCTAssertEqual(
            VenueSubmitRules.stripRegionPrefix("浦东新区世纪大道100号", regionNames: shanghai),
            "世纪大道100号"
        )
        XCTAssertEqual(
            VenueSubmitRules.stripRegionPrefix("上海市浦东新区世纪大道100号", regionNames: []),
            "上海市浦东新区世纪大道100号"
        )
    }

    func testResolveBarCopyGuidesMissingFieldsAndOmitsDuplicateRewardTip() {
        XCTAssertEqual(
            VenueSubmitRules.resolveBarCopy(
                missingRequiredLabels: [],
                rewardStatus: rewardStatus(enabled: true, rewardDays: 30, status: "not_started")
            ),
            VenueSubmitBarCopy(title: "确认常玩球馆后提交", tip: "")
        )

        XCTAssertEqual(
            VenueSubmitRules.resolveBarCopy(missingRequiredLabels: [], rewardStatus: nil),
            VenueSubmitBarCopy(title: "确认常玩球馆后提交", tip: "")
        )

        XCTAssertEqual(
            VenueSubmitRules.resolveBarCopy(
                missingRequiredLabels: [],
                rewardStatus: rewardStatus(enabled: true, rewardDays: 30, status: "reward_granted")
            ),
            VenueSubmitBarCopy(title: "确认常玩球馆后提交", tip: "")
        )

        XCTAssertEqual(
            VenueSubmitRules.resolveBarCopy(
                missingRequiredLabels: ["球馆名称", "详细地址"],
                rewardStatus: rewardStatus(enabled: true, rewardDays: 30)
            ),
            VenueSubmitBarCopy(title: "还有 2 项未填写", tip: "请先填写：球馆名称、详细地址")
        )
    }

    func testResolveIntroUsesConfiguredRewardDurationOnlyWhenClaimable() {
        let claimable = VenueSubmitRules.resolveIntro(rewardStatus(enabled: true, rewardDays: 14, status: "not_started"))
        XCTAssertEqual(claimable.title, "免费领取 14 天VIP")
        XCTAssertTrue(claimable.desc.contains("VIP"))

        XCTAssertEqual(
            VenueSubmitRules.resolveIntro(rewardStatus(enabled: false, rewardDays: 30, status: "not_started")).title,
            "提交常去球馆"
        )
        XCTAssertFalse(
            VenueSubmitRules.resolveIntro(rewardStatus(enabled: true, rewardDays: 30, status: "reward_granted"))
                .desc
                .contains("VIP")
        )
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

    func testBuildVenueRegionSelectionKeepsCityWhenDistrictIsAbsent() {
        let selection = VenueSubmitRules.regionSelection([
            VenueAreaOption(areaId: 1, parentId: 0, name: "北京"),
            VenueAreaOption(areaId: 36, parentId: 1, name: "北京市"),
        ])

        XCTAssertEqual(selection, VenueRegionSelection(
            areaIds: [1, 36],
            regionText: "北京 北京市",
            city: "北京市",
            district: ""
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

        let shenzhen = try await VenueSubmitRules.resolveRegionIndexesByNames(
            province: "广东省",
            city: "深圳市",
            district: "南山区",
            loadOptions: loadOptions
        )
        XCTAssertEqual(shenzhen, [1, 0, 1])

        let missingDistrict = try await VenueSubmitRules.resolveRegionIndexesByNames(
            province: "广东省",
            city: "深圳市",
            district: "不存在区",
            loadOptions: loadOptions
        )
        XCTAssertNil(missingDistrict)

        let dongguan = try await VenueSubmitRules.resolveRegionIndexesByNames(
            province: "广东省",
            city: "东莞市",
            district: "南城街道",
            loadOptions: loadOptions
        )
        XCTAssertEqual(dongguan, [1, 1, 0])

        let missingProvince = try await VenueSubmitRules.resolveRegionIndexesByNames(
            province: "不存在省",
            city: "某市",
            district: "某区",
            loadOptions: loadOptions
        )
        XCTAssertNil(missingProvince)
    }

    func testResolveRegionFromAddressHandlesMunicipalityCountryPrefixSuffixVariantsAndCollisions() async throws {
        let loadOptions = extendedAreaLoader()

        let shanghai = try await VenueSubmitRules.resolveRegionFromAddress(
            "上海市浦东新区张江镇祖冲之路2288弄展讯中心2幢102A",
            loadOptions: loadOptions
        )
        XCTAssertEqual(shanghai?.indexes, [1, 0, 0])
        XCTAssertEqual(shanghai?.matchedPrefixes, ["上海", "上海市", "浦东新区"])

        let shenzhen = try await VenueSubmitRules.resolveRegionFromAddress(
            "中国广东省深圳市南山区科苑路8号",
            loadOptions: loadOptions
        )
        XCTAssertEqual(shenzhen?.indexes, [3, 0, 1])
        XCTAssertEqual(shenzhen?.matchedPrefixes, ["广东省", "深圳市", "南山区"])

        let dongguan = try await VenueSubmitRules.resolveRegionFromAddress(
            "广东省东莞市南城街道鸿福路100号",
            loadOptions: loadOptions
        )
        XCTAssertEqual(dongguan?.indexes, [3, 1, 0])
        XCTAssertEqual(dongguan?.matchedPrefixes, ["广东省", "东莞市"])

        let chongming = try await VenueSubmitRules.resolveRegionFromAddress(
            "上海市崇明区城桥镇八一路1号",
            loadOptions: loadOptions
        )
        XCTAssertEqual(chongming?.indexes, [1, 0, 1])
        XCTAssertEqual(chongming?.matchedPrefixes, ["上海", "上海市", "崇明县", "崇明区"])

        let hotanCity = try await VenueSubmitRules.resolveRegionFromAddress(
            "新疆维吾尔自治区和田地区和田市迎宾路1号",
            loadOptions: loadOptions
        )
        XCTAssertEqual(hotanCity?.indexes, [4, 0, 0])

        let hotanCounty = try await VenueSubmitRules.resolveRegionFromAddress(
            "新疆维吾尔自治区和田地区和田县巴格其镇1号",
            loadOptions: loadOptions
        )
        XCTAssertEqual(hotanCounty?.indexes, [4, 0, 1])

        // 不允许裸区名误匹配道路名
        let road = try await VenueSubmitRules.resolveRegionFromAddress(
            "广东省深圳市南山路88号",
            loadOptions: loadOptions
        )
        XCTAssertNil(road?.indexes)
        XCTAssertEqual(road?.partialIndexes, [3, 0])
        XCTAssertEqual(road?.remainingAddress, "南山路88号")
    }

    func testResolveLocationRegionSkipsReverseGeocodeWhenAddressResolvesAndFallsBackSafely() async {
        let loadOptions = extendedAreaLoader()
        var reverseCalls = 0

        let direct = await VenueSubmitRules.resolveLocationRegion(
            address: "上海市浦东新区张江镇祖冲之路2288弄展讯中心2幢102A",
            latitude: 31.204,
            longitude: 121.602,
            loadOptions: loadOptions,
            reverseGeocode: { _ in
                reverseCalls += 1
                return nil
            }
        )
        XCTAssertEqual(reverseCalls, 0)
        XCTAssertEqual(direct, ResolvedLocationRegion(
            indexes: [1, 0, 0],
            matchedPrefixes: ["上海", "上海市", "浦东新区"]
        ))

        let fallback = await VenueSubmitRules.resolveLocationRegion(
            address: "张江镇祖冲之路2288弄",
            latitude: 31.204,
            longitude: 121.602,
            loadOptions: loadOptions,
            reverseGeocode: { _ in
                VenueReverseRegion(province: "上海市", city: "", district: "浦东新区")
            }
        )
        XCTAssertEqual(fallback, ResolvedLocationRegion(
            indexes: [1, 0, 0],
            matchedPrefixes: ["上海市", "浦东新区"]
        ))

        let failed = await VenueSubmitRules.resolveLocationRegion(
            address: "浙江省杭州市下沙路100号",
            latitude: 30.3,
            longitude: 120.3,
            loadOptions: loadOptions,
            reverseGeocode: { _ in nil }
        )
        XCTAssertNil(failed)

        let otherDistrict = await VenueSubmitRules.resolveLocationRegion(
            address: "浙江省杭州市钱塘区下沙街道学林街1号",
            latitude: 30.3,
            longitude: 120.3,
            loadOptions: loadOptions,
            reverseGeocode: { _ in nil }
        )
        XCTAssertEqual(otherDistrict, ResolvedLocationRegion(
            indexes: [2, 0, 1],
            matchedPrefixes: ["浙江省", "杭州市"]
        ))
    }

    func testResolvePickedDetailAddressStripsRegionPrefixesAndFallsBack() {
        XCTAssertEqual(
            VenueSubmitRules.resolvePickedDetailAddress(
                PickedLocation(
                    latitude: 31.2,
                    longitude: 121.6,
                    name: "球引力自助台球馆",
                    address: "上海市浦东新区张江镇祖冲之路2288弄展讯中心2幢102A"
                ),
                regionNames: ["上海", "上海市", "浦东新区"]
            ),
            "张江镇祖冲之路2288弄展讯中心2幢102A"
        )

        XCTAssertEqual(
            VenueSubmitRules.resolvePickedDetailAddress(
                PickedLocation(latitude: 31.6, longitude: 121.4, name: "某台球馆", address: "中国上海市崇明区城桥镇八一路1号"),
                regionNames: ["上海", "上海市", "崇明县"],
                extraPrefixes: ["崇明区"]
            ),
            "城桥镇八一路1号"
        )

        XCTAssertEqual(
            VenueSubmitRules.resolvePickedDetailAddress(
                PickedLocation(latitude: 31.2, longitude: 121.6, name: "未知区球馆", address: "中国某省某市某路88号"),
                regionNames: []
            ),
            "某省某市某路88号"
        )

        XCTAssertEqual(
            VenueSubmitRules.resolvePickedDetailAddress(
                PickedLocation(latitude: 31.2, longitude: 121.6, name: "仅行政区中心点", address: "上海市浦东新区"),
                regionNames: ["上海", "上海市", "浦东新区"]
            ),
            "仅行政区中心点"
        )
    }

    func testShouldAutoFillValuePreservesManualEdits() {
        XCTAssertTrue(VenueSubmitRules.shouldAutoFillValue(current: "", lastAutoFilled: ""))
        XCTAssertTrue(VenueSubmitRules.shouldAutoFillValue(current: "  ", lastAutoFilled: "旧球馆"))
        XCTAssertTrue(VenueSubmitRules.shouldAutoFillValue(current: "球引力自助台球馆", lastAutoFilled: "球引力自助台球馆"))
        XCTAssertFalse(VenueSubmitRules.shouldAutoFillValue(current: "球引力自助台球馆（张江店）", lastAutoFilled: "球引力自助台球馆"))
    }

    private func extendedAreaLoader() -> (Int64) async throws -> [VenueAreaOption] {
        let tree: [Int64: [VenueAreaOption]] = [
            0: [
                VenueAreaOption(areaId: 1, parentId: 0, name: "北京"),
                VenueAreaOption(areaId: 9, parentId: 0, name: "上海"),
                VenueAreaOption(areaId: 11, parentId: 0, name: "浙江省"),
                VenueAreaOption(areaId: 19, parentId: 0, name: "广东省"),
                VenueAreaOption(areaId: 31, parentId: 0, name: "新疆维吾尔自治区"),
            ],
            1: [VenueAreaOption(areaId: 36, parentId: 1, name: "北京市")],
            36: [
                VenueAreaOption(areaId: 37, parentId: 36, name: "东城区"),
                VenueAreaOption(areaId: 38, parentId: 36, name: "朝阳区"),
            ],
            9: [VenueAreaOption(areaId: 109, parentId: 9, name: "上海市")],
            109: [
                VenueAreaOption(areaId: 121, parentId: 109, name: "浦东新区"),
                VenueAreaOption(areaId: 129, parentId: 109, name: "崇明县"),
                VenueAreaOption(areaId: 130, parentId: 109, name: "其它区"),
            ],
            11: [VenueAreaOption(areaId: 131, parentId: 11, name: "杭州市")],
            131: [
                VenueAreaOption(areaId: 1101, parentId: 131, name: "西湖区"),
                VenueAreaOption(areaId: 1109, parentId: 131, name: "其它区"),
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
            31: [VenueAreaOption(areaId: 370, parentId: 31, name: "和田地区")],
            370: [
                VenueAreaOption(areaId: 3701, parentId: 370, name: "和田市"),
                VenueAreaOption(areaId: 3702, parentId: 370, name: "和田县"),
            ],
        ]
        return { tree[$0] ?? [] }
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
