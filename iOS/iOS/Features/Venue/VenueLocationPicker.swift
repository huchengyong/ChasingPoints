import MapKit
import SwiftUI

/// 原生地图选点：支持关键词搜索、周边 POI 列表、定位当前位置与中心图钉微调。
struct VenueLocationPicker: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var colorScheme
    @StateObject private var model: VenueLocationPickerModel
    @FocusState private var isSearchFieldFocused: Bool

    private let showsMap: Bool
    private let onConfirm: (PickedLocation) -> Void

    init(
        initial: PickedLocation? = nil,
        regionHint: String = "",
        model: VenueLocationPickerModel? = nil,
        showsMap: Bool = true,
        onConfirm: @escaping (PickedLocation) -> Void
    ) {
        self.showsMap = showsMap
        self.onConfirm = onConfirm
        _model = StateObject(wrappedValue: model ?? VenueLocationPickerModel(
            initial: initial,
            regionHint: regionHint
        ))
    }

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }

    private var searchBinding: Binding<String> {
        Binding(
            get: { model.searchQuery },
            set: { model.updateSearchQuery($0) }
        )
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                searchBar
                ZStack {
                    mapAndNearbyContent
                    if model.isSearchActive {
                        searchOverlay
                    }
                }
            }
            .background(palette.page.ignoresSafeArea())
            .navigationTitle("选择位置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar(model.isSearchActive ? .hidden : .visible, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("确定") {
                        onConfirm(model.confirmSelection())
                        dismiss()
                    }
                    .fontWeight(.semibold)
                }
            }
            .task { await model.loadInitialLocation() }
        }
    }

    private var searchBar: some View {
        HStack(spacing: 8) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 14))
                    .foregroundStyle(palette.textMuted)
                TextField("搜索球馆、商圈或地址", text: searchBinding)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.textPrimary)
                    .submitLabel(.search)
                    .focused($isSearchFieldFocused)
                    .onSubmit {
                        Task { await model.submitSearch() }
                    }
                if !model.searchQuery.isEmpty {
                    Button {
                        model.updateSearchQuery("")
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textMuted)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("清空搜索")
                }
            }
            .padding(.horizontal, 12)
            .frame(height: 38)
            .background(palette.subtle, in: RoundedRectangle(cornerRadius: 10))
            .overlay {
                RoundedRectangle(cornerRadius: 10)
                    .stroke(palette.border, lineWidth: 1)
            }
            .onChange(of: isSearchFieldFocused) { _, focused in
                if focused {
                    model.beginSearch()
                }
            }

            if model.isSearchActive {
                Button("取消") {
                    isSearchFieldFocused = false
                    model.cancelSearch()
                }
                .font(.system(size: 14))
                .foregroundStyle(palette.brandStrong)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.card)
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
    }

    private var mapAndNearbyContent: some View {
        GeometryReader { proxy in
            let mapHeight = max(220, proxy.size.height * 0.48)
            VStack(spacing: 0) {
                mapSection
                    .frame(height: mapHeight)
                nearbySection
            }
        }
    }

    private var mapSection: some View {
        ZStack {
            if showsMap {
                Map(position: $model.position, interactionModes: [.pan, .zoom]) {
                    UserAnnotation()
                }
                .mapStyle(.standard(
                    elevation: .flat,
                    pointsOfInterest: .all,
                    showsTraffic: false
                ))
                .onMapCameraChange(frequency: .onEnd) { context in
                    model.handleCameraDidEnd(center: Coordinate(
                        latitude: context.region.center.latitude,
                        longitude: context.region.center.longitude
                    ))
                }
            } else {
                Rectangle()
                    .fill(palette.subtle)
                    .overlay {
                        VStack(spacing: 6) {
                            Image(systemName: "map")
                                .font(.system(size: 26))
                                .foregroundStyle(palette.textMuted)
                            Text("地图预览区")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textMuted)
                        }
                    }
            }

            // 针尖落在屏幕正中心（阴影圆点在正中心，图钉整体向上偏移半高）。
            ZStack {
                Circle()
                    .fill(.black.opacity(0.24))
                    .frame(width: 8, height: 4)
                    .blur(radius: 1)
                Image(systemName: "mappin.circle.fill")
                    .font(.system(size: 32))
                    .foregroundStyle(AppTheme.primary)
                    .shadow(color: .black.opacity(0.25), radius: 3, y: 1)
                    .offset(y: -16)
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
        .overlay(alignment: .top) {
            if let notice = model.notice {
                Text(notice)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textPrimary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(palette.card.opacity(0.95), in: Capsule())
                    .overlay(Capsule().stroke(palette.border, lineWidth: 1))
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
            }
        }
        .overlay(alignment: .bottomTrailing) {
            Button {
                Task { await model.locateCurrentUser() }
            } label: {
                Group {
                    if model.isLocating {
                        ProgressView()
                            .controlSize(.small)
                    } else {
                        Image(systemName: "location.fill")
                            .font(.system(size: 16, weight: .medium))
                            .foregroundStyle(palette.textPrimary)
                    }
                }
                .frame(width: 40, height: 40)
                .background(palette.card.opacity(0.95), in: Circle())
                .overlay(Circle().stroke(palette.border, lineWidth: 1))
                .shadow(color: .black.opacity(0.12), radius: 4, y: 2)
            }
            .buttonStyle(.plain)
            .disabled(model.isLocating)
            .accessibilityLabel("回到当前位置")
            .padding(12)
        }
    }

    private var nearbySection: some View {
        VStack(spacing: 0) {
            HStack(spacing: 6) {
                Text("附近地点")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.textPrimary)
                if model.isLoadingNearby {
                    ProgressView()
                        .controlSize(.small)
                }
                Spacer(minLength: 8)
                Text("拖动地图或搜索调整")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textMuted)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(palette.card)
            .overlay(alignment: .top) {
                Rectangle().fill(palette.border).frame(height: 1)
            }
            .overlay(alignment: .bottom) {
                Rectangle().fill(palette.border).frame(height: 1)
            }

            if model.nearbyItems.isEmpty {
                nearbyEmptyState
            } else {
                ScrollView {
                    LazyVStack(spacing: 0) {
                        ForEach(model.nearbyItems) { item in
                            placeRow(item, isSelected: item.id == model.selectedItemID) {
                                model.selectNearbyItem(item)
                            }
                        }
                    }
                }
                .background(palette.card)
            }
        }
    }

    private var nearbyEmptyState: some View {
        VStack(spacing: 8) {
            if model.isLoadingNearby {
                ProgressView()
                Text("正在查找附近地点...")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textMuted)
            } else {
                Image(systemName: "mappin.slash")
                    .font(.system(size: 22))
                    .foregroundStyle(palette.textMuted)
                Text("附近暂无可识别商家")
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.textPrimary)
                Text("可拖动地图微调，或在上方搜索球馆；也可直接点右上角“确定”使用当前坐标。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textMuted)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 24)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(palette.card)
    }

    private var searchOverlay: some View {
        Group {
            if model.isSearching {
                VStack(spacing: 10) {
                    ProgressView()
                    Text("正在搜索...")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textMuted)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(palette.card)
            } else if !model.searchResults.isEmpty {
                ScrollView {
                    LazyVStack(spacing: 0) {
                        ForEach(model.searchResults) { item in
                            placeRow(item, isSelected: false) {
                                isSearchFieldFocused = false
                                Task { await model.selectSearchResult(item) }
                            }
                        }
                    }
                }
                .background(palette.card)
            } else if let searchNotice = model.searchNotice {
                VStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 24))
                        .foregroundStyle(palette.textMuted)
                    Text(searchNotice)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(palette.card)
            } else if !model.suggestions.isEmpty {
                ScrollView {
                    LazyVStack(spacing: 0) {
                        ForEach(model.suggestions) { suggestion in
                            suggestionRow(suggestion) {
                                isSearchFieldFocused = false
                                Task { await model.selectSuggestion(suggestion) }
                            }
                        }
                    }
                }
                .background(palette.card)
            } else {
                VStack(spacing: 8) {
                    Image(systemName: "building.2.crop.circle")
                        .font(.system(size: 26))
                        .foregroundStyle(palette.textMuted)
                    Text(model.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                        ? "输入球馆名称、商圈或路名，快速定位精准门店"
                        : "按键盘“搜索”查看完整匹配结果")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textMuted)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(palette.card)
            }
        }
    }

    private func placeRow(_ item: MapPlaceItem, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(item.name)
                        .font(.system(size: 14, weight: isSelected ? .semibold : .medium))
                        .foregroundStyle(palette.textPrimary)
                        .lineLimit(1)
                    if let detailText = VenueLocationFormat.detailText(for: item) {
                        Text(detailText)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textMuted)
                            .lineLimit(2)
                    }
                }
                Spacer(minLength: 8)
                if isSelected {
                    Image(systemName: "checkmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(AppTheme.primary)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 11)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(palette.border.opacity(0.6))
                .frame(height: 1)
                .padding(.leading, 14)
        }
    }

    private func suggestionRow(_ suggestion: MapSearchSuggestion, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 10) {
                Image(systemName: "mappin.and.ellipse")
                    .font(.system(size: 14))
                    .foregroundStyle(palette.brandStrong)
                VStack(alignment: .leading, spacing: 2) {
                    Text(suggestion.title)
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.textPrimary)
                        .lineLimit(1)
                    if !suggestion.subtitle.isEmpty {
                        Text(suggestion.subtitle)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textMuted)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 11)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(palette.border.opacity(0.6))
                .frame(height: 1)
                .padding(.leading, 14)
        }
    }
}
