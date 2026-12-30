import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder } from './helpers/page-harness.mjs'

const KEY = '__HONOR_WALL_PAGE__'

const harness = createPageHarness({
  pageFile: 'subPages/achievement/index.vue',
  globalKey: KEY,
  stubSources: {
    '@dcloudio/uni-app': `
const register = (name) => (callback) => { globalThis.${KEY}.hooks[name] = callback }
export const onLoad = register('onLoad')
export const onShow = register('onShow')
export const onBackPress = register('onBackPress')
export const onPullDownRefresh = register('onPullDownRefresh')
export const onReachBottom = register('onReachBottom')
`,
    '@/api/achievement.js': `
export const getHonorWall = () => Promise.resolve(globalThis.${KEY}.wall)
export const getUserTitles = () => Promise.resolve({ list: [] })
export const equipTitle = () => Promise.resolve({ success: true })
`,
    '@/api/notification.js': `
export const getNotificationList = () => Promise.resolve({ list: [] })
export const markAsRead = () => Promise.resolve({ success: true })
`,
    '@/store/notification.js': 'export const useNotificationStore = () => ({ fetchUnreadCount: () => {} })',
    '@/store/user.js': 'export const useUserStore = () => ({ userId: 1, authGeneration: 1 })',
    '@/store/userDataInvalidation.js': 'export const useUserDataInvalidationStore = () => ({ versionOf: () => 0 })',
    '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`
  },
  realModules: [
    '@/utils/achievement-detail-cache.js',
    '@/utils/cdn-asset.js',
    '@/utils/achievement-page.js',
    '@/utils/format.js',
    '@/utils/game-types.js',
    '@/utils/honor-wall.js',
    '@/utils/user-profile.js',
    '@/utils/async-page-state.js',
    '@/utils/request-errors.js'
  ]
})

const mountHonorWall = async ({ wall, options = {} }) => {
  const context = { hooks: {}, wall: { success: true, viewer_scope: 'self', profile: { nickname: '我' }, ...wall } }
  const page = await harness.mountPage({ context, uni: createUniRecorder().uni })
  context.hooks.onLoad(options)
  context.hooks.onShow()
  await page.flushPromises()
  return page
}

test('recent honors show the badge picture and fall back to an icon when there is none or it fails to load', async () => {
  const page = await mountHonorWall({
    wall: {
      recent_honors: [
        { id: 1, source_type: 'achievement', name: '首胜', icon: '/static/images/achievements/wins_1.png' },
        { id: 2, source_type: 'season', name: 'S3 冠军' },
        { id: 3, source_type: 'tournament', name: '城市杯四强' }
      ]
    }
  })
  try {
    const icons = () => page.wrapper.findAll('.recent-icon').map((box) => (
      box.find('image').exists() ? box.find('image').attributes('src') : box.find('[type]').attributes('type')
    ))
    assert.deepEqual(icons(), [
      'https://cdn.zhuifen.cn/static/images/achievements/wins_1.png',
      'calendar-filled',
      'medal-filled'
    ])

    await page.wrapper.find('.recent-icon image').trigger('error')
    assert.deepEqual(icons(), ['medal-filled', 'calendar-filled', 'medal-filled'])
  } finally {
    await page.cleanup()
  }
})

test('achievement groups are marked with their category icon', async () => {
  const page = await mountHonorWall({
    wall: {
      career_achievements: [
        { id: 1, name: '首战', category: 'match', game_type: 0, unlocked: true },
        { id: 2, name: '首胜', category: 'wins', game_type: 0, unlocked: true },
        { id: 3, name: '三连胜', category: 'streak', game_type: 0, unlocked: false },
        { id: 4, name: '初次参赛', category: 'tournament', game_type: 0, unlocked: false }
      ]
    }
  })
  try {
    assert.deepEqual(
      page.wrapper.findAll('.group-title-wrap').map((group) => [group.text(), group.find('[type]').attributes('type')]),
      [['对局', 'list'], ['胜场', 'medal-filled'], ['连胜', 'fire-filled'], ['赛事历程', 'flag-filled']]
    )
  } finally {
    await page.cleanup()
  }
})
