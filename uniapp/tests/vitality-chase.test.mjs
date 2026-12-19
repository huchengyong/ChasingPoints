import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import {
  VITALITY_CHASE_RULE_SECTIONS,
  buildRedeemRequestNo,
  canUploadChaseVoucher,
  formatChaseGapHint,
  formatVoucherCountdown,
  getChaseBizTypeLabel,
  getChaseReasonLabel,
  getChaseStatusLabel,
  getReviveCardTypeLabel,
  getVitalityBizTypeLabel,
  getVitalityReasonLabel,
  resolveVitalityGatePrompt
} from '../utils/vitality-chase.js'
import { resolveStartMatchGuardAction } from '../utils/ongoing-match-guard.js'
import { buildRankHeroModel } from '../utils/rank-explain.js'

const readAppFile = (rel) => readFileSync(new URL(`../${rel}`, import.meta.url), 'utf8')

test('vitality & chase points formatters and labels cover all core codes', () => {
  assert.equal(getChaseStatusLabel('pending_voucher'), '待上传凭证')
  assert.equal(getChaseStatusLabel('approved'), '已入账')
  assert.equal(getChaseReasonLabel(''), '')
  assert.equal(getChaseReasonLabel('not_new_high'), '未刷新本赛季该球种最高排位分')
  assert.equal(getChaseReasonLabel('in_placement'), '你仍在定级赛中，定级完成后开始累计追分值')
  assert.equal(getVitalityReasonLabel('loss_deduct', -1), '排位负场 −1 活力值')
  assert.equal(getVitalityReasonLabel('placement_protected', 0), '定级保护未扣减活力值')
  assert.equal(getChaseBizTypeLabel('voucher_approve'), '凭证核验通过')
  assert.equal(getChaseBizTypeLabel('voucher_resubmit'), '重新提交开台凭证')
  assert.equal(getVitalityBizTypeLabel('revive_card'), '使用复活卡回满')
  assert.equal(getReviveCardTypeLabel('member_daily'), '会员每日复活卡')
  assert.match(buildRedeemRequestNo('vip_7d'), /^redeem_vip_7d_/)
})

test('formatVoucherCountdown and formatChaseGapHint render exact bounds', () => {
  const now = Date.parse('2026-12-09T10:00:00Z')
  assert.equal(formatVoucherCountdown('2026-12-09T12:30:00Z', now), '剩余 2 小时 30 分钟')
  assert.equal(formatVoucherCountdown('2026-12-09T09:59:00Z', now), '已超过上传期限')

  assert.equal(
    formatChaseGapHint({ chase_points_enabled: true, chase_line: 1450, chase_gap: 0 }),
    '本季追分线 1450 分 · 下场赢球即可刷新最高赚追分值'
  )
  assert.equal(
    formatChaseGapHint({ chase_points_enabled: true, chase_line: 1450, chase_gap: 35 }),
    '本季追分线 1450 分 · 再追 35 分刷新最高'
  )
  assert.equal(formatChaseGapHint({ chase_points_enabled: false, chase_line: 1450, chase_gap: 10 }), '')
})

test('resolveVitalityGatePrompt and ongoing-match-guard handle self and opponent vitality blocks', () => {
  const selfPromptCard = resolveVitalityGatePrompt({
    block_reason: 'self_vitality_empty',
    has_revive_card: true,
    available_revive_cards: 2,
    is_member: true
  })
  assert.equal(selfPromptCard.type, 'self_empty')
  assert.equal(selfPromptCard.confirmText, '用复活卡')
  assert.equal(selfPromptCard.cancelText, '打练习赛')
  assert.ok(selfPromptCard.confirmText.length <= 4 && selfPromptCard.cancelText.length <= 4)

  const selfPromptMember = resolveVitalityGatePrompt({
    block_reason: 'self_vitality_empty',
    has_revive_card: false,
    is_member: true
  })
  assert.equal(selfPromptMember.confirmText, '活力中心')
  assert.ok(selfPromptMember.confirmText.length <= 4 && selfPromptMember.cancelText.length <= 4)

  const selfPromptCheckin = resolveVitalityGatePrompt({
    block_reason: 'self_vitality_empty',
    has_revive_card: false,
    is_member: false
  })
  assert.equal(selfPromptCheckin.confirmText, '签到领卡')
  assert.ok(selfPromptCheckin.confirmText.length <= 4 && selfPromptCheckin.cancelText.length <= 4)

  assert.equal(canUploadChaseVoucher({ status: 'rejected', upload_deadline_at: '2026-12-10T10:00:00Z' }, Date.parse('2026-12-10T09:00:00Z')), true)
  assert.equal(canUploadChaseVoucher({ status: 'rejected', upload_deadline_at: '2026-12-10T08:00:00Z' }, Date.parse('2026-12-10T09:00:00Z')), false)

  const oppPrompt = resolveVitalityGatePrompt({
    block_reason: 'opponent_vitality_empty',
    message: '对方活力值不足'
  })
  assert.equal(oppPrompt.type, 'opponent_empty')
  assert.equal(oppPrompt.message, '对方活力值不足')

  const defaultOppPrompt = resolveVitalityGatePrompt({
    block_reason: 'opponent_vitality_empty'
  })
  assert.equal(defaultOppPrompt.message, '对方活力值不足，可改打练习赛。')
  assert.match(selfPromptCheckin.message, /练习赛不受限制/)
  assert.doesNotMatch(selfPromptCheckin.message, /业务日/)

  const guardSelf = resolveStartMatchGuardAction({
    response: {
      success: false,
      action: 'blocked',
      block_reason: 'self_vitality_empty',
      has_revive_card: false,
      available_revive_cards: 0,
      is_member: false
    },
    selectedGameType: 3,
    scannedOpponent: { id: 9 }
  })
  assert.equal(guardSelf.type, 'prompt_self_vitality_empty')

  const guardOpp = resolveStartMatchGuardAction({
    response: {
      success: false,
      action: 'blocked',
      block_reason: 'opponent_vitality_empty'
    },
    selectedGameType: 3,
    scannedOpponent: { id: 9 }
  })
  assert.equal(guardOpp.type, 'toast_opponent_vitality_empty')
})

test('buildRankHeroModel preserves rank progress and attaches chase line gap hint', () => {
  const hero = buildRankHeroModel({
    rankInfo: {
      level: 3,
      name: '黄金球手',
      icon: '/static/images/ranks/rank_gold.png',
      rank_score: 1420,
      next_level: 4,
      next_name: '铂金大师',
      next_score: 1500,
      chase_points_enabled: true,
      chase_line: 1460,
      chase_gap: 40
    },
    rankList: [
      { level: 3, name: '黄金球手', min_score: 1000 },
      { level: 4, name: '铂金大师', min_score: 1500 }
    ]
  })
  assert.equal(hero.chaseLine, 1460)
  assert.equal(hero.chaseGap, 40)
  assert.match(hero.chaseGapHint, /1460/)
  assert.match(hero.chaseGapHint, /40/)
})

test('vitalityChase store clears cached state on userId or authGeneration switch', async () => {
  const storeSource = readAppFile('store/vitalityChase.js')
    .replace(/^import .*$/gm, '')
    .replaceAll('export const ', 'const ')
  const defineStore = (_name, def) => () => {
    const state = def.state()
    Object.entries(def.actions).forEach(([k, fn]) => { state[k] = fn.bind(state) })
    return state
  }
  let currentScore = 100
  const useStore = new Function(
    'defineStore',
    'getVitalityStatus',
    'getChasePointsAccount',
    `${storeSource}; return useVitalityChaseStore`
  )(
    defineStore,
    async () => ({ success: true, current_vitality: 2, max_vitality: 3 }),
    async () => ({ success: true, available_points: currentScore })
  )

  const store = useStore()
  await store.fetchChaseAccount({ userId: 10, authGeneration: 1 })
  assert.equal(store.chaseAccount.available_points, 100)

  currentScore = 250
  await store.fetchChaseAccount({ userId: 11, authGeneration: 1 })
  assert.equal(store.ownerUserId, 11)
  assert.equal(store.chaseAccount.available_points, 250)

  store.ensureIdentity({ userId: 11, authGeneration: 2 })
  assert.equal(store.chaseAccount, null)
})

test('new vitality/chase UniApp pages keep mini-program-safe CSS rules and rule sections exist', () => {
  assert.equal(VITALITY_CHASE_RULE_SECTIONS.length >= 3, true)
  const files = [
    'components/matchVitalityChaseCard.vue',
    'subPages/user/vitalityCenter.vue',
    'subPages/user/chasePoints.vue',
    'subPages/user/vitalityChaseRules.vue'
  ]
  for (const rel of files) {
    const src = readAppFile(rel)
    assert.doesNotMatch(src, /(^|[\s,{>])\*(?=\s|\{|:)/m, `${rel} must not use * selector`)
    assert.doesNotMatch(src, /(?:&|button|\.[a-zA-Z0-9_-]+)\s*:disabled\b/, `${rel} must not use :disabled pseudo-class`)
  }
  const cardSrc = readAppFile('components/matchVitalityChaseCard.vue')
  assert.doesNotMatch(cardSrc, /item\.voucher_id/)
  assert.doesNotMatch(cardSrc, /球房/)
  assert.match(cardSrc, /item\.id/)
  const scanSrc = readAppFile('subPages/match/scanConfirm.vue')
  assert.match(scanSrc, /confirmText:\s*prompt\?\.confirmText \|\| '活力中心'/)
  assert.match(scanSrc, /cancelText:\s*prompt\?\.cancelText \|\| '打练习赛'/)
  const vcSrc = readAppFile('subPages/user/vitalityCenter.vue')
  assert.match(vcSrc, /status\.current_vitality > 0/)
  assert.match(vcSrc, /cardSummarySub/)
  assert.doesNotMatch(vcSrc, /可用复活卡 \{\{ status\.available_revive_cards \}\} 张/)
})

test('vitality and chase lists use a tappable load-more footer instead of a pull-up hint', () => {
  for (const rel of ['subPages/user/vitalityCenter.vue', 'subPages/user/chasePoints.vue']) {
    const source = readAppFile(rel)
    assert.doesNotMatch(source, /上拉加载更多/)
    assert.match(source, /class="load-more" @tap="handleLoadMore"/)
    assert.match(source, /'加载中…' : '加载更多'/)
    assert.match(source, /没有更多记录了/)
  }
})
