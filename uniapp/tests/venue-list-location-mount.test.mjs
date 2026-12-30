import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder, defer } from './helpers/page-harness.mjs'

const LOCATION_SCOPE = 'scope.userLocation'
const ctx = 'globalThis.__VENUE_LIST_LOCATION__'

const { mountPage } = createPageHarness({
  pageFile: 'subPages/venue/index.vue',
  globalKey: '__VENUE_LIST_LOCATION__',
  stubSources: {
    '@dcloudio/uni-app': 'export const onShareAppMessage = () => {}',
    '@/api/venue.js': `
export const getVenueList = async () => { ${ctx}.requests.push('list'); return { success: true, list: [{ id: 1, name: '全部里的球馆' }], total: 1 } }
export const getNearbyVenues = async () => { ${ctx}.requests.push('nearby'); return { success: true, list: [{ id: 9, name: '附近的球馆', distance: 44 }] } }
`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
    '@/utils/share-card.js': 'export const buildPageShareCard = () => ({})'
  },
  realModules: [
    '@/utils/permission-helper.js',
    '@/utils/venue-detail.js',
    '@/utils/async-page-state.js',
    '@/utils/request-errors.js'
  ]
})

// 模拟微信的授权状态：authSetting 为空表示从未选择过，此时 authorize 会弹系统授权框。
const openVenueList = async ({ authSetting = {}, acceptPrompt = true, settingGate } = {}) => {
  const state = { authSetting: { ...authSetting }, prompts: 0 }
  const context = { requests: [] }
  const recorder = createUniRecorder({
    getSetting: ({ success }) => {
      const reply = () => success({ authSetting: { ...state.authSetting } })
      if (settingGate) settingGate.then(reply)
      else reply()
    },
    authorize: ({ success, fail }) => {
      state.prompts += 1
      state.authSetting[LOCATION_SCOPE] = acceptPrompt
      if (acceptPrompt) success()
      else fail({ errMsg: 'authorize:fail auth deny' })
    },
    getLocation: ({ success }) => success({ latitude: 31.2304, longitude: 121.4737 }),
    showModal: ({ success }) => success({ confirm: false })
  })
  const { wrapper, flushPromises, cleanup } = await mountPage({ context, uni: recorder.uni })
  await flushPromises()
  const trigger = async (selector, event = 'tap') => {
    await wrapper.find(selector).trigger(event)
    await flushPromises()
  }
  return {
    wrapper,
    flushPromises,
    cleanup,
    state,
    context,
    recorder,
    trigger,
    activeTab: () => wrapper.find('.venue-tab-item.active').text()
  }
}

test('opening and pulling to refresh show all venues without prompting for location', async () => {
  const page = await openVenueList()
  try {
    await page.trigger('.venue-scroll', 'refresherrefresh')

    assert.equal(page.state.prompts, 0)
    assert.deepEqual(page.context.requests, ['list', 'list'])
    assert.equal(page.activeTab(), '全部')
    assert.match(page.wrapper.text(), /全部里的球馆/)
    assert.equal(page.wrapper.find('.location-title').text(), '定位未开启')
    assert.equal(page.wrapper.find('.location-banner-action').text(), '开启定位')
  } finally {
    await page.cleanup()
  }
})

for (const [name, selector] of [
  ['开启定位', '.location-banner-action'],
  ['附近', '.venue-tab-item'],
  ['重新定位', '.refresh-hit']
]) {
  test(`tapping ${name} asks once and then shows nearby venues`, async () => {
    const page = await openVenueList()
    try {
      await page.trigger(selector)

      assert.equal(page.state.prompts, 1)
      assert.equal(page.activeTab(), '附近')
      assert.match(page.wrapper.text(), /附近的球馆/)
      assert.equal(page.wrapper.find('.location-title').text(), '当前位置')
      assert.equal(page.wrapper.find('.location-banner').exists(), false)
    } finally {
      await page.cleanup()
    }
  })
}

test('refusing after a tap falls back to all venues with the settings entry', async () => {
  const page = await openVenueList({ acceptPrompt: false })
  try {
    await page.trigger('.location-banner-action')

    assert.equal(page.state.prompts, 1)
    assert.equal(page.activeTab(), '全部')
    assert.match(page.wrapper.text(), /全部里的球馆/)
    assert.equal(page.wrapper.find('.location-banner-action').text(), '去开启')
  } finally {
    await page.cleanup()
  }
})

test('an authorized user still lands on nearby venues', async () => {
  const page = await openVenueList({ authSetting: { [LOCATION_SCOPE]: true } })
  try {
    assert.equal(page.state.prompts, 0)
    assert.deepEqual(page.context.requests, ['nearby'])
    assert.equal(page.activeTab(), '附近')
  } finally {
    await page.cleanup()
  }
})

test('a user who refused earlier sees all venues and the settings entry without any popup', async () => {
  const page = await openVenueList({ authSetting: { [LOCATION_SCOPE]: false } })
  try {
    assert.equal(page.state.prompts, 0)
    assert.equal(page.recorder.callsOf('showToast').length, 0)
    assert.equal(page.activeTab(), '全部')
    assert.equal(page.wrapper.find('.location-banner-action').text(), '去开启')
  } finally {
    await page.cleanup()
  }
})

test('the skeleton stays while the permission status is being read', async () => {
  const gate = defer()
  const page = await openVenueList({ settingGate: gate.promise })
  try {
    assert.equal(page.wrapper.find('.skeleton-card').exists(), true)
    assert.deepEqual(page.context.requests, [])

    gate.resolve()
    await page.flushPromises()
    assert.equal(page.wrapper.find('.skeleton-card').exists(), false)
    assert.match(page.wrapper.text(), /全部里的球馆/)
  } finally {
    await page.cleanup()
  }
})
