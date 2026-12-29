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
export const onUnload = () => {}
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
`
}

test('welcome page asks for agreement as soon as it first opens, and agreeing stays on the page', async () => {
  const page = await mountWelcomePage()
  try {
    assert.ok(page.has('.sheet-stub'))
    await page.click('.stub-agree')
    assert.equal(page.has('.sheet-stub'), false)
    assert.deepEqual(page.context.routes, [])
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

async function mountWelcomePage() {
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
  const context = { shown: [], routes: [] }
  globalThis.__WELCOME_MOUNT__ = context
  globalThis.getCurrentPages = () => [{ route: 'pages/welcome/index' }]
  globalThis.uni = {
    getSystemInfoSync: () => ({ statusBarHeight: 24 }),
    getStorageSync: (key) => storage.get(key) ?? '',
    setStorageSync: (key, value) => storage.set(key, value),
    removeStorageSync: (key) => storage.delete(key),
    reLaunch: ({ url }) => context.routes.push(url),
    navigateTo: ({ url }) => context.routes.push(url)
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
  moduleSource = moduleSource.replaceAll("'@/utils/entry-funnel.js'", "'../utils/entry-funnel.js'")
  await writeFile(join(tempDir, 'WelcomePage.mjs'), moduleSource)

  const [{ mount }, { nextTick }] = await Promise.all([import('@vue/test-utils'), import('vue')])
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
