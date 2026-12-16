import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder, defer } from './helpers/page-harness.mjs'

const GLOBAL_KEY = '__CHASE_POINTS_PAGE__'

const harness = createPageHarness({
  pageFile: 'subPages/user/chasePoints.vue',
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
    '@/api/chase-points.js': `
export const getChasePointsLogs = (...args) => globalThis.${GLOBAL_KEY}.api.getChasePointsLogs(...args)
export const getChaseRedeemTiers = (...args) => globalThis.${GLOBAL_KEY}.api.getChaseRedeemTiers(...args)
export const getChaseRedemptions = (...args) => globalThis.${GLOBAL_KEY}.api.getChaseRedemptions(...args)
export const redeemChasePoints = async () => ({ success: false })
`
  },
  realModules: [
    '@/utils/vitality-chase.js',
    '@/utils/format.js'
  ]
})

test('chasePoints distinguishes account failure, tier failure with retry, and empty tiers', async () => {
  const { reactive } = await harness.vueRuntimePromise
  const recorder = createUniRecorder()
  const accGate = defer()
  let accSucceed = false
  let tierMode = 'fail'

  const context = {
    onShow: [],
    user: reactive({ userId: 12, authGeneration: 1, isLoggedIn: true }),
    overview: { markDirty() {} },
    vcStore: reactive({
      chaseAccount: null,
      clear() { this.chaseAccount = null },
      async fetchChaseAccount() {
        if (context.vcStore._firstCall) {
          context.vcStore._firstCall = false
          return accGate.promise
        }
        if (!accSucceed) return null
        context.vcStore.chaseAccount = {
          enabled: true,
          available_points: 180,
          pending_points: 20,
          frozen: false,
          frozen_reason: '',
          current_season_id: 1,
          current_season_name: 'S12',
          watermarks: []
        }
        return context.vcStore.chaseAccount
      }
    }),
    api: {
      getChaseRedeemTiers: async () => {
        if (tierMode === 'fail') throw new Error('档位请求失败')
        if (tierMode === 'empty') return { success: true, tiers: [] }
        return { success: true, tiers: [{ code: 'vip_7d', name: '7天会员', member_days: 7, points_cost: 300, enabled: true }] }
      },
      getChasePointsLogs: async () => ({ success: true, total: 0, list: [] }),
      getChaseRedemptions: async () => ({ success: true, total: 0, list: [] })
    }
  }
  context.vcStore._firstCall = true

  const page = await harness.mountPage({ context, uni: recorder.uni })
  try {
    const showPromise = Promise.all(context.onShow.map((cb) => cb()))
    await page.flushPromises()

    // 加载中不渲染 0 值或新用户引导
    assert.match(page.wrapper.text(), /加载中/)
    assert.equal(page.wrapper.find('.hero-card').exists(), false)
    assert.doesNotMatch(page.wrapper.text(), /完成任意球种 10 场定级赛/)

    // 账户返回 null 判定为失败
    accGate.resolve(null)
    await showPromise
    await page.flushPromises()
    assert.match(page.wrapper.text(), /追分值加载失败/)
    assert.match(page.wrapper.text(), /重新加载/)
    assert.equal(page.wrapper.find('.hero-card').exists(), false)
    assert.doesNotMatch(page.wrapper.text(), /完成任意球种 10 场定级赛/)

    // 账户重试成功但档位接口失败：显示「兑换档位读取失败，点击重试」，不显示「暂无开放兑换档位」
    accSucceed = true
    await page.wrapper.find('button.retry-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.find('.hero-card').exists(), true)
    assert.match(page.wrapper.text(), /兑换档位读取失败，点击重试/)
    assert.doesNotMatch(page.wrapper.text(), /暂无开放兑换档位/)

    // 点击档位重试，接口成功且为空数组时才显示「暂无开放兑换档位」
    tierMode = 'empty'
    await page.wrapper.find('.retry-box').trigger('tap')
    await page.flushPromises()
    assert.doesNotMatch(page.wrapper.text(), /兑换档位读取失败，点击重试/)
    assert.match(page.wrapper.text(), /暂无开放兑换档位/)
    assert.doesNotMatch(page.wrapper.text(), /不可充值\/提现\/转让|说明：/)
  } finally {
    await page.cleanup()
  }
})
