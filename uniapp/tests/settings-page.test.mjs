import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { compileScript, parse } from '@vue/compiler-sfc'

const settingsSource = readFileSync(
  new URL('../subPages/user/settings.vue', import.meta.url),
  'utf8'
)

const settingsScssSource = readFileSync(
  new URL('../subPages/user/settings.scss', import.meta.url),
  'utf8'
)

test('settings page adds a bottom logout action', () => {
  assert.match(settingsSource, /handleLogout/)
  assert.match(settingsSource, /退出登录/)
})

test('settings page owns hidden match history with optimistic rollback', () => {
  assert.match(settingsSource, /隐藏战绩/)
  assert.match(settingsSource, /getUserPrivacy/)
  assert.match(settingsSource, /updateUserPrivacy/)
  assert.match(settingsSource, /const previousValue = isHideMatch\.value/)
  assert.match(settingsSource, /isHideMatch\.value = previousValue/)
})

test('settings page owns help, complaint, and report navigation', () => {
  assert.match(settingsSource, /帮助、投诉与举报/)
  assert.match(settingsSource, /handleHelp/)
  assert.match(settingsSource, /\/subPages\/help\/feedback/)
})

test('settings page dark theme uses the current project gold palette', () => {
  assert.match(settingsScssSource, /\$bg-dark:\s*#141109;/)
  assert.match(settingsScssSource, /\$card-bg-dark:\s*#1e180d;/)
  assert.match(settingsScssSource, /\$text-primary-dark:\s*#fff7e1;/)
  assert.match(settingsScssSource, /\$primary-color:\s*#E0AE12;/)
})

test('settings page exposes system, light and dark theme modes', () => {
  assert.match(settingsSource, /主题模式/)
  assert.match(settingsSource, /跟随系统/)
  assert.match(settingsSource, /浅色/)
  assert.match(settingsSource, /深色/)
  assert.match(settingsSource, /themeMode/)
  assert.match(settingsSource, /setThemeMode/)
})

test('settings page exposes the irreversible account deletion flow', () => {
  assert.match(settingsSource, /注销账号/)
  assert.match(settingsSource, /我已知晓，继续/)
  assert.match(settingsSource, /sendSms\(deletePhone\.value, 'delete_account'\)/)
  assert.match(settingsSource, /verify_type: 'sms'/)
  assert.match(settingsSource, /verify_type: 'oauth'/)
  assert.match(settingsSource, /weixin_mini_program/)
  assert.match(settingsSource, /userStore\.logout\(\)/)
})

test('settings page guards repeated deletion attempts and remains a valid SFC', () => {
  assert.match(settingsSource, /if \(deleteAccountSubmitting\.value\) return/)
  assert.match(settingsSource, /closeDeleteAccountDialog\(\{ force: true \}\)/)

  const { descriptor, errors } = parse(settingsSource, { filename: 'settings.vue' })
  assert.deepEqual(errors, [])
  assert.doesNotThrow(() => compileScript(descriptor, { id: 'settings-page-test' }))
})

test('settings page splits menu items into four grouped cards without group titles and guards guest items', () => {
  const { descriptor } = parse(settingsSource, { filename: 'settings.vue' })
  const template = descriptor.template?.content || ''
  const groupMatches = [...template.matchAll(/<view\b[^>]*class="menu-group"[^>]*>([\s\S]*?)(?=<view\b[^>]*class="(?:menu-group|page-actions)")/g)]
  assert.equal(groupMatches.length, 4)

  const extractTitles = (html) => [...html.matchAll(/<text class="menu-text[^"]*">([^<]+)<\/text>/g)].map((m) => m[1])
  assert.deepEqual(extractTitles(groupMatches[0][1]), ['主题模式', '常用球种', '通知管理'])
  assert.deepEqual(extractTitles(groupMatches[1][1]), ['隐藏战绩', '仅允许好友约球', '黑名单'])
  assert.deepEqual(extractTitles(groupMatches[2][1]), ['隐私政策', '用户协议', '帮助、投诉与举报'])
  assert.deepEqual(extractTitles(groupMatches[3][1]), ['注销账号'])
  assert.doesNotMatch(template, /section-label/)
  assert.match(settingsSource, /if \(!userStore\.isLoggedIn\) return/)
  assert.match(settingsSource, /v-if="isLoggedIn" class="page-actions"/)
  assert.doesNotMatch(settingsSource, /开启后，非好友无法向你发送约球邀请/)
  assert.match(settingsSource, /发起对局时自动预选/)
})

test('settings page deletion dialog labels phone and code fields while keeping placeholders', () => {
  assert.match(settingsSource, /<text class="deletion-field-label">手机号<\/text>/)
  assert.match(settingsSource, /placeholder="已绑定的完整手机号"/)
  assert.match(settingsSource, /<text class="deletion-field-label">验证码<\/text>/)
  assert.match(settingsSource, /placeholder="注销验证码"/)
})

test('settings page uses non-duplicate uni-icons across all menu items and proper accessibility/danger tokens', () => {
  const { descriptor } = parse(settingsSource, { filename: 'settings.vue' })
  const template = descriptor.template?.content || ''
  const iconMatches = [...template.matchAll(/<view class="icon-wrapper[^"]*">\s*<uni-icons type="([^"]+)"/g)].map((m) => m[1])
  assert.equal(iconMatches.length, 10)
  assert.equal(new Set(iconMatches).size, 10)
  assert.match(template, /<uni-icons type="medal-filled"[^>]*>[\s\S]*?<text class="menu-text">常用球种<\/text>/)
  assert.match(template, /<uni-icons type="auth-filled"[^>]*>[\s\S]*?<text class="menu-text">隐私政策<\/text>/)
  assert.match(template, /role="switch"[\s\S]*?:aria-checked="isHideMatch"[\s\S]*?aria-label="隐藏战绩"/)
  assert.match(template, /class="icon-wrapper danger"[\s\S]*?color="#EF4444"/)
  assert.match(settingsScssSource, /\.privacy-status[\s\S]*?&\.is-error[\s\S]*?var\(--ui-danger\)/)
  assert.match(settingsScssSource, /env\(safe-area-inset-bottom\)/)
})
