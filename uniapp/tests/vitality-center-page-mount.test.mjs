import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder, defer } from './helpers/page-harness.mjs'

const GLOBAL_KEY = '__VITALITY_CENTER_PAGE__'

const harness = createPageHarness({
  pageFile: 'subPages/user/vitalityCenter.vue',
  globalKey: GLOBAL_KEY,
  stubSources: {
    '@dcloudio/uni-app': `export const onShow = (cb) => globalThis.${GLOBAL_KEY}.onShow.push(cb)`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
    '@/store/user.js': `export const useUserStore = () => globalThis.${GLOBAL_KEY}.user`,
    '@/store/userOverview.js': `export const useUserOverviewStore = () => globalThis.${GLOBAL_KEY}.overview`,
    '@/store/vitalityChase.js': `export const useVitalityChaseStore = () => globalThis.${GLOBAL_KEY}.vcStore`,
    '@/api/vitality.js': `
export const claimMemberReviveCard = async () => ({ success: false })
export const dailyCheckin = async () => ({ success: false })
export const getVitalityLogs = (...args) => globalThis.${GLOBAL_KEY}.api.getVitalityLogs(...args)
export const useReviveCard = async () => ({ success: false })
`
  },
  realModules: [
    '@/utils/vitality-chase.js',
    '@/utils/format.js'
  ]
})

test('vitalityCenter hides fake defaults during loading and failure, then renders status and logs after retry', async () => {
  const { reactive } = await harness.vueRuntimePromise
  const recorder = createUniRecorder()
  const statusGate = defer()
  let shouldSucceed = false

  const context = {
    onShow: [],
    user: reactive({ userId: 12, authGeneration: 1, isLoggedIn: true }),
    overview: { markDirty() {} },
    vcStore: reactive({
      vitalityStatus: null,
      clear() { this.vitalityStatus = null },
      async fetchVitality() {
        if (context.vcStore._firstCall) {
          context.vcStore._firstCall = false
          return statusGate.promise
        }
        if (!shouldSucceed) throw new Error('网络开小差了')
        context.vcStore.vitalityStatus = {
          gate_enabled: true,
          current_vitality: 2,
          max_vitality: 3,
          next_refill_at: '',
          is_member: false,
          member_daily_card_enabled: true,
          member_daily_card_claimed: false,
          cards: [],
          checkin_today_done: false,
          checkin_streak_days: 1,
          checkin_target_days: 3,
          checkin_card_valid_days: 7
        }
        return context.vcStore.vitalityStatus
      }
    }),
    api: {
      getVitalityLogs: async () => ({ success: true, total: 0, list: [] })
    }
  }
  context.vcStore._firstCall = true

  const page = await harness.mountPage({ context, uni: recorder.uni })
  try {
    const showPromise = Promise.all(context.onShow.map((cb) => cb()))
    await page.flushPromises()

    // 加载中：只展示加载态，不展示 3/3 假活力格、会员领卡、复活卡、签到和明细区
    assert.match(page.wrapper.text(), /加载中/)
    assert.equal(page.wrapper.find('.hero-card').exists(), false)
    assert.doesNotMatch(page.wrapper.text(), /恢复活力途径|我的复活卡|活力明细/)

    // 首次请求返回 null 判定为失败
    statusGate.resolve(null)
    await showPromise
    await page.flushPromises()
    assert.match(page.wrapper.text(), /活力信息加载失败/)
    assert.match(page.wrapper.text(), /重新加载/)
    assert.equal(page.wrapper.find('.hero-card').exists(), false)
    assert.doesNotMatch(page.wrapper.text(), /恢复活力途径|我的复活卡|活力明细/)

    // 点击重试成功后，正常渲染活力格与各区块
    shouldSucceed = true
    await page.wrapper.find('button.retry-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.find('.hero-card').exists(), true)
    assert.match(page.wrapper.text(), /恢复活力途径/)
    assert.match(page.wrapper.text(), /我的复活卡/)
    assert.match(page.wrapper.text(), /暂无可用复活卡/)
    assert.doesNotMatch(page.wrapper.text(), /可通过上方会员领取|今日可领 1 张|包内/)
    assert.match(page.wrapper.text(), /活力明细/)
  } finally {
    await page.cleanup()
  }
})

test('vitalityCenter handles guest state, log failure retry, and revive card confirmation modal', async () => {
  const { reactive } = await harness.vueRuntimePromise
  const recorder = createUniRecorder()
  let failLogs = true
  let useCardCalls = 0

  const context = {
    onShow: [],
    user: reactive({ userId: 0, authGeneration: 1, isLoggedIn: false }),
    overview: { markDirty() {} },
    vcStore: reactive({
      vitalityStatus: null,
      clear() { this.vitalityStatus = null },
      async fetchVitality() {
        context.vcStore.vitalityStatus = {
          gate_enabled: true,
          current_vitality: 0,
          max_vitality: 3,
          next_refill_at: '2026-12-10T00:00:00+08:00',
          is_member: true,
          member_daily_card_enabled: true,
          member_daily_card_claimed: true,
          cards: [{
            id: 7,
            card_type: 'member_daily',
            status: 'available',
            expires_at: '2026-12-09T23:59:59+08:00'
          }],
          checkin_today_done: true,
          checkin_streak_days: 1,
          checkin_target_days: 3,
          checkin_card_valid_days: 7
        }
        return context.vcStore.vitalityStatus
      }
    }),
    api: {
      getVitalityLogs: async () => {
        if (failLogs) return { success: false, message: '明细暂时不可用' }
        return {
          success: true,
          total: 1,
          list: [{ id: 1, biz_type: 'revive_card', change_amount: 0, balance_after: 0, remark: '', created_at: '2026-12-09T10:00:00+08:00' }]
        }
      },
      useReviveCard: async () => {
        useCardCalls += 1
        return { success: true }
      }
    }
  }

  const page = await harness.mountPage({ context, uni: recorder.uni })
  try {
    await Promise.all(context.onShow.map((cb) => cb()))
    await page.flushPromises()
    assert.match(page.wrapper.text(), /登录后查看活力中心/)
    assert.match(page.wrapper.text(), /去登录/)
    assert.doesNotMatch(page.wrapper.text(), /加载中/)

    // 登录后进入页面：明细失败展示重试，且禁用按钮带原生 disabled，使用复活卡先二次确认。
    context.user.userId = 12
    context.user.isLoggedIn = true
    await Promise.all(context.onShow.map((cb) => cb()))
    await page.flushPromises()
    assert.match(page.wrapper.text(), /明细暂时不可用/)
    assert.doesNotMatch(page.wrapper.text(), /暂无活力变化记录/)
    assert.doesNotMatch(page.wrapper.text(), /门禁|业务日/)

    failLogs = false
    await page.wrapper.find('.retry-btn--compact').trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.find('.log-delta.is-zero').exists(), true)

    const buttons = page.wrapper.findAll('button.action-btn')
    assert.equal(buttons[0].attributes('disabled') !== undefined, true)
    assert.equal(buttons[1].attributes('disabled') !== undefined, true)
    assert.equal(buttons[2].attributes('disabled') !== undefined, false)

    await buttons[2].trigger('tap')
    await page.flushPromises()
    const modal = recorder.lastOf('showModal')?.options
    assert.equal(modal?.title, '确认使用复活卡')
    assert.equal(modal?.confirmText, '确认使用')
    assert.match(modal?.content || '', /会员每日复活卡/)
    assert.match(modal?.content || '', /不可撤销/)
    assert.equal(useCardCalls, 0)
  } finally {
    await page.cleanup()
  }
})
