import test from 'node:test'
import assert from 'node:assert/strict'
import { readdirSync, readFileSync } from 'node:fs'
import { dirname, join, relative } from 'node:path'
import { fileURLToPath } from 'node:url'

const appDir = dirname(dirname(fileURLToPath(import.meta.url)))
const read = (path) => readFileSync(join(appDir, path), 'utf8')

const sourceFiles = ['pages', 'subPages', 'components', 'utils'].flatMap((root) => (
  readdirSync(join(appDir, root), { recursive: true, withFileTypes: true })
    .filter((entry) => entry.isFile() && /\.(vue|js)$/.test(entry.name))
    .map((entry) => relative(appDir, join(entry.parentPath, entry.name)))
))

const ICON_PAGES = [
  'subPages/rules/index.vue',
  'subPages/achievement/index.vue',
  'subPages/achievement/detail.vue',
  'subPages/season/index.vue',
  'subPages/social/friendList.vue',
  'subPages/social/addFriend.vue',
  'subPages/social/blacklist.vue'
]

test('pages use the icon font instead of emoji, which every phone draws differently', () => {
  for (const page of ICON_PAGES) {
    assert.doesNotMatch(read(page), /\p{Extended_Pictographic}/u, page)
  }
})

test('icon names exist in the icon font, otherwise they render blank', () => {
  const font = read('node_modules/@dcloudio/uni-ui/lib/uni-icons/uniicons_file_vue.js')
  const known = new Set([...font.matchAll(/"font_class":\s*"([^"]+)"/g)].map((match) => match[1]))
  assert.ok(known.size > 100)

  const iconMap = read('utils/achievement-page.js').match(/const categoryIconMap = \{([\s\S]*?)\}/)[1]
  const used = [
    ...[...iconMap.matchAll(/'([^']+)'/g)].map((match) => ['utils/achievement-page.js', match[1]]),
    ...sourceFiles.flatMap((file) => (
      [...read(file).matchAll(/<uni-icons[^>]*?\stype="([^"]+)"/g)].map((match) => [file, match[1]])
    ))
  ]
  assert.ok(used.length > 100)
  // 动态广场没有开放，这一处留到重新开放前和列表不显示的问题一起修。
  assert.deepEqual(used.filter(([, name]) => !known.has(name)), [['subPages/social/feed.vue', 'trophy']])
})

test('match scores are written as 7 : 4', () => {
  const side = '(?:my|opponent|player\\d|home|away)_?score'
  const dashed = new RegExp(`${side}[^{}]*\\}\\}?\\s*[-–—]\\s*[{$]\\{[^{}]*${side}`, 'i')
  assert.match('{{ match.my_score }} - {{ match.opponent_score }}', dashed)
  assert.match('`${summary.homeScore}-${summary.awayScore}`', dashed)
  for (const file of sourceFiles) {
    assert.doesNotMatch(read(file), dashed, file)
  }
})

test('the ranking score and the start action keep one name each', () => {
  for (const file of sourceFiles) {
    assert.doesNotMatch(read(file), /段位分|发起(一场)?\s?PK/, file)
  }
})

test('match history marks a win in green, not in the brand gold', () => {
  const style = read('subPages/user/matchHistory.scss')
  const winRules = [...style.matchAll(/&\.win \{[\s\S]*?color: ([^;]+);\s*\}\s*\}/g)].map((match) => match[1])
  assert.deepEqual(winRules, ['$win-green', '$win-green-dark'])
})
