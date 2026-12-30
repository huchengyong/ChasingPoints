import test, { after } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { dirname, join } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { compileScript, parse } from '@vue/compiler-sfc'
import { JSDOM } from 'jsdom'
import { readPagesJson } from './helpers/pages-json.mjs'

const appDir = dirname(dirname(fileURLToPath(import.meta.url)))
const PAGE_FILE = 'subPages/venue/index.vue'
const CUSTOM_ELEMENTS = ['view', 'text', 'image', 'scroll-view', 'button', 'uni-icons']

const venueListSource = readFileSync(
  new URL('../subPages/venue/index.vue', import.meta.url),
  'utf8'
)

const pagesJson = readPagesJson()

function installDOMGlobals(window) {
  const keys = ['window', 'document', 'navigator', 'Node', 'Element', 'HTMLElement', 'HTMLButtonElement', 'SVGElement', 'Event', 'Document', 'DocumentFragment', 'ShadowRoot', 'CustomEvent']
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

const pageDom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://localhost/' })
const previousGlobals = installDOMGlobals(pageDom.window)
const vueRuntimePromise = import('vue')
const testUtilsPromise = import('@vue/test-utils')

after(() => {
  restoreDOMGlobals(previousGlobals)
  pageDom.window.close()
})

const stubSources = {
  '@dcloudio/uni-app': `
export const onShareAppMessage = () => {}
`,
  '@/api/venue.js': `
export const getVenueList = (...args) => globalThis.__VENUE_LIST_TEST__.getVenueList(...args)
export const getNearbyVenues = (...args) => globalThis.__VENUE_LIST_TEST__.getNearbyVenues(...args)
`,
  '@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
  '@/utils/permission-helper.js': `
export const getCurrentLocation = (...args) => globalThis.__VENUE_LIST_TEST__.getCurrentLocation(...args)
export const isLocationAuthorized = (authSetting) => authSetting?.['scope.userLocation'] === true
export const wouldPromptForLocationOnLoad = async () => false
`
}

const realModules = [
  '@/utils/venue-detail.js',
  '@/utils/share-card.js',
  '@/utils/async-page-state.js',
  '@/utils/request-errors.js'
]

async function compileVenueListPage(tempDir) {
  const source = await readFile(join(appDir, PAGE_FILE), 'utf8')
  const { descriptor, errors } = parse(source, { filename: PAGE_FILE })
  assert.deepEqual(errors, [])
  const compiled = compileScript(descriptor, {
    id: 'venue-list-page',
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
  const fileName = 'page-venue-index.mjs'
  await writeFile(join(tempDir, fileName), moduleSource)
  return pathToFileURL(join(tempDir, fileName)).href
}

test('venue list page removes emoji and debug location text', () => {
  assert.doesNotMatch(venueListSource, /🎱/)
  assert.doesNotMatch(venueListSource, /已获取位置/)
})

test('venue list page implements UGC empty state C and location setting guidance', () => {
  assert.match(venueListSource, /10 公里内暂无球馆/)
  assert.doesNotMatch(venueListSource, /成为第一个添加附近球馆的人/)
  assert.match(venueListSource, /查看全部球馆/)
  assert.match(venueListSource, /去开启/)
  assert.match(venueListSource, /openSetting/)
})

test('venue list page styles are WXSS-safe without universal selectors or media queries', () => {
  const styleStart = venueListSource.indexOf('<style')
  assert.notEqual(styleStart, -1)
  const styleSource = venueListSource.slice(styleStart)
  assert.doesNotMatch(styleSource, /(^|[\s,{>+~])\*(?![\w/])/m)
  assert.doesNotMatch(styleSource, /prefers-color-scheme/)
})

test('pages.json sets venue index navigationBarTitleText to 球馆', () => {
  const venueSubPkg = pagesJson.subPackages?.find((pkg) => pkg.root === 'subPages/venue')
  const indexPage = venueSubPkg?.pages?.find((page) => page.path === 'index')
  assert.equal(indexPage?.style?.navigationBarTitleText, '球馆')
})

test('venue list page keeps fixed 当前位置 title when located and sets refresh aria-label', async () => {
  assert.match(venueListSource, /class="refresh-hit"[^>]*aria-label="重新定位"/)
  assert.doesNotMatch(venueListSource, /区附近|\$\{district\}附近/)

  const tempDir = await mkdtemp(join(appDir, '.venue-list-page-'))
  globalThis.uni = {
    showToast: () => {},
    navigateTo: () => {},
    navigateBack: () => {}
  }
  globalThis.__VENUE_LIST_TEST__ = {
    getCurrentLocation: async () => ({
      success: true,
      location: { latitude: 22.54, longitude: 113.91 }
    }),
    getNearbyVenues: async () => ({
      success: true,
      list: [
        {
          id: 1,
          name: '星轨台球俱乐部',
          address: '科苑路 8 号',
          district: '南山区',
          distance: 860
        }
      ]
    }),
    getVenueList: async () => ({ success: true, list: [], total: 0 })
  }

  let wrapper = null
  try {
    await vueRuntimePromise
    const moduleUrl = await compileVenueListPage(tempDir)
    const [{ mount, flushPromises }, componentModule] = await Promise.all([
      testUtilsPromise,
      import(`${moduleUrl}?v=${Date.now()}`)
    ])
    wrapper = mount(componentModule.default, {
      global: {
        stubs: {
          'uni-icons': true,
          'scroll-view': { template: '<div><slot /></div>' }
        }
      }
    })
    await flushPromises()

    assert.equal(wrapper.find('.location-title').text(), '当前位置')
    assert.equal(wrapper.find('.refresh-hit').attributes('aria-label'), '重新定位')
  } finally {
    wrapper?.unmount()
    delete globalThis.__VENUE_LIST_TEST__
    delete globalThis.uni
    await rm(tempDir, { recursive: true, force: true })
  }
})

test('venue list page omits toast and simplifies copy on location failure or empty nearby', async () => {
  const tempDir = await mkdtemp(join(appDir, '.venue-list-empty-'))
  const toasts = []
  globalThis.uni = {
    showToast: (opts) => toasts.push(opts),
    navigateTo: () => {},
    navigateBack: () => {}
  }
  globalThis.__VENUE_LIST_TEST__ = {
    getCurrentLocation: async () => ({
      success: false,
      permission: { granted: false, reason: 'denied' }
    }),
    getNearbyVenues: async () => ({ success: true, list: [] }),
    getVenueList: async () => ({
      success: true,
      list: [{ id: 1, name: '星轨台球', address: '科苑路 8 号', checkin_count: 5 }],
      total: 1
    })
  }

  let wrapper = null
  try {
    await vueRuntimePromise
    const moduleUrl = await compileVenueListPage(tempDir)
    const [{ mount, flushPromises }, componentModule] = await Promise.all([
      testUtilsPromise,
      import(`${moduleUrl}?v=${Date.now()}`)
    ])
    wrapper = mount(componentModule.default, {
      global: {
        stubs: {
          'uni-icons': true,
          'scroll-view': { template: '<div><slot /></div>' }
        }
      }
    })
    await flushPromises()

    assert.equal(toasts.length, 0)
    assert.equal(wrapper.find('.location-detail').exists(), false)
    assert.equal(wrapper.find('.venue-checkins').text(), '5 人次签到')

    globalThis.__VENUE_LIST_TEST__.getCurrentLocation = async () => ({
      success: true,
      location: { latitude: 22.54, longitude: 113.91 }
    })
    await wrapper.find('.refresh-hit').trigger('tap')
    await flushPromises()

    assert.equal(wrapper.find('.empty-title').text(), '10 公里内暂无球馆')
    assert.equal(wrapper.find('.empty-detail').exists(), false)
  } finally {
    wrapper?.unmount()
    delete globalThis.__VENUE_LIST_TEST__
    delete globalThis.uni
    await rm(tempDir, { recursive: true, force: true })
  }
})
