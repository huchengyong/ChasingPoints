import SwiftUI

/// 选择球友：列出服务端候选，点击直接进入约球发起页。
struct OpponentSelectorView: View {
    @EnvironmentObject private var session: SessionStore
    @EnvironmentObject private var navigator: AppNavigator
    @Environment(\.colorScheme) private var colorScheme
    @StateObject private var model: OpponentSelectorModel
    @State private var shouldReloadOnAppear = false
    private let selectedUserId: Int64?
    private let onSelect: ((OpponentCandidate) -> Void)?
    private let onAddFriend: (() -> Void)?

    init(
        session: SessionStore,
        model: OpponentSelectorModel? = nil,
        selectedUserId: Int64? = nil,
        onSelect: ((OpponentCandidate) -> Void)? = nil,
        onAddFriend: (() -> Void)? = nil
    ) {
        _model = StateObject(wrappedValue: model ?? OpponentSelectorModel(session: session))
        self.selectedUserId = selectedUserId
        self.onSelect = onSelect
        self.onAddFriend = onAddFriend
    }

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }
    private var isPickerSheet: Bool { onSelect != nil }

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                if !isPickerSheet {
                    intro
                }
                content
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 14)
        }
        .background(palette.page.ignoresSafeArea())
        .navigationTitle("选择球友")
        .navigationBarTitleDisplayMode(.inline)
        .task { await model.loadIfNeeded() }
        .onAppear {
            guard shouldReloadOnAppear else { return }
            shouldReloadOnAppear = false
            Task { await model.retry() }
        }
    }

    private var intro: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("选择一位球友")
                .font(.system(size: 19, weight: .heavy))
                .foregroundStyle(palette.textPrimary)
            Text("好友优先展示，最近对手按最近对局排序。点头像直接进入约球发起页。")
                .font(.system(size: 12, weight: .regular))
                .foregroundStyle(palette.textSecondary)
                .lineSpacing(3)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .appCard(padding: 15)
    }

    @ViewBuilder
    private var content: some View {
        switch model.phase {
        case .idle, .loading:
            stateBlock {
                ProgressView()
                    .tint(AppTheme.primary)
                Text("加载球友中...")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
            }
        case .empty:
            stateBlock {
                Text("暂无可邀请的球友")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(palette.textPrimary)
                Text("先添加好友或完成一场平台注册对局后再试。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .multilineTextAlignment(.center)
                Button("去添加好友") {
                    if let onAddFriend {
                        onAddFriend()
                    } else {
                        shouldReloadOnAppear = true
                        navigator.open(.addFriend)
                    }
                }
                .buttonStyle(.appPill)
                .padding(.top, 4)
            }
        case .loaded:
            VStack(spacing: 8) {
                ForEach(model.opponents) { opponent in
                    opponentRow(opponent)
                }
            }
        case .failed(let failure):
            stateBlock {
                Text("加载球友失败")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(palette.textPrimary)
                Text(failure.feedback(resource: "球友").description)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .multilineTextAlignment(.center)
                Button("重试") { Task { await model.retry() } }
                    .buttonStyle(.appPill)
                    .padding(.top, 4)
            }
        }
    }

    private func stateBlock<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        VStack(spacing: 10) {
            content()
        }
        .frame(maxWidth: .infinity)
        .padding(.top, isPickerSheet ? 48 : 80)
    }

    private func opponentRow(_ opponent: OpponentCandidate) -> some View {
        let isSelected = selectedUserId.map { $0 > 0 && $0 == opponent.userId } ?? false
        return Button {
            if let onSelect {
                onSelect(opponent)
            } else {
                navigator.open(.challengeCompose(target: ChallengeComposeTarget(
                    userId: opponent.userId,
                    nickname: opponent.name,
                    avatar: opponent.avatar
                )))
            }
        } label: {
            HStack(spacing: 10) {
                AvatarView(avatar: opponent.avatar, userId: opponent.userId, size: 46)
                VStack(alignment: .leading, spacing: 3) {
                    Text(opponent.name)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(palette.textPrimary)
                        .lineLimit(1)
                    Text(opponent.sourceText)
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textMuted)
                }
                Spacer(minLength: 0)
                if isSelected {
                    Image(systemName: "checkmark")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(palette.brandStrong)
                        .accessibilityHidden(true)
                } else if !isPickerSheet {
                    Image(systemName: "chevron.right")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textMuted)
                        .accessibilityHidden(true)
                }
            }
            .padding(11)
            .background(isSelected ? palette.brandTint : palette.card, in: RoundedRectangle(cornerRadius: 11))
            .overlay {
                RoundedRectangle(cornerRadius: 11)
                    .stroke(isSelected ? AppTheme.primary : palette.border, lineWidth: isSelected ? 1.5 : 1)
            }
        }
        .buttonStyle(.plain)
    }
}
