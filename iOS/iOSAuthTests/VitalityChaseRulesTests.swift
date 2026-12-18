import XCTest
@testable import iOS

@MainActor
final class VitalityChaseRulesTests: XCTestCase {
    func testLabelsAndFormattersCoverCoreCodes() {
        XCTAssertEqual(VitalityChaseRules.chaseStatusLabel("pending_voucher"), "待上传凭证")
        XCTAssertEqual(VitalityChaseRules.chaseStatusLabel("approved"), "已入账")
        XCTAssertEqual(VitalityChaseRules.chaseReasonLabel("not_new_high"), "未刷新本赛季该球种最高排位分")
        XCTAssertEqual(VitalityChaseRules.chaseReasonLabel(""), "")
        XCTAssertEqual(VitalityChaseRules.vitalityReasonLabel("loss_deduct", change: -1), "排位负场 −1 活力值")
        XCTAssertEqual(VitalityChaseRules.vitalityReasonLabel("placement_protected", change: 0), "定级保护未扣减活力值")
        XCTAssertEqual(VitalityChaseRules.reviveCardTypeLabel("member_daily"), "会员每日复活卡")
        XCTAssertEqual(VitalityChaseRules.chaseBizTypeLabel("voucher_approve"), "凭证核验通过")
        XCTAssertEqual(VitalityChaseRules.chaseBizTypeLabel("voucher_resubmit"), "重新提交开台凭证")
        XCTAssertTrue(VitalityChaseRules.buildRedeemRequestNo(tierCode: "vip_7d").hasPrefix("redeem_vip_7d_"))
        XCTAssertGreaterThanOrEqual(VitalityChaseRules.ruleSections.count, 3)

        let fmt = ISO8601DateFormatter()
        let now = fmt.date(from: "2026-12-10T10:00:00Z")!
        XCTAssertTrue(VitalityChaseRules.canUploadVoucher(status: "rejected", deadlineISO: "2026-12-10T12:00:00Z", now: now))
        XCTAssertFalse(VitalityChaseRules.canUploadVoucher(status: "rejected", deadlineISO: "2026-12-10T09:00:00Z", now: now))
        XCTAssertEqual(VitalityChaseRules.reviveCardActionState(currentVitality: 0, maxVitality: 3).disabled, false)
        XCTAssertEqual(VitalityChaseRules.reviveCardActionState(currentVitality: 0, maxVitality: 3).title, "立即使用")
        XCTAssertEqual(VitalityChaseRules.reviveCardActionState(currentVitality: 2, maxVitality: 3).disabled, true)
        XCTAssertEqual(VitalityChaseRules.reviveCardActionState(currentVitality: 2, maxVitality: 3).title, "未耗尽")
        XCTAssertEqual(VitalityChaseRules.reviveCardActionState(currentVitality: 3, maxVitality: 3).disabled, true)
        XCTAssertEqual(VitalityChaseRules.reviveCardActionState(currentVitality: 3, maxVitality: 3).title, "已满")
    }

    func testCountdownAndChaseGapHints() {
        let formatter = ISO8601DateFormatter()
        let now = formatter.date(from: "2026-12-09T10:00:00Z")!
        XCTAssertEqual(
            VitalityChaseRules.formatVoucherCountdown(deadlineISO: "2026-12-09T12:30:00Z", now: now),
            "剩余 2 小时 30 分钟"
        )
        XCTAssertEqual(
            VitalityChaseRules.formatVoucherCountdown(deadlineISO: "2026-12-09T09:50:00Z", now: now),
            "已超过上传期限"
        )
        XCTAssertEqual(
            VitalityChaseRules.formatChaseGapHint(enabled: true, chaseLine: 1450, chaseGap: 0),
            "本季追分线 1450 分 · 下场赢球即可刷新最高赚追分值"
        )
        XCTAssertEqual(
            VitalityChaseRules.formatChaseGapHint(enabled: true, chaseLine: 1450, chaseGap: 35),
            "本季追分线 1450 分 · 再追 35 分刷新最高"
        )
        XCTAssertEqual(
            VitalityChaseRules.formatChaseGapHint(enabled: false, chaseLine: 1450, chaseGap: 10),
            ""
        )
    }

    func testOngoingMatchGuardVitalityBlockBranches() {
        let selfResp = StartMatchResponse(
            success: false,
            action: "blocked",
            blockReason: "self_vitality_empty",
            message: "今日活力值不足",
            matchId: nil,
            match: nil,
            ongoingMatch: nil,
            hasReviveCard: true,
            availableReviveCards: 1,
            isMember: true
        )
        let selfOutcome = OngoingMatchGuard.resolveStartMatchGuardAction(
            response: selfResp,
            selectedGameType: 3
        )
        if case .promptSelfVitalityEmpty(let prompt) = selfOutcome {
            XCTAssertEqual(prompt.kind, .selfEmpty)
            XCTAssertEqual(prompt.confirmText, "去用复活卡")
            XCTAssertEqual(prompt.cancelText, "改打练习赛")
        } else {
            XCTFail("expected promptSelfVitalityEmpty, got \(selfOutcome)")
        }

        let oppResp = StartMatchResponse(
            success: false,
            action: "blocked",
            blockReason: "opponent_vitality_empty",
            message: "对方活力值不足",
            matchId: nil,
            match: nil,
            ongoingMatch: nil
        )
        let oppOutcome = OngoingMatchGuard.resolveStartMatchGuardAction(
            response: oppResp,
            selectedGameType: 3
        )
        XCTAssertEqual(oppOutcome, .toastOpponentVitalityEmpty(message: "对方活力值不足"))

        let defaultOpp = VitalityChaseRules.resolveGatePrompt(blockReason: "opponent_vitality_empty", message: nil)
        XCTAssertEqual(defaultOpp?.message, "对方活力值不足，可改打练习赛。")

        let defaultSelf = VitalityChaseRules.resolveGatePrompt(
            blockReason: "self_vitality_empty",
            message: nil,
            hasReviveCard: false,
            availableReviveCards: 0,
            isMember: false
        )
        XCTAssertTrue(defaultSelf?.message.contains("练习赛不受限制") ?? false)
        XCTAssertFalse(defaultSelf?.message.contains("业务日") ?? true)
        let joinedRules = VitalityChaseRules.ruleSections.flatMap(\.items).joined(separator: "\n")
        XCTAssertTrue(joinedRules.contains("球馆"))
        XCTAssertFalse(joinedRules.contains("球房"))
        XCTAssertFalse(joinedRules.contains("业务日"))
    }
}
