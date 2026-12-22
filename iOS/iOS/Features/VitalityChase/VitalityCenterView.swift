import SwiftUI

struct VitalityCenterView: View {
    @EnvironmentObject private var session: SessionStore
    @EnvironmentObject private var navigator: AppNavigator
    @EnvironmentObject private var toast: ToastCenter
    @Environment(\.colorScheme) private var colorScheme

    @StateObject private var model: VitalityCenterModel
    @State private var pendingReviveCard: ReviveCardItem?

    init(session: SessionStore, model: VitalityCenterModel? = nil) {
        _model = StateObject(wrappedValue: model ?? VitalityCenterModel(session: session))
    }

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }
    private var heroAccentColor: Color { colorScheme == .dark ? palette.brandStrong : .white }

    var body: some View {
        Group {
            if session.identity == nil {
                StateMessageView(
                    icon: "lock.fill",
                    title: "登录后查看活力中心",
                    actionTitle: "去登录"
                ) {
                    navigator.openLogin()
                }
            } else {
                ScrollView {
                    VStack(spacing: 14) {
                        if let status = model.status {
                            heroCard(status)
                            channelsCard(status)
                            cardsSection(status)
                            logsSection
                        } else if let error = model.errorMessage {
                            StateMessageView(
                                icon: "exclamationmark.circle",
                                title: "活力信息加载失败",
                                detail: error,
                                actionTitle: "重新加载"
                            ) {
                                Task { await model.refresh() }
                            }
                        } else {
                            ProgressView("加载中…")
                                .frame(maxWidth: .infinity)
                                .padding(.top, 80)
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 14)
                }
                .refreshable {
                    await model.refresh()
                }
            }
        }
        .background(palette.page.ignoresSafeArea())
        .navigationTitle("活力中心")
        .navigationBarTitleDisplayMode(.inline)
        .task { await model.syncIdentityAndLoad() }
        .onChange(of: session.identity) { _, _ in
            Task { await model.syncIdentityAndLoad() }
        }
        .onChange(of: model.toastMessage) { _, msg in
            guard let msg else { return }
            toast.show(msg)
            model.toastMessage = nil
        }
        .alert(
            "确认使用复活卡",
            isPresented: Binding(
                get: { pendingReviveCard != nil },
                set: { if !$0 { pendingReviveCard = nil } }
            ),
            presenting: pendingReviveCard
        ) { card in
            Button("取消", role: .cancel) { pendingReviveCard = nil }
            Button("确认使用", role: .destructive) {
                let target = card
                pendingReviveCard = nil
                Task { await model.useReviveCard(target) }
            }
        } message: { card in
            Text("确定使用「\(VitalityChaseRules.reviveCardTypeLabel(card.cardType))」吗？使用后回满当前活力，不可撤销。")
        }
    }

    private func heroCard(_ status: VitalityStatusResponse) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("今日排位活力")
                        .font(.system(size: 12))
                        .foregroundStyle(Color.white.opacity(0.76))
                    HStack(alignment: .firstTextBaseline, spacing: 4) {
                        Text(String(status.currentVitality))
                            .font(.system(size: 36, weight: .bold))
                            .foregroundStyle(heroAccentColor)
                        Text("/ \(String(status.maxVitality))")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(Color.white.opacity(0.8))
                    }
                }
                Spacer()
                Button("规则说明") {
                    navigator.open(.vitalityChaseRules)
                }
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(.white)
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(Color.black.opacity(0.18), in: Capsule())
                .frame(minWidth: 44, minHeight: 44)
                .contentShape(Rectangle())
                .buttonStyle(.plain)
            }

            HStack(spacing: 8) {
                ForEach(1...max(1, status.maxVitality), id: \.self) { index in
                    Capsule()
                        .fill(index <= status.currentVitality ? heroAccentColor : Color.white.opacity(0.16))
                        .frame(height: 8)
                }
            }

            VStack(alignment: .leading, spacing: 4) {
                Text(status.gateEnabled ? "排位输球扣 1 活力；定级赛前 10 场不扣，练习赛不限。" : "当前未开启活力限制。")
                    .font(.system(size: 12))
                    .foregroundStyle(Color.white.opacity(0.82))
                if !status.nextRefillAt.isEmpty {
                    Text("下次自动补满：\(VitalityChaseRules.shortTime(status.nextRefillAt))")
                        .font(.system(size: 11))
                        .foregroundStyle(Color.white.opacity(0.65))
                }
            }
        }
        .padding(16)
        .background(
            LinearGradient(
                colors: palette.heroColors,
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            ),
            in: RoundedRectangle(cornerRadius: 18)
        )
    }

    private func channelsCard(_ status: VitalityStatusResponse) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("恢复活力途径")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(palette.textPrimary)
                Spacer()
                if let summary = channelSummaryText(status) {
                    Text(summary)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textMuted)
                }
            }

            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("会员每日领复活卡")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.textPrimary)
                    Text(status.isMember ? "当日有效，使用立即回满活力" : "开通 VIP 每日可领 1 张限时复活卡")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                Spacer(minLength: 8)
                if status.isMember {
                    let memberCardDisabled = !status.memberDailyCardEnabled || status.memberDailyCardClaimed || model.isActing
                    pillButtonStyle(
                        Button(status.memberDailyCardClaimed ? "今日已领" : (status.memberDailyCardEnabled ? "立即领取" : "未开启")) {
                            Task { await model.claimMemberCard() }
                        }
                        .disabled(memberCardDisabled),
                        disabled: memberCardDisabled
                    )
                } else {
                    Button("去开通") {
                        navigator.open(.memberCenter)
                    }
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.brandStrong)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(palette.brandTint, in: Capsule())
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
                    .buttonStyle(.plain)
                }
            }
            .padding(12)
            .background(palette.subtle, in: RoundedRectangle(cornerRadius: 12))

            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("连续签到 \(String(status.checkinStreakDays))/\(String(status.checkinTargetDays)) 天")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.textPrimary)
                    Text("满 \(String(status.checkinTargetDays)) 天赠 1 张复活卡（\(String(status.checkinCardValidDays)) 天有效）")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                Spacer(minLength: 8)
                let checkinDisabled = status.checkinTodayDone || model.isActing
                pillButtonStyle(
                    Button(status.checkinTodayDone ? "今日已签" : "立即签到") {
                        Task { await model.dailyCheckin() }
                    }
                    .disabled(checkinDisabled),
                    disabled: checkinDisabled
                )
            }
            .padding(12)
            .background(palette.subtle, in: RoundedRectangle(cornerRadius: 12))
        }
        .appCard()
    }

    private func channelSummaryText(_ status: VitalityStatusResponse) -> String? {
        if status.isMember && status.memberDailyCardEnabled && !status.memberDailyCardClaimed {
            return "今日可领 1 张"
        }
        return nil
    }

    private func pillButtonStyle<V: View>(_ button: V, disabled: Bool) -> some View {
        button
            .font(.system(size: 12, weight: .bold))
            .foregroundStyle(disabled ? palette.textSecondary : .white)
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(disabled ? palette.border : AppTheme.primary, in: Capsule())
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(Rectangle())
            .buttonStyle(.plain)
    }

    private func cardsSection(_ status: VitalityStatusResponse) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("我的复活卡")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(palette.textPrimary)
                Spacer()
                Text("\(String(model.availableCards.count)) 张可用")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textMuted)
            }

            if model.availableCards.isEmpty {
                Text("暂无可用复活卡")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textMuted)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.vertical, 16)
            } else {
                ForEach(model.availableCards) { card in
                    HStack(spacing: 10) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(VitalityChaseRules.reviveCardTypeLabel(card.cardType))
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.textPrimary)
                            Text("过期时间：\(VitalityChaseRules.shortTime(card.expiresAt))")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                        }
                        Spacer()
                        let cardAction = VitalityChaseRules.reviveCardActionState(
                            currentVitality: status.currentVitality,
                            maxVitality: status.maxVitality
                        )
                        let useCardDisabled = cardAction.disabled || model.isActing
                        pillButtonStyle(
                            Button(cardAction.title) {
                                pendingReviveCard = card
                            }
                            .disabled(useCardDisabled),
                            disabled: useCardDisabled
                        )
                    }
                    .padding(12)
                    .background(palette.subtle, in: RoundedRectangle(cornerRadius: 12))
                }
            }
        }
        .appCard()
    }

    private var logsSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("活力明细")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(palette.textPrimary)
                Spacer()
                if model.logsTotal > 0 {
                    Text("共 \(String(model.logsTotal)) 条")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textMuted)
                }
            }

            if (model.isLoading || model.isLoadingLogs) && model.logs.isEmpty {
                Text("正在加载明细...")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textMuted)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.vertical, 16)
            } else if model.logs.isEmpty {
                Text("暂无活力变化记录")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textMuted)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.vertical, 16)
            } else {
                ForEach(model.logs) { item in
                    HStack(alignment: .center, spacing: 10) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(VitalityChaseRules.vitalityBizTypeLabel(item.bizType))
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.textPrimary)
                            if !item.remark.isEmpty {
                                Text(item.remark)
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textSecondary)
                            }
                            Text("\(VitalityChaseRules.shortTime(item.createdAt)) · 结余 \(String(item.balanceAfter))")
                                .font(.system(size: 11))
                                .foregroundStyle(palette.textMuted)
                        }
                        Spacer()
                        Text(item.changeAmount > 0 ? "+\(String(item.changeAmount))" : String(item.changeAmount))
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(item.changeAmount > 0 ? palette.success : (item.changeAmount < 0 ? AppTheme.warning : palette.textSecondary))
                    }
                    .padding(.vertical, 8)
                    .overlay(alignment: .top) {
                        Rectangle().fill(palette.border).frame(height: 1)
                    }
                }
                if model.hasMoreLogs {
                    Button(model.isLoadingMore ? "加载中..." : "加载更多") {
                        Task { await model.loadMoreLogs() }
                    }
                    .disabled(model.isLoadingMore)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(model.isLoadingMore ? palette.textMuted : palette.brandStrong)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .contentShape(Rectangle())
                    .padding(.top, 2)
                }
            }
        }
        .appCard()
    }
}
