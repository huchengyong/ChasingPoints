import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

const manifestSource = readFileSync(new URL('../manifest.json', import.meta.url), 'utf8')

test('WeChat manifest declares only location APIs this mini program can get approved', () => {
  const declared = manifestSource.match(/"requiredPrivateInfos"\s*:\s*\[([^\]]*)\]/)[1]
  assert.match(declared, /"getFuzzyLocation"/)
  assert.doesNotMatch(declared, /"getLocation"/, '类目不符合 getLocation 开通条件，声明后会被提审拦截')
})

test('WeChat manifest declares the chooseLocation private API', () => {
  assert.match(manifestSource, /"requiredPrivateInfos"\s*:\s*\[[\s\S]*?"chooseLocation"[\s\S]*?\]/)
})

test('WeChat manifest describes why user location is requested', () => {
  assert.match(manifestSource, /"scope\.userLocation"\s*:\s*\{[\s\S]*?"desc"\s*:\s*"[^"]+"/)
})
