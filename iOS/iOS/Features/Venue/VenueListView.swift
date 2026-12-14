import SwiftUI
import UIKit

/// 球馆列表：无拼接顶部、分段切换、卡片、骨架屏与贡献引导空态。
struct VenueListView: View {
    @EnvironmentObject private var session: SessionStore
    @EnvironmentObject private var navigator: AppNavigator
    @EnvironmentObject private var toast: ToastCenter
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    @StateObject private var model: VenueListModel

    init(session: SessionStore, model: VenueListModel? = nil) {
        _model = StateObject(wrappedValue: model ?? VenueListModel(session: session))
    }

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }
    private var isDark: Bool { colorScheme == .dark }
    private var cardBorderColor: Color {
        isDark ? Color(hex: 0xF0C542, opacity: 0.10) : Color(hex: 0xECE5D5)
    }
    private var trackBgColor: Color {
        isDark ? Color(hex: 0x1A150B) : Color(hex: 0xEFEAE0)
    }
    private var trackBorderColor: Color {
        isDark ? Color(hex: 0xFFF7E1, opacity: 0.06) : Color(hex: 0xE9E2CF, opacity: 0.72)
    }
    private var segActiveBgColor: Color {
        isDark ? Color(hex: 0x2B2314) : Color.white
    }
    private var segActiveBorderColor: Color {
        isDark ? Color(hex: 0xF0C542, opacity: 0.22) : Color(hex: 0xE9E2CF, opacity: 0.85)
    }
    private var brandBorderColor: Color {
        AppTheme.primary.opacity(0.24)
    }
    private var isLocationFailure: Bool {
        model.locationStatus == .denied || model.locationStatus == .unavailable
    }

    var body: some View {
        VStack(spacing: 0) {
            topArea
            if let banner = model.locationBanner {
                locationBanner(banner)
            }
            content
        }
        .background(palette.page.ignoresSafeArea())
        .navigationTitle("球馆")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .task { await model.loadIfNeeded() }
        .onChange(of: session.identity) { _, _ in
            model.syncIdentity()
            Task { await model.loadIfNeeded() }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                Task { await model.handleForegroundReturn() }
            }
        }
        .onChange(of: model.notice) { _, notice in
            guard let notice else { return }
            toast.show(notice)
            model.clearNotice()
        }
    }

    private var topArea: some View {
        VStack(spacing: 10) {
            locationRow
            modeSegmented
        }
        .padding(.horizontal, 14)
        .padding(.top, 6)
        .padding(.bottom, 10)
    }

    private var locationRow: some View {
        HStack(spacing: 8) {
            Circle()
                .fill(isLocationFailure ? palette.subtle : palette.brandTint)
                .frame(width: 24, height: 24)
                .overlay {
                    Image(systemName: "location.fill")
                        .font(.system(size: 11))
                        .foregroundStyle(isLocationFailure ? palette.textMuted : palette.brandStrong)
                }

            VStack(alignment: .leading, spacing: 1) {
                Text(model.locationTitle)
                    .font(.system(size: 14, weight: isLocationFailure ? .medium : .semibold))
                    .foregroundStyle(isLocationFailure ? palette.textMuted : palette.textPrimary)
                    .lineLimit(1)
                Text(model.locationDetail)
                    .font(.system(size: 11))
                    .monospacedDigit()
                    .foregroundStyle(palette.textMuted)
                    .lineLimit(1)
            }

            Button {
                Task { await model.requestCurrentLocation() }
            } label: {
                Circle()
                    .fill(palette.brandTint)
                    .frame(width: 32, height: 32)
                    .overlay {
                        Circle().stroke(brandBorderColor, lineWidth: 1)
                    }
                    .overlay {
                        Image(systemName: "arrow.clockwise")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.brandStrong)
                    }
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("重新定位")

            Spacer(minLength: 4)

            NavigationLink(value: AppRoute.venueSubmit) {
                HStack(spacing: 4) {
                    Image(systemName: "plus")
                        .font(.system(size: 12, weight: .bold))
                    Text("添加球馆")
                        .font(.system(size: 13, weight: .semibold))
                }
                .foregroundStyle(palette.brandStrong)
                .padding(.horizontal, 12)
                .frame(height: 32)
                .background(palette.brandTint, in: Capsule())
                .overlay {
                    Capsule().stroke(brandBorderColor, lineWidth: 1)
                }
            }
            .buttonStyle(.plain)
        }
    }

    private var modeSegmented: some View {
        HStack(spacing: 4) {
            ForEach(VenueListModel.Mode.allCases, id: \.self) { tab in
                let isActive = model.mode == tab
                Button {
                    Task { await model.switchMode(tab) }
                } label: {
                    Text(tab.title)
                        .font(.system(size: 13, weight: isActive ? .semibold : .medium))
                        .foregroundStyle(isActive ? palette.brandStrong : palette.textSecondary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 34)
                        .background {
                            if isActive {
                                RoundedRectangle(cornerRadius: 9)
                                    .fill(segActiveBgColor)
                                    .overlay {
                                        RoundedRectangle(cornerRadius: 9).stroke(segActiveBorderColor, lineWidth: 1)
                                    }
                                    .shadow(
                                        color: isDark ? Color.black.opacity(0.32) : Color(hex: 0x231C0B, opacity: 0.07),
                                        radius: isDark ? 6 : 4,
                                        y: 2
                                    )
                            }
                        }
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(4)
        .background(trackBgColor, in: RoundedRectangle(cornerRadius: 12))
        .overlay {
            RoundedRectangle(cornerRadius: 12).stroke(trackBorderColor, lineWidth: 1)
        }
    }

    private func locationBanner(_ banner: (text: String, actionTitle: String)) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "info.circle")
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(palette.brandStrong)
            Text(banner.text)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 8)
            Button(banner.actionTitle) {
                if model.locationStatus == .denied {
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        UIApplication.shared.open(url)
                    }
                } else {
                    Task { await model.requestCurrentLocation() }
                }
            }
            .font(.system(size: 12.5, weight: .semibold))
            .foregroundStyle(palette.brandStrong)
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.brandTint, in: RoundedRectangle(cornerRadius: 12))
        .overlay {
            RoundedRectangle(cornerRadius: 12).stroke(brandBorderColor, lineWidth: 1)
        }
        .padding(.horizontal, 14)
        .padding(.bottom, 8)
    }

    @ViewBuilder
    private var content: some View {
        switch model.phase {
        case .idle:
            loadingState
        case .loading where model.items.isEmpty:
            loadingState
        case .failed(let failure):
            failureState(failure)
        case .empty:
            emptyState
        default:
            list
        }
    }

    private var loadingState: some View {
        ScrollView {
            VStack(spacing: 10) {
                ForEach(0..<3, id: \.self) { _ in
                    skeletonCard
                }
            }
            .padding(.horizontal, 14)
            .padding(.top, 2)
            .padding(.bottom, 20)
        }
    }

    private var skeletonCard: some View {
        HStack(alignment: .top, spacing: 12) {
            RoundedRectangle(cornerRadius: 10)
                .fill(palette.subtle)
                .frame(width: 76, height: 76)

            VStack(alignment: .leading, spacing: 10) {
                RoundedRectangle(cornerRadius: 6)
                    .fill(palette.subtle)
                    .frame(height: 14)
                    .padding(.trailing, 76)

                RoundedRectangle(cornerRadius: 5)
                    .fill(palette.subtle)
                    .frame(height: 11)
                    .padding(.trailing, 28)

                HStack(spacing: 6) {
                    RoundedRectangle(cornerRadius: 6)
                        .fill(palette.subtle)
                        .frame(width: 42, height: 18)
                    RoundedRectangle(cornerRadius: 6)
                        .fill(palette.subtle)
                        .frame(width: 68, height: 18)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(12)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14))
        .overlay {
            RoundedRectangle(cornerRadius: 14).stroke(cardBorderColor, lineWidth: 1)
        }
    }

    private var list: some View {
        ScrollView {
            LazyVStack(spacing: 10) {
                if let refreshError = model.refreshError {
                    refreshBanner(refreshError)
                }
                ForEach(model.items) { item in
                    NavigationLink(value: AppRoute.venueDetail(id: item.id, coordinate: model.currentCoordinate)) {
                        card(item)
                    }
                    .buttonStyle(.plain)
                    .task {
                        guard item.id == model.items.last?.id else { return }
                        await model.loadMore()
                    }
                }
                if model.mode == .nearby, !model.items.isEmpty {
                    nearbyGuideCard
                }
                if model.isLoadingMore {
                    ProgressView()
                        .padding(.vertical, 8)
                }
                if let loadMoreError = model.loadMoreError {
                    Text(loadMoreError)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textMuted)
                }
                if model.mode == .list, !model.items.isEmpty, !model.hasMore {
                    Text("没有更多了")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textMuted)
                        .padding(.vertical, 12)
                }
            }
            .padding(.horizontal, 14)
            .padding(.top, 2)
            .padding(.bottom, 20)
        }
        .refreshable { await model.refresh() }
    }

    private var nearbyGuideCard: some View {
        NavigationLink(value: AppRoute.venueSubmit) {
            HStack {
                Text("没找到常去的球馆？")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                Spacer(minLength: 8)
                Text("添加常玩球馆 ›")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.brandStrong)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 13)
            .overlay {
                RoundedRectangle(cornerRadius: 14)
                    .strokeBorder(
                        AppTheme.primary.opacity(0.30),
                        style: StrokeStyle(lineWidth: 1, dash: [4, 3])
                    )
            }
            .contentShape(RoundedRectangle(cornerRadius: 14))
        }
        .buttonStyle(.plain)
    }

    @MainActor
    private func card(_ item: VenueInfo) -> some View {
        HStack(alignment: .top, spacing: 12) {
            RemoteImage(url: item.images.first.flatMap(CDNAsset.url(for:))) {
                LinearGradient(
                    colors: isDark
                        ? [Color(hex: 0x2C2414), Color(hex: 0x221B0E)]
                        : [Color(hex: 0xEFE5C8), Color(hex: 0xE4D6B0)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
                .overlay {
                    PoolTableGlyph()
                        .frame(width: 40, height: 28)
                        .foregroundStyle(palette.brandStrong)
                }
            }
            .frame(width: 76, height: 76)
            .clipShape(RoundedRectangle(cornerRadius: 10))
            .overlay {
                RoundedRectangle(cornerRadius: 10).stroke(cardBorderColor, lineWidth: 1)
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(item.name)
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(palette.textPrimary)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    if VenueDistance.isVisible(item.distance), let distance = item.distance {
                        Text(VenueDistance.format(distance))
                            .font(.system(size: 12.5, weight: .semibold))
                            .monospacedDigit()
                            .foregroundStyle(palette.brandStrong)
                    }
                }

                HStack(spacing: 4) {
                    Image(systemName: "mappin")
                        .font(.system(size: 10, weight: .medium))
                        .foregroundStyle(palette.textMuted)
                    Text(item.address)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textMuted)
                        .lineLimit(1)
                }

                if item.tableCount > 0 || !item.priceRange.isEmpty {
                    HStack(spacing: 6) {
                        if item.tableCount > 0 {
                            metaTag("\(String(item.tableCount)) 台")
                        }
                        if !item.priceRange.isEmpty {
                            metaTag(item.priceRange)
                        }
                    }
                }

                if item.checkinCount > 0 {
                    HStack(spacing: 4) {
                        Image(systemName: "person.2")
                            .font(.system(size: 10))
                            .foregroundStyle(palette.textMuted)
                        Text("\(String(item.checkinCount)) 人签到")
                            .font(.system(size: 11.5))
                            .monospacedDigit()
                            .foregroundStyle(palette.textMuted)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(12)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14))
        .overlay {
            RoundedRectangle(cornerRadius: 14).stroke(cardBorderColor, lineWidth: 1)
        }
    }

    private func metaTag(_ text: String) -> some View {
        Text(text)
            .font(.system(size: 11, weight: .medium))
            .foregroundStyle(palette.textSecondary)
            .padding(.horizontal, 7)
            .padding(.vertical, 3)
            .background(palette.subtle, in: RoundedRectangle(cornerRadius: 6))
            .overlay {
                RoundedRectangle(cornerRadius: 6).stroke(cardBorderColor, lineWidth: 1)
            }
    }

    private var emptyState: some View {
        ScrollView {
            VStack(spacing: 0) {
                radarEmptyBadge

                Text(model.emptyTitle)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.textPrimary)
                    .padding(.top, 16)

                Text(model.emptyDetail)
                    .font(.system(size: 12.5))
                    .foregroundStyle(palette.textMuted)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: 240)
                    .padding(.top, 6)

                if model.mode == .nearby {
                    VStack(spacing: 12) {
                        Text("成为第一个添加附近球馆的人")
                            .font(.system(size: 13.5, weight: .semibold))
                            .foregroundStyle(palette.textPrimary)
                        Button("添加常玩球馆") {
                            navigator.open(.venueSubmit)
                        }
                        .buttonStyle(.appPrimary)
                    }
                    .padding(16)
                    .frame(maxWidth: .infinity)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 16))
                    .overlay {
                        RoundedRectangle(cornerRadius: 16).stroke(cardBorderColor, lineWidth: 1)
                    }
                    .padding(.top, 18)

                    Button("查看全部球馆") {
                        Task { await model.switchMode(.list) }
                    }
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.brandStrong)
                    .buttonStyle(.plain)
                    .padding(.vertical, 10)
                    .padding(.horizontal, 12)
                    .padding(.top, 4)
                } else {
                    Button("添加常玩球馆") {
                        navigator.open(.venueSubmit)
                    }
                    .buttonStyle(.appPill)
                    .padding(.top, 20)
                }
            }
            .padding(.top, 32)
            .padding(.horizontal, 20)
            .padding(.bottom, 24)
            .frame(maxWidth: .infinity)
        }
    }

    private var radarEmptyBadge: some View {
        ZStack {
            Circle()
                .fill(AppTheme.primary.opacity(isDark ? 0.05 : 0.065))
                .overlay {
                    Circle().stroke(brandBorderColor, lineWidth: 1)
                }
            Circle()
                .fill(AppTheme.primary.opacity(isDark ? 0.095 : 0.115))
                .overlay {
                    Circle().stroke(brandBorderColor, lineWidth: 1)
                }
                .padding(13)
            Circle()
                .fill(AppTheme.primary.opacity(isDark ? 0.15 : 0.18))
                .overlay {
                    Circle().stroke(brandBorderColor, lineWidth: 1)
                }
                .frame(width: 38, height: 38)
            Image(systemName: "location.fill")
                .font(.system(size: 17))
                .foregroundStyle(palette.brandStrong)
        }
        .frame(width: 88, height: 88)
        .accessibilityHidden(true)
    }

    private func failureState(_ failure: LoadFailure) -> some View {
        let feedback = failure.feedback(resource: "球馆列表")
        return StateMessageView(
            icon: "exclamationmark.triangle",
            title: feedback.title,
            detail: feedback.description,
            actionTitle: feedback.actionText
        ) {
            if feedback.retryable {
                Task { await model.retry() }
            } else {
                dismiss()
            }
        }
    }

    private func refreshBanner(_ message: String) -> some View {
        HStack(spacing: 8) {
            Text(message)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Spacer(minLength: 8)
            Button("重试") {
                Task { await model.retry() }
            }
            .font(.system(size: 12, weight: .semibold))
            .foregroundStyle(palette.brandStrong)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(palette.subtle, in: RoundedRectangle(cornerRadius: 8))
    }
}

/// 球馆无图卡片占位用的线性球桌图形（6 袋口 + 2 颗球）。
struct PoolTableGlyph: View {
    var body: some View {
        GeometryReader { proxy in
            let w = proxy.size.width
            let h = proxy.size.height
            let pocketSize: CGFloat = 3.6
            let pockets: [CGPoint] = [
                CGPoint(x: 4.5, y: 4.5),
                CGPoint(x: w / 2, y: 3.6),
                CGPoint(x: w - 4.5, y: 4.5),
                CGPoint(x: 4.5, y: h - 4.5),
                CGPoint(x: w / 2, y: h - 3.6),
                CGPoint(x: w - 4.5, y: h - 4.5),
            ]

            ZStack {
                RoundedRectangle(cornerRadius: 5)
                    .stroke(lineWidth: 1.5)
                RoundedRectangle(cornerRadius: 2.5)
                    .stroke(lineWidth: 1)
                    .opacity(0.65)
                    .padding(4)

                ForEach(Array(pockets.enumerated()), id: \.offset) { _, point in
                    Circle()
                        .frame(width: pocketSize, height: pocketSize)
                        .position(point)
                }

                Circle()
                    .stroke(lineWidth: 1.2)
                    .frame(width: 5, height: 5)
                    .position(x: w * 0.34, y: h * 0.50)

                Circle()
                    .fill()
                    .opacity(0.32)
                    .overlay {
                        Circle().stroke(lineWidth: 1.2)
                    }
                    .frame(width: 5, height: 5)
                    .position(x: w * 0.66, y: h * 0.43)
            }
        }
        .accessibilityHidden(true)
    }
}
