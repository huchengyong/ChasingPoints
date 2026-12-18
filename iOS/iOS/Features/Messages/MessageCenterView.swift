import SwiftUI

/// 消息 Tab，对应小程序 `pages/message/index.vue`。
struct MessageCenterView: View {
    @EnvironmentObject private var session: SessionStore
    @EnvironmentObject private var navigator: AppNavigator
    @EnvironmentObject private var toast: ToastCenter
    @EnvironmentObject private var activity: ActivityStore
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase

    @StateObject private var model: MessageCenterModel

    init(session: SessionStore, activity: ActivityStore, model: MessageCenterModel? = nil) {
        _model = StateObject(wrappedValue: model ?? MessageCenterModel(session: session, activity: activity))
    }

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }
    private var isDark: Bool { colorScheme == .dark }
    private var cardBorderColor: Color {
        isDark ? Color(hex: 0xF0C542, opacity: 0.10) : Color(hex: 0xE9E2CF)
    }
    private var dividerColor: Color {
        isDark ? Color(hex: 0xFFF7E1, opacity: 0.06) : Color(hex: 0xE9E2CF, opacity: 0.72)
    }
    private var unreadTintColor: Color {
        isDark ? Color(hex: 0xF0C542, opacity: 0.045) : Color(hex: 0xE0AE12, opacity: 0.045)
    }

    var body: some View {
        Group {
            if session.identity == nil {
                guestState
            } else {
                notificationList
            }
        }
        .background(palette.page.ignoresSafeArea())
        .navigationTitle("消息")
        .navigationBarTitleDisplayMode(.inline)
        .task { await model.onAppear() }
        .onChange(of: session.identity) { _, _ in
            Task { await model.identityChanged() }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                Task { await model.onAppear() }
            }
        }
    }

    // MARK: - 未登录

    private var guestState: some View {
        VStack(spacing: 0) {
            Image(systemName: "bubble.left.and.bubble.right")
                .font(.system(size: 32))
                .foregroundStyle(palette.textMuted)
                .frame(width: 56, height: 56)
                .background(palette.brandTint, in: Circle())
                .accessibilityHidden(true)

            Text("登录后查看消息")
                .font(.system(size: 16, weight: .bold))
                .foregroundStyle(palette.textPrimary)
                .padding(.top, 14)

            Text("好友申请、约球邀请和比赛提醒都会在这里")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .multilineTextAlignment(.center)
                .padding(.top, 6)

            Button("登录 / 注册") {
                navigator.openLogin()
            }
            .buttonStyle(.appPill)
            .padding(.top, 20)
        }
        .padding(.horizontal, 24)
        .padding(.top, 100)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
    }

    // MARK: - 通知

    private var notificationList: some View {
        List {
            entryCard
                .listRowInsets(EdgeInsets(top: 12, leading: 16, bottom: 4, trailing: 16))
                .listRowSeparator(.hidden)
                .listRowBackground(Color.clear)

            if !model.items.isEmpty {
                topBar
                    .listRowInsets(EdgeInsets(top: 8, leading: 20, bottom: 4, trailing: 20))
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
            }

            if let refreshError = model.refreshError {
                refreshBanner(refreshError)
                    .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 8, trailing: 16))
                    .listRowSeparator(.hidden)
                    .listRowBackground(Color.clear)
            }

            switch model.phase {
            case .idle, .loading:
                loadingRow
            case .failed:
                failureRow
            case .empty:
                emptyRow
            case .loaded:
                let listItems = model.items
                ForEach(Array(listItems.enumerated()), id: \.element.id) { index, item in
                    notificationRow(item, isFirst: index == 0, isLast: index == listItems.count - 1)
                        .listRowInsets(EdgeInsets(
                            top: index == 0 ? 4 : 0,
                            leading: 16,
                            bottom: index == listItems.count - 1 ? 8 : 0,
                            trailing: 16
                        ))
                        .listRowSeparator(.hidden)
                        .listRowBackground(Color.clear)
                        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                            Button(role: .destructive) {
                                delete(item)
                            } label: {
                                Label("删除", systemImage: "trash")
                            }
                        }
                }
                if model.hasMore {
                    loadMoreRow
                }
            }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .refreshable { await model.refresh() }
    }

    private var entryCard: some View {
        VStack(spacing: 0) {
            ForEach(Array(model.entries.enumerated()), id: \.element.id) { index, entry in
                if index > 0 {
                    Rectangle()
                        .fill(dividerColor)
                        .frame(height: 1)
                        .padding(.leading, 62)
                }
                Button {
                    navigator.open(entry.route)
                } label: {
                    entryRow(entry)
                }
                .buttonStyle(.plain)
            }
        }
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14))
        .overlay {
            RoundedRectangle(cornerRadius: 14).stroke(cardBorderColor, lineWidth: 1)
        }
    }

    private func entryRow(_ entry: MessageEntry) -> some View {
        HStack(spacing: 12) {
            Image(systemName: entry.symbol)
                .font(.system(size: 18, weight: .medium))
                .foregroundStyle(palette.brandStrong)
                .frame(width: 38, height: 38)
                .background(palette.brandTint, in: Circle())
                .accessibilityHidden(true)

            VStack(alignment: .leading, spacing: 3) {
                Text(entry.title)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.textPrimary)
                if let desc = entry.desc, !desc.isEmpty {
                    Text(desc)
                        .font(.system(size: 12))
                        .foregroundStyle(entry.countText.isEmpty ? palette.textMuted : palette.brandStrong)
                }
            }

            Spacer(minLength: 8)

            if !entry.countText.isEmpty {
                Text(entry.countText)
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 6)
                    .frame(minWidth: 20, minHeight: 20)
                    .background(AppTheme.danger, in: Capsule())
            }

            Image(systemName: "chevron.right")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.textMuted)
                .accessibilityHidden(true)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .contentShape(Rectangle())
    }

    private var topBar: some View {
        let unreadCount = activity.unreadCount
        let canMarkAllRead = model.phase == .loaded && !model.items.isEmpty && unreadCount > 0
        return HStack {
            Text(unreadCount > 0 ? "全部消息 · \(String(unreadCount)) 条未读" : "全部消息")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
            Spacer()
            if model.phase == .loaded && !model.items.isEmpty {
                Button(unreadCount > 0 ? "全部已读" : "已全部已读") {
                    Task {
                        if await model.markAllRead() {
                            toast.show("全部标为已读")
                        } else {
                            toast.show("操作失败")
                        }
                    }
                }
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(unreadCount > 0 ? palette.brandStrong : palette.textMuted)
                .disabled(!canMarkAllRead)
            }
        }
    }

    private func refreshBanner(_ message: String) -> some View {
        HStack(spacing: 10) {
            Text(message)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(2)
            Spacer(minLength: 0)
            Button("重试") {
                Task { await model.retry() }
            }
            .font(.system(size: 12, weight: .semibold))
            .foregroundStyle(palette.brandStrong)
        }
        .padding(.horizontal, 11)
        .padding(.vertical, 9)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 9))
        .overlay {
            RoundedRectangle(cornerRadius: 9).stroke(palette.border, lineWidth: 1)
        }
    }

    private func notificationRow(_ item: NotificationInfo, isFirst: Bool, isLast: Bool) -> some View {
        let unread = !model.isRead(item)
        let shape = UnevenRoundedRectangle(
            topLeadingRadius: isFirst ? 14 : 0,
            bottomLeadingRadius: isLast ? 14 : 0,
            bottomTrailingRadius: isLast ? 14 : 0,
            topTrailingRadius: isFirst ? 14 : 0
        )

        return Button {
            tap(item)
        } label: {
            HStack(alignment: .top, spacing: 11) {
                Image(systemName: typeSymbol(item.type))
                    .font(.system(size: 17, weight: .medium))
                    .foregroundStyle(typeIconColor(item.type))
                    .frame(width: 40, height: 40)
                    .background(typeBgColor(item.type), in: RoundedRectangle(cornerRadius: 12))
                    .overlay {
                        RoundedRectangle(cornerRadius: 12)
                            .stroke(typeBorderColor(item.type), lineWidth: 1)
                    }
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 4) {
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        HStack(spacing: 5) {
                            Text(item.title)
                                .font(.system(size: 14, weight: unread ? .semibold : .medium))
                                .foregroundStyle(unread ? palette.textPrimary : palette.textSecondary)
                                .lineLimit(1)
                            if unread {
                                Circle()
                                    .fill(palette.brandStrong)
                                    .frame(width: 6, height: 6)
                                    .accessibilityHidden(true)
                            }
                        }
                        Spacer(minLength: 8)
                        Text(MessageCenterRules.formatNotificationTime(item.createdAt))
                            .font(.system(size: 11).monospacedDigit())
                            .foregroundStyle(palette.textMuted)
                            .lineLimit(1)
                    }
                    Text(item.content)
                        .font(.system(size: 12.5))
                        .foregroundStyle(unread ? palette.textSecondary : palette.textMuted)
                        .lineLimit(1)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 13)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background {
                ZStack {
                    palette.card
                    if unread {
                        unreadTintColor
                    }
                }
                .clipShape(shape)
            }
            .overlay(alignment: .bottom) {
                if !isLast {
                    Rectangle()
                        .fill(dividerColor)
                        .frame(height: 1)
                        .padding(.leading, 65)
                }
            }
            .overlay {
                GroupedRowBorder(isFirst: isFirst, isLast: isLast, radius: 14)
                    .stroke(cardBorderColor, lineWidth: 1)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityValue(unread ? "未读" : "已读")
    }

    private var loadingRow: some View {
        HStack {
            Spacer()
            ProgressView()
            Spacer()
        }
        .padding(.vertical, 20)
        .listRowSeparator(.hidden)
        .listRowBackground(Color.clear)
    }

    private var failureRow: some View {
        let feedback = model.failure?.feedback(resource: "消息中心")
            ?? LoadFailure.Feedback(title: "消息中心加载失败", description: "请稍后重试", actionText: "重试", retryable: true)
        return StateMessageView(
            icon: "exclamationmark.circle",
            title: feedback.title,
            detail: feedback.description,
            actionTitle: feedback.actionText,
            action: { Task { await model.retry() } }
        )
        .frame(minHeight: 300)
        .listRowSeparator(.hidden)
        .listRowBackground(Color.clear)
    }

    private var emptyRow: some View {
        let outerRing = isDark ? Color(hex: 0xF0C542, opacity: 0.06) : Color(hex: 0xE0AE12, opacity: 0.08)
        let innerRing = isDark ? Color(hex: 0xF0C542, opacity: 0.13) : Color(hex: 0xE0AE12, opacity: 0.14)
        let ringBorder = isDark ? Color(hex: 0xF0C542, opacity: 0.20) : Color(hex: 0xE0AE12, opacity: 0.22)

        return VStack(spacing: 0) {
            ZStack {
                Circle()
                    .fill(outerRing)
                    .frame(width: 88, height: 88)
                Circle()
                    .fill(innerRing)
                    .frame(width: 60, height: 60)
                    .overlay(Circle().stroke(ringBorder, lineWidth: 1))
                Image(systemName: "bell")
                    .font(.system(size: 26, weight: .medium))
                    .foregroundStyle(palette.brandStrong)
            }
            .accessibilityHidden(true)

            Text("暂无消息通知")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(palette.textPrimary)
                .padding(.top, 16)

            Text("对局战报、约球提醒与赛事通知都会汇聚在这里")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .multilineTextAlignment(.center)
                .padding(.top, 6)
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 72)
        .padding(.bottom, 40)
        .listRowSeparator(.hidden)
        .listRowBackground(Color.clear)
    }

    private var loadMoreRow: some View {
        Button {
            Task { await model.loadMore() }
        } label: {
            HStack {
                Spacer()
                if model.list.isLoadingMore {
                    ProgressView()
                } else {
                    Text("加载更多")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.brandStrong)
                }
                Spacer()
            }
            .padding(.vertical, 16)
        }
        .buttonStyle(.plain)
        .listRowSeparator(.hidden)
        .listRowBackground(Color.clear)
    }

    // MARK: - 操作

    private func tap(_ item: NotificationInfo) {
        Task {
            await model.markRead(item)
            if let route = MessageCenterRules.notificationRoute(type: item.type, data: item.data) {
                navigator.open(route)
            }
        }
    }

    private func delete(_ item: NotificationInfo) {
        Task {
            if await model.delete(item) {
                toast.show("已删除")
            } else {
                toast.show("删除失败")
            }
        }
    }

    private func typeSymbol(_ type: String) -> String {
        switch type {
        case "challenge": "flame"
        case "tournament": "medal"
        case "friend_request": "person.badge.plus"
        case "follow": "star"
        case "match_result": "flag.checkered"
        case "rank_change": "chart.bar"
        case "season_rollover": "arrow.triangle.2.circlepath"
        case "system": "megaphone"
        default: "bell.badge"
        }
    }

    private func typeIconColor(_ type: String) -> Color {
        switch type {
        case "match_result", "rank_change", "season_rollover": palette.info
        case "system": palette.textMuted
        default: palette.brandStrong
        }
    }

    private func typeBgColor(_ type: String) -> Color {
        switch type {
        case "match_result", "rank_change", "season_rollover":
            palette.info.opacity(isDark ? 0.14 : 0.10)
        case "system":
            palette.subtle
        default:
            isDark ? Color(hex: 0xE0AE12, opacity: 0.16) : Color(hex: 0xE0AE12, opacity: 0.13)
        }
    }

    private func typeBorderColor(_ type: String) -> Color {
        switch type {
        case "match_result", "rank_change", "season_rollover":
            palette.info.opacity(isDark ? 0.22 : 0.18)
        case "system":
            cardBorderColor
        default:
            isDark ? Color(hex: 0xF0C542, opacity: 0.24) : Color(hex: 0xE0AE12, opacity: 0.20)
        }
    }
}

/// 分组列表行外边框：首尾行带圆角，中间行仅画左右边，避免与缩进分割线冲突。
private struct GroupedRowBorder: Shape {
    let isFirst: Bool
    let isLast: Bool
    let radius: CGFloat

    func path(in rect: CGRect) -> Path {
        if isFirst && isLast {
            return RoundedRectangle(cornerRadius: radius).path(in: rect.insetBy(dx: 0.5, dy: 0.5))
        }
        var path = Path()
        let minX = rect.minX + 0.5
        let maxX = rect.maxX - 0.5
        let minY = isFirst ? rect.minY + 0.5 : rect.minY
        let maxY = isLast ? rect.maxY - 0.5 : rect.maxY
        let r = min(radius, min(maxX - minX, maxY - minY) / 2)

        if isFirst {
            path.move(to: CGPoint(x: minX, y: maxY))
            path.addLine(to: CGPoint(x: minX, y: minY + r))
            path.addArc(center: CGPoint(x: minX + r, y: minY + r), radius: r, startAngle: .degrees(180), endAngle: .degrees(270), clockwise: false)
            path.addLine(to: CGPoint(x: maxX - r, y: minY))
            path.addArc(center: CGPoint(x: maxX - r, y: minY + r), radius: r, startAngle: .degrees(270), endAngle: .degrees(0), clockwise: false)
            path.addLine(to: CGPoint(x: maxX, y: maxY))
        } else if isLast {
            path.move(to: CGPoint(x: minX, y: minY))
            path.addLine(to: CGPoint(x: minX, y: maxY - r))
            path.addArc(center: CGPoint(x: minX + r, y: maxY - r), radius: r, startAngle: .degrees(180), endAngle: .degrees(90), clockwise: true)
            path.addLine(to: CGPoint(x: maxX - r, y: maxY))
            path.addArc(center: CGPoint(x: maxX - r, y: maxY - r), radius: r, startAngle: .degrees(90), endAngle: .degrees(0), clockwise: true)
            path.addLine(to: CGPoint(x: maxX, y: minY))
        } else {
            path.move(to: CGPoint(x: minX, y: minY))
            path.addLine(to: CGPoint(x: minX, y: maxY))
            path.move(to: CGPoint(x: maxX, y: minY))
            path.addLine(to: CGPoint(x: maxX, y: maxY))
        }
        return path
    }
}
