import test from 'node:test'
import assert from 'node:assert/strict'

import {
  STORAGE_KEY,
  __resetWstAvatarCacheForTests,
  buildAppVersionKey,
  initWstAvatarCache,
  prefetchWstAvatars,
  resolveWstAvatarUrl,
  scheduleWstAvatarPrefetch,
  wstAvatarFileName
} from '../utils/wst-avatar-cache.js'

const hash = (ch) => ch.repeat(64)
const urlFor = (ch, ext = 'png') => `https://cdn.zhuifen.cn/wst/players/${hash(ch)}.${ext}`

const createMemoryStorage = (initial = {}) => {
  const store = new Map(Object.entries(initial))
  return {
    getStorageSync: (key) => store.get(key),
    setStorageSync: (key, value) => store.set(key, structuredClone(value)),
    dump: (key) => store.get(key)
  }
}

const createFakeFs = (initialFiles = []) => {
  const files = new Set(initialFiles)
  const unlinked = []
  const saved = []
  return {
    files,
    unlinked,
    saved,
    mkdir: ({ success }) => success?.(),
    readdir: ({ success }) => success?.({ files: Array.from(files) }),
    unlink: ({ filePath, success }) => {
      const name = filePath.split('/').pop()
      files.delete(name)
      unlinked.push(name)
      success?.()
    },
    saveFile: ({ tempFilePath, filePath, success }) => {
      const name = filePath.split('/').pop()
      files.add(name)
      saved.push({ tempFilePath, filePath })
      success?.({ savedFilePath: filePath })
    }
  }
}

test('wstAvatarFileName validates https sha256 player paths strictly', () => {
  assert.equal(wstAvatarFileName(urlFor('a', 'png')), `${hash('a')}.png`)
  assert.equal(wstAvatarFileName(urlFor('b', 'JPEG')), `${hash('b')}.JPEG`)
  assert.equal(wstAvatarFileName(`http://cdn.zhuifen.cn/wst/players/${hash('a')}.png`), null)
  assert.equal(wstAvatarFileName(`${urlFor('a')}?imageView2/1`), null)
  assert.equal(wstAvatarFileName(`${urlFor('a')}#hash`), null)
  assert.equal(wstAvatarFileName('https://cdn.zhuifen.cn/wst/players/trump.png'), null)
  assert.equal(wstAvatarFileName(`https://cdn.zhuifen.cn/wst/tournaments/${hash('a')}.png`), null)
  assert.equal(wstAvatarFileName(`https://user@cdn.zhuifen.cn/wst/players/${hash('a')}.png`), null)
  assert.equal(wstAvatarFileName(null), null)
})

test('buildAppVersionKey combines miniProgram version and app version info', () => {
  assert.equal(
    buildAppVersionKey({
      getAccountInfoSync: () => ({ miniProgram: { version: '2.1.0' } }),
      getAppBaseInfo: () => ({ appVersion: '1.0.22', appVersionCode: '22' })
    }),
    'mp:2.1.0|app:1.0.22(22)'
  )
  assert.equal(
    buildAppVersionKey({
      getAccountInfoSync: () => { throw new Error('unsupported') },
      getSystemInfoSync: () => ({ appVersion: '1.0.22', appVersionCode: '22' })
    }),
    'app:1.0.22(22)'
  )
  assert.equal(buildAppVersionKey({}), 'unknown')
})

test('version gate skips when done for same version and reruns on version bump', async () => {
  __resetWstAvatarCacheForTests()
  const storage = createMemoryStorage()
  const fs = createFakeFs()
  const downloaded = []
  const uniApi = {
    ...storage,
    downloadFile: ({ url, filePath, success }) => {
      downloaded.push(url)
      fs.files.add(filePath.split('/').pop())
      success?.({ statusCode: 200, filePath })
    }
  }

  const first = await prefetchWstAvatars({
    uniApi,
    fs,
    userDataPath: '/data',
    versionKey: 'app:1.0.0(1)',
    fetchUrls: async () => ({ urls: [urlFor('a'), urlFor('b')] })
  })
  assert.deepEqual(first, { skipped: false, attempted: 2, failed: 0, done: true })
  assert.equal(downloaded.length, 2)

  // 同版本且 done：跳过，不请求列表也不下载。
  let fetched = false
  const second = await prefetchWstAvatars({
    uniApi,
    fs,
    userDataPath: '/data',
    versionKey: 'app:1.0.0(1)',
    fetchUrls: async () => {
      fetched = true
      return { urls: [urlFor('a'), urlFor('b'), urlFor('c')] }
    }
  })
  assert.equal(fetched, false)
  assert.deepEqual(second, { skipped: true, attempted: 0, failed: 0, done: true })

  // 新版本：重新拉取，跳过已存在的 a/b，仅下载 c，删除已不在列表中的旧文件 b。
  const third = await prefetchWstAvatars({
    uniApi,
    fs,
    userDataPath: '/data',
    versionKey: 'app:1.1.0(2)',
    fetchUrls: async () => ({ urls: [urlFor('a'), urlFor('c')] })
  })
  assert.deepEqual(third, { skipped: false, attempted: 1, failed: 0, done: true })
  assert.deepEqual(downloaded, [urlFor('a'), urlFor('b'), urlFor('c')])
  assert.deepEqual(fs.unlinked, [`${hash('b')}.png`])
})

test('failure rate above 10% keeps done=false and caps attempts at 3', async () => {
  __resetWstAvatarCacheForTests()
  const storage = createMemoryStorage()
  const fs = createFakeFs()
  const uniApi = {
    ...storage,
    downloadFile: ({ filePath, statusCode = 500, success }) => {
      fs.files.add(filePath.split('/').pop())
      success?.({ statusCode, filePath })
    }
  }

  for (let attempt = 1; attempt <= 3; attempt += 1) {
    const res = await prefetchWstAvatars({
      uniApi,
      fs,
      userDataPath: '/data',
      versionKey: 'mp:1.0.0',
      fetchUrls: async () => ({ urls: [urlFor('a'), urlFor('b')] })
    })
    assert.equal(res.done, false)
    assert.equal(res.failed, 2)
    assert.equal(storage.dump(STORAGE_KEY).attempts, attempt)
    // 非 200 时清理残留文件
    assert.equal(fs.files.size, 0)
  }

  const blocked = await prefetchWstAvatars({
    uniApi,
    fs,
    userDataPath: '/data',
    versionKey: 'mp:1.0.0',
    fetchUrls: async () => { throw new Error('should not fetch') }
  })
  assert.deepEqual(blocked, { skipped: true, attempted: 0, failed: 0, done: false })
})

test('saveFile fallback runs when downloadFile returns tempFilePath without filePath', async () => {
  __resetWstAvatarCacheForTests()
  const storage = createMemoryStorage()
  const fs = createFakeFs()
  const uniApi = {
    ...storage,
    downloadFile: ({ success }) => {
      success?.({ statusCode: 200, tempFilePath: '/tmp/downloaded.png' })
    }
  }

  const res = await prefetchWstAvatars({
    uniApi,
    fs,
    userDataPath: '/data',
    versionKey: 'mp:1.0.0',
    fetchUrls: async () => ({ urls: [urlFor('d')] })
  })
  assert.deepEqual(res, { skipped: false, attempted: 1, failed: 0, done: true })
  assert.equal(fs.saved.length, 1)
  assert.equal(fs.saved[0].filePath, `/data/wst-avatars/${hash('d')}.png`)
  assert.equal(resolveWstAvatarUrl(urlFor('d')), `/data/wst-avatars/${hash('d')}.png`)
  assert.equal(resolveWstAvatarUrl(urlFor('e')), urlFor('e'))
})

test('initWstAvatarCache restores resolver from storage', () => {
  __resetWstAvatarCacheForTests()
  const name = `${hash('f')}.png`
  const storage = createMemoryStorage({
    [STORAGE_KEY]: { versionKey: 'mp:1.0.0', done: true, attempts: 1, files: [name] }
  })
  initWstAvatarCache({ uniApi: storage, userDataPath: '/user/' })
  assert.equal(resolveWstAvatarUrl(urlFor('f')), `/user/wst-avatars/${name}`)
  assert.equal(resolveWstAvatarUrl(urlFor('g')), urlFor('g'))
})

test('prefetchWstAvatars enforces concurrency limit of 3', async () => {
  __resetWstAvatarCacheForTests()
  const storage = createMemoryStorage()
  const fs = createFakeFs()
  let active = 0
  let maxActive = 0
  const uniApi = {
    ...storage,
    downloadFile: ({ filePath, success }) => {
      active += 1
      maxActive = Math.max(maxActive, active)
      setTimeout(() => {
        active -= 1
        fs.files.add(filePath.split('/').pop())
        success?.({ statusCode: 200, filePath })
      }, 15)
    }
  }

  const urls = ['0', '1', '2', '3', '4', '5', '6', '7'].map((ch) => urlFor(ch))
  const res = await prefetchWstAvatars({
    uniApi,
    fs,
    userDataPath: '/data',
    versionKey: 'mp:1.0.0',
    fetchUrls: async () => ({ urls }),
    concurrency: 3
  })
  assert.deepEqual(res, { skipped: false, attempted: 8, failed: 0, done: true })
  assert.equal(maxActive, 3)
})

test('scheduleWstAvatarPrefetch no-ops without USER_DATA_PATH, skips offline, and runs on cellular', async () => {
  __resetWstAvatarCacheForTests()
  let called = false
  assert.equal(
    scheduleWstAvatarPrefetch({
      uniApi: { getFileSystemManager: () => createFakeFs() },
      fetchUrls: async () => { called = true; return { urls: [] } }
    }),
    false
  )
  assert.equal(called, false)

  // 离线跳过
  __resetWstAvatarCacheForTests()
  let offlineDownloadCalled = false
  const offlineScheduled = scheduleWstAvatarPrefetch({
    uniApi: {
      ...createMemoryStorage(),
      env: { USER_DATA_PATH: '/data' },
      getFileSystemManager: () => createFakeFs(),
      getNetworkType: ({ success }) => success?.({ networkType: 'none' }),
      downloadFile: () => { offlineDownloadCalled = true }
    },
    fetchUrls: async () => { called = true; return { urls: [urlFor('a')] } },
    delayMs: 5
  })
  assert.equal(offlineScheduled, true)
  await new Promise((resolve) => setTimeout(resolve, 30))
  assert.equal(called, false)
  assert.equal(offlineDownloadCalled, false)

  // 蜂窝流量（4g）正常执行预取
  __resetWstAvatarCacheForTests()
  const storage = createMemoryStorage()
  const fs = createFakeFs()
  let cellularFetchCalled = false
  let cellularDownloadCalled = false
  const cellularScheduled = scheduleWstAvatarPrefetch({
    uniApi: {
      ...storage,
      env: { USER_DATA_PATH: '/data' },
      getFileSystemManager: () => fs,
      getNetworkType: ({ success }) => success?.({ networkType: '4g' }),
      downloadFile: ({ filePath, success }) => {
        cellularDownloadCalled = true
        fs.files.add(filePath.split('/').pop())
        success?.({ statusCode: 200, filePath })
      }
    },
    fetchUrls: async () => {
      cellularFetchCalled = true
      return { urls: [urlFor('a')] }
    },
    delayMs: 5
  })
  assert.equal(cellularScheduled, true)
  await new Promise((resolve) => setTimeout(resolve, 30))
  assert.equal(cellularFetchCalled, true)
  assert.equal(cellularDownloadCalled, true)
})

test('fallback placeholder avatar is accepted, refreshed on new version, and resolved locally', async () => {
  __resetWstAvatarCacheForTests()
  const fallbackUrl = 'https://cdn.zhuifen.cn/static/images/wst-fallback/wst-player-placeholder.png'
  assert.equal(wstAvatarFileName(fallbackUrl), 'wst-player-placeholder.png')
  assert.equal(wstAvatarFileName(`${fallbackUrl}?v=1`), null)
  assert.equal(wstAvatarFileName('http://cdn.zhuifen.cn/static/images/wst-fallback/wst-player-placeholder.png'), null)

  const storage = createMemoryStorage()
  const fs = createFakeFs()
  let downloads = 0
  const uniApi = {
    ...storage,
    downloadFile: ({ filePath, success }) => {
      downloads += 1
      fs.files.add(filePath.split('/').pop())
      success?.({ statusCode: 200, filePath })
    }
  }

  const r1 = await prefetchWstAvatars({
    uniApi,
    fs,
    userDataPath: '/data',
    versionKey: 'app:1.0.22(122)',
    fetchUrls: async () => ({ urls: [fallbackUrl] })
  })
  assert.deepEqual(r1, { skipped: false, attempted: 1, failed: 0, done: true })
  assert.equal(resolveWstAvatarUrl(fallbackUrl), '/data/wst-avatars/wst-player-placeholder.png')

  // 新版本运行时，非内容寻址的默认头像即使已存在也必须重新下载。
  const r2 = await prefetchWstAvatars({
    uniApi,
    fs,
    userDataPath: '/data',
    versionKey: 'app:1.0.23(123)',
    fetchUrls: async () => ({ urls: [fallbackUrl] })
  })
  assert.deepEqual(r2, { skipped: false, attempted: 1, failed: 0, done: true })
  assert.equal(downloads, 2)
})
