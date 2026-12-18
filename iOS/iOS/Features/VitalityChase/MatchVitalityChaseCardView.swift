import SwiftUI

/// 活力值变化与追分值核验卡片，对应小程序 `components/matchVitalityChaseCard.vue`。
struct MatchVitalityChaseCardView: View {
    @Environment(\.colorScheme) private var colorScheme

    let vitalityChange: Int?
    let vitalityReason: String?
    let chasePoints: MatchChasePointsInfo?
    var isSpectating: Bool = false
    var contentPadding: CGFloat = 20
    var showsBorder: Bool = false
    let onUploadVoucher: () -> Void
    let onOpenVitalityRules: () -> Void

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }

    static func shouldShow(
        viewerRole: String?,
        vitalityChange: Int?,
        vitalityReason: String?,
        chasePoints: MatchChasePointsInfo?
    ) -> Bool {
        viewerRole != "referee"
            && (chasePoints != nil || (vitalityReason?.isEmpty == false) || (vitalityChange ?? 0) != 0)
    }

    static func unearnedReasonLabel(for chasePoints: MatchChasePointsInfo) -> String {
        if chasePoints.points > 0 || (!chasePoints.status.isEmpty && chasePoints.status != "none") {
            return ""
        }
        return VitalityChaseRules.chaseReasonLabel(chasePoints.reasonCode)
    }

    static func allowsVoucherUpload(
        for chasePoints: MatchChasePointsInfo,
        isSpectating: Bool,
        now: Date = Date()
    ) -> Bool {
        !isSpectating && VitalityChaseRules.canUploadVoucher(
            status: chasePoints.status,
            deadlineISO: chasePoints.uploadDeadlineAt,
            now: now
        )
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("活力与追分值")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(palette.textPrimary)
                Spacer()
                Button("规则说明", action: onOpenVitalityRules)
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.brandStrong)
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
                    .buttonStyle(.plain)
            }

            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("活力变化")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                    let vChange = vitalityChange ?? 0
                    let vColor: Color = vChange < 0
                        ? AppTheme.warning
                        : (vChange > 0 ? palette.success : palette.textPrimary)
                    Text(VitalityChaseRules.vitalityReasonLabel(vitalityReason, change: vChange))
                        .font(.system(size: 13, weight: .bold))
                        .foregroundStyle(vColor)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(10)
                .background(palette.subtle, in: RoundedRectangle(cornerRadius: 10))

                if let cp = chasePoints {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("追分值状态")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textSecondary)
                        let statusLabel = VitalityChaseRules.chaseStatusLabel(cp.status)
                        Text(cp.points > 0 ? "+\(String(cp.points)) (\(statusLabel))" : statusLabel)
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(
                                cp.status == "approved"
                                    ? palette.success
                                    : ((cp.status == "pending_voucher" || cp.status == "rejected")
                                        ? AppTheme.warning
                                        : palette.textPrimary)
                            )
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(10)
                    .background(palette.subtle, in: RoundedRectangle(cornerRadius: 10))
                }
            }

            if let cp = chasePoints {
                if let before = cp.chaseLineBefore, let after = cp.chaseLineAfter, (before > 0 || after > 0) {
                    HStack {
                        Text("追分线变化")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        Spacer()
                        Text("\(String(before)) → \(String(after))")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.textPrimary)
                    }
                }
                let reasonText = Self.unearnedReasonLabel(for: cp)
                if !reasonText.isEmpty {
                    HStack {
                        Text("未获得原因")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        Spacer()
                        Text(reasonText)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.textPrimary)
                    }
                }
                let canUpload = Self.allowsVoucherUpload(for: cp, isSpectating: isSpectating)
                if canUpload {
                    let countdown = VitalityChaseRules.formatVoucherCountdown(deadlineISO: cp.uploadDeadlineAt)
                    if !countdown.isEmpty {
                        HStack {
                            Text("核验倒计时")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                            Spacer()
                            Text(countdown)
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(AppTheme.warning)
                        }
                    }
                }
                if let rejectReason = cp.rejectReason, !rejectReason.isEmpty {
                    Text("驳回原因：\(rejectReason)")
                        .font(.system(size: 12))
                        .foregroundStyle(AppTheme.warning)
                        .padding(8)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(AppTheme.warning.opacity(0.12), in: RoundedRectangle(cornerRadius: 8))
                }
                if canUpload {
                    Button(action: onUploadVoucher) {
                        Text(cp.status == "rejected" ? "重新提交开台凭证" : "上传开台凭证激活追分值")
                    }
                    .buttonStyle(.appPrimary)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(contentPadding)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16))
        .overlay {
            if showsBorder {
                RoundedRectangle(cornerRadius: 16)
                    .stroke(palette.border, lineWidth: 1)
            }
        }
    }
}
