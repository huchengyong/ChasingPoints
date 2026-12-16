import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder } from './helpers/page-harness.mjs'

const GLOBAL_KEY = '__REPUTATION_PAGE__'

const harness = createPageHarness({
  pageFile: 'subPages/user/reputation.vue',
  globalKey: GLOBAL_KEY,
  stubSources: {
    '@dcloudio/uni-app': `export const onShow = (cb) => globalThis.${GLOBAL_KEY}.onShow.push(cb)`,
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
    '@/api/user.js': `export const getUserReputationLogs = (...args) => globalThis.${GLOBAL_KEY}.api.getUserReputationLogs(...args)`,
    '@/store/userOverview.js': `export const useUserOverviewStore = () => globalThis.${GLOBAL_KEY}.overview`,
    '@/store/user.js': `export const useUserStore = () => globalThis.${GLOBAL_KEY}.user`
  },
  realModules: [
    '@/utils/format.js',
    '@/utils/async-page-state.js',
    '@/utils/request-errors.js'
  ]
})

test('reputation page renders match_id only when Number(match_id) > 0', async () => {
  const { reactive } = await harness.vueRuntimePromise
  const recorder = createUniRecorder()
  const context = {
    onShow: [],
    user: reactive({ userId: 7, authGeneration: 1 }),
    overview: {
      async fetch() {
        return {
          reputation: { success: true, score: 100, status: 'good', status_text: '良好' }
        }
      }
    },
    api: {
      getUserReputationLogs: async () => ({
        success: true,
        total: 3,
        list: [
          { id: 1, reason_text: '系统调整', change_type_text: '调整', change_score: 1, before_score: 99, after_score: 100, created_at: '2026-12-01T10:00:00Z', match_id: 0 },
          { id: 2, reason_text: '缺失字段', change_type_text: '调整', change_score: 0, before_score: 100, after_score: 100, created_at: '2026-12-01T11:00:00Z', match_id: '0' },
          { id: 3, reason_text: '对局完成', change_type_text: '对局', change_score: 2, before_score: 98, after_score: 100, created_at: '2026-12-01T12:00:00Z', match_id: 889 }
        ]
      })
    }
  }

  const page = await harness.mountPage({ context, uni: recorder.uni })
  try {
    await Promise.all(context.onShow.map((cb) => cb()))
    await page.flushPromises()

    const matchTags = page.wrapper.findAll('.log-match').map((node) => node.text())
    assert.deepEqual(matchTags, ['对局ID 889'])
    assert.doesNotMatch(page.wrapper.text(), /只展示你自己的信誉变更流水|变更前|变更后/)
    assert.match(page.wrapper.find('.log-meta').text(), /99\s*→\s*100/)
  } finally {
    await page.cleanup()
  }
})
