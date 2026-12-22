import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import { createPageHarness, createUniRecorder } from './helpers/page-harness.mjs'

const pageSource = readFileSync(
  new URL('../subPages/user/notification.vue', import.meta.url),
  'utf8'
)

const apiSource = readFileSync(
  new URL('../api/notification.js', import.meta.url),
  'utf8'
)

const GLOBAL_KEY = '__NOTIFICATION_PAGE__'

const harness = createPageHarness({
  pageFile: 'subPages/user/notification.vue',
  globalKey: GLOBAL_KEY,
  customElements: ['view', 'text', 'image', 'canvas', 'scroll-view', 'uni-icons', 'switch'],
  stubSources: {
    '@dcloudio/uni-app': `export const onShow = (cb) => globalThis.${GLOBAL_KEY}.onShow.push(cb)`,
    '@/api/notification.js': `
export const getNotificationPreferences = (...args) => globalThis.${GLOBAL_KEY}.api.getNotificationPreferences(...args)
export const saveNotificationPreferences = (...args) => globalThis.${GLOBAL_KEY}.api.saveNotificationPreferences(...args)
`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
    '@/store/user.js': `export const useUserStore = () => globalThis.${GLOBAL_KEY}.user`,
    '@/utils/compliance-mode.js': `export const canShowSocialPublishing = () => false`
  },
  realModules: [
    '@/utils/async-page-state.js',
    '@/utils/request-errors.js'
  ]
})

test('notification settings page aligns switches with five real business notification types', () => {
  assert.match(pageSource, /对局结果/)
  assert.match(pageSource, /好友申请/)
  assert.match(pageSource, /约球提醒/)
  assert.match(pageSource, /赛事报名提醒/)
  assert.match(pageSource, /新关注提醒/)
  assert.match(pageSource, /match_result_enabled/)
  assert.match(pageSource, /friend_request_enabled/)
  assert.match(pageSource, /challenge_enabled/)
  assert.match(pageSource, /tournament_enabled/)
  assert.match(pageSource, /follow_enabled/)
})

test('notification settings hides the follow row without dropping its stored value', () => {
  assert.match(pageSource, /canShowSocialPublishing/)
  assert.match(pageSource, /v-if="showFollowPreference"/)
  // 隐藏只影响展示，保存仍带原值。
  assert.match(pageSource, /follow_enabled:\s*preferences\.follow_enabled/)
})

test('notification settings page reads and saves server-backed preferences instead of local-only storage', () => {
  assert.match(pageSource, /getNotificationPreferences/)
  assert.match(pageSource, /saveNotificationPreferences/)
  assert.doesNotMatch(pageSource, /notification_settings/)
  assert.match(apiSource, /export const getNotificationPreferences = \(\) =>/)
  assert.match(apiSource, /\/api\/notification\/preferences/)
  assert.match(apiSource, /export const saveNotificationPreferences = \(data\) =>/)
})

test('notification settings treats missing or non-boolean fields as load failure without defaulting to true', async () => {
  const { reactive } = await harness.vueRuntimePromise
  const recorder = createUniRecorder()
  let response = {
    success: true,
    match_result_enabled: true,
    friend_request_enabled: false,
    challenge_enabled: undefined,
    tournament_enabled: true,
    follow_enabled: false
  }
  const context = {
    onShow: [],
    user: reactive({ userId: 10, authGeneration: 1 }),
    api: {
      getNotificationPreferences: async () => response,
      saveNotificationPreferences: async (payload) => ({ success: true, ...payload })
    }
  }

  const page = await harness.mountPage({ context, uni: recorder.uni })
  try {
    await page.flushPromises()
    assert.match(page.wrapper.text(), /通知偏好加载失败/)
    assert.match(page.wrapper.text(), /重试/)
    assert.equal(page.wrapper.findAll('switch').length, 0)

    // 补齐全部 5 个 boolean 后重试，正常展示开关
    response = {
      success: true,
      match_result_enabled: true,
      friend_request_enabled: false,
      challenge_enabled: true,
      tournament_enabled: false,
      follow_enabled: false
    }
    await page.wrapper.find('button.retry-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.findAll('switch').length, 4)
  } finally {
    await page.cleanup()
  }
})

test('notification settings uses distinct uni-icons and accessible switches without scale shrinking', () => {
  const iconTypes = [...pageSource.matchAll(/<view class="icon-wrapper[^"]*">\s*<uni-icons type="([^"]+)"/g)].map((m) => m[1])
  assert.deepEqual(iconTypes, ['flag', 'staff-filled', 'calendar', 'medal-filled', 'star-filled'])
  assert.equal(new Set(iconTypes).size, 5)
  assert.doesNotMatch(pageSource, /notification-filled/)
  assert.doesNotMatch(pageSource, /scale\(0\.8\)/)
  assert.match(pageSource, /aria-label="对局结果提醒"/)
  assert.match(pageSource, /@tap="togglePreferenceRow\('match_result_enabled'\)"/)
})
