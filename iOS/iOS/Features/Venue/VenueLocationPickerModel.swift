import Combine
import CoreLocation
import Foundation
import MapKit
import SwiftUI

struct MapSearchSuggestion: Equatable, Identifiable {
    let id: String
    let title: String
    let subtitle: String
}

struct MapPlaceItem: Equatable, Identifiable {
    let id: String
    let name: String
    let address: String
    let coordinate: Coordinate
    let distanceMeters: Double?
    let isPinnedAddress: Bool
}

struct PlacemarkAddressParts: Equatable {
    let administrativeArea: String
    let locality: String
    let subLocality: String
    let thoroughfare: String
    let subThoroughfare: String
    let formattedTitle: String
    let name: String

    init(
        administrativeArea: String = "",
        locality: String = "",
        subLocality: String = "",
        thoroughfare: String = "",
        subThoroughfare: String = "",
        formattedTitle: String = "",
        name: String = ""
    ) {
        self.administrativeArea = administrativeArea
        self.locality = locality
        self.subLocality = subLocality
        self.thoroughfare = thoroughfare
        self.subThoroughfare = subThoroughfare
        self.formattedTitle = formattedTitle
        self.name = name
    }

    init(placemark: CLPlacemark) {
        self.init(
            administrativeArea: placemark.administrativeArea ?? "",
            locality: placemark.locality ?? "",
            subLocality: placemark.subLocality ?? "",
            thoroughfare: placemark.thoroughfare ?? "",
            subThoroughfare: placemark.subThoroughfare ?? "",
            formattedTitle: "",
            name: placemark.name ?? ""
        )
    }

    init(mapItem: MKMapItem) {
        let placemark = mapItem.placemark
        self.init(
            administrativeArea: placemark.administrativeArea ?? "",
            locality: placemark.locality ?? "",
            subLocality: placemark.subLocality ?? "",
            thoroughfare: placemark.thoroughfare ?? "",
            subThoroughfare: placemark.subThoroughfare ?? "",
            formattedTitle: placemark.title ?? "",
            name: mapItem.name ?? placemark.name ?? ""
        )
    }
}

enum VenueLocationFormat {
    static func isValid(_ coordinate: Coordinate) -> Bool {
        coordinate.latitude.isFinite
            && coordinate.longitude.isFinite
            && coordinate.latitude != 0
            && coordinate.longitude != 0
    }

    static func distanceMeters(from: Coordinate, to: Coordinate) -> Double {
        let start = CLLocation(latitude: from.latitude, longitude: from.longitude)
        let end = CLLocation(latitude: to.latitude, longitude: to.longitude)
        return start.distance(from: end)
    }

    static func streetAddress(from parts: PlacemarkAddressParts) -> String {
        let thoroughfare = trim(parts.thoroughfare)
        let subThoroughfare = trim(parts.subThoroughfare)
        if thoroughfare.isEmpty { return subThoroughfare }
        if subThoroughfare.isEmpty || thoroughfare.hasSuffix(subThoroughfare) {
            return thoroughfare
        }
        return thoroughfare + subThoroughfare
    }

    static func address(from parts: PlacemarkAddressParts) -> String {
        let admin = trim(parts.administrativeArea)
        let locality = trim(parts.locality)
        let subLocality = trim(parts.subLocality)
        let street = streetAddress(from: parts)

        var segments: [String] = []
        for segment in [admin, locality, subLocality] where !segment.isEmpty {
            if let last = segments.last, isSameRegionSegment(last, segment) {
                if segment.count > last.count {
                    segments[segments.count - 1] = segment
                }
            } else {
                segments.append(segment)
            }
        }
        if !street.isEmpty {
            segments.append(street)
        } else {
            let formatted = VenueSubmitRules.stripCountryPrefix(parts.formattedTitle)
            if !formatted.isEmpty {
                return formatted
            }
        }
        return segments.joined()
    }

    static func detailText(for item: MapPlaceItem) -> String? {
        var parts: [String] = []
        if !item.isPinnedAddress,
           let meters = item.distanceMeters,
           meters.isFinite,
           meters.rounded() >= 1 {
            parts.append(VenueDistance.format(meters))
        }
        let cleanAddress = trim(item.address)
        if !cleanAddress.isEmpty {
            parts.append(cleanAddress)
        }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    static func placeName(from parts: PlacemarkAddressParts, fallback: String) -> String {
        let direct = trim(parts.name)
        if !direct.isEmpty { return direct }
        let street = streetAddress(from: parts)
        if !street.isEmpty { return street }
        let subLocality = trim(parts.subLocality)
        if !subLocality.isEmpty { return subLocality }
        return trim(fallback)
    }

    static func deduplicate(_ items: [MapPlaceItem]) -> [MapPlaceItem] {
        var kept: [MapPlaceItem] = []
        for item in items where isValid(item.coordinate) {
            let cleanName = trim(item.name)
            let isDuplicate = kept.contains { existing in
                let existingName = trim(existing.name)
                guard !cleanName.isEmpty, cleanName == existingName else { return false }
                return distanceMeters(from: existing.coordinate, to: item.coordinate) <= 15
            }
            if !isDuplicate {
                kept.append(item)
            }
        }
        return kept
    }

    private static func isSameRegionSegment(_ lhs: String, _ rhs: String) -> Bool {
        if lhs == rhs { return true }
        let lhsRoot = VenueSubmitRules.normalizeRegionName(lhs)
        let rhsRoot = VenueSubmitRules.normalizeRegionName(rhs)
        guard !lhsRoot.isEmpty, lhsRoot == rhsRoot else { return false }
        let allowed = [lhsRoot, "\(lhsRoot)市"]
        return allowed.contains(lhs) && allowed.contains(rhs)
    }

    private static func trim(_ value: String) -> String {
        value.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

@MainActor
protocol VenueMapSearching: AnyObject {
    var onSuggestionsChanged: (([MapSearchSuggestion]) -> Void)? { get set }
    func updateAutocomplete(query: String, regionCenter: Coordinate)
    func cancelAutocomplete()
    func search(suggestion: MapSearchSuggestion, regionCenter: Coordinate) async throws -> [MapPlaceItem]
    func search(query: String, regionCenter: Coordinate) async throws -> [MapPlaceItem]
    func nearbyPlaces(around center: Coordinate) async throws -> [MapPlaceItem]
    func reverseGeocode(center: Coordinate) async -> MapPlaceItem?
}

@MainActor
final class MapKitVenueSearchService: NSObject, VenueMapSearching {
    var onSuggestionsChanged: (([MapSearchSuggestion]) -> Void)?

    private let completer = MKLocalSearchCompleter()
    private let geocoder = CLGeocoder()
    private var completions: [String: MKLocalSearchCompletion] = [:]
    private var activeQuerySearch: MKLocalSearch?
    private var activeNearbySearch: MKLocalSearch?

    override init() {
        super.init()
        completer.delegate = self
        completer.resultTypes = [.pointOfInterest, .address, .query]
    }

    func updateAutocomplete(query: String, regionCenter: Coordinate) {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            cancelAutocomplete()
            return
        }
        if VenueLocationFormat.isValid(regionCenter) {
            completer.region = MKCoordinateRegion(
                center: CLLocationCoordinate2D(latitude: regionCenter.latitude, longitude: regionCenter.longitude),
                span: MKCoordinateSpan(latitudeDelta: 0.3, longitudeDelta: 0.3)
            )
        }
        completer.queryFragment = trimmed
    }

    func cancelAutocomplete() {
        completer.cancel()
        completions = [:]
        onSuggestionsChanged?([])
    }

    func search(suggestion: MapSearchSuggestion, regionCenter: Coordinate) async throws -> [MapPlaceItem] {
        let request: MKLocalSearch.Request
        if let completion = completions[suggestion.id] {
            request = MKLocalSearch.Request(completion: completion)
        } else {
            request = MKLocalSearch.Request()
            let combined = [suggestion.title, suggestion.subtitle]
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
                .joined(separator: " ")
            request.naturalLanguageQuery = combined.isEmpty ? suggestion.title : combined
            if VenueLocationFormat.isValid(regionCenter) {
                request.region = MKCoordinateRegion(
                    center: CLLocationCoordinate2D(latitude: regionCenter.latitude, longitude: regionCenter.longitude),
                    span: MKCoordinateSpan(latitudeDelta: 0.3, longitudeDelta: 0.3)
                )
            }
        }
        return try await performQuerySearch(request, referenceCenter: regionCenter)
    }

    func search(query: String, regionCenter: Coordinate) async throws -> [MapPlaceItem] {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return [] }
        let request = MKLocalSearch.Request()
        request.naturalLanguageQuery = trimmed
        if VenueLocationFormat.isValid(regionCenter) {
            request.region = MKCoordinateRegion(
                center: CLLocationCoordinate2D(latitude: regionCenter.latitude, longitude: regionCenter.longitude),
                span: MKCoordinateSpan(latitudeDelta: 0.3, longitudeDelta: 0.3)
            )
        }
        return try await performQuerySearch(request, referenceCenter: regionCenter)
    }

    func nearbyPlaces(around center: Coordinate) async throws -> [MapPlaceItem] {
        guard VenueLocationFormat.isValid(center) else { return [] }
        activeNearbySearch?.cancel()

        let request = MKLocalPointsOfInterestRequest(
            center: CLLocationCoordinate2D(latitude: center.latitude, longitude: center.longitude),
            radius: 500
        )
        let search = MKLocalSearch(request: request)
        activeNearbySearch = search

        do {
            let response = try await search.start()
            return response.mapItems
                .compactMap { makePlaceItem(from: $0, referenceCenter: center) }
                .sorted { ($0.distanceMeters ?? .greatestFiniteMagnitude) < ($1.distanceMeters ?? .greatestFiniteMagnitude) }
        } catch {
            if Self.isIgnorableSearchError(error) {
                return []
            }
            throw error
        }
    }

    func reverseGeocode(center: Coordinate) async -> MapPlaceItem? {
        guard VenueLocationFormat.isValid(center) else { return nil }
        geocoder.cancelGeocode()

        // 中国大陆 MapKit 中心坐标为 GCJ-02，CLGeocoder 预期 WGS-84，先反算避免 ~500m 双重偏移。
        let wgs = GCJ02.inverse(center)
        let location = CLLocation(latitude: wgs.latitude, longitude: wgs.longitude)
        guard let placemark = try? await geocoder.reverseGeocodeLocation(location).first else {
            return nil
        }

        let parts = PlacemarkAddressParts(placemark: placemark)
        let address = VenueLocationFormat.address(from: parts)
        let displayAddress = address.isEmpty
            ? VenueLocationFormat.placeName(from: parts, fallback: "")
            : address
        guard !displayAddress.isEmpty else { return nil }

        return MapPlaceItem(
            id: String(format: "pinned-%.6f-%.6f", center.latitude, center.longitude),
            name: VenueLocationPickerModel.pinnedAddressTitle,
            address: displayAddress,
            coordinate: center,
            distanceMeters: 0,
            isPinnedAddress: true
        )
    }

    private func performQuerySearch(
        _ request: MKLocalSearch.Request,
        referenceCenter: Coordinate
    ) async throws -> [MapPlaceItem] {
        activeQuerySearch?.cancel()
        let search = MKLocalSearch(request: request)
        activeQuerySearch = search

        do {
            let response = try await search.start()
            return response.mapItems.compactMap { makePlaceItem(from: $0, referenceCenter: referenceCenter) }
        } catch {
            if Self.isPlacemarkNotFound(error) {
                return []
            }
            throw error
        }
    }

    private func makePlaceItem(from mapItem: MKMapItem, referenceCenter: Coordinate) -> MapPlaceItem? {
        let raw = mapItem.placemark.coordinate
        let coordinate = Coordinate(latitude: raw.latitude, longitude: raw.longitude)
        guard VenueLocationFormat.isValid(coordinate) else { return nil }

        let parts = PlacemarkAddressParts(mapItem: mapItem)
        let name = VenueLocationFormat.placeName(from: parts, fallback: "未知地点")
        let address = VenueLocationFormat.address(from: parts)
        let distance = VenueLocationFormat.isValid(referenceCenter)
            ? VenueLocationFormat.distanceMeters(from: referenceCenter, to: coordinate)
            : nil

        return MapPlaceItem(
            id: String(format: "%@-%.6f-%.6f", name, coordinate.latitude, coordinate.longitude),
            name: name,
            address: address,
            coordinate: coordinate,
            distanceMeters: distance,
            isPinnedAddress: false
        )
    }

    private static func isPlacemarkNotFound(_ error: Error) -> Bool {
        let nsError = error as NSError
        return nsError.domain == MKError.errorDomain && nsError.code == MKError.Code.placemarkNotFound.rawValue
    }

    private static func isIgnorableSearchError(_ error: Error) -> Bool {
        if error is CancellationError { return true }
        return isPlacemarkNotFound(error)
    }
}

extension MapKitVenueSearchService: MKLocalSearchCompleterDelegate {
    nonisolated func completerDidUpdateResults(_ completer: MKLocalSearchCompleter) {
        let raw = completer.results
        MainActor.assumeIsolated {
            var nextCompletions: [String: MKLocalSearchCompletion] = [:]
            var items: [MapSearchSuggestion] = []
            for (index, completion) in raw.enumerated() {
                let id = "\(index)|\(completion.title)|\(completion.subtitle)"
                nextCompletions[id] = completion
                items.append(MapSearchSuggestion(
                    id: id,
                    title: completion.title,
                    subtitle: completion.subtitle
                ))
            }
            self.completions = nextCompletions
            self.onSuggestionsChanged?(items)
        }
    }

    nonisolated func completer(_ completer: MKLocalSearchCompleter, didFailWithError error: Error) {
        MainActor.assumeIsolated {
            self.completions = [:]
            self.onSuggestionsChanged?([])
        }
    }
}

@MainActor
final class VenueLocationPickerModel: ObservableObject {
    static let pinnedAddressTitle = "当前图钉位置"
    /// 没有已选点、定位失败且无地区提示时从上海市中心兜底。
    static let fallbackCoordinate = Coordinate(latitude: 31.2304, longitude: 121.4737)

    @Published var position: MapCameraPosition
    @Published private(set) var center: Coordinate
    @Published private(set) var searchQuery = ""
    @Published private(set) var isSearchActive = false
    @Published private(set) var suggestions: [MapSearchSuggestion] = []
    @Published private(set) var searchResults: [MapPlaceItem] = []
    @Published private(set) var isSearching = false
    @Published private(set) var searchNotice: String?
    @Published private(set) var nearbyItems: [MapPlaceItem] = []
    @Published private(set) var selectedItemID: String?
    @Published private(set) var isLoadingNearby = false
    @Published private(set) var isLocating = false
    @Published private(set) var notice: String?

    private let initialLocation: PickedLocation?
    private let regionHint: String
    private let location: any LocationProviding
    private let searchService: any VenueMapSearching
    private let sleep: (UInt64) async throws -> Void

    private var didLoad = false
    private var isResolvingInitialLocation = false
    private var suppressedCameraTarget: Coordinate?
    private var suppressedPreviousCenter: Coordinate?
    private var debounceTask: Task<Void, Never>?
    private var nearbyRequestID = 0
    private var searchRequestID = 0

    init(
        initial: PickedLocation? = nil,
        regionHint: String = "",
        location: (any LocationProviding)? = nil,
        searchService: (any VenueMapSearching)? = nil,
        sleep: @escaping (UInt64) async throws -> Void = { try await Task.sleep(nanoseconds: $0) }
    ) {
        let normalizedInitial = initial.flatMap {
            VenueSubmitRules.normalizePickedLocation(
                latitude: $0.latitude,
                longitude: $0.longitude,
                name: $0.name,
                address: $0.address
            )
        }
        self.initialLocation = normalizedInitial
        self.regionHint = regionHint.trimmingCharacters(in: .whitespacesAndNewlines)
        self.location = location ?? SystemLocationProvider()
        let service = searchService ?? MapKitVenueSearchService()
        self.searchService = service
        self.sleep = sleep

        let start = normalizedInitial.map { Coordinate(latitude: $0.latitude, longitude: $0.longitude) } ?? Self.fallbackCoordinate
        let spanDelta = normalizedInitial == nil ? 0.01 : 0.004
        self.center = start
        self.position = .region(MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: start.latitude, longitude: start.longitude),
            span: MKCoordinateSpan(latitudeDelta: spanDelta, longitudeDelta: spanDelta)
        ))

        service.onSuggestionsChanged = { [weak self] items in
            guard let self, self.isSearchActive else { return }
            let trimmed = self.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
            self.suggestions = trimmed.isEmpty ? [] : items
        }
    }

    func setPreviewState(
        nearbyItems: [MapPlaceItem] = [],
        selectedItemID: String? = nil,
        isSearchActive: Bool = false,
        searchQuery: String = "",
        searchResults: [MapPlaceItem] = [],
        suggestions: [MapSearchSuggestion] = [],
        notice: String? = nil
    ) {
        didLoad = true
        self.nearbyItems = nearbyItems
        self.selectedItemID = selectedItemID
        self.isSearchActive = isSearchActive
        self.searchQuery = searchQuery
        self.searchResults = searchResults
        self.suggestions = suggestions
        self.notice = notice
    }

    func loadInitialLocation() async {
        guard !didLoad else { return }
        didLoad = true
        debounceTask?.cancel()
        isResolvingInitialLocation = true
        defer { isResolvingInitialLocation = false }

        if let initialLocation {
            let coord = Coordinate(latitude: initialLocation.latitude, longitude: initialLocation.longitude)
            isResolvingInitialLocation = false
            moveCamera(to: coord, span: 0.004)
            let pinned: MapPlaceItem?
            if !initialLocation.name.isEmpty || !initialLocation.address.isEmpty {
                let hasRealName = !initialLocation.name.isEmpty
                pinned = MapPlaceItem(
                    id: "initial-picked",
                    name: hasRealName ? initialLocation.name : Self.pinnedAddressTitle,
                    address: initialLocation.address,
                    coordinate: coord,
                    distanceMeters: 0,
                    isPinnedAddress: !hasRealName
                )
            } else {
                pinned = nil
            }
            await refreshNearby(around: coord, pinnedItem: pinned)
            return
        }

        if let current = try? await location.currentLocation(), VenueLocationFormat.isValid(current) {
            isResolvingInitialLocation = false
            moveCamera(to: current, span: 0.004)
            await refreshNearby(around: current, pinnedItem: nil)
            return
        }

        if !regionHint.isEmpty,
           let hinted = try? await searchService.search(query: regionHint, regionCenter: Self.fallbackCoordinate).first,
           VenueLocationFormat.isValid(hinted.coordinate) {
            isResolvingInitialLocation = false
            moveCamera(to: hinted.coordinate, span: 0.02)
            await refreshNearby(around: hinted.coordinate, pinnedItem: nil)
            return
        }

        isResolvingInitialLocation = false
        moveCamera(to: Self.fallbackCoordinate, span: 0.006)
        await refreshNearby(around: Self.fallbackCoordinate, pinnedItem: nil)
    }

    func beginSearch() {
        isSearchActive = true
        searchNotice = nil
        let trimmed = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty, searchResults.isEmpty {
            searchService.updateAutocomplete(query: trimmed, regionCenter: center)
        }
    }

    func cancelSearch() {
        searchRequestID += 1
        isSearchActive = false
        isSearching = false
        searchQuery = ""
        suggestions = []
        searchResults = []
        searchNotice = nil
        searchService.cancelAutocomplete()
    }

    func updateSearchQuery(_ query: String) {
        searchQuery = query
        searchNotice = nil
        searchResults = []

        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            suggestions = []
            searchService.cancelAutocomplete()
            return
        }

        isSearchActive = true
        searchService.updateAutocomplete(query: trimmed, regionCenter: center)
    }

    func submitSearch() async {
        let trimmed = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            searchNotice = "请输入球馆名称或地址"
            return
        }

        isSearchActive = true
        searchRequestID += 1
        let requestID = searchRequestID
        isSearching = true
        searchNotice = nil
        defer {
            if requestID == searchRequestID {
                isSearching = false
            }
        }

        do {
            let results = try await searchService.search(query: trimmed, regionCenter: center)
            guard requestID == searchRequestID else { return }
            searchResults = VenueLocationFormat.deduplicate(results)
            if searchResults.isEmpty {
                searchNotice = "未找到相关球馆或地点，可换个关键词试试"
            }
        } catch {
            guard requestID == searchRequestID else { return }
            searchResults = []
            searchNotice = "搜索失败，请稍后重试"
        }
    }

    func selectSuggestion(_ suggestion: MapSearchSuggestion) async {
        searchRequestID += 1
        let requestID = searchRequestID
        isSearching = true
        searchNotice = nil

        do {
            let results = try await searchService.search(suggestion: suggestion, regionCenter: center)
            guard requestID == searchRequestID else { return }
            isSearching = false
            let deduplicated = VenueLocationFormat.deduplicate(results)
            if deduplicated.isEmpty {
                searchResults = []
                searchNotice = "未找到相关球馆或地点，可换个关键词试试"
            } else if deduplicated.count == 1 {
                await selectSearchResult(deduplicated[0])
            } else {
                searchResults = deduplicated
            }
        } catch {
            guard requestID == searchRequestID else { return }
            isSearching = false
            searchResults = []
            searchNotice = "搜索失败，请稍后重试"
        }
    }

    func selectSearchResult(_ item: MapPlaceItem) async {
        searchRequestID += 1
        isSearchActive = false
        isSearching = false
        searchQuery = ""
        suggestions = []
        searchResults = []
        searchNotice = nil
        notice = nil
        searchService.cancelAutocomplete()

        let pinned = MapPlaceItem(
            id: item.id,
            name: item.name,
            address: item.address,
            coordinate: item.coordinate,
            distanceMeters: nil,
            isPinnedAddress: item.isPinnedAddress
        )
        moveCamera(to: item.coordinate, span: 0.004)
        await refreshNearby(around: item.coordinate, pinnedItem: pinned)
    }

    func selectNearbyItem(_ item: MapPlaceItem) {
        selectedItemID = item.id
        moveCamera(to: item.coordinate, span: 0.004)
    }

    func handleCameraDidEnd(center newCenter: Coordinate) {
        guard VenueLocationFormat.isValid(newCenter) else { return }
        if isResolvingInitialLocation {
            return
        }

        if let target = suppressedCameraTarget,
           VenueLocationFormat.distanceMeters(from: target, to: newCenter) < 35 {
            suppressedCameraTarget = nil
            suppressedPreviousCenter = nil
            center = newCenter
            return
        }

        if let previous = suppressedPreviousCenter,
           VenueLocationFormat.distanceMeters(from: previous, to: newCenter) < 35 {
            suppressedPreviousCenter = nil
            return
        }

        suppressedCameraTarget = nil
        suppressedPreviousCenter = nil
        center = newCenter

        guard !isSearchActive else { return }

        debounceTask?.cancel()
        debounceTask = Task { [weak self] in
            guard let self else { return }
            do {
                try await self.sleep(250_000_000)
            } catch {
                return
            }
            guard !Task.isCancelled else { return }
            await self.refreshNearby(around: newCenter, pinnedItem: nil)
        }
    }

    func locateCurrentUser() async {
        guard !isLocating else { return }
        isLocating = true
        notice = nil
        defer { isLocating = false }

        do {
            let current = try await location.currentLocation()
            guard VenueLocationFormat.isValid(current) else {
                notice = "暂时无法获取当前位置，可直接搜索球馆"
                return
            }
            moveCamera(to: current, span: 0.004)
            await refreshNearby(around: current, pinnedItem: nil)
        } catch LocationError.denied {
            notice = "定位权限未开启，可直接在上方搜索球馆或前往系统设置开启定位"
        } catch {
            notice = "暂时无法获取当前位置，可直接搜索球馆"
        }
    }

    func confirmSelection() -> PickedLocation {
        if let selectedItemID,
           let item = nearbyItems.first(where: { $0.id == selectedItemID }) {
            let name = (item.isPinnedAddress && (item.name.isEmpty || item.name == Self.pinnedAddressTitle))
                ? ""
                : item.name
            return PickedLocation(
                latitude: item.coordinate.latitude,
                longitude: item.coordinate.longitude,
                name: name,
                address: item.address
            )
        }

        return PickedLocation(
            latitude: center.latitude,
            longitude: center.longitude,
            name: "",
            address: ""
        )
    }

    private func moveCamera(to target: Coordinate, span: Double) {
        debounceTask?.cancel()
        suppressedPreviousCenter = center
        suppressedCameraTarget = target
        center = target
        position = .region(MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: target.latitude, longitude: target.longitude),
            span: MKCoordinateSpan(latitudeDelta: span, longitudeDelta: span)
        ))
    }

    private func refreshNearby(around target: Coordinate, pinnedItem: MapPlaceItem?) async {
        guard VenueLocationFormat.isValid(target) else { return }
        nearbyRequestID += 1
        let requestID = nearbyRequestID
        isLoadingNearby = true
        defer {
            if requestID == nearbyRequestID {
                isLoadingNearby = false
            }
        }

        let shouldReverseGeocode = pinnedItem == nil
        async let placesTask = try? searchService.nearbyPlaces(around: target)
        async let geocodedTask: MapPlaceItem? = shouldReverseGeocode
            ? searchService.reverseGeocode(center: target)
            : nil

        let rawPlaces = (await placesTask) ?? []
        let geocodedPinned = await geocodedTask
        guard requestID == nearbyRequestID else { return }

        let sortedPlaces = rawPlaces
            .filter { VenueLocationFormat.isValid($0.coordinate) }
            .map { item -> MapPlaceItem in
                let distance = item.distanceMeters ?? VenueLocationFormat.distanceMeters(from: target, to: item.coordinate)
                return MapPlaceItem(
                    id: item.id,
                    name: item.name,
                    address: item.address,
                    coordinate: item.coordinate,
                    distanceMeters: distance,
                    isPinnedAddress: item.isPinnedAddress
                )
            }
            .sorted { ($0.distanceMeters ?? .greatestFiniteMagnitude) < ($1.distanceMeters ?? .greatestFiniteMagnitude) }

        var combined = sortedPlaces
        if let pinnedItem {
            combined = [pinnedItem] + sortedPlaces
        } else if let geocodedPinned {
            let hasClosePOI = sortedPlaces.contains { ($0.distanceMeters ?? .greatestFiniteMagnitude) <= 20 }
            if !hasClosePOI {
                combined = [geocodedPinned] + sortedPlaces
            }
        }

        let deduplicated = VenueLocationFormat.deduplicate(combined)
        nearbyItems = deduplicated
        selectedItemID = deduplicated.first?.id
    }
}
