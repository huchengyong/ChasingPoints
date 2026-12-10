import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { readPagesJson } from './helpers/pages-json.mjs'

const venueListSource = readFileSync(
  new URL('../subPages/venue/index.vue', import.meta.url),
  'utf8'
)

const pagesJson = readPagesJson()

test('venue list page removes emoji and debug location text', () => {
  assert.doesNotMatch(venueListSource, /🎱/)
  assert.doesNotMatch(venueListSource, /已获取位置/)
})

test('venue list page implements UGC empty state C and location setting guidance', () => {
  assert.match(venueListSource, /10 公里内暂无球馆/)
  assert.match(venueListSource, /成为第一个添加附近球馆的人/)
  assert.match(venueListSource, /查看全部球馆/)
  assert.match(venueListSource, /去开启/)
  assert.match(venueListSource, /openSetting/)
})

test('venue list page styles are WXSS-safe without universal selectors or media queries', () => {
  const styleStart = venueListSource.indexOf('<style')
  assert.notEqual(styleStart, -1)
  const styleSource = venueListSource.slice(styleStart)
  assert.doesNotMatch(styleSource, /(^|[\s,{>+~])\*(?![\w/])/m)
  assert.doesNotMatch(styleSource, /prefers-color-scheme/)
})

test('pages.json sets venue index navigationBarTitleText to 球馆', () => {
  const venueSubPkg = pagesJson.subPackages?.find((pkg) => pkg.root === 'subPages/venue')
  const indexPage = venueSubPkg?.pages?.find((page) => page.path === 'index')
  assert.equal(indexPage?.style?.navigationBarTitleText, '球馆')
})
