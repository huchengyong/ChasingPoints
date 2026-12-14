import Foundation

struct VitalityGatePrompt: Equatable {
    enum Kind: Equatable {
        case selfEmpty
        case opponentEmpty
    }

    let kind: Kind
    let title: String
    let message: String
    let hasReviveCard: Bool
    let availableReviveCards: Int
    let isMember: Bool
    let confirmText: String
    let cancelText: String
}

struct VitalityChaseRuleSection: Identifiable, Equatable {
    let key: String
    let title: String
    let summary: String
    let items: [String]

    var id: String { key }
}

enum VitalityChaseRules {
    static let chaseReasonText: [String: String] = [
        "in_placement": "你仍在定级赛中，定级完成后开始累计追分值",
        "opponent_in_placement": "对手仍在定级赛中，双方定级完成后才产生追分值",
        "not_new_high": "未刷新本赛季该球种最高排位分",
        "not_rated": "本场未计入有效排位（如练习赛、平局或同对手当日第6场起）",
        "legacy_rules": "旧规则对局不产生追分值",
        "frozen": "追分值账户已冻结，本次未发放",
        "feature_off": "追分值功能未开启或对局早于上线时间"
    ]

    static let chaseStatusText: [String: String] = [
        "none": "未产生",
        "pending_voucher": "待上传凭证",
        "pending_review": "审核中",
        "approved": "已入账",
        "rejected": "已驳回",
        "expired": "超时作废",
        "voided": "已冲正作废"
    ]

    static let vitalityReasonText: [String: String] = [
        "winner": "胜方不消耗活力值",
        "match_loss": "排位负场消耗 1 点活力值",
        "placement_protected": "定级保护未扣减活力值",
        "not_rated": "非有效排位未扣减活力值",
        "feature_off": "活力值门槛未开启"
    ]

    static let chaseBizTypeText: [String: String] = [
        "match_pending": "对局刷新最高（待核验）",
        "voucher_approve": "凭证核验通过",
        "voucher_reject": "凭证驳回作废",
        "voucher_expire": "凭证超时未传作废",
        "season_qualified": "赛季达标奖励",
        "season_rank": "赛季名次奖励",
        "redeem_member": "兑换会员天数",
        "admin_adjust": "平台手工调整",
        "match_void_clawback": "无效对局扣回",
        "voucher_resubmit": "重新提交开台凭证"
    ]

    static let vitalityBizTypeText: [String: String] = [
        "match_loss": "排位负场消耗",
        "revive_card": "使用复活卡回满",
        "match_void_refund": "无效对局返还"
    ]

    static let reviveCardTypeText: [String: String] = [
        "member_daily": "会员每日复活卡",
        "checkin": "连续签到复活卡"
    ]

    static let ruleSections: [VitalityChaseRuleSection] = [
        VitalityChaseRuleSection(
            key: "concepts",
            title: "三个核心概念（互不混淆）",
            summary: "排位分、活力值、追分值各自独立计算与使用",
            items: [
                "排位分（V2）：只衡量个人实力、段位与榜单名次，赢加输扣，不可消费或兑换。",
                "活力值：参加排位赛的每日资格，全局各球种共用，输一场有效排位扣 1 点，每业务日自动回满；会员“成长值”仅用于VIP等级展示，与活力值完全独立。",
                "追分值（积分）：可兑换平台会员天数；仅当双方都完成定级后，你的排位分刷新本赛季最高时发放超出部分。"
            ]
        ),
        VitalityChaseRuleSection(
            key: "vitality",
            title: "活力值与复活卡规则",
            summary: "每日自动恢复，定级期免扣，练习赛不限",
            items: [
                "定级赛保护：某球种 V2 已计分不足 10 场时，输球不扣活力值，保障新人完成定级。",
                "开局门槛：仅排位赛要求双方活力值 ≥ 1；练习赛不受活力值限制。",
                "复活卡补充：活力值为 0 时可用复活卡回满（会员每日可领 1 张当日有效卡；非会员连续签到满 3 天可领 1 张限时卡）。"
            ]
        ),
        VitalityChaseRuleSection(
            key: "chase_points",
            title: "追分值核验与隔离底线",
            summary: "开台订单截图核验发放，杜绝互刷与涉赌风险",
            items: [
                "追分线按“用户 × 球种 × 赛季”独立记录，只升不降；掉分后再打回未超出部分不重复发放。",
                "对局产生的追分值先进入“待核验”，需在 48 小时内上传真实球房付费开台订单截图，核验通过后转为可用。",
                "无论核验是否通过或超时作废，追分线均照常抬升；输方永远不扣追分值，活力值与追分值之间无任何换算或购买通道。"
            ]
        )
    ]

    static func chaseReasonLabel(_ reasonCode: String?) -> String {
        guard let reasonCode, !reasonCode.isEmpty else { return "" }
        return chaseReasonText[reasonCode] ?? "未产生追分值"
    }

    static func chaseStatusLabel(_ status: String?) -> String {
        guard let status, !status.isEmpty else { return "未知状态" }
        return chaseStatusText[status] ?? status
    }

    static func vitalityReasonLabel(_ reason: String?, change: Int = 0) -> String {
        if change < 0 { return "排位负场 −1 活力值" }
        if let reason, let text = vitalityReasonText[reason] { return text }
        return "活力值无变化"
    }

    static func chaseBizTypeLabel(_ bizType: String) -> String {
        chaseBizTypeText[bizType] ?? (bizType.isEmpty ? "追分值变动" : bizType)
    }

    static func vitalityBizTypeLabel(_ bizType: String) -> String {
        vitalityBizTypeText[bizType] ?? (bizType.isEmpty ? "活力值变动" : bizType)
    }

    static func reviveCardTypeLabel(_ cardType: String?) -> String {
        guard let cardType else { return "复活卡" }
        return reviveCardTypeText[cardType] ?? "复活卡"
    }

    static func formatVoucherCountdown(deadlineISO: String?, now: Date = Date()) -> String {
        guard let deadlineISO, !deadlineISO.isEmpty,
              let deadline = parseISO(deadlineISO) else {
            return ""
        }
        let diff = deadline.timeIntervalSince(now)
        if diff <= 0 { return "已超过上传期限" }
        let totalMinutes = Int(floor(diff / 60))
        let hours = totalMinutes / 60
        let minutes = totalMinutes % 60
        return "剩余 \(String(hours)) 小时 \(String(minutes)) 分钟"
    }

    static func canUploadVoucher(status: String?, deadlineISO: String?, now: Date = Date()) -> Bool {
        guard status == "pending_voucher" || status == "rejected" else { return false }
        guard let deadlineISO, !deadlineISO.isEmpty else { return true }
        guard let deadline = parseISO(deadlineISO) else { return true }
        return deadline > now
    }

    static func reviveCardActionState(currentVitality: Int, maxVitality: Int) -> (title: String, disabled: Bool) {
        if currentVitality >= maxVitality {
            return ("已满", true)
        }
        if currentVitality > 0 {
            return ("未耗尽", true)
        }
        return ("立即使用", false)
    }

    static func formatChaseGapHint(enabled: Bool?, chaseLine: Int?, chaseGap: Int?) -> String {
        guard enabled == true, let chaseLine, chaseLine > 0 else { return "" }
        let gap = max(0, chaseGap ?? 0)
        if gap == 0 {
            return "本季追分线 \(String(chaseLine)) 分 · 下场赢球即可刷新最高赚追分值"
        }
        return "本季追分线 \(String(chaseLine)) 分 · 再追 \(String(gap)) 分刷新最高"
    }

    static func resolveGatePrompt(
        blockReason: String?,
        message: String?,
        hasReviveCard: Bool? = nil,
        availableReviveCards: Int? = nil,
        isMember: Bool? = nil
    ) -> VitalityGatePrompt? {
        guard let blockReason,
              blockReason == "self_vitality_empty" || blockReason == "opponent_vitality_empty" else {
            return nil
        }
        if blockReason == "opponent_vitality_empty" {
            return VitalityGatePrompt(
                kind: .opponentEmpty,
                title: "无法开始排位",
                message: (message?.isEmpty == false) ? message! : "对方活力值不足，暂时无法开始排位",
                hasReviveCard: false,
                availableReviveCards: 0,
                isMember: false,
                confirmText: "知道了",
                cancelText: ""
            )
        }
        let hasCard = hasReviveCard == true
        let member = isMember == true
        let defaultMsg = hasCard
            ? "活力值已耗尽，可使用复活卡立即回满。"
            : "当前业务日活力值已耗尽，下一业务日自动回满。"
        let confirmTitle = hasCard ? "去用复活卡" : (member ? "前往活力中心" : "去签到领卡")
        return VitalityGatePrompt(
            kind: .selfEmpty,
            title: "活力值不足",
            message: (message?.isEmpty == false) ? message! : defaultMsg,
            hasReviveCard: hasCard,
            availableReviveCards: availableReviveCards ?? 0,
            isMember: member,
            confirmText: confirmTitle,
            cancelText: "改打练习赛"
        )
    }

    static func buildRedeemRequestNo(tierCode: String, now: Date = Date()) -> String {
        let code = tierCode.isEmpty ? "vip" : tierCode
        let millis = Int64(now.timeIntervalSince1970 * 1000)
        let suffix = String(UUID().uuidString.prefix(8)).lowercased()
        return "redeem_\(code)_\(String(millis))_\(suffix)"
    }

    static func shortTime(_ iso: String?) -> String {
        guard let iso, !iso.isEmpty else { return "--" }
        let formatted = AppFormat.shortDateTime(iso)
        return formatted.isEmpty ? "--" : formatted
    }

    private static func parseISO(_ value: String) -> Date? {
        let fractional = ISO8601DateFormatter()
        fractional.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = fractional.date(from: value) { return date }
        let plain = ISO8601DateFormatter()
        plain.formatOptions = [.withInternetDateTime]
        return plain.date(from: value)
    }
}
