import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder, defer } from './helpers/page-harness.mjs'

const GLOBAL_KEY = '__OPPONENT_RECORD_PAGE__'
const TOTAL = 45

const harness = createPageHarness({
  pageFile: 'subPages/user/opponentRecord.vue',
  globalKey: GLOBAL_KEY,
  stubSources: {
    '@dcloudio/uni-app': `
export const onLoad = (callback) => globalThis.${GLOBAL_KEY}.loaded.push(callback)
export const onShow = (callback) => globalThis.${GLOBAL_KEY}.shown.push(callback)
`,
    '@/api/match.js': `export const getOpponentList = (params) => globalThis.${GLOBAL_KEY}.request(params)`,
    '@/store/user.js': `export const useUserStore = () => ({ userId: 1, authGeneration: 1, isLoggedIn: true })`,
    '@/store/userDataInvalidation.js': `export const useUserDataInvalidationStore = () => ({ versionOf: () => 0 })`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`
  },
  realModules: [
    '@/utils/opponent-record.js',
    '@/utils/async-page-state.js',
    '@/utils/request-errors.js'
  ]
})

const pageOf = ({ page, page_size: size }) => {
  const from = (page - 1) * size
  const list = Array.from({ length: Math.min(size, TOTAL - from) }, (_, index) => ({
    id: from + index + 1,
    name: `对手${from + index + 1}`,
    total_matches: 4,
    wins: 2,
    losses: 2
  }))
  return { success: true, total: TOTAL, total_opponents: TOTAL, total_wins: 9, list }
}

const mountOpponents = async () => {
  const requests = []
  const context = {
    loaded: [],
    shown: [],
    request: (params) => {
      const pending = defer()
      requests.push({ page: params.page, keyword: params.keyword, answer: () => pending.resolve(pageOf(params)) })
      return pending.promise
    }
  }
  const page = await harness.mountPage({ context, uni: createUniRecorder().uni })
  const answerLast = async () => {
    requests.at(-1).answer()
    await page.flushPromises()
  }
  context.loaded.forEach((callback) => callback({}))
  context.shown.forEach((callback) => callback())
  await page.flushPromises()
  await answerLast()
  return {
    ...page,
    requests,
    answerLast,
    list: page.wrapper.find('.opponent-list'),
    rows: () => page.wrapper.findAll('.opponent-item').length
  }
}

test('opponent list loads every page on reach-bottom and never mixes a refresh with paging', async () => {
  const page = await mountOpponents()
  const { requests, answerLast, list, rows } = page
  try {
    assert.equal(rows(), 20)

    await list.trigger('scrolltolower')
    await answerLast()
    assert.equal(rows(), 40)

    // 下拉刷新还没返回就滑到底：不能请求下一页，否则旧列表后面会接上重复的第 2 页
    await list.trigger('refresherrefresh')
    await list.trigger('scrolltolower')
    assert.deepEqual(requests.map((item) => item.page), [1, 2, 1])
    await answerLast()
    assert.equal(rows(), 20)

    for (const expected of [40, 45]) {
      await list.trigger('scrolltolower')
      await answerLast()
      assert.equal(rows(), expected)
    }
    await list.trigger('scrolltolower')
    assert.deepEqual(requests.map((item) => item.page), [1, 2, 1, 2, 3], '全部加载完后不再请求')
    assert.match(page.wrapper.text(), /没有更多了/)
  } finally {
    await page.cleanup()
  }
})

for (const { action, run, keyword } of [
  { action: 'refresh', run: ({ list }) => list.trigger('refresherrefresh'), keyword: '' },
  {
    action: 'search',
    run: async ({ wrapper }) => {
      const input = wrapper.find('.search-input')
      await input.setValue('小明')
      await input.trigger('confirm')
    },
    keyword: '小明'
  }
]) {
  test(`a ${action} during paging still reads and drops the late page`, async () => {
    const page = await mountOpponents()
    try {
      await page.list.trigger('scrolltolower')
      const latePage = page.requests.at(-1)
      await run(page)
      assert.equal(page.requests.length, 3, '不能被进行中的翻页挡掉')
      assert.equal(page.requests.at(-1).page, 1)
      assert.equal(page.requests.at(-1).keyword || '', keyword)
      await page.answerLast()
      latePage.answer()
      await page.flushPromises()
      assert.equal(page.rows(), 20)
    } finally {
      await page.cleanup()
    }
  })
}
