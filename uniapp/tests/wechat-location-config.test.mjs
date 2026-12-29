import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

const manifestSource = readFileSync(new URL('../manifest.json', import.meta.url), 'utf8')

test('WeChat manifest declares precise location without the mutually exclusive fuzzy API', () => {
  const declared = manifestSource.match(/"requiredPrivateInfos"\s*:\s*\[([^\]]*)\]/)[1]
  assert.match(declared, /"getLocation"/)
  assert.doesNotMatch(declared, /"getFuzzyLocation"/, '与 getLocation 同时声明会编译报错')
})

test('WeChat manifest declares the chooseLocation private API', () => {
  assert.match(manifestSource, /"requiredPrivateInfos"\s*:\s*\[[\s\S]*?"chooseLocation"[\s\S]*?\]/)
})

test('WeChat manifest describes why user location is requested', () => {
  const desc = manifestSource.match(/"scope\.userLocation"\s*:\s*\{[\s\S]*?"desc"\s*:\s*"([^"]+)"/)[1]
  assert.match(desc, /签到/)
  assert.ok(desc.length <= 30, '微信限制用途说明最长 30 个字符')
})
