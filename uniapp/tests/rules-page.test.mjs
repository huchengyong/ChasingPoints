import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import { createPageHarness, createUniRecorder } from './helpers/page-harness.mjs'

const INDEX_GLOBAL_KEY = '__RULES_INDEX_PAGE__'
const DETAIL_GLOBAL_KEY = '__RULES_DETAIL_PAGE__'

const indexSource = readFileSync(
  new URL('../subPages/rules/index.vue', import.meta.url),
  'utf8'
)

const indexHarness = createPageHarness({
  pageFile: 'subPages/rules/index.vue',
  globalKey: INDEX_GLOBAL_KEY,
  stubSources: {
    '@dcloudio/uni-app': `export const onShareAppMessage = () => {}`,
    '@/api/rules.js': `export const searchRules = (...args) => globalThis.${INDEX_GLOBAL_KEY}.api.searchRules(...args)`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`
  },
  realModules: [
    '@/utils/share-card.js',
    '@/utils/async-page-state.js',
    '@/utils/request-errors.js'
  ]
})

const detailHarness = createPageHarness({
  pageFile: 'subPages/rules/detail.vue',
  globalKey: DETAIL_GLOBAL_KEY,
  stubSources: {
    '@dcloudio/uni-app': `export const onLoad = (cb) => globalThis.${DETAIL_GLOBAL_KEY}.onLoad.push(cb); export const onShareAppMessage = () => {}`,
    '@/api/rules.js': `export const getRuleContent = (...args) => globalThis.${DETAIL_GLOBAL_KEY}.api.getRuleContent(...args)`,
    '@/store/publicRead.js': `export const usePublicReadStore = () => ({ loadStatic: (_key, fetcher) => fetcher() })`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`
  },
  realModules: [
    '@/utils/share-card.js',
    '@/utils/game-types.js',
    '@/utils/async-page-state.js',
    '@/utils/request-errors.js'
  ]
})

test('rules index search results expand and collapse inline without navigating or rendering category subtitle', async () => {
  assert.doesNotMatch(indexSource, /getRuleCategoryLabel|getTypeLabel|result-category/)

  const recorder = createUniRecorder()
  const searchResponses = [
    {
      success: true,
      list: [
        { id: 1, title: '开球规则', content: '开球时白球放在开球线后。', category: 'snooker', content_type: 'rule' },
        { id: 2, title: '自由球犯规', content: '犯规后可指定任意球为目标球。', category: 'nine_ball', content_type: 'foul' }
      ]
    },
    {
      success: true,
      list: [
        { id: 1, title: '开球规则', content: '重新搜索后的开球正文。', category: 'snooker', content_type: 'rule' },
        { id: 3, title: '定杆术语', content: '击球后白球停在原位。', category: 'chinese_eight', content_type: 'glossary' }
      ]
    },
    {
      success: true,
      list: [
        { id: 1, title: '开球规则', content: '清除后再搜的正文。', category: 'snooker', content_type: 'rule' }
      ]
    }
  ]

  let searchCount = 0
  const context = {
    api: {
      searchRules: async () => searchResponses[searchCount++]
    }
  }

  const page = await indexHarness.mountPage({ context, uni: recorder.uni })
  try {
    // 球种卡片仍保留详情页跳转
    await page.wrapper.find('.game-card.chinese-eight').trigger('tap')
    assert.deepEqual(recorder.callsOf('navigateTo'), [
      { name: 'navigateTo', options: { url: '/subPages/rules/detail?category=chinese_eight' } }
    ])
    recorder.calls.length = 0

    // 搜索后结果行只展示标题，不展示「球种 · 类型」副行，且默认收起正文
    const input = page.wrapper.find('input.search-input')
    await input.setValue('开球')
    await input.trigger('confirm')
    await page.flushPromises()

    let items = page.wrapper.findAll('.result-item')
    assert.equal(items.length, 2)
    assert.equal(items[0].find('.result-title').text(), '开球规则')
    assert.equal(items[0].find('.result-category').exists(), false)
    assert.equal(items[0].find('.result-content').exists(), false)
    assert.equal(items[0].text(), '开球规则')
    assert.doesNotMatch(items[0].text(), /斯诺克|九球追分|·/)

    // 点击第一条展开正文，且不调用 navigateTo
    await items[0].trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.findAll('.result-item')[0].find('.result-content').text(), '开球时白球放在开球线后。')
    assert.equal(page.wrapper.findAll('.result-item')[1].find('.result-content').exists(), false)
    assert.equal(recorder.callsOf('navigateTo').length, 0)

    // 再次点击第一条收起正文
    await page.wrapper.findAll('.result-item')[0].trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.findAll('.result-item')[0].find('.result-content').exists(), false)
    assert.equal(recorder.callsOf('navigateTo').length, 0)

    // 展开第一条后点击第二条，前一条收起、同一时间只展开一条
    await page.wrapper.findAll('.result-item')[0].trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.findAll('.result-item')[0].find('.result-content').exists(), true)

    await page.wrapper.findAll('.result-item')[1].trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.findAll('.result-item')[0].find('.result-content').exists(), false)
    assert.equal(page.wrapper.findAll('.result-item')[1].find('.result-content').text(), '犯规后可指定任意球为目标球。')
    assert.equal(recorder.callsOf('navigateTo').length, 0)

    // 重新搜索时收起已展开条目（即使新结果里仍有同 id 条目）
    await input.setValue('术语')
    await input.trigger('confirm')
    await page.flushPromises()
    items = page.wrapper.findAll('.result-item')
    assert.equal(items[0].find('.result-content').exists(), false)
    assert.equal(items[1].find('.result-content').exists(), false)

    // 展开条目后清除搜索，再重新搜索时保持收起
    await items[0].trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.findAll('.result-item')[0].find('.result-content').exists(), true)

    await page.wrapper.find('.clear-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.find('.search-results').exists(), false)

    await input.setValue('开球')
    await input.trigger('confirm')
    await page.flushPromises()
    assert.equal(page.wrapper.findAll('.result-item')[0].find('.result-content').exists(), false)
    assert.equal(recorder.callsOf('navigateTo').length, 0)
  } finally {
    await page.cleanup()
  }
})

test('rules detail shows shared-rule notice only for raw american_nine category', async () => {
  const expectedNotice = '美式九球暂无单独规则，以下内容与九球追分相同'
  const mountDetail = async (category) => {
    const recorder = createUniRecorder()
    const requests = []
    const context = {
      onLoad: [],
      api: {
        getRuleContent: async (params) => {
          requests.push(params)
          return {
            success: true,
            list: [{ id: 1, title: '基本规则', content: '按顺序击球。' }]
          }
        }
      }
    }

    const page = await detailHarness.mountPage({ context, uni: recorder.uni })
    try {
      await Promise.all(context.onLoad.map((cb) => cb({ category })))
      await page.flushPromises()
      return {
        html: page.wrapper.html(),
        text: page.wrapper.text(),
        hasNotice: page.wrapper.find('.category-notice').exists(),
        noticeText: page.wrapper.find('.category-notice').exists() ? page.wrapper.find('.category-notice').text() : '',
        requests,
        barTitle: recorder.lastOf('setNavigationBarTitle')?.options?.title
      }
    } finally {
      await page.cleanup()
    }
  }

  const americanNine = await mountDetail('american_nine')
  assert.equal(americanNine.barTitle, '美式九球')
  assert.deepEqual(americanNine.requests, [{ category: 'nine_ball', content_type: 'rule' }])
  assert.equal(americanNine.hasNotice, true)
  assert.equal(americanNine.noticeText, expectedNotice)
  assert.ok(
    americanNine.html.indexOf('category-notice') < americanNine.html.indexOf('content-tabs'),
    '美式九球说明应显示在 Tab 上方'
  )

  for (const otherCategory of ['nine_ball', 'chinese_eight', 'snooker']) {
    const other = await mountDetail(otherCategory)
    assert.equal(other.hasNotice, false, `${otherCategory} 不应显示美式九球说明`)
    assert.doesNotMatch(other.text, /美式九球暂无单独规则/)
  }
})
