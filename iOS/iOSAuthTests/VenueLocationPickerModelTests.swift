import Foundation
import XCTest
@testable import iOS

@MainActor
final class VenueLocationPickerModelTests: XCTestCase {
    func testVenueLocationFormatBuildsChineseAddressDeduplicatesMunicipalityAndPlaces() {
        let shanghaiParts = PlacemarkAddressParts(
            administrativeArea: "上海市",
            locality: "上海市",
            subLocality: "浦东新区",
            thoroughfare: "张江路",
            subThoroughfare: "88号",
            name: "星轨台球俱乐部"
        )
        XCTAssertEqual(VenueLocationFormat.address(from: shanghaiParts), "上海市浦东新区张江路88号")
        XCTAssertEqual(VenueLocationFormat.placeName(from: shanghaiParts, fallback: "未知"), "星轨台球俱乐部")

        let shenzhenParts = PlacemarkAddressParts(
            administrativeArea: "广东省",
            locality: "深圳市",
            subLocality: "南山区",
            thoroughfare: "科苑路8号",
            subThoroughfare: "8号",
            name: ""
        )
        XCTAssertEqual(VenueLocationFormat.address(from: shenzhenParts), "广东省深圳市南山区科苑路8号")
        XCTAssertEqual(VenueLocationFormat.placeName(from: shenzhenParts, fallback: "未知"), "科苑路8号")

        let coordA = Coordinate(latitude: 31.204, longitude: 121.602)
        let coordB = Coordinate(latitude: 31.20402, longitude: 121.60202)
        let deduplicated = VenueLocationFormat.deduplicate([
            MapPlaceItem(id: "1", name: "星轨台球", address: "张江路88号", coordinate: coordA, distanceMeters: 0, isPinnedAddress: false),
            MapPlaceItem(id: "2", name: "星轨台球", address: "张江路88号", coordinate: coordB, distanceMeters: 5, isPinnedAddress: false),
            MapPlaceItem(id: "3", name: "另一家店", address: "张江路90号", coordinate: coordA, distanceMeters: 10, isPinnedAddress: false),
            MapPlaceItem(id: "4", name: "无效点", address: "", coordinate: Coordinate(latitude: 0, longitude: 0), distanceMeters: nil, isPinnedAddress: false),
        ])
        XCTAssertEqual(deduplicated.map(\.id), ["1", "3"])
    }

    func testLoadInitialLocationUsesInitialThenCurrentLocationThenRegionHintThenFallback() async {
        // 1. 优先使用已有选点
        let search1 = StubVenueMapSearchService()
        search1.nearbyHandler = { center in
            [MapPlaceItem(id: "poi-1", name: "附近球房", address: "科苑路10号", coordinate: center, distanceMeters: 30, isPinnedAddress: false)]
        }
        let location1 = StubLocationProvider(result: .success(Coordinate(latitude: 39.9, longitude: 116.4)))
        let initial = PickedLocation(latitude: 22.54, longitude: 113.91, name: "星轨台球", address: "科苑路8号")
        let model1 = VenueLocationPickerModel(
            initial: initial,
            regionHint: "北京市",
            location: location1,
            searchService: search1
        )
        await model1.loadInitialLocation()
        XCTAssertEqual(location1.callCount, 0)
        XCTAssertEqual(model1.center, Coordinate(latitude: 22.54, longitude: 113.91))
        XCTAssertEqual(model1.nearbyItems.first?.name, "星轨台球")

        // 2. 无初始选点时使用当前定位
        let search2 = StubVenueMapSearchService()
        let location2 = StubLocationProvider(result: .success(Coordinate(latitude: 22.54, longitude: 113.91)))
        let model2 = VenueLocationPickerModel(location: location2, searchService: search2)
        await model2.loadInitialLocation()
        XCTAssertEqual(location2.callCount, 1)
        XCTAssertEqual(model2.center, Coordinate(latitude: 22.54, longitude: 113.91))

        // 3. 定位失败且有地区提示时搜索地区中心
        let search3 = StubVenueMapSearchService()
        search3.querySearchHandler = { query, _ in
            XCTAssertEqual(query, "广东省 深圳市 南山区")
            return [MapPlaceItem(id: "hint", name: "南山区", address: "广东省深圳市南山区", coordinate: Coordinate(latitude: 22.533, longitude: 113.930), distanceMeters: nil, isPinnedAddress: false)]
        }
        let model3 = VenueLocationPickerModel(
            regionHint: "广东省 深圳市 南山区",
            location: StubLocationProvider(result: .failure(.denied)),
            searchService: search3
        )
        await model3.loadInitialLocation()
        XCTAssertEqual(model3.center, Coordinate(latitude: 22.533, longitude: 113.930))

        // 4. 全部不可用时兜底上海市中心
        let search4 = StubVenueMapSearchService()
        let model4 = VenueLocationPickerModel(
            location: StubLocationProvider(result: .failure(.unavailable)),
            searchService: search4
        )
        await model4.loadInitialLocation()
        XCTAssertEqual(model4.center, VenueLocationPickerModel.fallbackCoordinate)
    }

    func testSearchAutocompleteAndSuggestionHandlesSingleAndMultipleResults() async {
        let search = StubVenueMapSearchService()
        let model = VenueLocationPickerModel(
            location: StubLocationProvider(result: .failure(.unavailable)),
            searchService: search
        )

        model.beginSearch()
        model.updateSearchQuery("星轨")
        XCTAssertEqual(search.autocompleteQueries, ["星轨"])

        let suggestion = MapSearchSuggestion(id: "s1", title: "星轨台球俱乐部", subtitle: "南山区科苑路8号")
        search.emitSuggestions([suggestion])
        XCTAssertEqual(model.suggestions, [suggestion])

        // 多结果：留在搜索结果页供用户选店
        let branchA = MapPlaceItem(id: "a", name: "星轨台球（科苑店）", address: "科苑路8号", coordinate: Coordinate(latitude: 22.54, longitude: 113.91), distanceMeters: 200, isPinnedAddress: false)
        let branchB = MapPlaceItem(id: "b", name: "星轨台球（后海店）", address: "后海路18号", coordinate: Coordinate(latitude: 22.52, longitude: 113.94), distanceMeters: 900, isPinnedAddress: false)
        search.suggestionSearchHandler = { _, _ in [branchA, branchB] }

        await model.selectSuggestion(suggestion)
        XCTAssertTrue(model.isSearchActive)
        XCTAssertEqual(model.searchResults, [branchA, branchB])

        // 单结果：直接飞往地图并置顶选中
        search.suggestionSearchHandler = { _, _ in [branchA] }
        await model.selectSuggestion(suggestion)
        XCTAssertFalse(model.isSearchActive)
        XCTAssertEqual(model.center, branchA.coordinate)
        XCTAssertEqual(model.nearbyItems.first?.id, branchA.id)
        XCTAssertEqual(model.selectedItemID, branchA.id)
    }

    func testSearchResultPinsVenueAndNearbyAddsOtherPlacesWithoutDuplicate() async {
        let search = StubVenueMapSearchService()
        let picked = MapPlaceItem(
            id: "target",
            name: "星轨台球",
            address: "广东省深圳市南山区科苑路8号",
            coordinate: Coordinate(latitude: 22.5400, longitude: 113.9100),
            distanceMeters: 100,
            isPinnedAddress: false
        )
        let duplicateNearby = MapPlaceItem(
            id: "dup",
            name: "星轨台球",
            address: "科苑路8号",
            coordinate: Coordinate(latitude: 22.54002, longitude: 113.91002),
            distanceMeters: 5,
            isPinnedAddress: false
        )
        let otherNearby = MapPlaceItem(
            id: "other",
            name: "旁边咖啡店",
            address: "科苑路10号",
            coordinate: Coordinate(latitude: 22.5410, longitude: 113.9110),
            distanceMeters: 150,
            isPinnedAddress: false
        )
        search.nearbyHandler = { _ in [duplicateNearby, otherNearby] }

        let model = VenueLocationPickerModel(
            location: StubLocationProvider(result: .failure(.unavailable)),
            searchService: search
        )
        await model.selectSearchResult(picked)

        XCTAssertEqual(model.nearbyItems.map(\.id), ["target", "other"])
        XCTAssertNil(model.nearbyItems.first?.distanceMeters)
        XCTAssertEqual(model.selectedItemID, "target")
        XCTAssertEqual(model.confirmSelection(), PickedLocation(
            latitude: 22.5400,
            longitude: 113.9100,
            name: "星轨台球",
            address: "广东省深圳市南山区科苑路8号"
        ))
    }

    func testCameraDragDebouncesAndDiscardsStaleNearbyResponses() async {
        let search = StubVenueMapSearchService()
        var firstContinuation: CheckedContinuation<[MapPlaceItem], Never>?
        var callCount = 0
        search.nearbyHandler = { center in
            callCount += 1
            if callCount == 1 {
                return await withCheckedContinuation { continuation in
                    firstContinuation = continuation
                }
            }
            return [MapPlaceItem(id: "fresh", name: "最新球馆", address: "新地址", coordinate: center, distanceMeters: 10, isPinnedAddress: false)]
        }

        let model = VenueLocationPickerModel(
            location: StubLocationProvider(result: .failure(.unavailable)),
            searchService: search,
            sleep: { _ in try await Task.sleep(nanoseconds: 10_000_000) }
        )

        model.handleCameraDidEnd(center: Coordinate(latitude: 22.54, longitude: 113.91))
        await waitUntil { firstContinuation != nil }

        // 第一次请求尚未返回时用户继续拖动到新位置
        model.handleCameraDidEnd(center: Coordinate(latitude: 22.56, longitude: 113.93))
        await waitUntil { model.nearbyItems.first?.id == "fresh" }

        // 放行过期请求，结果不能覆盖最新列表
        firstContinuation?.resume(returning: [
            MapPlaceItem(id: "stale", name: "过期球馆", address: "旧地址", coordinate: Coordinate(latitude: 22.54, longitude: 113.91), distanceMeters: 10, isPinnedAddress: false),
        ])
        try? await Task.sleep(nanoseconds: 30_000_000)
        XCTAssertEqual(model.nearbyItems.map(\.id), ["fresh"])
    }

    func testSelectNearbyItemMovesCameraWithoutRefreshingList() async {
        let search = StubVenueMapSearchService()
        var nearbyCalls = 0
        let first = MapPlaceItem(id: "1", name: "球馆A", address: "路1号", coordinate: Coordinate(latitude: 22.54, longitude: 113.91), distanceMeters: 10, isPinnedAddress: false)
        let second = MapPlaceItem(id: "2", name: "球馆B", address: "路2号", coordinate: Coordinate(latitude: 22.542, longitude: 113.912), distanceMeters: 250, isPinnedAddress: false)
        search.nearbyHandler = { _ in
            nearbyCalls += 1
            return [first, second]
        }

        let model = VenueLocationPickerModel(
            location: StubLocationProvider(result: .success(first.coordinate)),
            searchService: search,
            sleep: { _ in try await Task.sleep(nanoseconds: 10_000_000) }
        )
        await model.loadInitialLocation()
        XCTAssertEqual(nearbyCalls, 1)

        model.selectNearbyItem(second)
        // 模拟选中列表项触发的地图相机结束回调，不应再次刷新列表
        model.handleCameraDidEnd(center: second.coordinate)
        try? await Task.sleep(nanoseconds: 30_000_000)

        XCTAssertEqual(nearbyCalls, 1)
        XCTAssertEqual(model.selectedItemID, "2")
        XCTAssertEqual(model.center, second.coordinate)
    }

    func testLocateCurrentUserShowsPermissionGuidanceWhenDenied() async {
        let model = VenueLocationPickerModel(
            location: StubLocationProvider(result: .failure(.denied)),
            searchService: StubVenueMapSearchService()
        )

        await model.locateCurrentUser()

        XCTAssertEqual(model.notice, "定位权限未开启，可直接在上方搜索球馆或前往系统设置开启定位")
    }

    func testConfirmSelectionAvoidsPinnedPlaceholderNameAndFallsBackToCenter() async {
        let search = StubVenueMapSearchService()
        let pinCenter = Coordinate(latitude: 31.204, longitude: 121.602)
        search.reverseGeocodeHandler = { center in
            MapPlaceItem(
                id: "pinned",
                name: VenueLocationPickerModel.pinnedAddressTitle,
                address: "上海市浦东新区张江路88号",
                coordinate: center,
                distanceMeters: 0,
                isPinnedAddress: true
            )
        }

        let model = VenueLocationPickerModel(
            location: StubLocationProvider(result: .success(pinCenter)),
            searchService: search
        )
        await model.loadInitialLocation()

        // 选中逆地理兜底行时，名称留空（避免把「当前图钉位置」填入球馆名称），保留地址与坐标
        XCTAssertEqual(model.nearbyItems.first?.isPinnedAddress, true)
        XCTAssertEqual(model.confirmSelection(), PickedLocation(
            latitude: pinCenter.latitude,
            longitude: pinCenter.longitude,
            name: "",
            address: "上海市浦东新区张江路88号"
        ))

        // 无选中项时兜底返回当前中心坐标
        let emptyModel = VenueLocationPickerModel(
            location: StubLocationProvider(result: .failure(.unavailable)),
            searchService: StubVenueMapSearchService()
        )
        await emptyModel.loadInitialLocation()
        XCTAssertEqual(emptyModel.confirmSelection(), PickedLocation(
            latitude: VenueLocationPickerModel.fallbackCoordinate.latitude,
            longitude: VenueLocationPickerModel.fallbackCoordinate.longitude,
            name: "",
            address: ""
        ))
    }

    func testAddressFormattingDeduplicatesMunicipalityVariantsWithoutBreakingPrefectureCollisions() {
        let shanghaiShortFirst = PlacemarkAddressParts(
            administrativeArea: "上海",
            locality: "上海市",
            thoroughfare: "延安东路"
        )
        XCTAssertEqual(VenueLocationFormat.address(from: shanghaiShortFirst), "上海市延安东路")

        let shanghaiLongFirst = PlacemarkAddressParts(
            administrativeArea: "上海市",
            locality: "上海",
            thoroughfare: "延安东路"
        )
        XCTAssertEqual(VenueLocationFormat.address(from: shanghaiLongFirst), "上海市延安东路")

        let jilin = PlacemarkAddressParts(
            administrativeArea: "吉林省",
            locality: "吉林市",
            subLocality: "船营区",
            thoroughfare: "松江中路",
            subThoroughfare: "65号"
        )
        XCTAssertEqual(VenueLocationFormat.address(from: jilin), "吉林省吉林市船营区松江中路65号")

        let hotan = PlacemarkAddressParts(
            administrativeArea: "新疆维吾尔自治区",
            locality: "和田地区",
            subLocality: "和田市",
            thoroughfare: "迎宾路"
        )
        XCTAssertEqual(VenueLocationFormat.address(from: hotan), "新疆维吾尔自治区和田地区和田市迎宾路")
    }

    func testDetailTextHidesSubOneMeterDistanceAndPinnedAddressDistance() {
        let coord = Coordinate(latitude: 22.54, longitude: 113.91)
        let subMeter = MapPlaceItem(
            id: "1",
            name: "门口商铺",
            address: "广东深圳南新路",
            coordinate: coord,
            distanceMeters: 0.3,
            isPinnedAddress: false
        )
        XCTAssertEqual(VenueLocationFormat.detailText(for: subMeter), "广东深圳南新路")

        let roundedOneMeter = MapPlaceItem(
            id: "2",
            name: "门口商铺",
            address: "广东深圳南新路",
            coordinate: coord,
            distanceMeters: 0.6,
            isPinnedAddress: false
        )
        XCTAssertEqual(VenueLocationFormat.detailText(for: roundedOneMeter), "1m · 广东深圳南新路")

        let regular = MapPlaceItem(
            id: "3",
            name: "君亭酒店",
            address: "广东深圳南新路",
            coordinate: coord,
            distanceMeters: 155,
            isPinnedAddress: false
        )
        XCTAssertEqual(VenueLocationFormat.detailText(for: regular), "155m · 广东深圳南新路")

        let pinned = MapPlaceItem(
            id: "4",
            name: VenueLocationPickerModel.pinnedAddressTitle,
            address: "广东深圳深南大道辅路",
            coordinate: coord,
            distanceMeters: 12,
            isPinnedAddress: true
        )
        XCTAssertEqual(VenueLocationFormat.detailText(for: pinned), "广东深圳深南大道辅路")
    }

    func testInitialLoadIgnoresStaleFallbackCameraEventsDuringAndRightAfterLocationResolve() async {
        let shenzhen = Coordinate(latitude: 22.540796, longitude: 113.917176)
        let dragged = Coordinate(latitude: 22.560000, longitude: 113.930000)
        var locationContinuation: CheckedContinuation<Coordinate, Error>?
        let deferredLocation = DeferredLocationProvider {
            try await withCheckedThrowingContinuation { continuation in
                locationContinuation = continuation
            }
        }
        let search = StubVenueMapSearchService()
        search.nearbyHandler = { center in
            if VenueLocationFormat.distanceMeters(from: center, to: VenueLocationPickerModel.fallbackCoordinate) < 500 {
                return [MapPlaceItem(id: "sh", name: "上海野跃", address: "上海市延安东路", coordinate: center, distanceMeters: 10, isPinnedAddress: false)]
            }
            if VenueLocationFormat.distanceMeters(from: center, to: dragged) < 500 {
                return [MapPlaceItem(id: "drag", name: "拖动后地点", address: "南山区新地址", coordinate: center, distanceMeters: 10, isPinnedAddress: false)]
            }
            return [MapPlaceItem(id: "sz", name: "深圳君亭酒店", address: "广东深圳南新路", coordinate: center, distanceMeters: 10, isPinnedAddress: false)]
        }

        let model = VenueLocationPickerModel(
            location: deferredLocation,
            searchService: search,
            sleep: { _ in try await Task.sleep(nanoseconds: 10_000_000) }
        )

        let loadTask = Task { await model.loadInitialLocation() }
        await waitUntil { locationContinuation != nil }

        // 1. 定位解析期间地图初始位置触发兜底回调，必须被忽略
        model.handleCameraDidEnd(center: VenueLocationPickerModel.fallbackCoordinate)

        locationContinuation?.resume(returning: shenzhen)
        await loadTask.value

        // 2. 切到深圳后兜底上海的延迟相机回调到达，也不能覆盖深圳的 center 和列表
        model.handleCameraDidEnd(center: VenueLocationPickerModel.fallbackCoordinate)
        try? await Task.sleep(nanoseconds: 40_000_000)

        XCTAssertEqual(model.center, shenzhen)
        XCTAssertEqual(model.nearbyItems.map(\.id), ["sz"])

        // 3. 之后真正的手动拖图到新位置，应正常刷新列表
        model.handleCameraDidEnd(center: dragged)
        await waitUntil { model.nearbyItems.first?.id == "drag" }
        XCTAssertEqual(model.center, dragged)
    }
}

@MainActor
private final class DeferredLocationProvider: LocationProviding {
    private let loader: () async throws -> Coordinate

    init(loader: @escaping () async throws -> Coordinate) {
        self.loader = loader
    }

    func currentLocation() async throws -> Coordinate {
        try await loader()
    }
}

@MainActor
private final class StubVenueMapSearchService: VenueMapSearching {
    var onSuggestionsChanged: (([MapSearchSuggestion]) -> Void)?
    private(set) var autocompleteQueries: [String] = []
    var suggestionSearchHandler: ((MapSearchSuggestion, Coordinate) async throws -> [MapPlaceItem])?
    var querySearchHandler: ((String, Coordinate) async throws -> [MapPlaceItem])?
    var nearbyHandler: ((Coordinate) async throws -> [MapPlaceItem])?
    var reverseGeocodeHandler: ((Coordinate) async -> MapPlaceItem?)?

    func emitSuggestions(_ suggestions: [MapSearchSuggestion]) {
        onSuggestionsChanged?(suggestions)
    }

    func updateAutocomplete(query: String, regionCenter: Coordinate) {
        autocompleteQueries.append(query)
    }

    func cancelAutocomplete() {}

    func search(suggestion: MapSearchSuggestion, regionCenter: Coordinate) async throws -> [MapPlaceItem] {
        try await suggestionSearchHandler?(suggestion, regionCenter) ?? []
    }

    func search(query: String, regionCenter: Coordinate) async throws -> [MapPlaceItem] {
        try await querySearchHandler?(query, regionCenter) ?? []
    }

    func nearbyPlaces(around center: Coordinate) async throws -> [MapPlaceItem] {
        try await nearbyHandler?(center) ?? []
    }

    func reverseGeocode(center: Coordinate) async -> MapPlaceItem? {
        await reverseGeocodeHandler?(center)
    }
}
