import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder, defer } from './helpers/page-harness.mjs'

const GLOBAL_KEY = '__RANKING_PAGE__'
const PAGE_SIZE = 20
const TOTAL = 63

const harness = createPageHarness({
  pageFile: 'pages/ranking/index.vue',
  globalKey: GLOBAL_KEY,
  stubSources: {
    '@dcloudio/uni-app': `
export const onLoad = (callback) => globalThis.${GLOBAL_KEY}.loaded.push(callback)
export const onShow = (callback) => globalThis.${GLOBAL_KEY}.shown.push(callback)
export const onShareAppMessage = () => {}
`,
    '@/store/user.js': `export const useUserStore = () => globalThis.${GLOBAL_KEY}.user`,
    '@/store/publicRead.js': `export const usePublicReadStore = () => ({ loadLeaderboard: (params) => globalThis.${GLOBAL_KEY}.request(params) })`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
    '@/utils/share-card.js': `export const buildPageShareCard = () => ({})`,
    '@/utils/quick-scan-entry.js': `export const startQuickScan = () => {}`,
    '@/components/memberAvatar.vue': `export default { template: '<i />' }`
  },
  realModules: [
    '@/utils/game-types.js',
    '@/utils/ranking-podium.js',
    '@/utils/async-page-state.js',
    '@/utils/request-errors.js'
  ]
})

const userOf = (gameType, rank) => ({ rank, user_id: gameType * 1000 + rank, nickname: `球种${gameType}第${rank}名` })

const pageOf = ({ game_type: gameType, page }) => {
  const from = 4 + (page - 1) * PAGE_SIZE
  const list = Array.from({ length: Math.min(PAGE_SIZE, TOTAL + 1 - from) }, (_, index) => userOf(gameType, from + index))
  return { success: true, total: TOTAL, top_three: [1, 2, 3].map((rank) => userOf(gameType, rank)), my_ranking: null, list }
}

const mountRanking = async () => {
  const requests = []
  const context = {
    user: { userId: 1, authGeneration: 1, isLoggedIn: true },
    loaded: [],
    shown: [],
    request: (params) => {
      const pending = defer()
      requests.push({ ...params, answer: () => pending.resolve(pageOf(params)) })
      return pending.promise
    }
  }
  const mounted = await harness.mountPage({ context, uni: createUniRecorder().uni })
  const answer = async (index = requests.length - 1) => {
    requests[index].answer()
    await mounted.flushPromises()
  }
  context.loaded.forEach((callback) => callback({ game_type: 3 }))
  context.shown.forEach((callback) => callback())
  await mounted.flushPromises()
  await answer()
  const { wrapper } = mounted
  return {
    ...mounted,
    user: context.user,
    show: async () => {
      context.shown.forEach((callback) => callback())
      await mounted.flushPromises()
    },
    answer,
    scrollTop: () => Number(wrapper.find('.ranking-scroll').attributes('scroll-top')),
    requested: () => requests.map((item) => `${item.game_type}-${item.page}`),
    ranks: () => wrapper.findAll('.item-rank').map((item) => Number(item.text())),
    firstName: () => wrapper.find('.item-nickname').text(),
    reachBottom: () => wrapper.find('.ranking-scroll').trigger('scrolltolower'),
    pullRefresh: () => wrapper.find('.ranking-scroll').trigger('refresherrefresh'),
    switchTab: (index) => wrapper.findAll('.game-type-tab')[index].trigger('tap')
  }
}

const ranksUpTo = (last) => Array.from({ length: last - 3 }, (_, index) => index + 4)

test('reaching the bottom while a refresh is in flight never repeats ranks', async () => {
  const page = await mountRanking()
  try {
    await page.reachBottom()
    await page.answer()
    assert.deepEqual(page.ranks(), ranksUpTo(43))

    await page.pullRefresh()
    await page.reachBottom()
    assert.deepEqual(page.requested(), ['3-1', '3-2', '3-1'], '刷新未返回时不翻页')
    await page.answer()
    assert.deepEqual(page.ranks(), ranksUpTo(23))

    for (const last of [43, 63]) {
      await page.reachBottom()
      await page.answer()
      assert.deepEqual(page.ranks(), ranksUpTo(last))
    }
    await page.reachBottom()
    assert.equal(page.requested().length, 5, '全部加载完后不再请求')
  } finally {
    await page.cleanup()
  }
})

test('switching the game type while the next page is loading shows the new game type', async () => {
  const page = await mountRanking()
  try {
    await page.reachBottom()
    await page.switchTab(1)
    assert.deepEqual(page.requested(), ['3-1', '3-2', '2-1'], '切换球种不能被进行中的翻页挡掉')
    await page.answer(2)
    await page.answer(1)
    assert.equal(page.firstName(), '球种2第4名')
    assert.deepEqual(page.ranks(), ranksUpTo(23), '迟到的旧球种下一页不能接到新榜单后面')

    await page.reachBottom()
    await page.answer()
    assert.equal(page.requested().at(-1), '2-2')
    assert.deepEqual(page.ranks(), ranksUpTo(43))
  } finally {
    await page.cleanup()
  }
})

test('coming back to the page keeps the ranks that were already paged in', async () => {
  const page = await mountRanking()
  try {
    // 只有第一页时照常读取最新榜单
    await page.show()
    assert.deepEqual(page.requested(), ['3-1', '3-1'])
    await page.answer()

    await page.reachBottom()
    await page.answer()
    await page.show()
    assert.deepEqual(page.requested(), ['3-1', '3-1', '3-2'], '已翻页时不重新读取')
    assert.deepEqual(page.ranks(), ranksUpTo(43))

    await page.reachBottom()
    await page.answer()
    assert.deepEqual(page.ranks(), ranksUpTo(63), '回来后还能接着翻页')
  } finally {
    await page.cleanup()
  }
})

test('coming back as another user reads the leaderboard again from the first page', async () => {
  const page = await mountRanking()
  try {
    await page.reachBottom()
    await page.answer()
    page.user.authGeneration = 2
    await page.show()
    assert.equal(page.requested().at(-1), '3-1')
    await page.answer()
    assert.deepEqual(page.ranks(), ranksUpTo(23))
  } finally {
    await page.cleanup()
  }
})

test('every game type switch sends the list back to the top', async () => {
  const page = await mountRanking()
  try {
    let previous = page.scrollTop()
    for (const index of [1, 3, 0]) {
      await page.switchTab(index)
      await page.answer()
      const current = page.scrollTop()
      // scroll-top 的值不变时小程序不会滚动，因此每次切换都必须变
      assert.notEqual(current, previous)
      assert.ok(current >= 0 && current < 1, '仍然是顶部')
      previous = current
    }

    await page.switchTab(0)
    assert.equal(page.scrollTop(), previous, '点当前球种不滚动')
  } finally {
    await page.cleanup()
  }
})
