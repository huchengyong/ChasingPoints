import MapKit
import SwiftUI
import UIKit

/// 球馆详情：画廊/名片、位置与联系、最近到访动态与底部操作栏。
struct VenueDetailView: View {
    @EnvironmentObject private var session: SessionStore
    @EnvironmentObject private var navigator: AppNavigator
    @EnvironmentObject private var toast: ToastCenter
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss
    @StateObject private var model: VenueDetailModel

    @State private var currentImageIndex = 0
    @State private var previewingImageIndex: Int?
    @State private var isDescriptionExpanded = false

    /// 快照测试关闭地图，避免渲染瓦片。
    private let showsMap: Bool

    init(
        session: SessionStore,
        venueId: Int64,
        coordinate: Coordinate? = nil,
        model: VenueDetailModel? = nil,
        showsMap: Bool = true
    ) {
        _model = StateObject(wrappedValue: model ?? VenueDetailModel(session: session, venueId: venueId, coordinate: coordinate))
        self.showsMap = showsMap
    }

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }
    private var isDark: Bool { colorScheme == .dark }
    private var cardBorderColor: Color {
        isDark ? Color(hex: 0xF0C542, opacity: 0.12) : palette.border
    }

    var body: some View {
        content
            .background(palette.page.ignoresSafeArea())
            .navigationTitle("球馆详情")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar(.hidden, for: .tabBar)
            .toolbar {
                if let venue = model.venue {
                    ToolbarItem(placement: .topBarTrailing) {
                        Menu {
                            Button("举报球馆") {
                                navigator.open(.feedback(prefill: VenueDetailRules.reportPrefill(for: venue)))
                            }
                        } label: {
                            Image(systemName: "ellipsis.circle")
                        }
                        .accessibilityLabel("更多操作")
                    }
                }
            }
            .task { await model.loadIfNeeded() }
            .onChange(of: session.identity) { _, _ in
                model.syncIdentity()
                Task { await model.loadIfNeeded() }
            }
            .onChange(of: model.notice) { _, notice in
                guard let notice else { return }
                toast.show(notice)
                model.clearNotice()
            }
            .alert(
                "需要位置权限",
                isPresented: Binding(
                    get: { model.showsLocationPermissionAlert },
                    set: { if !$0 { model.dismissLocationPermissionAlert() } }
                )
            ) {
                Button("去设置") {
                    model.dismissLocationPermissionAlert()
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        UIApplication.shared.open(url)
                    }
                }
                Button("知道了", role: .cancel) {
                    model.dismissLocationPermissionAlert()
                }
            } message: {
                Text("位置信息权限未开启，无法签到，请到设置中打开后重试。")
            }
            .sheet(
                isPresented: Binding(
                    get: { previewingImageIndex != nil },
                    set: { if !$0 { previewingImageIndex = nil } }
                )
            ) {
                if let venue = model.venue {
                    imagePreviewSheet(urls: venue.images.compactMap(CDNAsset.url(for:)))
                }
            }
    }

    @ViewBuilder
    private var content: some View {
        switch model.loader.phase {
        case .idle, .loading:
            skeletonState
        case .failed(let message):
            let feedback = model.loader.failure?.feedback(resource: "球馆详情")
            StateMessageView(
                icon: "exclamationmark.triangle",
                title: feedback?.title ?? "加载失败",
                detail: feedback?.description ?? message,
                actionTitle: feedback?.actionText ?? "重试"
            ) {
                if let feedback, !feedback.retryable {
                    dismiss()
                } else {
                    Task { await model.retry() }
                }
            }
        case .loaded(let payload):
            detail(payload)
        }
    }

    private var skeletonState: some View {
        ScrollView {
            VStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(spacing: 12) {
                        RoundedRectangle(cornerRadius: 12)
                            .fill(palette.subtle)
                            .frame(width: 56, height: 56)
                        VStack(alignment: .leading, spacing: 8) {
                            RoundedRectangle(cornerRadius: 6)
                                .fill(palette.subtle)
                                .frame(height: 18)
                                .padding(.trailing, 48)
                            RoundedRectangle(cornerRadius: 5)
                                .fill(palette.subtle)
                                .frame(width: 120, height: 12)
                        }
                    }
                    HStack(spacing: 8) {
                        RoundedRectangle(cornerRadius: 12)
                            .fill(palette.subtle)
                            .frame(width: 72, height: 24)
                        RoundedRectangle(cornerRadius: 12)
                            .fill(palette.subtle)
                            .frame(width: 108, height: 24)
                    }
                }
                .padding(16)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 14))
                .overlay {
                    RoundedRectangle(cornerRadius: 14).stroke(cardBorderColor, lineWidth: 1)
                }

                ForEach(0..<2, id: \.self) { _ in
                    VStack(alignment: .leading, spacing: 10) {
                        RoundedRectangle(cornerRadius: 5)
                            .fill(palette.subtle)
                            .frame(width: 88, height: 14)
                        RoundedRectangle(cornerRadius: 5)
                            .fill(palette.subtle)
                            .frame(height: 13)
                        RoundedRectangle(cornerRadius: 5)
                            .fill(palette.subtle)
                            .frame(width: 180, height: 12)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 14))
                    .overlay {
                        RoundedRectangle(cornerRadius: 14).stroke(cardBorderColor, lineWidth: 1)
                    }
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
        }
    }

    private func detail(_ payload: VenueDetailPayload) -> some View {
        let venue = payload.venue
        let imageURLs = venue.images.compactMap(CDNAsset.url(for:))
        return ScrollView {
            VStack(spacing: 12) {
                if let refreshError = model.loader.refreshError {
                    refreshBanner(refreshError)
                }
                if !imageURLs.isEmpty {
                    gallerySection(imageURLs)
                }
                profileCard(venue, hasImages: !imageURLs.isEmpty)
                contactCard(venue)
                checkinCard(venue, recentCheckins: payload.recentCheckins)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
        }
        .refreshable {
            await model.refresh()
        }
        .safeAreaInset(edge: .bottom) {
            actionBar(venue)
        }
    }

    private func refreshBanner(_ message: String) -> some View {
        HStack(spacing: 8) {
            Text(message)
                .font(.system(size: 12.5))
                .foregroundStyle(palette.danger)
            Spacer(minLength: 8)
            Button("重试") {
                Task { await model.retry() }
            }
            .font(.system(size: 12.5, weight: .semibold))
            .foregroundStyle(palette.danger)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(AppTheme.danger.opacity(0.1), in: RoundedRectangle(cornerRadius: 12))
    }

    private func gallerySection(_ urls: [URL]) -> some View {
        ZStack(alignment: .bottomTrailing) {
            TabView(selection: $currentImageIndex) {
                ForEach(Array(urls.enumerated()), id: \.offset) { index, url in
                    Button {
                        previewingImageIndex = index
                    } label: {
                        RemoteImage(url: url) {
                            palette.subtle
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("查看大图，第 \(String(index + 1)) 张")
                    .tag(index)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .frame(height: 200)
            .clipShape(RoundedRectangle(cornerRadius: 14))
            .overlay {
                RoundedRectangle(cornerRadius: 14).stroke(cardBorderColor, lineWidth: 1)
            }

            if urls.count > 1 {
                Text("\(String(min(currentImageIndex + 1, urls.count)))/\(String(urls.count))")
                    .font(.system(size: 11, weight: .medium))
                    .monospacedDigit()
                    .foregroundStyle(.white)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(Color(hex: 0x231C0B, opacity: 0.62), in: Capsule())
                    .padding(10)
            }
        }
    }

    private func imagePreviewSheet(urls: [URL]) -> some View {
        NavigationStack {
            TabView(selection: Binding(
                get: { previewingImageIndex ?? 0 },
                set: { previewingImageIndex = $0 }
            )) {
                ForEach(Array(urls.enumerated()), id: \.offset) { index, url in
                    RemoteImage(url: url, contentMode: .fit) {
                        ProgressView()
                    }
                    .padding()
                    .tag(index)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .always))
            .background(Color.black.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("关闭") {
                        previewingImageIndex = nil
                    }
                    .foregroundStyle(.white)
                }
            }
        }
    }

    private func profileCard(_ venue: VenueInfo, hasImages: Bool) -> some View {
        let region = VenueDetailRules.regionText(for: venue)
        let highlights = VenueDetailRules.highlights(for: venue)
        let desc = venue.description.trimmingCharacters(in: .whitespacesAndNewlines)

        return VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .center, spacing: 12) {
                if !hasImages {
                    LinearGradient(
                        colors: isDark
                            ? [Color(hex: 0x2C2414), Color(hex: 0x221B0E)]
                            : [Color(hex: 0xEFE5C8), Color(hex: 0xE4D6B0)],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                    .frame(width: 56, height: 56)
                    .overlay {
                        PoolTableGlyph()
                            .frame(width: 36, height: 25)
                            .foregroundStyle(palette.brandStrong)
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                    .overlay {
                        RoundedRectangle(cornerRadius: 12).stroke(cardBorderColor, lineWidth: 1)
                    }
                }

                VStack(alignment: .leading, spacing: 4) {
                    HStack(alignment: .top, spacing: 8) {
                        Text(venue.name)
                            .font(.system(size: 19, weight: .bold))
                            .foregroundStyle(palette.textPrimary)
                        Spacer(minLength: 4)
                        if VenueDistance.isVisible(venue.distance), let distance = venue.distance {
                            Text(VenueDistance.format(distance))
                                .font(.system(size: 11.5, weight: .semibold))
                                .monospacedDigit()
                                .foregroundStyle(palette.brandStrong)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 4)
                                .background(palette.brandTint, in: Capsule())
                        }
                    }
                    if !region.isEmpty {
                        Text(region)
                            .font(.system(size: 12.5))
                            .foregroundStyle(palette.textMuted)
                    }
                }
            }

            if !highlights.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(highlights) { item in
                            Text(item.label)
                                .font(.system(size: 11.5, weight: .medium))
                                .foregroundStyle(palette.textSecondary)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(palette.subtle, in: Capsule())
                                .overlay {
                                    Capsule().stroke(cardBorderColor, lineWidth: 1)
                                }
                        }
                    }
                }
            }

            if !desc.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Rectangle().fill(cardBorderColor).frame(height: 1)
                    Text(desc)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(4)
                        .lineLimit(isDescriptionExpanded ? nil : 3)
                    if desc.count > 60 {
                        Button(isDescriptionExpanded ? "收起简介" : "展开全部") {
                            isDescriptionExpanded.toggle()
                        }
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.brandStrong)
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14))
        .overlay {
            RoundedRectangle(cornerRadius: 14).stroke(cardBorderColor, lineWidth: 1)
        }
    }

    private func contactCard(_ venue: VenueInfo) -> some View {
        let fullAddress = VenueDetailRules.fullAddress(for: venue)
        let hasCoord = VenueDetailRules.hasValidCoordinate(venue)

        return VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .center, spacing: 8) {
                Text("位置与联系")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.textPrimary)
                Spacer(minLength: 8)
                Button {
                    navigator.open(.feedback(prefill: VenueDetailRules.feedbackPrefill(for: venue)))
                } label: {
                    HStack(spacing: 2) {
                        Text("信息纠错")
                        Image(systemName: "chevron.right")
                            .font(.system(size: 10, weight: .semibold))
                    }
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textMuted)
                }
                .buttonStyle(.plain)
            }

            HStack(alignment: .center, spacing: 10) {
                Image(systemName: "location.fill")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.brandStrong)
                    .frame(width: 28, height: 28)
                    .background(palette.brandTint, in: RoundedRectangle(cornerRadius: 8))

                Text(fullAddress.isEmpty ? "暂无详细地址" : fullAddress)
                    .font(.system(size: 13.5))
                    .foregroundStyle(palette.textPrimary)
                Spacer(minLength: 6)
                if !fullAddress.isEmpty {
                    Button("复制") {
                        UIPasteboard.general.string = fullAddress
                        toast.show("地址已复制")
                    }
                    .font(.system(size: 11.5, weight: .semibold))
                    .foregroundStyle(palette.brandStrong)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(palette.brandTint, in: Capsule())
                    .buttonStyle(.plain)
                    .accessibilityLabel("复制地址")
                }
            }

            if hasCoord {
                if showsMap {
                    Map(
                        initialPosition: .region(MKCoordinateRegion(
                            center: CLLocationCoordinate2D(latitude: venue.latitude, longitude: venue.longitude),
                            span: MKCoordinateSpan(latitudeDelta: 0.01, longitudeDelta: 0.01)
                        )),
                        interactionModes: []
                    ) {
                        Marker(venue.name, coordinate: CLLocationCoordinate2D(latitude: venue.latitude, longitude: venue.longitude))
                    }
                    .frame(height: 128)
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                    .overlay {
                        RoundedRectangle(cornerRadius: 10).stroke(cardBorderColor, lineWidth: 1)
                    }
                    .allowsHitTesting(false)
                    .accessibilityLabel("球馆位置")
                } else {
                    RoundedRectangle(cornerRadius: 10)
                        .fill(palette.subtle)
                        .frame(height: 128)
                        .overlay {
                            RoundedRectangle(cornerRadius: 10).stroke(cardBorderColor, lineWidth: 1)
                        }
                        .overlay {
                            VStack(spacing: 6) {
                                Image(systemName: "map")
                                    .font(.system(size: 22))
                                    .foregroundStyle(palette.textMuted)
                                Text(venue.name)
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textMuted)
                                    .lineLimit(1)
                            }
                            .padding(.horizontal, 12)
                        }
                        .accessibilityLabel("球馆位置")
                }
            }

            if !venue.phone.isEmpty {
                Rectangle().fill(cardBorderColor).frame(height: 1)
                HStack(alignment: .center, spacing: 10) {
                    Image(systemName: "phone.fill")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 28, height: 28)
                        .background(palette.subtle, in: RoundedRectangle(cornerRadius: 8))
                        .overlay {
                            RoundedRectangle(cornerRadius: 8).stroke(cardBorderColor, lineWidth: 1)
                        }
                    Text(venue.phone)
                        .font(.system(size: 13.5))
                        .foregroundStyle(palette.textPrimary)
                    Spacer(minLength: 6)
                    Button("复制") {
                        UIPasteboard.general.string = venue.phone
                        toast.show("电话已复制")
                    }
                    .font(.system(size: 11.5, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(palette.subtle, in: Capsule())
                    .overlay {
                        Capsule().stroke(cardBorderColor, lineWidth: 1)
                    }
                    .accessibilityLabel("复制电话")
                    .buttonStyle(.plain)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14))
        .overlay {
            RoundedRectangle(cornerRadius: 14).stroke(cardBorderColor, lineWidth: 1)
        }
    }

    private func checkinCard(_ venue: VenueInfo, recentCheckins: [VenueRecentCheckin]) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text("最近到访")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.textPrimary)
                Spacer(minLength: 8)
                if venue.checkinCount > 0 {
                    Text("\(String(venue.checkinCount)) 人次签到")
                        .font(.system(size: 12))
                        .monospacedDigit()
                        .foregroundStyle(palette.textMuted)
                }
            }

            if !recentCheckins.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(recentCheckins) { item in
                            MemberAvatarView(
                                avatar: item.avatar,
                                userId: item.userId,
                                vipLevel: item.vipLevel ?? 0,
                                size: 36,
                                fitFrame: true,
                                showBadge: false
                            )
                        }
                    }
                }

                if let latest = recentCheckins.first {
                    let name = latest.nickname.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "球友" : latest.nickname
                    let relative = AppFormat.relativeTime(latest.checkedInAt)
                    Text(relative.isEmpty ? "\(name) 最近签到" : "\(name) \(relative)签到")
                        .font(.system(size: 12.5))
                        .foregroundStyle(palette.textSecondary)
                }
            } else if venue.checkinCount > 0 {
                Text("最近没有球友签到")
                    .font(.system(size: 12.5))
                    .foregroundStyle(palette.textSecondary)
            } else {
                Text("还没有球友签到")
                    .font(.system(size: 12.5))
                    .foregroundStyle(palette.textMuted)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14))
        .overlay {
            RoundedRectangle(cornerRadius: 14).stroke(cardBorderColor, lineWidth: 1)
        }
    }

    private func actionBar(_ venue: VenueInfo) -> some View {
        let hasCoord = VenueDetailRules.hasValidCoordinate(venue)

        return HStack(spacing: 8) {
            Button {
                openNavigation(venue)
            } label: {
                actionLabel(
                    icon: "location.north.fill",
                    title: "导航",
                    color: hasCoord ? palette.brandStrong : palette.textMuted
                )
            }
            .buttonStyle(.plain)

            if !venue.phone.isEmpty {
                Button {
                    call(venue.phone)
                } label: {
                    actionLabel(icon: "phone.fill", title: "电话", color: palette.textSecondary)
                }
                .buttonStyle(.plain)
            }

            ShareLink(item: VenueDetailRules.shareText(for: venue)) {
                actionLabel(icon: "square.and.arrow.up", title: "分享", color: palette.textSecondary)
            }
            .buttonStyle(.plain)

            Button {
                Task {
                    let result = await model.checkin()
                    if result == .requiresLogin {
                        navigator.openLogin()
                    }
                }
            } label: {
                HStack(spacing: 6) {
                    if model.hasCheckedIn {
                        Image(systemName: "checkmark")
                            .font(.system(size: 13, weight: .bold))
                    }
                    Text(model.isCheckingIn ? "签到中..." : (model.hasCheckedIn ? "今日已签到" : "签到"))
                        .font(.system(size: 15, weight: .semibold))
                }
                .foregroundStyle(model.hasCheckedIn ? palette.success : Color.white)
                .frame(maxWidth: .infinity)
                .frame(height: 44)
                .background(
                    model.hasCheckedIn ? palette.success.opacity(0.14) : AppTheme.primary,
                    in: RoundedRectangle(cornerRadius: 10)
                )
                .overlay {
                    if model.hasCheckedIn {
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(palette.success.opacity(0.28), lineWidth: 1)
                    }
                }
            }
            .disabled(model.isCheckingIn)
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.card)
        .overlay(alignment: .top) {
            Rectangle()
                .fill(cardBorderColor)
                .frame(height: 1)
        }
    }

    private func actionLabel(icon: String, title: String, color: Color) -> some View {
        VStack(spacing: 3) {
            Image(systemName: icon)
                .font(.system(size: 16))
            Text(title)
                .font(.system(size: 11))
        }
        .foregroundStyle(color)
        .frame(minWidth: 46)
        .frame(height: 44)
    }

    private func openNavigation(_ venue: VenueInfo) {
        guard VenueDetailRules.hasValidCoordinate(venue) else {
            toast.show("暂未录入精确坐标，可复制地址导航")
            return
        }
        let item = MKMapItem(placemark: MKPlacemark(coordinate: CLLocationCoordinate2D(
            latitude: venue.latitude,
            longitude: venue.longitude
        )))
        item.name = venue.name
        // 后端坐标已是 GCJ-02，地图直接使用，不再做二次转换。
        guard item.openInMaps(launchOptions: nil) else {
            toast.show("打开导航失败")
            return
        }
    }

    private func call(_ phone: String) {
        let digits = phone.filter { $0.isNumber || $0 == "+" }
        guard !digits.isEmpty, let url = URL(string: "tel:\(digits)") else { return }
        UIApplication.shared.open(url)
    }
}
