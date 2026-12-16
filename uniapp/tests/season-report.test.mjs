import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { computed, ref } from 'vue'
import * as asyncState from '../utils/async-page-state.js'
import { createRequestError } from '../utils/request-errors.js'

const source = readFileSync(new URL('../subPages/season/report.vue', import.meta.url), 'utf8')

const mountReportSetup = () => {
  const script = source.match(/<script setup>([\s\S]*?)<\/script>/)?.[1]
  assert.ok(script, 'season report must provide script setup')
  const setup = script.replace(/^import[\s\S]*?from\s+['"][^'"]+['"]\s*$/gm, '')
  return new Function(
    'ref', 'computed', 'onLoad', 'getSeasonReport', 'resolveCdnAssetUrl', 'formatDate',
    'GAME_TYPE_TABS', 'getGameTypeLabel', 'usePageTheme',
    'ASYNC_PAGE_STATUS', 'beginAsyncPageLoad', 'createAsyncPageState', 'getAsyncPageRequest',
    'rejectAsyncPageLoad', 'resolveAsyncPageErrorFeedback', 'resolveAsyncPageLoad', 'createRequestError',
    `${setup}\nreturn { report, maxTypeWins, getTypeWinBarWidth }`
  )(
    ref,
    computed,
    () => {},
    async () => ({ success: true }),
    (v) => v,
    (v) => v,
    [{ value: 3, label: '中式八球' }],
    (t) => String(t),
    () => ({ isDarkMode: ref(false) }),
    asyncState.ASYNC_PAGE_STATUS,
    asyncState.beginAsyncPageLoad,
    asyncState.createAsyncPageState,
    asyncState.getAsyncPageRequest,
    asyncState.rejectAsyncPageLoad,
    asyncState.resolveAsyncPageErrorFeedback,
    asyncState.resolveAsyncPageLoad,
    createRequestError
  )
}

test('season report normalizes win bar width by max wins across all game types and returns 0% when max is 0', () => {
  assert.match(source, /getTypeWinBarWidth\(wins\)/)
  assert.doesNotMatch(source, /wins \* 10/)

  const component = mountReportSetup()

  component.report.value = { win_rate_by_type: { 1: 2, 3: 6 } }
  assert.equal(component.maxTypeWins.value, 6)
  assert.equal(component.getTypeWinBarWidth(6), '100%')
  assert.equal(component.getTypeWinBarWidth(2), '33.33%')

  component.report.value = { win_rate_by_type: { 1: 15, 3: 20 } }
  assert.equal(component.maxTypeWins.value, 20)
  assert.equal(component.getTypeWinBarWidth(15), '75%')
  assert.equal(component.getTypeWinBarWidth(20), '100%')

  component.report.value = { win_rate_by_type: { 1: 0, 3: 0 } }
  assert.equal(component.maxTypeWins.value, 0)
  assert.equal(component.getTypeWinBarWidth(0), '0%')
})
