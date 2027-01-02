import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder, defer } from './helpers/page-harness.mjs'

const LOCATION_SCOPE = 'scope.userLocation'
const ctx = 'globalThis.__HOME_LOCATION__'

const { mountPage } = createPageHarness({
  pageFile: 'pages/index/index.vue',
  globalKey: '__HOME_LOCATION__',
  stubSources: {
    '@dcloudio/uni-app': `
export const onReady = (callback) => ${ctx}.ready.push(callback)
export const onShow = (callback) => ${ctx}.shown.push(callback)
export const onShareAppMessage = () => {}
`,
    '@/store/activity.js': 'export const useActivityStore = () => ({ loaded: true, currentMatch: null, currentChallenge: null })',
    '@/store/publicRead.js': `
export const usePublicReadStore = () => ({
  loadLeaderboardSummary: async () => ({ success: true, top_three: [] }),
  loadEventNews: async () => ({ success: true, list: [] }),
  loadLiveMatchPreview: async () => ({ success: true, list: [] }),
  loadNearbyVenues: (...args) => ${ctx}.loadNearbyVenues(...args)
})
`,
    '@/store/userOverview.js': 'export const useUserOverviewStore = () => ({})',
    '@/store/user.js': 'export const useUserStore = () => ({ isLoggedIn: false, userId: 0, authGeneration: 1, nickname: "", userInfo: null })',
    '@/api/match.js': 'export const getMatchQRCode = async () => ({})',
    '@/api/event-news.js': 'export const getWstPlayerAvatars = async () => ({ success: true, urls: [] })',
    '@/utils/wst-avatar-cache.js': 'export const scheduleWstAvatarPrefetch = () => false',
    '@/components/memberAvatar.vue': 'export default { render: () => null }',
    '@/utils/share-card.js': 'export const buildHomeShareCard = () => ({})',
    '@/utils/saixun.js': 'export const normalizeSaiXunCard = (item) => item',
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
    '@/utils/use-main-tab-bar.js': 'export const useMainTabBar = () => {}\nexport const setMainTabBarVisible = () => {}',
    '@/utils/quick-scan-entry.js': 'export const openManualMatchCode = () => {}\nexport const startQuickScan = () => {}',
    '@/utils/local-qrcode.js': 'export const renderLocalQRCode = async () => {}\nexport const waitForQRCodeCanvasReady = async () => {}',
    '@/utils/match-qr-lock.js': 'export const createMatchQrLock = () => ({ track: () => {} })',
    '@/utils/user-profile.js': 'export const resolveAvatarUrl = () => ""'
  },
  realModules: [
    '@/utils/entry-link.js',
    '@/utils/home-index.js',
    '@/utils/match-core-flow.js',
    '@/utils/challenge-view.js',
    '@/utils/ongoing-match-guard.js',
    '@/utils/spectator-lobby.js',
    '@/utils/permission-helper.js',
    '@/utils/async-page-state.js',
    '@/utils/request-errors.js'
  ]
})

// 模拟微信的授权状态：authSetting 为空表示从未选择过，此时 authorize 会弹系统授权框。
const mountHome = async ({ authSetting = {}, acceptPrompt = true, getSetting } = {}) => {
  const state = { authSetting: { ...authSetting }, prompts: 0, located: 0 }
  const context = {
    ready: [],
    shown: [],
    venueRequests: 0,
    loadNearbyVenues: async () => {
      context.venueRequests += 1
      return { success: true, list: [{ id: 9, name: '测试球馆', distance: 44 }] }
    }
  }
  let onIntersect
  const observer = {
    relativeToViewport: () => observer,
    observe: (_selector, callback) => { onIntersect = callback },
    disconnect: () => {}
  }
  const readSetting = ({ success }) => success({ authSetting: { ...state.authSetting } })
  const recorder = createUniRecorder({
    getSystemInfoSync: () => ({ statusBarHeight: 20 }),
    createIntersectionObserver: () => observer,
    getSetting: (options) => (getSetting ? getSetting(options, readSetting) : readSetting(options)),
    authorize: ({ scope, success, fail }) => {
      assert.equal(scope, LOCATION_SCOPE)
      state.prompts += 1
      state.authSetting[LOCATION_SCOPE] = acceptPrompt
      if (acceptPrompt) success()
      else fail({ errMsg: 'authorize:fail auth deny' })
    },
    getLocation: ({ success }) => {
      state.located += 1
      success({ latitude: 31.2304, longitude: 121.4737 })
    },
    showModal: ({ success }) => success({ confirm: false })
  })
  const { wrapper, flushPromises, cleanup } = await mountPage({ context, uni: recorder.uni })
  const show = async () => {
    context.shown.forEach((callback) => callback())
    await flushPromises()
  }
  context.ready.forEach((callback) => callback())
  await show()
  return {
    wrapper,
    flushPromises,
    cleanup,
    state,
    context,
    recorder,
    show,
    section: () => wrapper.find('.nearby-venue-section'),
    scrollToVenues: async () => {
      onIntersect({ intersectionRatio: 0.5 })
      await flushPromises()
    },
    pullToRefresh: async () => {
      await wrapper.find('scroll-view').trigger('refresherrefresh')
      await flushPromises()
    },
    tapAction: async () => {
      await wrapper.find('.nearby-venue-section .section-error__action').trigger('tap')
      await flushPromises()
    }
  }
}

test('scrolling, returning and pulling to refresh never prompt before the user taps', async () => {
  const home = await mountHome()
  try {
    await home.scrollToVenues()
    await home.show()
    await home.pullToRefresh()

    assert.equal(home.state.prompts, 0)
    assert.equal(home.state.located, 0)
    assert.equal(home.context.venueRequests, 0)
    assert.match(home.section().text(), /开启定位查看附近球馆/)

    await home.tapAction()
    assert.equal(home.state.prompts, 1)
    assert.equal(home.context.venueRequests, 1)
    assert.match(home.section().text(), /测试球馆/)
    assert.doesNotMatch(home.section().text(), /开启定位/)
  } finally {
    await home.cleanup()
  }
})

test('an authorized user still gets nearby venues without tapping', async () => {
  const home = await mountHome({ authSetting: { [LOCATION_SCOPE]: true } })
  try {
    await home.scrollToVenues()
    assert.equal(home.state.prompts, 0)
    assert.match(home.section().text(), /测试球馆/)

    await home.pullToRefresh()
    assert.equal(home.context.venueRequests, 2)
  } finally {
    await home.cleanup()
  }
})

test('a user who refused earlier sees the settings entry without any popup', async () => {
  const home = await mountHome({ authSetting: { [LOCATION_SCOPE]: false } })
  try {
    await home.scrollToVenues()
    await home.pullToRefresh()
    assert.equal(home.state.prompts, 0)
    assert.equal(home.recorder.callsOf('showToast').length, 0)
    assert.match(home.section().text(), /未开启定位权限/)
  } finally {
    await home.cleanup()
  }
})

test('permission granted on another page loads venues when the user returns home', async () => {
  const home = await mountHome()
  try {
    await home.scrollToVenues()
    home.state.authSetting[LOCATION_SCOPE] = true
    await home.show()
    assert.equal(home.state.prompts, 0)
    assert.match(home.section().text(), /测试球馆/)
  } finally {
    await home.cleanup()
  }
})

test('the section keeps its placeholder while the permission status is being read', async () => {
  const gate = defer()
  const home = await mountHome({
    getSetting: (options, readSetting) => { gate.promise.then(() => readSetting(options)) }
  })
  try {
    await home.scrollToVenues()
    assert.equal(home.section().find('.skeleton-card--venue').exists(), true)
    assert.doesNotMatch(home.section().text(), /附近暂无球馆/)

    gate.resolve()
    await home.flushPromises()
    assert.match(home.section().text(), /开启定位查看附近球馆/)
  } finally {
    await home.cleanup()
  }
})

test('a tap during a slow permission check is not overwritten by the check', async () => {
  const pending = []
  let slow = false
  const home = await mountHome({
    getSetting: (options, readSetting) => {
      if (!slow) return readSetting(options)
      slow = false
      pending.push(() => options.success({ authSetting: {} }))
    }
  })
  try {
    await home.scrollToVenues()
    slow = true
    await home.show()
    assert.equal(pending.length, 1)

    await home.tapAction()
    pending[0]()
    await home.flushPromises()
    assert.match(home.section().text(), /测试球馆/)
  } finally {
    await home.cleanup()
  }
})
