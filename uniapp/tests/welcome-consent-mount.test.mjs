import test from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { dirname, join } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

import { compileScript, parse } from '@vue/compiler-sfc'
import { JSDOM } from 'jsdom'

const appDir = dirname(dirname(fileURLToPath(import.meta.url)))
const welcomePagePath = join(appDir, 'pages/welcome/index.vue')

const stubs = {
  '@dcloudio/uni-app': `
export const onShow = (callback) => globalThis.__WELCOME_MOUNT__.shown.push(callback)
export const onUnload = (callback) => globalThis.__WELCOME_MOUNT__.unloaded.push(callback)
`,
  '@/store/user.js': `
export const useUserStore = () => globalThis.__WELCOME_MOUNT__.userStore
`,
  '@/api/auth.js': `
export const loginByOauth = (...args) => globalThis.__WELCOME_MOUNT__.loginByOauth(...args)
`,
  '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
  '@/components/agreementConsentSheet.vue': `
import { h } from 'vue'
export default {
  props: ['show', 'showSummary'],
  emits: ['close', 'agree', 'open-user', 'open-privacy'],
  setup(props, { emit }) {
    return () => props.show ? h('view', { class: 'sheet-stub' }, [
      h('button', { class: 'stub-agree', onClick: () => emit('agree') }),
      h('button', { class: 'stub-decline', onClick: () => emit('close') })
    ]) : null
  }
}
`,
  '@/components/bindPhone.vue': `
import { h } from 'vue'
export default {
  props: ['show', 'closable', 'useSmsBinding', 'requireAgreement'],
  emits: ['close', 'success'],
  setup(props, { emit }) {
    return () => props.show ? h('view', { class: 'bind-phone-stub' }, [
      h('button', { class: 'stub-bind-close', onClick: () => emit('close') })
    ]) : null
  }
}
`
}

test('welcome page asks for agreement as soon as it first opens, and agreeing keeps login checkbox unchecked while allowing browse', async () => {
  const page = await mountWelcomePage()
  try {
    assert.ok(page.has('.sheet-stub'))
    await page.click('.stub-agree')
    assert.equal(page.has('.sheet-stub'), false)
    assert.equal(page.has('.checkbox.checked'), false)
    assert.deepEqual(page.context.routes, [])

    await page.click('.btn-tertiary')
    assert.equal(page.has('.sheet-stub'), false)
    assert.deepEqual(page.context.routes, ['/pages/index/index'])
  } finally {
    await page.cleanup()
  }
})

test('after accepting first-launch sheet, tapping login still requires explicit checkbox or prompt confirmation', async () => {
  const page = await mountWelcomePage()
  try {
    await page.click('.stub-agree')
    assert.equal(page.has('.checkbox.checked'), false)

    await page.click('.btn-secondary')
    assert.equal(page.has('.sheet-stub'), true)
    assert.equal(page.context.uniCalls.login, 0)

    await page.click('.stub-agree')
    await page.flush()
    assert.equal(page.context.uniCalls.login, 1)
    assert.deepEqual(page.context.routes, ['/pages/index/index'])
  } finally {
    await page.cleanup()
  }
})

test('declining does not prompt again on return, and browsing still requires agreement', async () => {
  const page = await mountWelcomePage()
  try {
    await page.click('.stub-decline')
    await page.show()
    assert.equal(page.has('.sheet-stub'), false)

    await page.click('.btn-tertiary')
    assert.ok(page.has('.sheet-stub'))
    assert.deepEqual(page.context.routes, [])

    await page.click('.stub-agree')
    assert.deepEqual(page.context.routes, ['/pages/index/index'])
  } finally {
    await page.cleanup()
  }
})

test('welcome page Huawei button signs in directly and enters home without visiting login page', async () => {
  const page = await mountWelcomePage()
  try {
    await page.click('.stub-agree')
    await page.click('.agreement-row')
    assert.equal(page.has('.checkbox.checked'), true)
    await page.click('.btn-secondary')
    await page.flush()

    assert.equal(page.context.uniCalls.login, 1)
    assert.equal(page.context.oauthPayloads.length, 1)
    assert.equal(page.context.oauthPayloads[0].provider, 'huawei')
    assert.equal(page.context.oauthPayloads[0].credential, 'huawei-auth-code')
    assert.equal(page.context.userStore.loginCalls.length, 1)
    assert.deepEqual(page.context.routes, ['/pages/index/index'])
    assert.equal(page.context.toasts.at(-1)?.title, '登录成功')
  } finally {
    await page.cleanup()
  }
})

test('welcome page opens bind-phone sheet when Huawei login needs phone binding and enters home on skip', async () => {
  const page = await mountWelcomePage({
    loginByOauth: async (payload) => {
      page.context.oauthPayloads.push(payload)
      return {
        success: true,
        access_token: 'access-token',
        refresh_token: 'refresh-token',
        need_bind_phone: true,
        user_info: { id: 1, nickname: '华为用户' }
      }
    }
  })
  try {
    await page.click('.stub-agree')
    await page.click('.agreement-row')
    await page.click('.btn-secondary')
    await page.flush()

    assert.equal(page.has('.bind-phone-stub'), true)
    assert.deepEqual(page.context.routes, [])

    await page.show()
    assert.deepEqual(page.context.routes, [])

    await page.click('.stub-bind-close')
    assert.equal(page.has('.bind-phone-stub'), false)
    assert.deepEqual(page.context.routes, ['/pages/index/index'])
    assert.equal(page.context.toasts.at(-1)?.title, '可稍后绑定手机号')
  } finally {
    await page.cleanup()
  }
})

test('welcome page asks for agreement before Huawei login when declined, then signs in directly upon agreeing', async () => {
  const page = await mountWelcomePage()
  try {
    await page.click('.stub-decline')
    await page.click('.btn-secondary')

    assert.equal(page.has('.sheet-stub'), true)
    assert.equal(page.context.uniCalls.login, 0)

    await page.click('.stub-agree')
    await page.flush()

    assert.equal(page.context.uniCalls.login, 1)
    assert.equal(page.context.userStore.loginCalls.length, 1)
    assert.deepEqual(page.context.routes, ['/pages/index/index'])
  } finally {
    await page.cleanup()
  }
})

test('welcome page maps raw HTTP Error 400 to readable Chinese message without navigating', async () => {
  const page = await mountWelcomePage({
    loginByOauth: async () => {
      throw new Error('HTTP Error: 400')
    }
  })
  try {
    await page.click('.stub-agree')
    await page.click('.agreement-row')
    await page.click('.btn-secondary')
    await page.flush()

    assert.equal(page.context.userStore.loginCalls.length, 0)
    assert.deepEqual(page.context.routes, [])
    assert.equal(page.context.toasts.at(-1)?.title, '华为登录失败，请稍后重试')
  } finally {
    await page.cleanup()
  }
})

async function mountWelcomePage(overrides = {}) {
  const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://localhost/' })
  const globalNames = ['window', 'document', 'navigator', 'Node', 'Element', 'HTMLElement', 'SVGElement']
  const previous = globalNames.map((name) => [name, Object.getOwnPropertyDescriptor(globalThis, name)])
  for (const name of globalNames) {
    Object.defineProperty(globalThis, name, {
      configurable: true,
      writable: true,
      value: name === 'window' ? dom.window : dom.window[name]
    })
  }

  const storage = new Map()
  const context = {
    shown: [],
    unloaded: [],
    routes: [],
    toasts: [],
    oauthPayloads: [],
    uniCalls: { login: 0, getUserInfo: 0 },
    userStore: {
      loginCalls: [],
      logoutCalls: 0,
      needBindPhone: false,
      login(payload) {
        this.loginCalls.push(payload)
        this.needBindPhone = Boolean(payload?.need_bind_phone)
      },
      logout() {
        this.logoutCalls += 1
      },
      setNeedBindPhone(value) {
        this.needBindPhone = Boolean(value)
      }
    },
    loginByOauth: async (payload) => {
      context.oauthPayloads.push(payload)
      return {
        success: true,
        access_token: 'access-token',
        refresh_token: 'refresh-token',
        need_bind_phone: false,
        user_info: { id: 1, nickname: '华为用户' }
      }
    },
    ...overrides
  }
  globalThis.__WELCOME_MOUNT__ = context
  globalThis.getCurrentPages = () => [{ route: 'pages/welcome/index' }]
  globalThis.uni = {
    getSystemInfoSync: () => ({ statusBarHeight: 24, uniPlatform: 'app-harmony' }),
    getStorageSync: (key) => storage.get(key) ?? '',
    setStorageSync: (key, value) => storage.set(key, value),
    removeStorageSync: (key) => storage.delete(key),
    reLaunch: ({ url }) => context.routes.push(url),
    navigateTo: ({ url }) => context.routes.push(url),
    showToast: (payload) => context.toasts.push(payload),
    login: ({ success }) => {
      context.uniCalls.login += 1
      success({ authResult: { authorizationCode: 'huawei-auth-code' } })
    },
    getUserInfo: ({ success }) => {
      context.uniCalls.getUserInfo += 1
      success({ userInfo: { nickName: '华为用户', avatarUrl: 'https://example.com/avatar.png' } })
    }
  }

  const tempDir = await mkdtemp(join(appDir, '.welcome-consent-mount-'))
  const source = await readFile(welcomePagePath, 'utf8')
  const { descriptor } = parse(source, { filename: welcomePagePath })
  let moduleSource = compileScript(descriptor, {
    id: 'welcome-consent-mount',
    inlineTemplate: true,
    templateOptions: {
      compilerOptions: { isCustomElement: (tag) => ['view', 'text', 'image', 'uni-icons'].includes(tag) }
    }
  }).content

  let index = 0
  for (const [specifier, content] of Object.entries(stubs)) {
    const name = `stub-${index++}.mjs`
    await writeFile(join(tempDir, name), content)
    moduleSource = moduleSource.replaceAll(`'${specifier}'`, `'./${name}'`)
  }
  moduleSource = moduleSource
    .replaceAll("'@/utils/entry-funnel.js'", "'../utils/entry-funnel.js'")
    .replaceAll("'@/utils/oauth-login.js'", "'../utils/oauth-login.js'")
  await writeFile(join(tempDir, 'WelcomePage.mjs'), moduleSource)

  const [{ mount, flushPromises }, { nextTick }] = await Promise.all([import('@vue/test-utils'), import('vue')])
  const component = await import(`${pathToFileURL(join(tempDir, 'WelcomePage.mjs')).href}?v=${Date.now()}`)
  const wrapper = mount(component.default, { attachTo: document.body, global: { stubs: { 'uni-icons': true } } })

  const show = async () => {
    context.shown[0]()
    await nextTick()
  }
  await show()

  return {
    context,
    show,
    flush: async () => {
      await flushPromises()
      await nextTick()
    },
    has: (selector) => Boolean(wrapper.element.parentElement.querySelector(selector)),
    click: async (selector) => {
      const element = wrapper.element.parentElement.querySelector(selector)
      assert.ok(element, `${selector} not found`)
      element.dispatchEvent(new dom.window.Event('click', { bubbles: true, cancelable: true }))
      await nextTick()
    },
    cleanup: async () => {
      wrapper.unmount()
      delete globalThis.__WELCOME_MOUNT__
      delete globalThis.uni
      delete globalThis.getCurrentPages
      for (const [name, descriptorBefore] of previous) {
        if (descriptorBefore) Object.defineProperty(globalThis, name, descriptorBefore)
        else delete globalThis[name]
      }
      await rm(tempDir, { recursive: true, force: true })
      dom.window.close()
    }
  }
}
