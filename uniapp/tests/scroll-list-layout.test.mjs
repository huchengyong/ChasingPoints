import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

const read = (path) => readFileSync(new URL(`../${path}`, import.meta.url), 'utf8')

// 顶部有固定区域、下方是可刷新列表的页面：只能滚列表，不能滚页面。
// 页面一旦可滚，顶部会滑出屏幕，下拉又只触发列表刷新而拉不回来；列表被内容撑开时，触底加载也不会触发。
const pages = [
  { name: '排行榜', file: 'pages/ranking/index', container: '.ranking-container', header: '.game-type-tabs', list: '.ranking-scroll' },
  { name: '对局记录', file: 'subPages/user/matchHistory', container: '.match-history-container', header: '.tab-bar', list: '.match-list' },
  { name: '过往对手', file: 'subPages/user/opponentRecord', container: '.opponent-record-container', header: '.search-section', list: '.opponent-list' }
]

const topLevelRule = (styles, selector) => {
  const start = styles.indexOf(`\n${selector} {\n`)
  assert.notEqual(start, -1, `缺少样式 ${selector}`)
  return styles.slice(start, styles.indexOf('\n}', start))
}

for (const { name, file, container, header, list } of pages) {
  test(`${name}: the header stays on screen because only the list scrolls`, () => {
    const styles = `\n${read(`${file}.scss`)}`
    const source = read(`${file}.vue`)

    const containerRule = topLevelRule(styles, container)
    assert.match(containerRule, /\n\s+height: 100vh;/)
    assert.match(containerRule, /\n\s+display: flex;/)
    assert.match(containerRule, /\n\s+flex-direction: column;/)
    assert.match(containerRule, /\n\s+overflow: hidden;/)

    const listRule = topLevelRule(styles, list)
    assert.match(listRule, /\n\s+flex: 1;/)
    assert.match(listRule, /\n\s+height: 0;/)

    const headerAt = source.indexOf(`class="${header.slice(1)}"`)
    const listAt = source.indexOf(`class="${list.slice(1)}"`)
    assert.ok(headerAt !== -1 && headerAt < listAt, '顶部区域必须在滚动列表之外、之前')
  })
}

test('排行榜: the horizontally scrolling tabs are never squeezed by the list', () => {
  assert.match(topLevelRule(`\n${read('pages/ranking/index.scss')}`, '.game-type-tabs'), /\n\s+flex-shrink: 0;/)
})
