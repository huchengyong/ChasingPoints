import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder, defer } from './helpers/page-harness.mjs'

const GLOBAL_KEY = '__MATCH_HISTORY_PAGE__'
const PAGE_SIZE = 20
const TOTAL = 63

const harness = createPageHarness({
  pageFile: 'subPages/user/matchHistory.vue',
  globalKey: GLOBAL_KEY,
  stubSources: {
    '@dcloudio/uni-app': `export const onShow = (callback) => globalThis.${GLOBAL_KEY}.shown.push(callback)`,
    '@/api/match.js': `
export const getMatchList = (params) => globalThis.${GLOBAL_KEY}.request('player', params)
export const getRefereeHistory = (params) => globalThis.${GLOBAL_KEY}.request('referee', params)
export const getCurrentMatch = async () => ({ success: true, match: null })
`,
    '@/store/user.js': `export const useUserStore = () => ({ userId: 1, authGeneration: 1, isLoggedIn: true })`,
    '@/store/userDataInvalidation.js': `export const useUserDataInvalidationStore = () => ({ versionOf: () => 0 })`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
    '@/utils/user-profile.js': `export const resolveAvatarUrl = () => ''`
  },
  realModules: [
    '@/utils/format.js',
    '@/utils/match-referee-view.js',
    '@/utils/async-page-state.js',
    '@/utils/request-errors.js'
  ]
})

const pageOf = (page) => {
  const from = (page - 1) * PAGE_SIZE
  const list = Array.from({ length: Math.min(PAGE_SIZE, TOTAL - from) }, (_, index) => ({
    id: from + index + 1,
    status: 2,
    game_type: 3
  }))
  return { success: true, total: TOTAL, list }
}

const mountHistory = async () => {
  const requests = []
  const context = {
    shown: [],
    request: (kind, params) => {
      const pending = defer()
      requests.push({ kind, page: params.page, answer: () => pending.resolve(pageOf(params.page)) })
      return pending.promise
    }
  }
  const mounted = await harness.mountPage({ context, uni: createUniRecorder().uni })
  const answerLast = async () => {
    requests.at(-1).answer()
    await mounted.flushPromises()
  }
  context.shown.forEach((callback) => callback())
  await mounted.flushPromises()
  return { ...mounted, requests, answerLast }
}

for (const { kind, row } of [{ kind: 'player', row: '.match-item' }, { kind: 'referee', row: '.referee-item' }]) {
  test(`${kind} list loads every page on reach-bottom and never mixes a refresh with paging`, async () => {
    const page = await mountHistory()
    try {
      await page.answerLast()
      if (kind === 'referee') {
        await page.wrapper.findAll('.tab-item')[1].trigger('click')
        await page.answerLast()
      }
      const list = page.wrapper.find('.match-list')
      const rows = () => page.wrapper.findAll(row).length
      const pagesRequested = () => page.requests.filter((item) => item.kind === kind).map((item) => item.page)
      assert.equal(rows(), 20)

      await list.trigger('scrolltolower')
      await page.answerLast()
      assert.equal(rows(), 40)

      // 下拉刷新还没返回就滑到底：不能请求下一页，否则旧列表后面会接上重复的第 2 页
      await list.trigger('refresherrefresh')
      await list.trigger('scrolltolower')
      assert.deepEqual(pagesRequested(), [1, 2, 1])
      await page.answerLast()
      assert.equal(rows(), 20)

      for (const expected of [40, 60, 63]) {
        await list.trigger('scrolltolower')
        await page.answerLast()
        assert.equal(rows(), expected)
      }
      await list.trigger('scrolltolower')
      assert.deepEqual(pagesRequested(), [1, 2, 1, 2, 3, 4], '全部加载完后不再请求')
      assert.match(page.wrapper.text(), /没有更多了/)

      // 反过来，下一页还没返回时下拉刷新：刷新要照常发出，迟到的下一页作废
      await list.trigger('refresherrefresh')
      await page.answerLast()
      await list.trigger('scrolltolower')
      const latePage = page.requests.at(-1)
      await list.trigger('refresherrefresh')
      assert.deepEqual(pagesRequested().slice(-3), [1, 2, 1])
      await page.answerLast()
      latePage.answer()
      await page.flushPromises()
      assert.equal(rows(), 20)
    } finally {
      await page.cleanup()
    }
  })
}
