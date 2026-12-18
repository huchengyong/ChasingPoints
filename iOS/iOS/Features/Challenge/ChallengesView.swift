import SwiftUI

/// 约球列表，对应小程序 `subPages/social/challenges.vue`。
struct ChallengesView: View {
    @EnvironmentObject private var session: SessionStore
    @EnvironmentObject private var navigator: AppNavigator
    @EnvironmentObject private var toast: ToastCenter
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.timeZoneRevision) private var timeZoneRevision

    @StateObject private var model: ChallengesModel

    init(
        session: SessionStore,
        activity: ActivityStore,
        initialTab: ChallengeTab,
        model: ChallengesModel? = nil
    ) {
        _model = StateObject(wrappedValue: model ?? ChallengesModel(
            session: session,
            activity: activity,
            initialTab: initialTab
        ))
    }

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }
    private var isDark: Bool { colorScheme == .dark }
    private var tipBgColor: Color {
        isDark ? Color(hex: 0xE0AE12, opacity: 0.08) : Color(hex: 0xFCF8EA)
    }
    private var tipBorderColor: Color {
        isDark ? Color(hex: 0xF0C542, opacity: 0.16) : Color(hex: 0xE0AE12, opacity: 0.24)
    }
    private var trackBgColor: Color {
        isDark ? Color(hex: 0x1A150B) : Color(hex: 0xEFEAE0)
    }
    private var trackBorderColor: Color {
        isDark ? Color(hex: 0xFFF7E1, opacity: 0.06) : Color(hex: 0xE9E2CF, opacity: 0.72)
    }

    var body: some View {
        let _ = timeZoneRevision
        Group {
            if session.identity == nil {
                StateMessageView(
                    icon: "lock.fill",
                    title: "登录后查看约球",
                    actionTitle: "去登录"
                ) {
                    navigator.openLogin()
                }
            } else {
                content
            }
        }
        .background(palette.page.ignoresSafeArea())
        .navigationTitle("约球")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .task { await model.onAppear() }
        .onChange(of: session.identity) { _, _ in
            Task { await model.onAppear() }
        }
        .onChange(of: model.feedback) { _, value in
            guard let value else { return }
            toast.show(value)
            model.feedback = nil
        }
        .onChange(of: model.navigation) { _, value in
            guard let value else { return }
            model.navigation = nil
            switch value {
            case .waiting(let challengeId):
                navigator.open(.challengeWaiting(challengeId: challengeId))
            case .match(let matchId):
                navigator.open(.liveMatch(matchId: matchId))
            case .compose(let target):
                navigator.open(.challengeCompose(target: target))
            }
        }
        .alert(item: $model.prompt) { prompt in
            alert(for: prompt)
        }
    }

    private var content: some View {
        ScrollView {
            VStack(spacing: 12) {
                if model.tab != .history {
                    tip
                }
                tabBar
                if let message = model.refreshError {
                    refreshBanner(message)
                }
                content(for: model.phase)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
        }
    }
    private var tip: some View {
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: "info.circle")
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(palette.brandStrong)
                .accessibilityHidden(true)
            Text("双方各点一次「进入对局」即正式开局，未达成的约球不产生比赛。")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .padding(12)
        .background(tipBgColor, in: RoundedRectangle(cornerRadius: 12))
        .overlay {
            RoundedRectangle(cornerRadius: 12).stroke(tipBorderColor, lineWidth: 1)
        }
    }

    private var tabBar: some View {
        HStack(spacing: 4) {
            tabButton("收到", tab: .received) {
                badge(model.receivedCount)
            }
            tabButton("进行中", tab: .sent)
            tabButton("约球记录", tab: .history)
        }
        .padding(4)
        .background(trackBgColor, in: RoundedRectangle(cornerRadius: 12))
        .overlay {
            RoundedRectangle(cornerRadius: 12).stroke(trackBorderColor, lineWidth: 1)
        }
    }

    private func tabButton<Accessory: View>(
        _ title: String,
        tab: ChallengeTab,
        @ViewBuilder accessory: () -> Accessory = { EmptyView() }
    ) -> some View {
        let isActive = model.tab == tab
        let activeBg = isDark ? Color(hex: 0x2B2314) : Color.white
        let activeBorder = isDark ? Color(hex: 0xF0C542, opacity: 0.22) : Color(hex: 0xE9E2CF, opacity: 0.85)
        let activeText = isDark ? palette.brandStrong : palette.textPrimary

        return Button {
            Task { await model.switchTab(tab) }
        } label: {
            HStack(spacing: 4) {
                Text(title)
                    .font(.system(size: 13, weight: isActive ? .semibold : .medium))
                    .foregroundStyle(isActive ? activeText : palette.textMuted)
                accessory()
            }
            .frame(maxWidth: .infinity)
            .frame(height: 34)
            .background {
                if isActive {
                    RoundedRectangle(cornerRadius: 9)
                        .fill(activeBg)
                        .overlay {
                            RoundedRectangle(cornerRadius: 9).stroke(activeBorder, lineWidth: 1)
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
        .accessibilityAddTraits(isActive ? .isSelected : [])
        .accessibilityLabel(
            tab == .received && model.receivedCount > 0
                ? "收到，\(badgeText(model.receivedCount))条待回应"
                : title
        )
    }

    private func badgeText(_ count: Int) -> String {
        count > 99 ? "99+" : String(count)
    }

    @ViewBuilder
    private func badge(_ count: Int) -> some View {
        if count > 0 {
            Text(badgeText(count))
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(.white)
                .padding(.horizontal, 5)
                .frame(minWidth: 16, minHeight: 16)
                .background(AppTheme.danger, in: Capsule())
        }
    }

    @ViewBuilder
    private func content(for phase: ChallengesModel.Phase) -> some View {
        switch phase {
        case .loading:
            VStack(spacing: 10) {
                ProgressView()
                Text("加载中…")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textMuted)
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 90)
        case .failed(let failure):
            let resource = model.tab == .history ? "约球记录" : "约球"
            let feedback = failure.feedback(resource: resource)
            VStack(spacing: 10) {
                Text(feedback.title)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.textPrimary)
                Text(feedback.description)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .multilineTextAlignment(.center)
                if feedback.retryable {
                    Button("重试") {
                        Task { await model.retry() }
                    }
                    .buttonStyle(.appPill)
                    .padding(.top, 4)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 90)
        case .empty:
            emptyStateView
        case .loaded:
            LazyVStack(spacing: 12) {
                ForEach(model.items) { item in
                    card(item)
                }
                if model.tab == .history {
                    historyFooter
                }
            }
        }
    }

    private var emptyStateView: some View {
        let slotBorder = isDark ? Color(hex: 0xF0C542, opacity: 0.22) : Color(hex: 0xE0AE12, opacity: 0.24)
        return VStack(spacing: 0) {
            HStack(spacing: 12) {
                Text("我")
                    .font(.system(size: 15, weight: .bold))
                    .foregroundStyle(palette.brandStrong)
                    .frame(width: 52, height: 52)
                    .background(palette.brandTint, in: Circle())
                    .overlay(Circle().stroke(slotBorder, lineWidth: 1))

                Text("VS")
                    .font(.system(size: 13, weight: .heavy))
                    .tracking(1)
                    .foregroundStyle(palette.brandStrong)

                Text("?")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(palette.textMuted)
                    .frame(width: 52, height: 52)
                    .overlay(
                        Circle().stroke(palette.textMuted, style: StrokeStyle(lineWidth: 1.5, dash: [4, 4]))
                    )
                    .opacity(0.7)
            }
            .accessibilityHidden(true)

            Text(model.emptyText)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(palette.textPrimary)
                .padding(.top, 20)

            if model.tab != .history {
                Button("发起约球") {
                    navigator.open(.challengeCompose(target: nil))
                }
                .buttonStyle(.appPill)
                .padding(.top, 20)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 48)
        .padding(.bottom, 24)
    }

    private func card(_ item: ChallengeInfo) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            if item.status == 1 || item.status == 6 {
                Button {
                    model.openDetail(item)
                } label: {
                    cardHeader(item)
                }
                .buttonStyle(.plain)
            } else {
                cardHeader(item)
            }

            if !item.message.isEmpty {
                Text("\"\(item.message)\"")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.subtle, in: RoundedRectangle(cornerRadius: 8))
            }

            actions(item)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .appCard(padding: 14)
    }

    private func cardHeader(_ item: ChallengeInfo) -> some View {
        let opponent = model.opponent(item)
        return HStack(spacing: 12) {
            MemberAvatarView(
                avatar: opponent.avatar,
                userId: opponent.opponentId,
                vipLevel: vipLevel(item),
                size: 44,
                reserveFrame: true
            )
            VStack(alignment: .leading, spacing: 3) {
                Text(ChallengeRules.displayName(opponent.nickname))
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(palette.textPrimary)
                    .lineLimit(1)
                Text("\(GameTypeCatalog.label(for: item.gameType)) · \(ChallengeRules.matchModeLabel(item.matchMode))")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textMuted)
                Text(ChallengeRules.schedule(item, serverTime: model.serverTime))
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textMuted)
            }
            Spacer(minLength: 6)
            statusPill(item)
        }
        .contentShape(Rectangle())
    }

    private func vipLevel(_ item: ChallengeInfo) -> Int {
        model.opponent(item).direction == .sent ? (item.toVipLevel ?? 0) : (item.fromVipLevel ?? 0)
    }

    private func statusPill(_ item: ChallengeInfo) -> some View {
        Text(model.statusLabel(item))
            .font(.system(size: 11))
            .foregroundStyle(statusColor(item))
            .padding(.horizontal, 10)
            .frame(height: 24)
            .background(statusColor(item).opacity(0.12), in: Capsule())
    }

    private func statusColor(_ item: ChallengeInfo) -> Color {
        switch item.status {
        case 0: return AppTheme.warning
        case 1: return palette.info
        case 6: return palette.success
        default: return palette.textMuted
        }
    }

    @ViewBuilder
    private func actions(_ item: ChallengeInfo) -> some View {
        if model.tab == .received && item.status == 0 {
            HStack(spacing: 8) {
                actionButton("这次不了", primary: false) {
                    Task { await model.reject(item) }
                }
                actionButton("接受约球", primary: true) {
                    Task { await model.accept(item) }
                }
            }
        } else if ChallengeRules.isMineSentPending(item, userId: model.myUserId) {
            actionButton("取消约球", primary: false) {
                model.prompt = .cancel(item)
            }
        } else if item.status == 1 {
            HStack(spacing: 8) {
                if model.isOpponentWaiting(item) {
                    actionButton("放弃约球", primary: false) {
                        model.prompt = .abandon(item)
                    }
                } else {
                    actionButton("取消约球", primary: false) {
                        model.prompt = .cancel(item)
                    }
                }
                actionButton("进入对局", primary: true) {
                    model.openWaiting(item)
                }
            }
        } else if item.status == 6, (item.matchId ?? 0) > 0 {
            actionButton("查看对局", primary: true) {
                model.openMatch(item)
            }
        } else if ChallengeRules.isTerminal(item) {
            actionButton("再约一场", primary: false) {
                model.rematch(item)
            }
        }
    }

    private func actionButton(_ title: String, primary: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 13, weight: primary ? .semibold : .regular))
                .foregroundStyle(primary ? Color.white : palette.textSecondary)
                .frame(maxWidth: .infinity)
                .frame(height: 36)
                .background(primary ? AppTheme.primary : palette.subtle, in: RoundedRectangle(cornerRadius: 12))
                .overlay {
                    if !primary {
                        RoundedRectangle(cornerRadius: 12).stroke(palette.border, lineWidth: 1)
                    }
                }
        }
        .buttonStyle(.plain)
        .disabled(model.isActing)
        .opacity(model.isActing ? 0.5 : 1)
    }

    @ViewBuilder
    private var historyFooter: some View {
        if model.isLoadingMoreHistory {
            ProgressView()
                .padding(.vertical, 12)
        } else if let error = model.historyLoadMoreError {
            Button("\(error)，点击重试") {
                Task { await model.loadMoreHistory() }
            }
            .font(.system(size: 12))
            .foregroundStyle(AppTheme.danger)
            .buttonStyle(.plain)
            .padding(.vertical, 12)
        } else if model.hasMoreHistory {
            Button("加载更多") {
                Task { await model.loadMoreHistory() }
            }
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
            .buttonStyle(.plain)
            .padding(.vertical, 12)
        }
    }

    private func refreshBanner(_ message: String) -> some View {
        Button {
            Task { await model.retry() }
        } label: {
            HStack(spacing: 6) {
                Text(message)
                    .font(.system(size: 12))
                    .foregroundStyle(AppTheme.danger)
                    .lineLimit(1)
                Text("点击重试")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(AppTheme.danger)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 11)
            .padding(.vertical, 9)
            .background(AppTheme.danger.opacity(0.1), in: RoundedRectangle(cornerRadius: 9))
        }
        .buttonStyle(.plain)
    }

    private func alert(for prompt: ChallengesModel.Prompt) -> Alert {
        switch prompt {
        case .cancel(let item):
            return Alert(
                title: Text("取消本次约球？"),
                message: Text("取消后需要重新邀约才能再打。"),
                primaryButton: .destructive(Text("取消约球")) {
                    Task { await model.cancel(item) }
                },
                secondaryButton: .cancel(Text("暂不"))
            )
        case .abandon(let item):
            return Alert(
                title: Text("放弃本次约球？"),
                message: Text("对方将退出等待，约球结束。不会产生比赛和战绩。"),
                primaryButton: .destructive(Text("确认放弃")) {
                    Task { await model.abandon(item) }
                },
                secondaryButton: .cancel(Text("暂不"))
            )
        case .closeOwn(let item):
            return Alert(
                title: Text("接受这个约球？"),
                message: Text("接受后会自动关闭你已发出的邀请。"),
                primaryButton: .default(Text("确认接受")) {
                    Task { await model.accept(item, confirmCloseOwn: true) }
                },
                secondaryButton: .cancel(Text("暂不接受"))
            )
        case .typeConflict(let message):
            return Alert(
                title: Text("约球类型不同"),
                message: Text(message),
                primaryButton: .default(Text("查看邀请")) {
                    Task { await model.switchTab(.sent) }
                },
                secondaryButton: .cancel(Text("知道了"))
            )
        case .vitalityEmpty(let gatePrompt):
            return Alert(
                title: Text(gatePrompt.title),
                message: Text(gatePrompt.message),
                primaryButton: .default(Text(gatePrompt.confirmText)) {
                    navigator.open(.vitalityCenter)
                },
                secondaryButton: .cancel(Text("知道了"))
            )
        }
    }
}
