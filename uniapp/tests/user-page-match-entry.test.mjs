import test, { after } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { dirname, join } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

import { compileScript, parse } from '@vue/compiler-sfc'
import { JSDOM } from 'jsdom'

const appDir = dirname(dirname(fileURLToPath(import.meta.url)))
const PAGE_FILE = 'pages/user/index.vue'
const CUSTOM_ELEMENTS = ['view', 'text', 'image', 'canvas', 'uni-icons']

// 动态桩：行为由每个用例通过 globalThis.__USER_MATCH_ENTRY__ 注入。
const stubSources = {
  '@dcloudio/uni-app': `
export const onShow = () => {}
export const onPullDownRefresh = () => {}
export const onShareAppMessage = () => {}
`,
  '@/store/user.js': `
export const useUserStore = () => globalThis.__USER_MATCH_ENTRY__.user
`,
  '@/store/activity.js': `
export const useActivityStore = () => globalThis.__USER_MATCH_ENTRY__.activity
`,
  '@/store/userOverview.js': `
export const useUserOverviewStore = () => ({})
`,
  '@/store/rank.js': `
export const useRankStore = () => ({ loaded: false, ownerUserId: 0, rankInfoMap: {}, loading: false })
`,
  '@/store/notification.js': `
export const useNotificationStore = () => ({ unreadCount: 0 })
`,
  '@/store/friendRequest.js': `
export const useFriendRequestStore = () => ({ pendingCount: 0 })
`,
  '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
  '@/utils/user-profile.js': `
export const resolveAvatarUrl = () => ''
`,
  '@/api/notification.js': `
export const markAsRead = async () => ({ success: true })
`,
  '@/api/match.js': `
const call = (name) => (...args) => globalThis.__USER_MATCH_ENTRY__.api[name](...args)
export const getMatchQRCode = call('getMatchQRCode')
`,
  '@/utils/use-main-tab-bar.js': `
export const useMainTabBar = (tabKey) => globalThis.__USER_MATCH_ENTRY__.tabBars.push(tabKey)
export const setMainTabBarVisible = (visible) => globalThis.__USER_MATCH_ENTRY__.tabBarVisibility.push(visible)
`,
  '@/utils/local-qrcode.js': `
export const renderLocalQRCode = (options) => {
  globalThis.__USER_MATCH_ENTRY__.renderedQRCodes.push(options)
}
export const waitForQRCodeCanvasReady = async (nextTickFn) => {
  if (typeof nextTickFn === 'function') await nextTickFn()
}
`
}

// 纯逻辑工具直接复用真实实现。
const realModules = [
  '@/utils/share-card.js',
  '@/utils/entry-link.js',
  '@/utils/match-qr-lock.js',
  '@/utils/ongoing-match-guard.js',
  '@/utils/user-homepage.js',
  '@/utils/game-types.js',
  '@/utils/honor-wall.js',
  '@/utils/game-type-preference.js',
  '@/utils/favorite-venue-reward.js',
  '@/utils/member-center.js'
]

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

// Vue 的 runtime-dom 在模块加载时抓取 document，因此必须先装好 jsdom 再引入 vue。
const pageDom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://localhost/' })
const previousGlobals = installDOMGlobals(pageDom.window)
const vueRuntimePromise = import('vue')
const testUtilsPromise = import('@vue/test-utils')

after(() => {
  restoreDOMGlobals(previousGlobals)
  pageDom.window.close()
})

async function compilePage(tempDir) {
  const source = await readFile(join(appDir, PAGE_FILE), 'utf8')
  const { descriptor, errors } = parse(source, { filename: PAGE_FILE })
  assert.deepEqual(errors, [])
  const compiled = compileScript(descriptor, {
    id: 'user-page-match-entry',
    inlineTemplate: true,
    templateOptions: {
      compilerOptions: {
        isCustomElement: (tag) => CUSTOM_ELEMENTS.includes(tag)
      }
    }
  })
  let moduleSource = compiled.content
  for (const [specifier, content] of Object.entries(stubSources)) {
    if (!moduleSource.includes(`'${specifier}'`)) continue
    const stubName = `stub-${specifier.replace(/\W+/g, '_')}.mjs`
    await writeFile(join(tempDir, stubName), content)
    moduleSource = moduleSource.replaceAll(`from '${specifier}'`, `from './${stubName}'`)
  }
  for (const specifier of realModules) {
    moduleSource = moduleSource.replaceAll(`from '${specifier}'`, `from '../${specifier.replace('@/', '')}'`)
  }
  assert.doesNotMatch(moduleSource, /from '@\//, '页面的 @/ 依赖都必须有桩或真实实现')
  const fileName = 'page-user-index.mjs'
  await writeFile(join(tempDir, fileName), moduleSource)
  return pathToFileURL(join(tempDir, fileName)).href
}

function createUniStub({ actionSheetIndex = 0 } = {}) {
  const calls = []
  const storage = new Map()
  const listeners = new Map()
  const record = (name) => (options) => { calls.push({ name, options }) }
  return {
    calls,
    callsOf: (name) => calls.filter((item) => item.name === name),
    emit: (event, payload) => {
      for (const fn of [...(listeners.get(event) || [])]) fn(payload)
    },
    uni: {
      $on: (event, fn) => {
        if (!listeners.has(event)) listeners.set(event, new Set())
        listeners.get(event).add(fn)
      },
      $off: (event, fn) => {
        listeners.get(event)?.delete(fn)
      },
      $emit: (event, payload) => {
        for (const fn of [...(listeners.get(event) || [])]) fn(payload)
      },
      getStorageSync: (key) => storage.get(key) ?? '',
      setStorageSync: (key, value) => { storage.set(key, value) },
      removeStorageSync: (key) => { storage.delete(key) },
      showActionSheet: (options) => {
        calls.push({ name: 'showActionSheet', options })
        options.success?.({ tapIndex: actionSheetIndex })
      },
      showLoading: record('showLoading'),
      hideLoading: record('hideLoading'),
      showToast: record('showToast'),
      showModal: record('showModal'),
      setClipboardData: (options) => {
        calls.push({ name: 'setClipboardData', options })
        options.success?.()
      },
      navigateTo: record('navigateTo'),
      switchTab: record('switchTab'),
      hideTabBar: record('hideTabBar'),
      showTabBar: record('showTabBar')
    }
  }
}

async function mountPage({ api = {}, uniStub = createUniStub(), activity: initialActivity = {} } = {}) {
  const tempDir = await mkdtemp(join(appDir, '.user-match-entry-'))
  const { reactive } = await vueRuntimePromise
  const user = reactive({
    isLoggedIn: true,
    userId: 7,
    authGeneration: 1,
    userInfo: { id: 7, nickname: '测试球友', avatar: '' }
  })
  const activity = reactive({ latestSeasonRollover: null, currentMatch: null, ...initialActivity })
  const renderedQRCodes = []
  const tabBars = []
  const tabBarVisibility = []
  globalThis.uni = uniStub.uni
  globalThis.__USER_MATCH_ENTRY__ = { user, api, activity, renderedQRCodes, tabBars, tabBarVisibility }
  const cleanupGlobals = () => {
    delete globalThis.__USER_MATCH_ENTRY__
    delete globalThis.uni
  }
  try {
    const moduleUrl = await compilePage(tempDir)
    const [{ mount, flushPromises }, componentModule] = await Promise.all([
      testUtilsPromise,
      import(`${moduleUrl}?v=${Date.now()}`)
    ])
    const wrapper = mount(componentModule.default, { global: { stubs: { 'uni-icons': true } } })
    return {
      wrapper,
      user,
      activity,
      renderedQRCodes,
      tabBars,
      tabBarVisibility,
      flushPromises,
      cleanup: async () => {
        wrapper.unmount()
        cleanupGlobals()
        await rm(tempDir, { recursive: true, force: true })
      }
    }
  } catch (error) {
    cleanupGlobals()
    await rm(tempDir, { recursive: true, force: true })
    throw error
  }
}

test('出示二维码时隐藏 TabBar 并本地渲染，关闭后迟到的二维码不再渲染', async () => {
  const uniStub = createUniStub()
  const lateQRCode = defer()
  let reads = 0
  const page = await mountPage({
    uniStub,
    api: {
      getMatchQRCode: () => {
        reads += 1
        return reads === 1
          ? Promise.resolve({ success: true, qrcode_data: 'my.invite' })
          : lateQRCode.promise
      }
    }
  })
  try {
    const qrButton = page.wrapper.find('[aria-label="出示我的二维码"]')
    await qrButton.trigger('click')
    await page.flushPromises()

    assert.deepEqual(page.tabBars, ['user'], '页面接入主导航')
    assert.equal(page.wrapper.find('.qr-mask').exists(), true)
    assert.deepEqual(page.tabBarVisibility, [false], '打开二维码弹层时隐藏 TabBar')
    assert.deepEqual(
      page.renderedQRCodes.map(({ canvasId, content }) => ({ canvasId, content })),
      [{ canvasId: 'user-match-invite-qrcode', content: 'my.invite' }]
    )

    await page.wrapper.find('.qr-close').trigger('click')
    assert.equal(page.wrapper.find('.qr-mask').exists(), false)
    assert.deepEqual(page.tabBarVisibility, [false, true], '关闭后恢复 TabBar')

    await qrButton.trigger('click')
    await page.wrapper.find('.qr-close').trigger('click')
    lateQRCode.resolve({ success: true, qrcode_data: 'late.invite' })
    await page.flushPromises()

    assert.equal(page.renderedQRCodes.length, 1, '弹窗关闭后迟到的二维码不得渲染')
    assert.equal(page.wrapper.find('.qr-mask').exists(), false)
  } finally {
    await page.cleanup()
  }
})

test('出示二维码弹窗展示 12 位匹配码并支持一键复制', async () => {
  const uniStub = createUniStub()
  const page = await mountPage({
    uniStub,
    api: {
      getMatchQRCode: async () => ({ success: true, qrcode_data: 'https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9k' })
    }
  })
  try {
    await page.wrapper.find('[aria-label="出示我的二维码"]').trigger('click')
    await page.flushPromises()

    assert.equal(page.wrapper.find('.qr-code-value').text(), 'Ab3dEf6hIj9k')
    await page.wrapper.find('.qr-copy-btn').trigger('click')
    assert.deepEqual(uniStub.callsOf('setClipboardData').map((item) => item.options.data), ['Ab3dEf6hIj9k'])
  } finally {
    await page.cleanup()
  }
})

test('出示二维码等待匹配时收到 match-start 自动关闭弹窗并进入对局页', async () => {
  const uniStub = createUniStub()
  const page = await mountPage({
    uniStub,
    api: {
      getMatchQRCode: async () => ({ success: true, qrcode_data: 'https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9k' })
    }
  })
  try {
    await page.wrapper.find('[aria-label="出示我的二维码"]').trigger('click')
    await page.flushPromises()
    assert.equal(page.wrapper.find('.qr-mask').exists(), true)

    uniStub.emit('match-start', { match_id: 99, game_type: 4, opponent_name: '测试对手', opponent_avatar: '' })
    await page.flushPromises()

    assert.equal(page.wrapper.find('.qr-mask').exists(), false, '收到开赛事件后应自动关闭二维码弹窗')
    assert.deepEqual(page.tabBarVisibility, [false, true], '关闭二维码弹窗后应恢复 TabBar')
    assert.deepEqual(
      uniStub.callsOf('navigateTo').map((item) => item.options.url),
      ['/subPages/match/playing?match_id=99&game_type=4&opponent_name=%E6%B5%8B%E8%AF%95%E5%AF%B9%E6%89%8B&opponent_avatar=']
    )
  } finally {
    await page.cleanup()
  }
})

test('断线漏掉开局推送时，重连补读到新对局也会自动进入，打开前就有的对局不会误进', async () => {
  const uniStub = createUniStub()
  const existing = { id: 88, game_type: 3, opponent_name: '旧对手', opponent_avatar: '' }
  const page = await mountPage({
    uniStub,
    activity: { currentMatch: existing },
    api: {
      getMatchQRCode: async () => ({ success: true, qrcode_data: 'https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9k' })
    }
  })
  try {
    await page.wrapper.find('[aria-label="出示我的二维码"]').trigger('click')
    await page.flushPromises()

    page.activity.currentMatch = { ...existing }
    await page.flushPromises()
    assert.equal(page.wrapper.find('.qr-mask').exists(), true)
    assert.deepEqual(uniStub.callsOf('navigateTo'), [])

    page.activity.currentMatch = { id: 99, game_type: 4, opponent_name: '测试对手', opponent_avatar: '' }
    await page.flushPromises()
    assert.equal(page.wrapper.find('.qr-mask').exists(), false)
    assert.deepEqual(
      uniStub.callsOf('navigateTo').map((item) => item.options.url),
      ['/subPages/match/playing?match_id=99&game_type=4&opponent_name=%E6%B5%8B%E8%AF%95%E5%AF%B9%E6%89%8B&opponent_avatar=']
    )

    // 重连后迟到的推送不能再进入一次。
    uniStub.emit('match-start', { match_id: 99, game_type: 4, opponent_name: '测试对手' })
    await page.flushPromises()
    assert.equal(uniStub.callsOf('navigateTo').length, 1)
  } finally {
    await page.cleanup()
  }
})

test('匹配码被扫后收起二维码，对方离开后自动换新码', async () => {
  const uniStub = createUniStub()
  let reads = 0
  const page = await mountPage({
    uniStub,
    api: {
      getMatchQRCode: async () => {
        reads += 1
        return { success: true, qrcode_data: `https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9${reads}`, invite_id: `invite-${reads}` }
      }
    }
  })
  try {
    await page.wrapper.find('[aria-label="出示我的二维码"]').trigger('click')
    await page.flushPromises()

    uniStub.emit('match-invite-state', { invite_id: 'other', state: 'locked', expires_in_seconds: 60 })
    await page.flushPromises()
    assert.equal(page.wrapper.find('.qr-image').exists(), true, '旧码的推送不影响当前二维码')

    uniStub.emit('match-invite-state', { invite_id: 'invite-1', state: 'locked', expires_in_seconds: 60 })
    await page.flushPromises()
    assert.match(page.wrapper.find('.qr-body').text(), /已被扫描，等待对方选择/)
    assert.equal(page.wrapper.find('.qr-image').exists(), false)
    assert.equal(page.wrapper.find('.qr-code-bar').exists(), false, '匹配码也不能再被抄走')

    uniStub.emit('match-invite-state', { invite_id: 'invite-1', state: 'released', expires_in_seconds: 0 })
    await page.flushPromises()
    assert.equal(reads, 2)
    assert.equal(page.wrapper.find('.qr-image').exists(), true)
    assert.equal(page.wrapper.find('.qr-code-value').text(), 'Ab3dEf6hIj92')
  } finally {
    await page.cleanup()
  }
})
