import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder } from './helpers/page-harness.mjs'
import { formatFullDateTime } from '../utils/format.js'
import {
  createMemberPaymentRequest,
  formatMemberPrice,
  getMemberPayChannelOptions,
  resolveMemberCenterSummary,
  resolveMemberIdentityPreview,
  resolveMemberEntryCard,
  resolveMemberPlanCards,
  shouldTreatMemberOrderAsPaid
} from '../utils/member-center.js'

const GLOBAL_KEY = '__MEMBER_CENTER_PAGE__'

const memberHarness = createPageHarness({
  pageFile: 'subPages/user/memberCenter.vue',
  globalKey: GLOBAL_KEY,
  stubSources: {
    '@dcloudio/uni-app': `export const onShow = (cb) => globalThis.${GLOBAL_KEY}.onShow.push(cb)`,
    '@/api/member.js': `
export const getMemberPlans = async () => ({ success: true, plans: [] })
export const createMemberSubscriptionOrder = async () => ({ success: false })
export const getMemberSubscriptionOrderStatus = async () => ({ success: false })
`,
    '@/components/memberAvatar.vue': `export default { template: '<view />' }`,
    '@/store/publicRead.js': `export const usePublicReadStore = () => ({ loadStatic: async () => null })`,
    '@/store/rank.js': `export const useRankStore = () => globalThis.${GLOBAL_KEY}.rank`,
    '@/store/userOverview.js': `export const useUserOverviewStore = () => globalThis.${GLOBAL_KEY}.overview`,
    '@/store/user.js': `export const useUserStore = () => globalThis.${GLOBAL_KEY}.user`,
    '@/utils/compliance-mode.js': `export const APP_COMPLIANCE_MODE = true`,
    '@/utils/favorite-venue-reward.js': `
export const formatRewardDuration = (days) => days + '天'
export const isFavoriteVenueRewardClaimable = () => false
`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
    '@/utils/game-type-preference.js': `export const readDefaultGameType = () => 3`,
    '@/utils/user-profile.js': `export const resolveAvatarUrl = (avatar) => avatar || ''`
  },
  realModules: [
    '@/utils/member-center.js'
  ]
})

test('resolveMemberCenterSummary keeps compliance copy neutral before any reward is granted', () => {
  const summary = resolveMemberCenterSummary({ is_active: false }, new Date('2026-10-19T10:00:00+08:00'), {
    complianceMode: true
  })

  assert.equal(summary.statusText, '暂无权益')
  assert.doesNotMatch(summary.description, /注册/)
})

test('resolveMemberEntryCard returns unopened copy when user has never subscribed', () => {
  const card = resolveMemberEntryCard({}, new Date('2026-03-31T10:00:00+08:00'))

  assert.equal(card.statusText, '未开通')
  assert.equal(card.title, '月卡VIP')
  assert.equal(card.actionText, '立即开通')
})

test('resolveMemberEntryCard returns active copy when membership is still valid', () => {
  const expiresAt = '2026-04-30T02:00:00Z'
  const card = resolveMemberEntryCard({
    is_active: true,
    member_expires_at: expiresAt
  }, new Date('2026-03-31T10:00:00+08:00'))

  assert.equal(card.statusText, 'VIP中')
  assert.equal(card.title, `VIP有效期至 ${formatFullDateTime(expiresAt)}`)
  assert.equal(card.actionText, '立即续费')
})

test('resolveMemberCenterSummary parses RFC3339 member_expires_at as absolute instant across timezones', () => {
  const summary = resolveMemberCenterSummary({
    is_active: true,
    member_expires_at: '2026-03-30T16:30:00Z',
    growth_level: 2
  }, new Date('2026-03-30T16:20:00Z'))

  assert.equal(summary.statusText, 'VIP中')
  assert.match(summary.description, /展示「标准」外观/)
  assert.doesNotMatch(summary.description, /倍率|110%|高光/)
})

test('resolveMemberCenterSummary returns expired copy after member expires', () => {
  const expiresAt = '2026-03-20T02:00:00Z'
  const summary = resolveMemberCenterSummary({
    is_active: false,
    member_expires_at: expiresAt,
    growth_level: 3
  }, new Date('2026-03-31T10:00:00+08:00'))

  assert.equal(summary.statusText, '已到期')
  assert.equal(summary.title, 'VIP已到期')
  assert.ok(summary.description.includes(formatFullDateTime(expiresAt)))
  assert.match(summary.description, /「进阶」外观/)
  assert.doesNotMatch(summary.description, /倍率|120%|高光/)
})

test('resolveMemberPlanCards marks the selected plan only', () => {
  const cards = resolveMemberPlanCards([
    { plan_code: 'member_monthly', plan_name: '月卡VIP' },
    { plan_code: 'member_yearly', plan_name: '年卡VIP' }
  ], 'member_monthly')

  assert.equal(cards[0].selected, true)
  assert.equal(cards[1].selected, false)
})

test('member center helpers expose stable payment payload helpers', () => {
  assert.deepEqual(createMemberPaymentRequest({
    planCode: 'member_monthly',
    payChannel: 'alipay'
  }), {
    plan_code: 'member_monthly',
    pay_channel: 'alipay'
  })

  assert.equal(formatMemberPrice(1900), '¥19.00')
  assert.equal(shouldTreatMemberOrderAsPaid({ success: true, status: 'paid' }), true)
  assert.equal(shouldTreatMemberOrderAsPaid({ success: true, status: 'pending' }), false)
})

test('member center exposes app payment channel options', () => {
  const options = getMemberPayChannelOptions()

  assert.equal(options.length, 2)
  assert.deepEqual(options.map(item => item.value), ['alipay', 'wechat'])
})

test('resolveMemberCenterSummary avoids payment wording in compliance mode', () => {
  const summary = resolveMemberCenterSummary({
    is_active: true,
    member_expires_at: '2026-04-30 10:00:00'
  }, new Date('2026-03-31T10:00:00+08:00'), { complianceMode: true })

  assert.equal(summary.statusText, 'VIP权益中')
  assert.doesNotMatch(summary.title, /月卡|开通|续费/)
  assert.match(summary.description, /获赠|有效期/)
  assert.equal(summary.primaryActionText, '查看权益')
})

test('resolveMemberEntryCard avoids price wording in compliance mode', () => {
  const card = resolveMemberEntryCard({}, new Date('2026-03-31T10:00:00+08:00'), { complianceMode: true })

  assert.equal(card.visible, false)
  assert.equal(card.statusText, '')
  assert.equal(card.title, '')
  assert.equal(card.description, '')
  assert.equal(card.actionText, '')
  assert.equal(card.eyebrow, '')
  assert.equal(card.priceText, '')
})

test('resolveMemberEntryCard keeps active compliance copy focused on the entry itself', () => {
  const card = resolveMemberEntryCard({
    is_active: true,
    member_expires_at: '2026-04-30 10:00:00'
  }, new Date('2026-03-31T10:00:00+08:00'), { complianceMode: true })

  assert.equal(card.statusText, 'VIP权益中')
  assert.equal(card.title, 'VIP权益已生效')
  assert.equal(card.description, '查看当前权益明细和有效期。')
  assert.equal(card.actionText, '查看权益')
  assert.equal(card.priceText, '')
})

test('resolveMemberEntryCard shows ended compliance copy when member history exists', () => {
  const card = resolveMemberEntryCard({
    is_active: false,
    member_expires_at: '2026-03-20 10:00:00'
  }, new Date('2026-03-31T10:00:00+08:00'), { complianceMode: true })

  assert.equal(card.visible, true)
  assert.equal(card.statusText, '已结束')
  assert.equal(card.title, '获赠VIP已结束')
  assert.doesNotMatch(card.title, /月卡|开通|续费/)
  assert.equal(card.actionText, '查看权益')
  assert.equal(card.eyebrow, 'VIP权益')
  assert.equal(card.priceText, '')
})

test('resolveMemberCenterSummary no longer advertises ranking multipliers in any state', () => {
  const now = new Date('2026-11-05T10:00:00+08:00')
  const states = [
    { is_active: true, member_expires_at: '2026-12-31 00:30:00', growth_level: 2 },
    { is_active: true, member_expires_at: '2026-12-31 00:30:00', growth_level: 5 },
    { is_active: false, member_expires_at: '2026-11-02 10:00:00', growth_level: 3 },
    {}
  ]
  for (const status of states) {
    const summary = resolveMemberCenterSummary(status, now)
    assert.doesNotMatch(`${summary.title} ${summary.description}`, /高光|倍率|计入排位|\d+%/, JSON.stringify(status))
  }
  assert.match(resolveMemberCenterSummary({}, now).description, /成长等级解锁更高阶外观/)
  assert.match(resolveMemberCenterSummary(states[1], now).description, /「尊享」外观/)
})

test('resolveMemberIdentityPreview shows the current tier only for active members', () => {
  const now = new Date('2026-11-05T10:00:00+08:00')
  const active = resolveMemberIdentityPreview({ is_active: true, member_expires_at: '2026-12-31 00:30:00', growth_level: 4 }, now, { rankLevel: 5 })
  assert.equal(active.active, true)
  assert.equal(active.level, 4)
  assert.equal(active.identity.tierLabel, '进阶')
  assert.equal(active.identity.badgeText, 'VIP4')
  assert.match(active.identity.frameUrl, /frame_diamond\.png$/)
  assert.deepEqual(active.tiers.map((item) => [item.label, item.levelText, item.current, item.reached]), [
    ['标准', 'Lv1–Lv2', false, true],
    ['进阶', 'Lv3–Lv4', true, true],
    ['尊享', 'Lv5', false, false]
  ])
  assert.deepEqual(active.tiers.map((item) => item.badgeText), ['VIP1', 'VIP3', 'VIP5'])
  assert.match(active.hint, /进阶/)
  assert.match(active.hint, /排行榜、对局和好友列表/)
})

test('resolveMemberIdentityPreview hides the identity after expiry and explains it is restored on renewal', () => {
  const now = new Date('2026-11-05T10:00:00+08:00')
  const expired = resolveMemberIdentityPreview({ is_active: false, member_expires_at: '2026-11-02 10:00:00', growth_level: 3 }, now, { rankLevel: 4 })
  assert.equal(expired.active, false)
  assert.equal(expired.frozen, true)
  assert.equal(expired.identity.showBadge, false)
  assert.equal(expired.identity.frameUrl, '')
  assert.equal(expired.tiers.some((item) => item.current), false)
  assert.equal(expired.level, 3, 'growth is frozen, not lost')
  assert.match(expired.hint, /已隐藏/)
  assert.match(expired.hint, /续开/)
  assert.match(expired.hint, /「进阶」/)

  const never = resolveMemberIdentityPreview({}, now)
  assert.equal(never.frozen, false)
  assert.equal(never.identity.showBadge, false)
  assert.match(never.hint, /开通VIP后/)
})

test('resolveMemberIdentityPreview avoids purchase wording in compliance mode', () => {
  const now = new Date('2026-11-05T10:00:00+08:00')
  const texts = [
    resolveMemberIdentityPreview({}, now, { complianceMode: true }).hint,
    resolveMemberIdentityPreview({ is_active: false, member_expires_at: '2026-11-02 10:00:00', growth_level: 2 }, now, { complianceMode: true }).hint
  ]
  for (const text of texts) {
    assert.doesNotMatch(text, /开通|订阅|续开|续费|支付/)
  }
  assert.match(texts[0], /获得VIP权益后/)
})

test('memberCenter shows error banner with retry and hides fake empty/unopened copy when memberStatus fails', async () => {
  const { reactive } = await memberHarness.vueRuntimePromise
  const recorder = createUniRecorder()
  let mode = 'unavailable'
  const context = {
    onShow: [],
    user: reactive({ userId: 1, authGeneration: 1, userInfo: { id: 1, nickname: '小王', avatar: '' } }),
    rank: reactive({ rankInfoMap: {} }),
    overview: reactive({
      lastError: '用户概览部分加载失败',
      favoriteVenueRewardStatus: null,
      async fetch() {
        if (mode === 'reject') throw new Error('网络异常')
        if (mode === 'unavailable') return { memberStatus: null }
        return {
          memberStatus: {
            success: true,
            is_active: true,
            member_expires_at: formatFullDateTime(new Date(Date.now() + 30 * 24 * 60 * 60 * 1000)),
            growth_points: 12,
            today_growth_count: 1
          }
        }
      }
    })
  }
  context.rank.ensureFresh = async () => null

  const page = await memberHarness.mountPage({ context, uni: recorder.uni })
  try {
    for (const cb of context.onShow) await cb()
    await page.flushPromises()

    // 不可用失败态：有失败横幅+重试，不出现「暂无权益」「暂未获得VIP权益」「待开启」
    assert.match(page.wrapper.find('.member-error-banner').text(), /重试/)
    assert.doesNotMatch(page.wrapper.text(), /暂无权益|暂未获得VIP权益|待开启/)

    // 抛异常分支也显示失败横幅，且可点击重试恢复
    mode = 'reject'
    await page.wrapper.find('.member-error-retry').trigger('click')
    await page.flushPromises()
    assert.match(page.wrapper.find('.member-error-banner').text(), /网络异常/)
    assert.doesNotMatch(page.wrapper.text(), /暂无权益|暂未获得VIP权益|待开启/)

    // 恢复成功后显示真实英雄卡与成长卡，且合规模式下不渲染底栏、眉标与冗余副标题
    mode = 'success'
    await page.wrapper.find('.member-error-retry').trigger('click')
    await page.flushPromises()
    assert.equal(page.wrapper.find('.member-error-banner').exists(), false)
    assert.match(page.wrapper.find('.member-hero').text(), /获赠VIP权益已生效/)
    assert.equal(page.wrapper.find('.member-hero-eyebrow').exists(), false)
    assert.equal(page.wrapper.find('.member-hero-status').exists(), false)
    assert.equal(page.wrapper.find('.member-action-bar').exists(), false)
    assert.doesNotMatch(page.wrapper.find('.member-analysis-section').text(), /会员权益/)
    assert.match(page.wrapper.find('.member-growth-section').text(), /成长中/)
  } finally {
    await page.cleanup()
  }
})

test('compliance summary only states status; distribution rules stay in the tips section', () => {
  const now = new Date('2026-03-31T10:00:00+08:00')
  const active = resolveMemberCenterSummary({ is_active: true, member_expires_at: '2026-04-30 10:00:00' }, now, { complianceMode: true })
  const ended = resolveMemberCenterSummary({ is_active: false, member_expires_at: '2026-03-01 10:00:00' }, now, { complianceMode: true })
  const none = resolveMemberCenterSummary({}, now, { complianceMode: true })

  for (const summary of [active, ended, none]) {
    assert.doesNotMatch(summary.description, /同步到这里|在这里|无需订阅或支付/)
  }
  assert.match(active.description, /^当前有效期至 /)
  assert.match(ended.description, /^上次获赠VIP有效期到 /)
  assert.equal(none.description, '')
})
