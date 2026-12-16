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
