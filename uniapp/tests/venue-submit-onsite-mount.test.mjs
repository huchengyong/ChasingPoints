import test, { afterEach, beforeEach, mock } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import { createPageHarness, createUniRecorder } from './helpers/page-harness.mjs'

const LOCATION_SCOPE = 'scope.userLocation'
const ctx = 'globalThis.__VENUE_SUBMIT_ONSITE__'

const { mountPage } = createPageHarness({
  pageFile: 'subPages/venue/submit.vue',
  globalKey: '__VENUE_SUBMIT_ONSITE__',
  customElements: ['view', 'text', 'scroll-view', 'picker'],
  stubSources: {
    '@/api/venue.js': `
export const createVenue = async (data) => { ${ctx}.created.push(data); return ${ctx}.createResult }
export const getVenueAreaOptions = async () => ({ list: [] })
export const getVenueRegionByLocation = async () => ({ success: false })
`,
    '@/store/publicRead.js': `
const AREAS = {
  0: [{ area_id: 1, parent_id: 0, name: '上海' }],
  1: [{ area_id: 2, parent_id: 1, name: '上海市' }],
  2: [{ area_id: 3, parent_id: 2, name: '浦东新区' }]
}
export const usePublicReadStore = () => ({ loadStatic: async (key) => ({ list: AREAS[key.split(':')[1]] }) })
`,
    '@/store/userOverview.js': `
export const useUserOverviewStore = () => ({
  favoriteVenueRewardStatus: {},
  fetch: async () => {},
  markDirty: () => { ${ctx}.dirty += 1 }
})
`,
    '@/store/user.js': `
export const useUserStore = () => ({ userId: 1, authGeneration: 1, isLoggedIn: ${ctx}.isLoggedIn })
`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`
  },
  realModules: ['@/utils/permission-helper.js', '@/utils/venue-submit.js']
})

// 提交成功后延迟返回上一页；接管定时器，避免用例结束后才触发。
beforeEach(() => mock.timers.enable({ apis: ['setTimeout'] }))
afterEach(() => mock.timers.reset())

const openForm = async ({
  isLoggedIn = true,
  authSetting = { [LOCATION_SCOPE]: true },
  inVenue = true,
  position = { latitude: 31.210445, longitude: 121.62593, accuracy: 35 },
  createResult = { success: true }
} = {}) => {
  const context = { isLoggedIn, created: [], createResult, dirty: 0 }
  const state = { located: 0, modals: [] }
  const recorder = createUniRecorder({
    getSetting: ({ success }) => success({ authSetting }),
    authorize: ({ fail }) => fail({ errMsg: 'authorize:fail auth deny' }),
    getLocation: ({ isHighAccuracy, success }) => {
      // 进页面时按已有授权预填地区用的是普通精度，只统计提交时的定位。
      if (isHighAccuracy) state.located += 1
      success(position)
    },
    showModal: ({ title, content, success }) => {
      state.modals.push({ title, content })
      success?.({ confirm: title === '你在球馆里吗？' ? inVenue : false })
    }
  })
  const { wrapper, flushPromises, cleanup } = await mountPage({ context, uni: recorder.uni })
  await flushPromises()
  const inputs = wrapper.findAll('input')
  await inputs[0].setValue('球引力自助台球馆')
  await inputs[1].setValue('祖冲之路2288弄')
  await wrapper.find('picker').trigger('change', { detail: { value: [0, 0, 0] } })
  await flushPromises()
  return {
    wrapper,
    cleanup,
    context,
    state,
    recorder,
    submit: async () => {
      await wrapper.find('.submit-btn').trigger('tap')
      await flushPromises()
    }
  }
}

const withForm = async (options, run) => {
  const page = await openForm(options)
  try {
    await run(page)
  } finally {
    await page.cleanup()
  }
}

test('confirming inside the venue submits the current position as its coordinates', async () => {
  await withForm({}, async (page) => {
    await page.submit()

    assert.deepEqual(page.state.modals, [{ title: '你在球馆里吗？', content: '提交后会把你现在的位置保存为球馆坐标。' }])
    assert.deepEqual(page.context.created, [{
      name: '球引力自助台球馆',
      city: '上海市',
      district: '浦东新区',
      address: '祖冲之路2288弄',
      latitude: 31.210445,
      longitude: 121.62593,
      on_site: true
    }])
    assert.equal(page.context.dirty, 1)
    assert.equal(page.recorder.lastOf('showToast').options.title, '已提交，待审核')
    mock.timers.tick(1500)
    assert.equal(page.recorder.callsOf('navigateBack').length, 1)
  })
})

test('someone who is not there yet is neither located nor submitted, and can submit again later', async () => {
  await withForm({ inVenue: false }, async (page) => {
    await page.submit()
    assert.equal(page.state.located, 0)
    assert.deepEqual(page.context.created, [])

    await page.submit()
    assert.equal(page.state.modals.length, 2, '取消后按钮必须恢复可用')
  })
})

test('an inaccurate position is refused with the way to fix it', async () => {
  await withForm({ position: { latitude: 31.21, longitude: 121.62, accuracy: 1500 } }, async (page) => {
    await page.submit()

    assert.deepEqual(page.context.created, [])
    const { title, content } = page.state.modals.at(-1)
    assert.equal(title, '定位不够准')
    assert.match(content, /误差约 1500 米/)
    assert.match(content, /精确位置/)
  })
})

test('the accuracy limit itself is accepted', async () => {
  await withForm({ position: { latitude: 31.21, longitude: 121.62, accuracy: 100 } }, async (page) => {
    await page.submit()
    assert.equal(page.context.created.length, 1)
  })
})

test('without location permission nothing is submitted and the settings guide is shown', async () => {
  await withForm({ authSetting: { [LOCATION_SCOPE]: false } }, async (page) => {
    await page.submit()

    assert.deepEqual(page.context.created, [])
    assert.match(page.state.modals.at(-1).content, /无法添加球馆/)
  })
})

test('a missing field or a signed-out user is handled before asking for the location', async () => {
  await withForm({}, async (page) => {
    await page.wrapper.findAll('input')[1].setValue('')
    await page.submit()
    assert.equal(page.recorder.lastOf('showToast').options.title, '请输入详细地址')
    assert.deepEqual(page.state.modals, [])
  })
  await withForm({ isLoggedIn: false }, async (page) => {
    await page.submit()
    assert.equal(page.recorder.lastOf('navigateTo').options.url, '/pages/login/login')
    assert.deepEqual(page.state.modals, [])
    assert.deepEqual(page.context.created, [])
  })
})

test('all builds require on-site location on submit, and no build offers the map picker', () => {
  const source = readFileSync(new URL('../subPages/venue/submit.vue', import.meta.url), 'utf8')
  const handleSubmit = source.match(/const handleSubmit = async \(\) => \{[\s\S]*?\n\}\n/)[0]

  assert.doesNotMatch(handleSubmit, /#ifdef MP-WEIXIN/)
  assert.match(handleSubmit, /const location = await locateVenue\(\)\s*if \(!location\) return/)
  assert.match(handleSubmit, /buildVenueSubmitPayload\(form\.value, location\)/)
  assert.match(source, /resolveVenueSubmitIntro\(rewardStatus\.value, \{ requiresOnSite: true \}\)/)
  assert.doesNotMatch(source, /chooseLocation|地图选点/)
})
