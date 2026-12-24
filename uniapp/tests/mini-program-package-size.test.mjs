import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join, relative } from 'node:path'

// 微信小程序主包上限 2MB，这里守住三处曾让主包明显变大的地方。
const appDir = new URL('..', import.meta.url).pathname
const MAX_STATIC_FILE_BYTES = 50 * 1024
// 小程序编译会忽略 App 专用静态目录，不计入主包。
const APP_ONLY_STATIC = join(appDir, 'static/app-plus/')

const listFiles = (dir) => readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
  const full = join(dir, entry.name)
  return entry.isDirectory() ? listFiles(full) : [full]
})

test('WeChat upload minifies code again after DevTools rewrites it to ES5', () => {
  const source = readFileSync(join(appDir, 'manifest.json'), 'utf8')
  const manifest = JSON.parse(source.replace(/\/\*[\s\S]*?\*\//g, ''))

  assert.equal(manifest['mp-weixin'].setting.minified, true)
})

test('every static file bundled for WeChat stays small', () => {
  const oversized = listFiles(join(appDir, 'static'))
    .filter((file) => !file.startsWith(APP_ONLY_STATIC) && statSync(file).size > MAX_STATIC_FILE_BYTES)
    .map((file) => relative(appDir, file))

  assert.deepEqual(oversized, [], '大图请压缩，或放到 cdn-assets')
})

test('App.vue does not embed a local font into the global stylesheet', () => {
  const style = readFileSync(join(appDir, 'App.vue'), 'utf8').split('<style')[1]

  assert.ok(style)
  assert.doesNotMatch(style, /url\([^)]*\.(?:ttf|otf|woff2?)/)
})
