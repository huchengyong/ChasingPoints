package cn.dianzaozao.zhuifen.features.vitalitychase

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VitalityChaseRulesTest {

    @Test
    fun labelsAndFormattersCoverCoreCodes() {
        assertEquals("待上传凭证", VitalityChaseRules.chaseStatusLabel("pending_voucher"))
        assertEquals("已入账", VitalityChaseRules.chaseStatusLabel("approved"))
        assertEquals("未知状态", VitalityChaseRules.chaseStatusLabel(""))
        assertEquals("未刷新本赛季该球种最高排位分", VitalityChaseRules.chaseReasonLabel("not_new_high"))
        assertEquals("", VitalityChaseRules.chaseReasonLabel(""))
        assertEquals("排位负场 −1 活力值", VitalityChaseRules.vitalityReasonLabel("loss_deduct", change = -1))
        assertEquals("定级保护未扣减活力值", VitalityChaseRules.vitalityReasonLabel("placement_protected", change = 0))
        assertEquals("会员每日复活卡", VitalityChaseRules.reviveCardTypeLabel("member_daily"))
        assertEquals("凭证核验通过", VitalityChaseRules.chaseBizTypeLabel("voucher_approve"))
        assertEquals("重新提交开台凭证", VitalityChaseRules.chaseBizTypeLabel("voucher_resubmit"))
        assertEquals("排位负场消耗", VitalityChaseRules.vitalityBizTypeLabel("match_loss"))
        assertTrue(VitalityChaseRules.buildRedeemRequestNo("vip_7d").startsWith("redeem_vip_7d_"))
        assertTrue(VitalityChaseRules.ruleSections.size >= 3)

        val now = Instant.parse("2026-12-10T10:00:00Z")
        assertTrue(
            VitalityChaseRules.canUploadVoucher(
                status = "rejected",
                deadlineIso = "2026-12-10T12:00:00Z",
                now = now,
            ),
        )
        assertFalse(
            VitalityChaseRules.canUploadVoucher(
                status = "rejected",
                deadlineIso = "2026-12-10T09:00:00Z",
                now = now,
            ),
        )
        assertFalse(
            VitalityChaseRules.canUploadVoucher(
                status = "approved",
                deadlineIso = "2026-12-10T12:00:00Z",
                now = now,
            ),
        )

        val usable = VitalityChaseRules.reviveCardActionState(currentVitality = 0, maxVitality = 3)
        assertFalse(usable.disabled)
        assertEquals("立即使用", usable.title)

        val partial = VitalityChaseRules.reviveCardActionState(currentVitality = 2, maxVitality = 3)
        assertTrue(partial.disabled)
        assertEquals("未耗尽", partial.title)

        val full = VitalityChaseRules.reviveCardActionState(currentVitality = 3, maxVitality = 3)
        assertTrue(full.disabled)
        assertEquals("已满", full.title)
    }

    @Test
    fun countdownAndChaseGapHints() {
        val now = Instant.parse("2026-12-09T10:00:00Z")
        assertEquals(
            "剩余 2 小时 30 分钟",
            VitalityChaseRules.formatVoucherCountdown(
                deadlineIso = "2026-12-09T12:30:00Z",
                now = now,
            ),
        )
        assertEquals(
            "已超过上传期限",
            VitalityChaseRules.formatVoucherCountdown(
                deadlineIso = "2026-12-09T09:50:00Z",
                now = now,
            ),
        )
        assertEquals(
            "本季追分线 1450 分 · 下场赢球即可刷新最高赚追分值",
            VitalityChaseRules.formatChaseGapHint(enabled = true, chaseLine = 1450, chaseGap = 0),
        )
        assertEquals(
            "本季追分线 1450 分 · 再追 35 分刷新最高",
            VitalityChaseRules.formatChaseGapHint(enabled = true, chaseLine = 1450, chaseGap = 35),
        )
        assertEquals(
            "",
            VitalityChaseRules.formatChaseGapHint(enabled = false, chaseLine = 1450, chaseGap = 10),
        )
    }

    @Test
    fun gatePromptsAndRuleTerminologyMatchSpec() {
        val selfWithCard = VitalityChaseRules.resolveGatePrompt(
            blockReason = "self_vitality_empty",
            message = "今日活力值不足",
            hasReviveCard = true,
            availableReviveCards = 1,
            isMember = true,
        )
        assertNotNull(selfWithCard)
        assertEquals(VitalityGatePrompt.Kind.SELF_EMPTY, selfWithCard!!.kind)
        assertEquals("去用复活卡", selfWithCard.confirmText)
        assertEquals("改打练习赛", selfWithCard.cancelText)

        val selfNoCardNonMember = VitalityChaseRules.resolveGatePrompt(
            blockReason = "self_vitality_empty",
            message = null,
            hasReviveCard = false,
            availableReviveCards = 0,
            isMember = false,
        )
        assertNotNull(selfNoCardNonMember)
        assertEquals("去签到领卡", selfNoCardNonMember!!.confirmText)
        assertTrue(selfNoCardNonMember.message.contains("练习赛不受限制"))
        assertFalse(selfNoCardNonMember.message.contains("业务日"))

        val opponentEmpty = VitalityChaseRules.resolveGatePrompt(
            blockReason = "opponent_vitality_empty",
            message = null,
        )
        assertNotNull(opponentEmpty)
        assertEquals(VitalityGatePrompt.Kind.OPPONENT_EMPTY, opponentEmpty!!.kind)
        assertEquals("对方活力值不足，可改打练习赛。", opponentEmpty.message)

        assertNull(VitalityChaseRules.resolveGatePrompt(blockReason = "other", message = null))

        val joinedRules = VitalityChaseRules.ruleSections.flatMap { it.items }.joinToString("\n")
        assertTrue(joinedRules.contains("球馆"))
        assertFalse(joinedRules.contains("球房"))
        assertFalse(joinedRules.contains("业务日"))
    }

    @Test
    fun matchVitalityChaseCardRulesHandleRolesAndSpectating() {
        val pendingInfo = MatchChasePointsInfo(
            points = 25,
            status = "pending_voucher",
            uploadDeadlineAt = "2026-12-10T12:00:00Z",
        )
        assertFalse(
            MatchVitalityChaseCardRules.shouldShow(
                viewerRole = "referee",
                vitalityChange = -1,
                vitalityReason = "match_loss",
                chasePoints = pendingInfo,
            ),
        )
        assertTrue(
            MatchVitalityChaseCardRules.shouldShow(
                viewerRole = "player",
                vitalityChange = -1,
                vitalityReason = "match_loss",
                chasePoints = pendingInfo,
            ),
        )
        assertEquals("", MatchVitalityChaseCardRules.unearnedReasonLabel(pendingInfo))
        assertEquals(
            "未刷新本赛季该球种最高排位分",
            MatchVitalityChaseCardRules.unearnedReasonLabel(
                MatchChasePointsInfo(points = 0, status = "none", reasonCode = "not_new_high"),
            ),
        )

        val now = Instant.parse("2026-12-10T10:00:00Z")
        assertTrue(
            MatchVitalityChaseCardRules.allowsVoucherUpload(
                chasePoints = pendingInfo,
                isSpectating = false,
                now = now,
            ),
        )
        assertFalse(
            MatchVitalityChaseCardRules.allowsVoucherUpload(
                chasePoints = pendingInfo,
                isSpectating = true,
                now = now,
            ),
        )
    }
}
