import test, { after } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { dirname, join } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

import { compileScript, parse } from '@vue/compiler-sfc'
import { JSDOM } from 'jsdom'
import * as challengeTime from '../utils/challenge-time.js'

const appDir = dirname(dirname(fileURLToPath(import.meta.url)))
const CUSTOM_ELEMENTS = ['view', 'text', 'image', 'picker', 'scroll-view', 'uni-icons']

// 动态桩：行为由每个用例通过 globalThis.__QUICK_MATCH_FLOW__ 注入。
const stubSources = {
  '@dcloudio/uni-app': `
const register = (name) => (callback) => {
  globalThis.__QUICK_MATCH_FLOW__.hooks[name].push(callback)
}
export const onLoad = register('onLoad')
export const onShow = register('onShow')
export const onHide = register('onHide')
export const onUnload = register('onUnload')
`,
  '@/api/challenge.js': `
const call = (name) => (...args) => {
  const handler = globalThis.__QUICK_MATCH_FLOW__.api[name]
  return handler ? handler(...args) : Promise.resolve({ success: true })
}
export const getPendingChallenges = call('getPendingChallenges')
export const getChallengeSummary = call('getChallengeSummary')
export const getChallengeHistory = call('getChallengeHistory')
export const getChallengeDetail = call('getChallengeDetail')
export const acceptChallenge = call('acceptChallenge')
export const rejectChallenge = call('rejectChallenge')
export const cancelChallenge = call('cancelChallenge')
export const abandonChallenge = call('abandonChallenge')
export const enterChallenge = call('enterChallenge')
export const leaveChallenge = call('leaveChallenge')
export const sendChallenge = call('sendChallenge')
`,
  '@/api/opponent.js': `
const call = (name) => (...args) => {
  const handler = globalThis.__QUICK_MATCH_FLOW__.api[name]
  return handler ? handler(...args) : Promise.resolve({ success: true, list: [] })
}
export const getOpponentCandidates = call('getOpponentCandidates')
`,
  '@/store/user.js': `
export const useUserStore = () => globalThis.__QUICK_MATCH_FLOW__.user
`,
  '@/store/activity.js': `
export const useActivityStore = () => globalThis.__QUICK_MATCH_FLOW__.activity
`,
  '@/utils/game-types.js': `
export const GAME_TYPE_OPTIONS = [{ value: 3, label: '中式八球' }]
export const GAME_TYPE_LABEL_MAP = { 3: '中式八球' }
`,
  '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
  '@/components/memberAvatar.vue': `
export default { name: 'memberAvatar', props: ['avatar', 'userId', 'vipLevel', 'rankLevel', 'size'], render: () => null }
`,
  '@/components/opponentPickerSheet.vue': `
export default { name: 'opponentPickerSheet', props: ['visible', 'isDarkMode', 'selectedId'], emits: ['close', 'select', 'add-friend'], render: () => null }
`,
  '@/utils/user-profile.js': `
export const resolveAvatarUrl = () => ''
`,
  '@/utils/challenge-view.js': `
export const formatChallengeSchedule = () => ''
export const formatChallengeExpiry = () => ''
export const isChallengeExpired = () => false
`
}

// 纯逻辑工具直接复用真实实现，避免在测试里复写业务规则。
const realModules = ['@/utils/async-page-state.js', '@/utils/content-check.js', '@/utils/request-errors.js', '@/utils/challenge-time.js', '@/utils/vitality-chase.js', '@/utils/format.js']

const wechatLogin = ({ success }) => success({ code: 'login-code' })

const defer = () => {
  let resolve
  const promise = new Promise((resolvePromise) => { resolve = resolvePromise })
  return { promise, resolve }
}

function installDOMGlobals(window) {
  const keys = ['window', 'document', 'navigator', 'Node', 'Element', 'HTMLElement', 'HTMLInputElement', 'HTMLButtonElement', 'SVGElement', 'Event', 'Document', 'DocumentFragment', 'ShadowRoot', 'CustomEvent']
  const previous = new Map()
  for (const key of keys) {
    previous.set(key, Object.getOwnPropertyDescriptor(globalThis, key))
    Object.defineProperty(globalThis, key, { configurable: true, writable: true, value: window[key] })
  }
  return previous
}

function restoreDOMGlobals(previous) {
  for (const [key, descriptor] of previous) {
    if (descriptor) {
      Object.defineProperty(globalThis, key, descriptor)
    } else {
      delete globalThis[key]
    }
  }
}

// Vue 的 runtime-dom 在模块加载时抓取 document，因此必须先装好 jsdom 再引入 vue；
// 整个文件共用一个 DOM，避免后续用例挂载到已关闭的文档。
const flowDom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://localhost/' })
const previousGlobals = installDOMGlobals(flowDom.window)
const vueRuntimePromise = import('vue')
const testUtilsPromise = import('@vue/test-utils')

after(() => {
  restoreDOMGlobals(previousGlobals)
  flowDom.window.close()
})

async function compilePage(file, tempDir) {
  const source = await readFile(join(appDir, file), 'utf8')
  const { descriptor, errors } = parse(source, { filename: file })
  assert.deepEqual(errors, [])
  const compiled = compileScript(descriptor, {
    id: `quick-match-flow-${file.replace(/\W+/g, '-')}`,
    inlineTemplate: true,
    templateOptions: {
      compilerOptions: {
        isCustomElement: (tag) => CUSTOM_ELEMENTS.includes(tag)
      }
    }
  })
  let moduleSource = compiled.content
  for (const [specifier, content] of Object.entries(stubSources)) {
    if (!moduleSource.includes(`'${specifier}'`) && !moduleSource.includes(`"${specifier}"`)) continue
    const stubName = `stub-${specifier.replace(/\W+/g, '_')}.mjs`
    await writeFile(join(tempDir, stubName), content)
    moduleSource = moduleSource
      .replaceAll(`from '${specifier}'`, `from './${stubName}'`)
      .replaceAll(`from "${specifier}"`, `from "./${stubName}"`)
  }
  for (const specifier of realModules) {
    if (!moduleSource.includes(`'${specifier}'`) && !moduleSource.includes(`"${specifier}"`)) continue
    const relative = `../${specifier.replace('@/', '')}`
    moduleSource = moduleSource
      .replaceAll(`from '${specifier}'`, `from '${relative}'`)
      .replaceAll(`from "${specifier}"`, `from "${relative}"`)
  }
  const fileName = `page-${file.replace(/\W+/g, '-')}.mjs`
  await writeFile(join(tempDir, fileName), moduleSource)
  return pathToFileURL(join(tempDir, fileName)).href
}

async function mountPage({ file, user, api = {}, props = {}, activityDirty = () => {}, globals = {} }) {
  const tempDir = await mkdtemp(join(appDir, '.quick-match-flow-'))
  const hooks = { onLoad: [], onShow: [], onHide: [], onUnload: [] }
  const reactiveUser = (await vueRuntimePromise).reactive(user)
  Object.assign(globalThis, globals)
  globalThis.__QUICK_MATCH_FLOW__ = { hooks, user: reactiveUser, api, activity: { markDirty: activityDirty } }
  try {
    const moduleUrl = await compilePage(file, tempDir)
    const [{ mount, flushPromises }, componentModule] = await Promise.all([
      testUtilsPromise,
      import(`${moduleUrl}?v=${Date.now()}`)
    ])
    const wrapper = mount(componentModule.default, { props, global: { stubs: { 'uni-icons': true } } })
    return {
      wrapper,
      user: reactiveUser,
      flushPromises,
      runHooks: (name, ...args) => hooks[name].forEach((hook) => hook(...args)),
      cleanup: async () => {
        wrapper.unmount()
        delete globalThis.__QUICK_MATCH_FLOW__
        for (const key of Object.keys(globals)) delete globalThis[key]
        await rm(tempDir, { recursive: true, force: true })
      }
    }
  } catch (error) {
    delete globalThis.__QUICK_MATCH_FLOW__
    for (const key of Object.keys(globals)) delete globalThis[key]
    await rm(tempDir, { recursive: true, force: true })
    throw error
  }
}

test('发起页被替换的时间读取不得初始化默认时段', async () => {
  let reads = 0
  let posted
  const first = defer()
  const second = defer()
  const page = await mountPage({
    file: 'subPages/match/challengeCompose.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getChallengeSummary: () => (++reads === 1 ? first.promise : second.promise),
      sendChallenge: async (payload) => {
        posted = payload
        return { success: false }
      }
    },
    globals: { uni: { showToast: () => {} } }
  })
  try {
    page.runHooks('onLoad', { opponent_id: 2 })
    page.runHooks('onShow')
    page.runHooks('onHide')
    page.runHooks('onShow')
    const baseDay = new Date(2026, 8, 24)
    const offsetStr = (d) => {
      const m = -d.getTimezoneOffset()
      if (m === 0) return 'Z'
      const sign = m >= 0 ? '+' : '-'
      const a = Math.abs(m)
      return `${sign}${String(Math.floor(a / 60)).padStart(2, '0')}:${String(a % 60).padStart(2, '0')}`
    }
    const off = offsetStr(baseDay)
    first.resolve({ success: true, server_time: `2026-09-24T15:19:50${off}` })
    await page.flushPromises()
    second.resolve({ success: true, server_time: `2026-09-24T15:20:00${off}` })
    await page.flushPromises()

    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()

    assert.ok(posted, '两次时间读取结束后表单必须可以发送')
    const postedStart = new Date(posted.scheduled_start_at)
    assert.equal(postedStart.getFullYear(), 2026)
    assert.equal(postedStart.getMonth(), 8)
    assert.equal(postedStart.getDate(), 24)
    assert.equal(postedStart.getHours(), 16)
  } finally {
    await page.cleanup()
  }
})

test('旧历史响应不得消费新写入的失效标记', async () => {
  let status = 0
  let reads = 0
  const stale = defer()
  const item = { id: 12, from_user_id: 1, to_user_id: 2, status: 0, game_type: 3 }
  const page = await mountPage({
    file: 'subPages/social/challenges.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getPendingChallenges: async () => ({ success: true, list: status === 0 ? [item] : [] }),
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      getChallengeHistory: () => (++reads === 1 ? stale.promise : Promise.resolve({ success: true, list: [{ ...item, status }] })),
      cancelChallenge: async () => {
        status = 4
        return { success: true }
      }
    },
    globals: {
      getCurrentPages: () => [{ options: { tab: 'sent' } }],
      uni: { showToast: () => {}, showModal: (options) => options.success({ confirm: true }) }
    }
  })
  try {
    await page.flushPromises()
    await page.wrapper.findAll('.tab-item')[2].trigger('tap')
    await page.flushPromises()
    assert.equal(reads, 1)

    await page.wrapper.findAll('.tab-item')[1].trigger('tap')
    await page.wrapper.find('.ghost-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(status, 4)

    stale.resolve({ success: true, list: [item] })
    await page.flushPromises()

    await page.wrapper.findAll('.tab-item')[2].trigger('tap')
    await page.flushPromises()
    assert.match(page.wrapper.text(), /已取消/)
    assert.equal(reads, 2, '写入后的历史读取不得复用旧响应')
  } finally {
    await page.cleanup()
  }
})

test('回前台恢复必须让历史缓存回源', async () => {
  let status = 0
  let reads = 0
  const item = { id: 12, from_user_id: 1, to_user_id: 2, status: 0, game_type: 3 }
  const page = await mountPage({
    file: 'subPages/social/challenges.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getPendingChallenges: async () => ({ success: true, list: status === 0 ? [item] : [] }),
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      getChallengeHistory: async () => {
        reads += 1
        return { success: true, list: [{ ...item, status }] }
      }
    },
    globals: {
      getCurrentPages: () => [{ options: { tab: 'history' } }],
      uni: { showToast: () => {} }
    }
  })
  try {
    await page.flushPromises()
    assert.equal(reads, 1)

    await page.wrapper.findAll('.tab-item')[1].trigger('tap')
    status = 4
    page.runHooks('onShow')
    await page.flushPromises()

    await page.wrapper.findAll('.tab-item')[2].trigger('tap')
    await page.flushPromises()
    assert.match(page.wrapper.text(), /已取消/, '前台恢复后历史必须回源，不得永久复用旧缓存')
    assert.equal(reads, 2)
  } finally {
    await page.cleanup()
  }
})

test('列表页写响应在离开页面后不得导航', async () => {
  const late = defer()
  const routes = []
  const page = await mountPage({
    file: 'subPages/social/challenges.vue',
    user: { userId: 2, authGeneration: 1 },
    api: {
      getPendingChallenges: async () => ({ success: true, list: [{ id: 12, from_user_id: 1, to_user_id: 2, status: 0, game_type: 3 }] }),
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      getChallengeHistory: async () => ({ success: true, list: [] }),
      acceptChallenge: () => late.promise
    },
    globals: {
      getCurrentPages: () => [{ options: { tab: 'received' } }],
      uni: { showToast: () => {}, navigateTo: ({ url }) => routes.push(url) }
    }
  })
  try {
    await page.flushPromises()
    await page.wrapper.find('.accept-btn').trigger('tap')
    page.runHooks('onHide')
    page.runHooks('onUnload')

    late.resolve({ success: true, challenge_id: 12 })
    await page.flushPromises()
    assert.deepEqual(routes, [], '离开页面后的旧接受响应不得导航')
  } finally {
    await page.cleanup()
  }
})

test('发起页待处理弹窗确认必须校验原始身份', async () => {
  const modals = []
  const routes = []
  const page = await mountPage({
    file: 'subPages/match/challengeCompose.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      sendChallenge: async () => ({ success: false, pending_challenge_id: 77, message: '旧账号待回应邀请' })
    },
    globals: {
      uni: { showToast: () => {}, showModal: (options) => modals.push(options), navigateTo: ({ url }) => routes.push(url) }
    }
  })
  try {
    page.runHooks('onLoad', { opponent_id: 2 })
    page.runHooks('onShow')
    await page.flushPromises()
    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(modals.length, 1)

    page.runHooks('onHide')
    // 切号后同一页面恢复：旧弹窗确认不得导航旧账号的邀请。
    page.user.userId = 3
    page.user.authGeneration = 2
    page.runHooks('onShow')
    await page.flushPromises()
    modals[0].success({ confirm: true })
    await page.flushPromises()
    assert.deepEqual(routes, [], '切号后的旧弹窗确认不得导航')
  } finally {
    await page.cleanup()
  }
})


test('首次历史读取途中恢复前台，旧批次结束后去重补读', async () => {
  let status = 0
  let reads = 0
  const stale = defer()
  const item = { id: 12, from_user_id: 1, to_user_id: 2, status: 0, game_type: 3 }
  const page = await mountPage({
    file: 'subPages/social/challenges.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getPendingChallenges: async () => ({ success: true, list: status === 0 ? [item] : [] }),
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      getChallengeHistory: () => (++reads === 1 ? stale.promise : Promise.resolve({ success: true, list: [{ ...item, status }] })),
      cancelChallenge: async () => {
        status = 4
        return { success: true }
      }
    },
    globals: {
      getCurrentPages: () => [{ options: { tab: 'history' } }],
      uni: { showToast: () => {} }
    }
  })
  try {
    await page.flushPromises()
    assert.equal(reads, 1)
    assert.ok(page.wrapper.find('.loading-state').exists())

    // 读取挂起期间离开又恢复：对方已取消邀请。
    page.runHooks('onHide')
    status = 4
    page.runHooks('onShow')
    await page.flushPromises()

    stale.resolve({ success: true, list: [item] })
    await page.flushPromises()

    assert.match(page.wrapper.text(), /已取消/, '旧批次返回后必须消费恢复期间的新失效，不能停在待回应缓存')
    assert.equal(reads, 2, '恢复所需的补读不能被旧 loading 吞掉，也不得无限自我重试')
  } finally {
    await page.cleanup()
  }
})

test('发起页持续停留跨午夜，按原实际起止时刻提交且不额外预读时间', async () => {
  const { toLocalRFC3339 } = await import('../utils/format.js')
  const beforeMidnight = toLocalRFC3339(new Date(2026, 8, 24, 23, 59, 50))
  const afterMidnight = toLocalRFC3339(new Date(2026, 8, 25, 0, 1, 0))
  const wantStart = toLocalRFC3339(new Date(2026, 8, 25, 20, 0, 0))
  const wantEnd = toLocalRFC3339(new Date(2026, 8, 25, 22, 0, 0))
  let serverNow = beforeMidnight
  let timeReads = 0
  const posted = []
  const page = await mountPage({
    file: 'subPages/match/challengeCompose.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getChallengeSummary: async () => {
        timeReads += 1
        return { success: true, server_time: serverNow }
      },
      sendChallenge: async (payload) => {
        posted.push({ ...payload })
        const offset = challengeTime.dayOffsetOfDateTime(serverNow, payload.scheduled_start_at)
        return { success: offset >= 0 && offset <= 3, challenge_id: 79 }
      }
    },
    globals: {
      uni: { showToast: () => {}, switchTab: () => {} }
    }
  })
  try {
    page.runHooks('onLoad', { opponent_id: 2, scheduled_start_at: wantStart, scheduled_end_at: wantEnd })
    page.runHooks('onShow')
    await page.flushPromises()

    // 页面保持打开跨过午夜：原已选起止时刻保持不变，不滚到另一天。
    serverNow = afterMidnight
    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()

    assert.equal(posted.length, 1)
    assert.equal(posted[0].scheduled_start_at, wantStart)
    assert.equal(posted[0].scheduled_end_at, wantEnd)
    assert.equal('day_offset' in posted[0], false, '不再提交相对日')
    assert.equal(timeReads, 1, '提交不得额外读取时间基准')
  } finally {
    // 等待成功路径的 600ms 延迟导航触发完毕，避免清理 uni 后产生未捕获异常。
    await new Promise((resolve) => setTimeout(resolve, 650))
    await page.cleanup()
  }
})


test('发起页只提交球种与比赛类型，不携带赛制或公开范围', async () => {
  const { toLocalRFC3339 } = await import('../utils/format.js')
  const writes = []
  const page = await mountPage({
    file: 'subPages/match/challengeCompose.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getChallengeSummary: async () => ({ success: true, server_time: toLocalRFC3339(new Date(2026, 8, 24, 12, 0, 0)) }),
      sendChallenge: async (payload) => {
        writes.push({ ...payload })
        return { success: false, message: '仅检查请求体' }
      }
    },
    globals: {
      uni: { showToast: () => {} }
    }
  })
  try {
    page.runHooks('onLoad', { opponent_id: 2, game_type: 3, match_mode: 'practice' })
    page.runHooks('onShow')
    await page.flushPromises()
    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()

    assert.equal(writes.length, 1)
    assert.deepEqual(Object.keys(writes[0]).sort(), ['game_type', 'match_mode', 'message', 'scheduled_end_at', 'scheduled_start_at', 'to_user_id'])
    assert.equal(writes[0].match_mode, 'practice')
  } finally {
    await page.cleanup()
  }
})


test('发起页提交链路：重复点击只发一次，切号/卸载后的旧响应不得标脏或导航', async () => {
  const user = { userId: 1, authGeneration: 1 }
  const writes = []
  const toasts = []
  const routes = []
  let dirtyMarks = 0
  let pendingSend
  const page = await mountPage({
    file: 'subPages/match/challengeCompose.vue',
    user,
    api: {
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      sendChallenge: (payload) => {
        writes.push({ ...payload })
        return new Promise((resolve) => { pendingSend = resolve })
      }
    },
    activityDirty: () => { dirtyMarks += 1 },
    globals: {
      uni: { login: wechatLogin, showToast: (options) => toasts.push(options), switchTab: ({ url }) => routes.push(url) }
    }
  })
  try {
    page.runHooks('onLoad', { opponent_id: 2, message: 'A账号附言' })
    page.runHooks('onShow')
    await page.flushPromises()

    // 第一击发出写请求并挂起。
    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.find('.submit-btn').attributes('disabled'), '', '写请求进行中必须禁用按钮')
    assert.equal(writes.length, 1)

    // 重复点击：不得再发 POST。
    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(writes.length, 1, '重复点击不得绕过提交锁')

    // 卸载页面并切号后，旧写响应返回：不得提示、标脏或导航。
    page.runHooks('onUnload')
    page.user.userId = 3
    page.user.authGeneration = 2
    pendingSend({ success: true, challenge_id: 77 })
    await page.flushPromises()
    await new Promise((resolve) => setTimeout(resolve, 650))
    assert.equal(dirtyMarks, 0, '旧响应不得标脏新账号的活动状态')
    assert.deepEqual(routes, [], '旧响应不得导航')
    assert.deepEqual(toasts, [], '旧响应不得提示')
  } finally {
    await page.cleanup()
  }
})

test('发起页发送失败保留输入，提交锁释放后可重试', async () => {
  const user = { userId: 1, authGeneration: 1 }
  let sends = 0
  const writes = []
  const page = await mountPage({
    file: 'subPages/match/challengeCompose.vue',
    user,
    api: {
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      sendChallenge: (payload) => {
        writes.push({ ...payload })
        sends += 1
        return sends === 1 ? Promise.reject(new Error('network failed')) : Promise.resolve({ success: true, challenge_id: 78 })
      }
    },
    globals: {
      uni: { login: wechatLogin, showToast: () => {}, switchTab: () => {} }
    }
  })
  try {
    page.runHooks('onLoad', { opponent_id: 2, message: '老地方见' })
    page.runHooks('onShow')
    await page.flushPromises()

    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(writes.length, 1)
    assert.notEqual(page.wrapper.find('.submit-btn').attributes('disabled'), '', '发送失败后提交锁必须释放')

    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(writes.length, 2, '重试应恰好再发送一次')
    assert.deepEqual(writes[1], writes[0], '重试必须沿用原输入')
  } finally {
    await new Promise((resolve) => setTimeout(resolve, 650))
    await page.cleanup()
  }
})

test('发起页附言必须带微信凭证提交，取不到凭证时不发送', async () => {
  const writes = []
  const toasts = []
  let loginWorks = false
  const page = await mountPage({
    file: 'subPages/match/challengeCompose.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      sendChallenge: async (payload) => {
        writes.push(payload)
        return { success: false, message: '仅检查请求体' }
      }
    },
    globals: {
      uni: {
        login: ({ success, fail }) => (loginWorks ? success({ code: 'login-code' }) : fail({ errMsg: 'login:fail' })),
        showToast: (options) => toasts.push(options.title)
      }
    }
  })
  try {
    page.runHooks('onLoad', { opponent_id: 2, message: '老地方见' })
    page.runHooks('onShow')
    await page.flushPromises()

    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()
    assert.deepEqual(writes, [])
    assert.deepEqual(toasts, ['微信校验失败，请重试'])

    loginWorks = true
    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(writes.length, 1)
    assert.equal(writes[0].message, '老地方见')
    assert.equal(writes[0].wechat_login_code, 'login-code')
  } finally {
    await page.cleanup()
  }
})

test('发起页通过底部抽屉页内选人，不跳转内页且保留已填表单与附言', async () => {
  const navigated = []
  let posted
  const page = await mountPage({
    file: 'subPages/match/challengeCompose.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      sendChallenge: async (payload) => {
        posted = payload
        return { success: false }
      }
    },
    globals: {
      uni: {
        login: wechatLogin,
        showToast: () => {},
        navigateTo: (options) => navigated.push(options.url)
      }
    }
  })
  try {
    page.runHooks('onLoad', { match_mode: 'practice', message: '带自己的杆' })
    page.runHooks('onShow')
    await page.flushPromises()

    await page.wrapper.find('.opponent-card.empty').trigger('tap')
    assert.deepEqual(navigated, [], '点击选择球友不得再跳转内页')
    const sheet = page.wrapper.findComponent({ name: 'opponentPickerSheet' })
    assert.equal(sheet.props('visible'), true)
    assert.equal(sheet.props('selectedId'), 0)

    sheet.vm.$emit('select', { id: 9, nickname: '小张', avatar: 'z.png' })
    await page.flushPromises()
    assert.equal(sheet.props('visible'), false)
    assert.equal(page.wrapper.find('.opponent-name').text(), '小张')

    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(posted.to_user_id, 9)
    assert.equal(posted.match_mode, 'practice')
    assert.equal(posted.message, '带自己的杆')

    await page.wrapper.find('.opponent-change').trigger('tap')
    assert.equal(sheet.props('visible'), true)
    assert.equal(sheet.props('selectedId'), 9)
    page.runHooks('onHide')
    await page.flushPromises()
    assert.equal(sheet.props('visible'), false, '页面隐藏时应关闭抽屉')

    await page.wrapper.find('.opponent-change').trigger('tap')
    sheet.vm.$emit('add-friend')
    await page.flushPromises()
    assert.equal(sheet.props('visible'), false)
    assert.deepEqual(navigated, ['/subPages/social/addFriend'])
  } finally {
    await page.cleanup()
  }
})

test('球友选择抽屉支持失败重试、空态去添加好友、同账号缓存与切号隔离', async () => {
  const pending = []
  let calls = 0
  const page = await mountPage({
    file: 'components/opponentPickerSheet.vue',
    user: { userId: 1, authGeneration: 1 },
    props: { visible: false },
    api: {
      getOpponentCandidates: (params) => {
        assert.deepEqual(params, { limit: 30 })
        calls += 1
        const d = defer()
        pending.push(d)
        return d.promise
      }
    }
  })
  try {
    assert.equal(calls, 0)
    await page.wrapper.setProps({ visible: true })
    await page.flushPromises()
    assert.equal(calls, 1)

    // 首次失败展示重试按钮，不误判为空态。
    pending[0].resolve({ success: false, message: '网络异常' })
    await page.flushPromises()
    assert.match(page.wrapper.text(), /加载球友失败/)
    assert.equal(page.wrapper.find('.sheet-action-btn').text(), '重试')

    // 点击重试成功后展示并可选中。
    await page.wrapper.find('.sheet-action-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(calls, 2)
    pending[1].resolve({ success: true, list: [{ user_id: 20, name: '好友A', avatar: 'a.png', source: 'friend' }] })
    await page.flushPromises()
    await page.wrapper.find('.opponent-item').trigger('tap')
    assert.deepEqual(page.wrapper.emitted('select'), [[{ id: 20, nickname: '好友A', avatar: 'a.png' }]])

    // 同账号关闭再打开复用缓存。
    await page.wrapper.setProps({ visible: false })
    await page.wrapper.setProps({ visible: true })
    await page.flushPromises()
    assert.equal(calls, 2)

    // 切号后立即清空旧列表，且迟到的旧账号响应不得回写。
    page.user.userId = 2
    page.user.authGeneration = 2
    await page.flushPromises()
    assert.equal(calls, 3)
    page.user.authGeneration = 3
    await page.flushPromises()
    assert.equal(calls, 4)

    pending[3].resolve({ success: true, list: [] })
    await page.flushPromises()
    pending[2].resolve({ success: true, list: [{ user_id: 99, name: '旧账号好友', source: 'friend' }] })
    await page.flushPromises()
    assert.doesNotMatch(page.wrapper.text(), /旧账号好友/)
    assert.match(page.wrapper.text(), /暂无可邀请的球友/)
    assert.equal(page.wrapper.find('.sheet-action-btn').text(), '去添加好友')

    // 点击去添加好友后失效缓存，再次打开重新拉取。
    await page.wrapper.find('.sheet-action-btn').trigger('tap')
    assert.equal(page.wrapper.emitted('add-friend')?.length, 1)
    await page.wrapper.setProps({ visible: false })
    await page.wrapper.setProps({ visible: true })
    await page.flushPromises()
    assert.equal(calls, 5)

    // 加载中关闭抽屉，旧响应作废，再次打开重新请求。
    await page.wrapper.setProps({ visible: false })
    pending[4].resolve({ success: true, list: [{ user_id: 88, name: '已作废好友', source: 'friend' }] })
    await page.flushPromises()
    await page.wrapper.setProps({ visible: true })
    await page.flushPromises()
    assert.equal(calls, 6)
  } finally {
    await page.cleanup()
  }
})

test('发起页未选球友禁用提交、练习赛提示含开局说明、待回应弹窗 confirmText 不超 4 字', async () => {
  const modals = []
  const page = await mountPage({
    file: 'subPages/match/challengeCompose.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      sendChallenge: async () => ({ success: false, pending_challenge_id: 77, message: '已有待回应邀请' })
    },
    globals: {
      uni: { showToast: () => {}, showModal: (options) => modals.push(options) }
    }
  })
  try {
    page.runHooks('onLoad', { match_mode: 'practice' })
    page.runHooks('onShow')
    await page.flushPromises()

    assert.equal(page.wrapper.find('.submit-btn').attributes('disabled'), '')
    assert.match(page.wrapper.text(), /双方进入后即可开局/)
    assert.doesNotMatch(page.wrapper.text(), /约好后双方各点一次进入，直接开局/)

    const sheet = page.wrapper.findComponent({ name: 'opponentPickerSheet' })
    sheet.vm.$emit('select', { id: 9, nickname: '小张', avatar: 'z.png' })
    await page.flushPromises()
    assert.notEqual(page.wrapper.find('.submit-btn').attributes('disabled'), '')

    await page.wrapper.find('.submit-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(modals.length, 1)
    assert.ok(modals[0].confirmText.length <= 4, `confirmText 超 4 字: ${modals[0].confirmText}`)
  } finally {
    await page.cleanup()
  }
})

test('约球列表支持进行中分栏、99+ 角标、放弃约球与按钮防连点', async () => {
  const modals = []
  const toasts = []
  let abandonCalled = 0
  let pendingReject
  const waitingOpponent = { id: 21, from_user_id: 1, to_user_id: 2, to_nickname: '小李', status: 1, waiting_user_id: 2, game_type: 3 }
  const receivedList = Array.from({ length: 100 }, (_, i) => ({
    id: 100 + i,
    from_user_id: 10 + i,
    from_nickname: `球友${i}`,
    to_user_id: 1,
    status: 0,
    game_type: 3
  }))
  const page = await mountPage({
    file: 'subPages/social/challenges.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getPendingChallenges: async () => ({ success: true, list: [waitingOpponent, ...receivedList] }),
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      getChallengeHistory: async () => ({ success: true, list: [] }),
      abandonChallenge: async ({ challenge_id }) => {
        abandonCalled += 1
        assert.equal(challenge_id, 21)
        return { success: true }
      },
      rejectChallenge: () => new Promise((resolve) => { pendingReject = resolve })
    },
    globals: {
      getCurrentPages: () => [{ options: { tab: 'received' } }],
      uni: {
        showToast: (opts) => toasts.push(opts),
        showModal: (opts) => modals.push(opts),
        navigateTo: () => {}
      }
    }
  })
  try {
    await page.flushPromises()
    assert.equal(page.wrapper.findAll('.tab-item')[1].text(), '进行中')
    assert.equal(page.wrapper.find('.tab-badge').text(), '99+')
    assert.ok(page.wrapper.find('.page-tip').exists())

    // 连点拒绝只发一次且按钮进入禁用态。
    const firstRejectBtn = page.wrapper.findAll('.ghost-btn')[0]
    await firstRejectBtn.trigger('tap')
    await page.flushPromises()
    assert.equal(firstRejectBtn.attributes('disabled'), '')
    await firstRejectBtn.trigger('tap')
    pendingReject({ success: true })
    await page.flushPromises()

    // 切到进行中：对方等待中展示「放弃约球」并调用 abandonChallenge。
    await page.wrapper.findAll('.tab-item')[1].trigger('tap')
    await page.flushPromises()
    const abandonBtn = page.wrapper.find('.ghost-btn')
    assert.equal(abandonBtn.text(), '放弃约球')
    await abandonBtn.trigger('tap')
    assert.equal(modals.length, 1)
    assert.equal(modals[0].confirmText, '确认放弃')
    assert.equal(modals[0].confirmColor, '#DC2626')
    assert.match(modals[0].content, /对方将退出等待，约球结束。不会产生比赛和战绩。/)
    modals[0].success({ confirm: true })
    await page.flushPromises()
    assert.equal(abandonCalled, 1)

    // 约球记录分栏隐藏顶部提示。
    await page.wrapper.findAll('.tab-item')[2].trigger('tap')
    await page.flushPromises()
    assert.equal(page.wrapper.find('.page-tip').exists(), false)
  } finally {
    await page.cleanup()
  }
})

test('约球列表关闭己方邀请重试失败走活力弹窗，type_conflict 确认按钮不超 4 字', async () => {
  const modals = []
  let attempt = 0
  const item = { id: 12, from_user_id: 2, to_user_id: 1, status: 0, game_type: 3 }
  const page = await mountPage({
    file: 'subPages/social/challenges.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getPendingChallenges: async () => ({ success: true, list: [item] }),
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' }),
      acceptChallenge: async () => {
        attempt += 1
        if (attempt === 1) return { success: false, need_confirm_close_own: true, pending_challenge_id: 99 }
        return { success: false, block_reason: 'self_vitality_empty', message: '排位活力不足' }
      }
    },
    globals: {
      getCurrentPages: () => [{ options: { tab: 'received' } }],
      uni: {
        showToast: () => {},
        showModal: (opts) => modals.push(opts),
        navigateTo: () => {}
      }
    }
  })
  try {
    await page.flushPromises()
    await page.wrapper.find('.accept-btn').trigger('tap')
    await page.flushPromises()
    assert.equal(modals.length, 1)
    modals[0].success({ confirm: true })
    await page.flushPromises()
    assert.equal(modals.length, 2, '重试失败触发活力不足拦截弹窗')
    assert.ok(modals[1].confirmText.length <= 4)
  } finally {
    await page.cleanup()
  }
})

test('等待页展示双方昵称并在非进行中隐藏入场状态', async () => {
  const page = await mountPage({
    file: 'subPages/match/challengeWaiting.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getChallengeDetail: async () => ({
        success: true,
        challenge: {
          id: 7,
          status: 5,
          from_user_id: 1,
          from_nickname: '张三',
          to_user_id: 2,
          to_nickname: '',
          game_type: 3,
          match_mode: 'ranked'
        }
      }),
      getChallengeSummary: async () => ({ success: true, server_time: '2026-09-24 12:00:00' })
    },
    globals: {
      uni: { showToast: () => {} }
    }
  })
  try {
    page.runHooks('onLoad', { challenge_id: 7 })
    page.runHooks('onShow')
    await page.flushPromises()

    const names = page.wrapper.findAll('.player-name').map((n) => n.text())
    assert.deepEqual(names, ['我', '球友'])
    assert.equal(page.wrapper.findAll('.player-state').length, 0)
    assert.match(page.wrapper.text(), /本次约球已放弃/)
  } finally {
    page.runHooks('onHide')
    await page.cleanup()
  }
})

test('发起约球页按 vitality_gate_enabled 显示或隐藏排位扣活力提示', async () => {
  let gateEnabled = true
  const page = await mountPage({
    file: 'subPages/match/challengeCompose.vue',
    user: { userId: 1, authGeneration: 1 },
    api: {
      getChallengeSummary: async () => ({
        success: true,
        server_time: '2026-09-24 12:00:00',
        vitality_gate_enabled: gateEnabled
      })
    }
  })
  try {
    page.runHooks('onLoad', {})
    page.runHooks('onShow')
    await page.flushPromises()
    assert.match(page.wrapper.text(), /负场扣 1 点活力（定级赛前 10 场不扣）/)

    gateEnabled = false
    page.runHooks('onShow')
    await page.flushPromises()
    assert.doesNotMatch(page.wrapper.text(), /负场扣 1 点活力/)
  } finally {
    page.runHooks('onHide')
    await page.cleanup()
  }
})
