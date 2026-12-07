import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder } from './helpers/page-harness.mjs'

const GLOBAL_KEY = '__MANUAL_CODE__'

const stubSources = {
  '@dcloudio/uni-app': `
export const onLoad = (callback) => callback({})
`,
  '@/store/user.js': `
export const useUserStore = () => globalThis.${GLOBAL_KEY}.user
`,
  '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
  '@/utils/quick-scan-entry.js': `
export const submitQuickScanCode = (code, options) => globalThis.${GLOBAL_KEY}.submit(code, options)
export const startQuickScan = (options) => { globalThis.${GLOBAL_KEY}.scans.push(options) }
export const takeManualMatchRematch = (identity) => globalThis.${GLOBAL_KEY}.takeRematch(identity)
`
}

const harness = createPageHarness({
  pageFile: 'subPages/match/manualCode.vue',
  globalKey: GLOBAL_KEY,
  stubSources
})

const mountManual = async ({ rematch = null, submit = async () => ({ type: 'confirm', mode: 'start' }), clipboard = '' } = {}) => {
  const { reactive } = await harness.vueRuntimePromise
  const user = reactive({ isLoggedIn: true, userId: 7, authGeneration: 1 })
  const recorder = createUniRecorder()
  recorder.uni.getClipboardData = (options) => {
    recorder.calls.push({ name: 'getClipboardData', options })
    options.success?.({ data: clipboard })
  }
  const submitted = []
  const scans = []
  const context = {
    user,
    scans,
    takeRematch: () => rematch,
    submit: async (code, options) => {
      submitted.push({ code, options })
      return submit(code, options)
    }
  }
  const mounted = await harness.mountPage({ context, uni: recorder.uni })
  await mounted.flushPromises()
  return { ...mounted, context, recorder, submitted, scans }
}

test('manualCode page pastes from clipboard and submits through quickScan with replace', async () => {
  const rematch = { opponent_id: 9, game_type: 3, match_mode: 'ranked' }
  const { wrapper, flushPromises, submitted, cleanup } = await mountManual({
    rematch,
    clipboard: ' Ab3dEf6hIj9k '
  })
  try {
    assert.equal(wrapper.find('.primary-btn').element.disabled, true)
    await wrapper.find('.paste-btn').trigger('tap')
    await flushPromises()
    assert.equal(wrapper.find('.primary-btn').element.disabled, false)

    await wrapper.find('.primary-btn').trigger('tap')
    await flushPromises()

    assert.deepEqual(submitted, [{
      code: 'Ab3dEf6hIj9k',
      options: { rematch, replace: true, silentError: true }
    }])
  } finally {
    await cleanup()
  }
})

test('manualCode page shows inline error on invalid code and allows falling back to camera scan', async () => {
  const { wrapper, flushPromises, scans, cleanup } = await mountManual({
    clipboard: 'bad-code',
    submit: async () => ({ type: 'error', message: '无效的二维码' })
  })
  try {
    await wrapper.find('.paste-btn').trigger('tap')
    await flushPromises()
    await wrapper.find('.primary-btn').trigger('tap')
    await flushPromises()

    assert.equal(wrapper.find('.inline-error').text(), '无效的二维码')

    await wrapper.find('.ghost-btn').trigger('tap')
    await flushPromises()
    assert.deepEqual(scans, [{ rematch: null, replace: true }])
  } finally {
    await cleanup()
  }
})
