import SwiftUI

struct ChasePointsView: View {
    enum RecordTab: String, CaseIterable {
        case logs = "追分明细"
        case redemptions = "兑换记录"
    }

    @EnvironmentObject private var session: SessionStore
    @EnvironmentObject private var navigator: AppNavigator
    @EnvironmentObject private var toast: ToastCenter
    @Environment(\.colorScheme) private var colorScheme

    @StateObject private var model: ChasePointsModel
    @State private var activeTab: RecordTab = .logs
    @State private var confirmTier: ChaseRedeemTierItem?

    private let onRedeemed: (() -> Void)?

    init(
        session: SessionStore,
        model: ChasePointsModel? = nil,
        onRedeemed: (() -> Void)? = nil
    ) {
        _model = StateObject(wrappedValue: model ?? ChasePointsModel(session: session))
        self.onRedeemed = onRedeemed
    }

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }

    var body: some View {
        Group {
            if session.identity == nil {
                StateMessageView(
                    icon: "lock.fill",
                    title: "登录后查看追分值",
                    actionTitle: "去登录"
                ) {
                    navigator.openLogin()
                }
            } else {
                ScrollView {
                    VStack(spacing: 14) {
                        if let account = model.account {
                            heroCard(account)
                            watermarksCard(account)
                            tiersCard
                            recordsCard
                        } else if let error = model.errorMessage {
                            StateMessageView(
                                icon: "exclamationmark.circle",
                                title: "追分值加载失败",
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

                        Text("说明：追分值仅来自真实排位新高与赛季奖励核验发放，仅限兑换本平台会员天数，不可购买、提现、转赠或用于对局押注。")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textMuted)
                            .multilineTextAlignment(.center)
                            .padding(.vertical, 8)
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
        .navigationTitle("追分值")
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
        .alert(item: $confirmTier) { tier in
            Alert(
                title: Text("确认兑换"),
                message: Text("消耗 \(String(tier.pointsCost)) 追分值兑换「\(tier.name)」（+\(String(tier.memberDays)) 天会员），确认后不可撤销。"),
                primaryButton: .default(Text("确认兑换")) {
                    Task {
                        if await model.redeem(tier) {
                            onRedeemed?()
                        }
                    }
                },
                secondaryButton: .cancel(Text("暂不"))
            )
        }
    }

    private func heroCard(_ account: ChasePointsAccountResponse) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("可用追分值")
                        .font(.system(size: 12))
                        .foregroundStyle(Color.white.opacity(0.76))
                    Text(String(account.availablePoints))
                        .font(.system(size: 36, weight: .bold))
                        .foregroundStyle(AppTheme.primary)
                }
                Spacer()
                Button("规则说明") {
                    navigator.open(.vitalityChaseRules)
                }
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(AppTheme.primary)
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(AppTheme.primary.opacity(0.16), in: Capsule())
                .buttonStyle(.plain)
            }

            HStack(spacing: 24) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("待核验冻结")
                        .font(.system(size: 11))
                        .foregroundStyle(Color.white.opacity(0.68))
                    Text(String(account.pendingPoints))
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(.white)
                }
                if let seasonName = account.currentSeasonName, !seasonName.isEmpty {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("当前赛季")
                            .font(.system(size: 11))
                            .foregroundStyle(Color.white.opacity(0.68))
                        Text(seasonName)
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(.white)
                    }
                }
            }
            .padding(.top, 6)

            if account.frozen {
                let reason = account.frozenReason ?? ""
                Text(reason.isEmpty ? "账户追分值已冻结" : "账户追分值已冻结：\(reason)")
                    .font(.system(size: 12))
                    .foregroundStyle(AppTheme.warning)
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(AppTheme.warning.opacity(0.18), in: RoundedRectangle(cornerRadius: 10))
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

    private func watermarksCard(_ account: ChasePointsAccountResponse) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("本赛季追分线")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(palette.textPrimary)
                Spacer()
                Text("突破新高并核验开台后计入")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textMuted)
            }

            if account.watermarks.isEmpty {
                Text("完成任意球种 10 场定级赛后，将建立对应追分线")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textMuted)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.vertical, 14)
            } else {
                ForEach(account.watermarks) { wm in
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(wm.gameTypeName)
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(palette.textPrimary)
                            Text("基线 \(String(wm.baselineScore)) · 当前 \(String(wm.currentScore))")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                        }
                        Spacer()
                        VStack(alignment: .trailing, spacing: 3) {
                            Text("追分线 \(String(wm.watermarkScore))")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundStyle(palette.textPrimary)
                            Text(wm.gap > 0 ? "还差 \(String(wm.gap)) 分突破" : "已位于新高线")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(wm.gap > 0 ? AppTheme.warning : Color(hex: 0x18B05B))
                        }
                    }
                    .padding(12)
                    .background(palette.subtle, in: RoundedRectangle(cornerRadius: 12))
                }
            }
        }
        .appCard()
    }

    private var tiersCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("追分值兑换会员")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(palette.textPrimary)
                Spacer()
                Text("不可充值/提现/转让")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textMuted)
            }

            if model.tiers.isEmpty {
                Text("暂无开放兑换档位")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textMuted)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.vertical, 14)
            } else {
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                    ForEach(model.tiers) { tier in
                        let enabled = model.canRedeem(tier)
                        VStack(alignment: .leading, spacing: 6) {
                            Text(tier.name)
                                .font(.system(size: 14, weight: .bold))
                                .foregroundStyle(palette.textPrimary)
                            Text("+\(String(tier.memberDays)) 天 VIP")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundStyle(palette.brandStrong)
                            Text("\(String(tier.pointsCost)) 追分值")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)

                            let buttonDisabled = !enabled || model.isRedeeming
                            Button("立即兑换") {
                                if enabled {
                                    confirmTier = tier
                                } else {
                                    toast.show(model.account?.frozen == true ? "追分值账户已冻结" : "可用追分值不足")
                                }
                            }
                            .font(.system(size: 12, weight: .bold))
                            .foregroundStyle(buttonDisabled ? palette.textMuted : Color(hex: 0x231C0B))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 7)
                            .background(buttonDisabled ? palette.card : AppTheme.primary, in: Capsule())
                            .overlay(
                                Capsule()
                                    .stroke(buttonDisabled ? palette.border : Color.clear, lineWidth: 1)
                            )
                            .disabled(model.isRedeeming)
                        }
                        .padding(12)
                        .background(palette.subtle, in: RoundedRectangle(cornerRadius: 12))
                    }
                }
            }
        }
        .appCard()
    }

    private var recordsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Picker("记录类型", selection: $activeTab) {
                ForEach(RecordTab.allCases, id: \.self) { tab in
                    Text(tab.rawValue).tag(tab)
                }
            }
            .pickerStyle(.segmented)

            if activeTab == .logs {
                if (model.isLoading || model.isLoadingRecords) && model.logs.isEmpty {
                    Text("正在加载明细...")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textMuted)
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding(.vertical, 14)
                } else if model.logs.isEmpty {
                    Text("暂无追分值变动记录")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textMuted)
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding(.vertical, 14)
                } else {
                    ForEach(model.logs) { item in
                        HStack(alignment: .center, spacing: 10) {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(VitalityChaseRules.chaseBizTypeLabel(item.bizType))
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundStyle(palette.textPrimary)
                                if !item.remark.isEmpty {
                                    Text(item.remark)
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                }
                                Text("\(VitalityChaseRules.shortTime(item.createdAt)) · 可用 \(String(item.availableAfter))")
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.textMuted)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                if item.availableChange != 0 {
                                    Text(item.availableChange > 0 ? "+\(String(item.availableChange)) 可用" : "\(String(item.availableChange)) 可用")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundStyle(item.availableChange > 0 ? Color(hex: 0x18B05B) : AppTheme.warning)
                                }
                                if item.pendingChange != 0 {
                                    Text(item.pendingChange > 0 ? "+\(String(item.pendingChange)) 待核验" : "\(String(item.pendingChange)) 待核验")
                                        .font(.system(size: 11, weight: .semibold))
                                        .foregroundStyle(palette.brandStrong)
                                }
                            }
                        }
                        .padding(.vertical, 8)
                        .overlay(alignment: .top) {
                            Rectangle().fill(palette.border).frame(height: 1)
                        }
                    }
                    if model.hasMoreLogs {
                        Button("加载更多") { Task { await model.loadMoreLogs() } }
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.brandStrong)
                            .frame(maxWidth: .infinity)
                            .padding(.top, 6)
                    }
                }
            } else {
                if (model.isLoading || model.isLoadingRecords) && model.redemptions.isEmpty {
                    Text("正在加载明细...")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textMuted)
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding(.vertical, 14)
                } else if model.redemptions.isEmpty {
                    Text("暂无兑换记录")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textMuted)
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding(.vertical, 14)
                } else {
                    ForEach(model.redemptions) { item in
                        HStack {
                            VStack(alignment: .leading, spacing: 3) {
                                Text("\(item.tierName)（+\(String(item.memberDays))天）")
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundStyle(palette.textPrimary)
                                Text("有效期至 \(VitalityChaseRules.shortTime(item.memberExpiresAfter))")
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textSecondary)
                                Text(VitalityChaseRules.shortTime(item.createdAt))
                                    .font(.system(size: 11))
                                    .foregroundStyle(palette.textMuted)
                            }
                            Spacer()
                            Text("-\(String(item.pointsCost))")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundStyle(AppTheme.warning)
                        }
                        .padding(.vertical, 8)
                        .overlay(alignment: .top) {
                            Rectangle().fill(palette.border).frame(height: 1)
                        }
                    }
                    if model.hasMoreRedemptions {
                        Button("加载更多") { Task { await model.loadMoreRedemptions() } }
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.brandStrong)
                            .frame(maxWidth: .infinity)
                            .padding(.top, 6)
                    }
                }
            }
        }
        .appCard()
    }
}
