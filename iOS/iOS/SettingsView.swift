import SwiftUI

/// 设置页，对应小程序 `subPages/user/settings`。访客仍可使用主题与协议入口。
struct SettingsView: View {
    @EnvironmentObject private var session: SessionStore
    @EnvironmentObject private var toast: ToastCenter
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss

    @AppStorage("theme_mode") private var themeMode = "system"
    @StateObject private var privacy: PrivacySettingsModel
    @StateObject private var deleteAccount: DeleteAccountModel

    @State private var showLogoutConfirm = false
    @State private var showDeleteAccount = false
    @State private var defaultGameType = 0

    private let preference = GameTypePreference()

    init(
        session: SessionStore,
        privacyModel: PrivacySettingsModel? = nil,
        deleteAccountModel: DeleteAccountModel? = nil
    ) {
        _privacy = StateObject(wrappedValue: privacyModel ?? PrivacySettingsModel(session: session))
        _deleteAccount = StateObject(wrappedValue: deleteAccountModel ?? DeleteAccountModel(session: session))
    }

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }
    private var isSignedIn: Bool { session.identity != nil }

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                preferenceCard

                if isSignedIn {
                    privacyCard
                }

                aboutCard

                if isSignedIn {
                    accountCard
                }

                if isSignedIn {
                    Button(role: .destructive) {
                        showLogoutConfirm = true
                    } label: {
                        Text("退出登录")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(palette.danger)
                            .frame(maxWidth: .infinity)
                            .frame(height: 52)
                            .background(AppTheme.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 12))
                    }
                }

                icpRecordLink
            }
            .padding(16)
        }
        .background(palette.page.ignoresSafeArea())
        .navigationTitle("设置")
        .task {
            guard isSignedIn else { return }
            readDefaultGameType()
            await privacy.load()
        }
        .onChange(of: session.identity) { _, _ in
            readDefaultGameType()
            Task { await privacy.identityChanged() }
        }
        .sheet(isPresented: $showDeleteAccount) {
            DeleteAccountDialog(model: deleteAccount, onClose: { showDeleteAccount = false })
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
                .interactiveDismissDisabled(deleteAccount.isSubmitting)
        }
        .alert("确认退出登录？", isPresented: $showLogoutConfirm) {
            Button("退出登录", role: .destructive) {
                session.logout()
                dismiss()
                toast.show("已退出登录")
            }
            Button("取消", role: .cancel) {}
        } message: {
            Text("退出后需重新登录，主题偏好会保留")
        }
    }

    /// App 备案号，点按打开工信部备案系统供公众核对。
    private var icpRecordLink: some View {
        Link(destination: URL(string: "https://\(AppConfiguration.icpQueryHost)/")!) {
            VStack(spacing: 2) {
                Text(AppConfiguration.icpRecordNumber)
                    .foregroundStyle(palette.textSecondary)
                Text(AppConfiguration.icpQueryHost)
                    .foregroundStyle(palette.brandStrong)
            }
            .font(.system(size: 12))
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .contentShape(Rectangle())
        }
    }

    private var preferenceCard: some View {
        VStack(spacing: 0) {
            themeRow

            if isSignedIn {
                SettingsDivider()
                gameTypeRow
                SettingsDivider()
                navigationRow("通知管理", symbol: "bell", route: .notificationSettings)
            }
        }
        .appCard(padding: 0)
    }

    private var privacyCard: some View {
        VStack(spacing: 0) {
            privacyToggleRow(
                title: "隐藏战绩",
                subtitle: "开启后，他人在公开场景看不到你的战绩",
                symbol: "lock",
                isOn: privacy.hideMatchRecord,
                isSaving: privacy.isSavingHideMatch,
                action: { await privacy.toggleHideMatch() }
            )
            SettingsDivider()
            privacyToggleRow(
                title: "仅允许好友约球",
                symbol: "person.2",
                isOn: privacy.friendsOnlyChallenges,
                isSaving: privacy.isSavingFriendsOnly,
                action: { await privacy.toggleFriendsOnlyChallenges() }
            )
            SettingsDivider()
            navigationRow(
                "黑名单",
                symbol: "person.crop.circle.badge.xmark",
                route: .blacklist
            )
        }
        .appCard(padding: 0)
    }

    private var aboutCard: some View {
        VStack(spacing: 0) {
            navigationRow(
                "隐私政策",
                symbol: "hand.raised",
                route: .privacyPolicy
            )
            SettingsDivider()
            navigationRow(
                "用户协议",
                symbol: "doc.text",
                route: .userAgreement
            )
            SettingsDivider()
            navigationRow(
                "帮助、投诉与举报",
                symbol: "bubble.left.and.bubble.right",
                route: .feedback(prefill: nil)
            )
        }
        .appCard(padding: 0)
    }

    private var accountCard: some View {
        VStack(spacing: 0) {
            deleteAccountRow
        }
        .appCard(padding: 0)
    }

    private var themeRow: some View {
        VStack(alignment: .leading, spacing: 12) {
            SettingsLabel(symbol: "circle.lefthalf.filled", title: "主题模式")

            Picker("主题模式", selection: $themeMode) {
                ForEach(ThemeMode.allCases, id: \.rawValue) { mode in
                    Text(mode.title).tag(mode.rawValue)
                }
            }
            .pickerStyle(.segmented)
        }
        .padding(12)
    }

    private func navigationRow(
        _ title: String,
        subtitle: String? = nil,
        symbol: String,
        route: AppRoute
    ) -> some View {
        NavigationLink(value: route) {
            HStack(spacing: 8) {
                SettingsLabel(symbol: symbol, title: title, subtitle: subtitle)
                Spacer(minLength: 8)
                SettingsChevron()
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 56)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func privacyToggleRow(
        title: String,
        subtitle: String? = nil,
        symbol: String,
        isOn: Bool,
        isSaving: Bool,
        action: @escaping () async -> String?
    ) -> some View {
        Button {
            Task {
                if let message = await action() {
                    toast.show(message)
                }
            }
        } label: {
            HStack(spacing: 8) {
                SettingsLabel(symbol: symbol, title: title, subtitle: subtitle, tint: palette.brandStrong)
                Spacer(minLength: 8)
                privacyAccessory(isOn: isOn)
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 56)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(isSaving)
        .accessibilityValue(Self.privacyAccessibilityValue(phase: privacy.phase, isOn: isOn))
    }

    static func privacyAccessibilityValue(phase: PrivacySettingsModel.Phase, isOn: Bool) -> String {
        switch phase {
        case .ready:
            return isOn ? "已开启" : "已关闭"
        case .idle, .loading:
            return "读取中"
        case .failed:
            return "读取失败"
        }
    }

    @ViewBuilder
    private func privacyAccessory(isOn: Bool) -> some View {
        switch privacy.phase {
        case .ready:
            SettingsSwitch(isOn: isOn)
        case .idle, .loading:
            Text("读取中…")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
        case .failed:
            Text("读取失败，点击重试")
                .font(.system(size: 12))
                .foregroundStyle(palette.danger)
        }
    }

    private var gameTypeRow: some View {
        VStack(alignment: .leading, spacing: 10) {
            SettingsLabel(
                symbol: "flag",
                title: "常用球种",
                subtitle: "「我的」段位卡优先展示，发起对局时自动预选"
            )

            LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                gameTypeOption(value: 0, label: "每次询问")
                ForEach(GameTypeCatalog.ordered) { item in
                    gameTypeOption(value: item.value, label: item.label)
                }
            }
        }
        .padding(12)
    }

    private func gameTypeOption(value: Int, label: String) -> some View {
        let isSelected = defaultGameType == value

        return Button {
            setDefaultGameType(value)
        } label: {
            Text(label)
                .font(.system(size: 13, weight: isSelected ? .semibold : .regular))
                .lineLimit(1)
                .foregroundStyle(isSelected ? palette.brandStrong : palette.textSecondary)
                .frame(maxWidth: .infinity)
                .frame(height: 34)
                .background(
                    isSelected ? palette.brandTint : palette.subtle,
                    in: RoundedRectangle(cornerRadius: 17)
                )
                .overlay {
                    RoundedRectangle(cornerRadius: 17)
                        .stroke(isSelected ? AppTheme.primary.opacity(0.42) : palette.border)
                }
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }

    private var deleteAccountRow: some View {
        Button {
            deleteAccount.open()
            showDeleteAccount = true
        } label: {
            HStack(spacing: 8) {
                SettingsLabel(
                    symbol: "trash",
                    title: "注销账号",
                    subtitle: "删除个人资料与关系，此操作不可恢复",
                    tint: palette.danger,
                    badgeBackground: AppTheme.danger.opacity(colorScheme == .dark ? 0.18 : 0.12),
                    titleColor: palette.danger
                )
                Spacer(minLength: 8)
                SettingsChevron(color: palette.danger)
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 56)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func readDefaultGameType() {
        guard let userId = session.user?.id else {
            defaultGameType = 0
            return
        }
        defaultGameType = preference.read(userId: userId)
    }

    private func setDefaultGameType(_ value: Int) {
        guard let userId = session.user?.id else { return }
        defaultGameType = preference.save(userId: userId, gameType: value)
        toast.show(defaultGameType > 0 ? "常用球种已更新" : "已改为每次询问")
    }
}
