export const STORAGE_KEY = 'wst_avatar_cache_v1'
export const MAX_PREFETCH_ATTEMPTS = 3
export const MAX_FAILURE_RATIO = 0.1
export const WST_AVATAR_DIR_NAME = 'wst-avatars'

// 只允许 https 且路径严格匹配后端七牛内容寻址规则或默认占位头像（无 query / fragment / userinfo）。
export const WST_AVATAR_URL_PATTERN = /^https:\/\/[a-z0-9.-]+(?::\d+)?\/wst\/players\/([0-9a-f]{64}\.(?:png|jpe?g|webp|gif))$/i
export const WST_FALLBACK_AVATAR_URL_PATTERN = /^https:\/\/[a-z0-9.-]+(?::\d+)?\/static\/images\/wst-fallback\/(wst-player-placeholder\.png)$/i
const CONTENT_ADDRESSED_FILE_PATTERN = /^[0-9a-f]{64}\.(?:png|jpe?g|webp|gif)$/i

let cachedNames = new Set()
let rootDir = ''
let prefetchScheduled = false

export const wstAvatarFileName = (url) => {
  if (typeof url !== 'string') return null
  const match = url.match(WST_AVATAR_URL_PATTERN) || url.match(WST_FALLBACK_AVATAR_URL_PATTERN)
  return match ? match[1] : null
}

export const isContentAddressedAvatar = (fileName) => (
  typeof fileName === 'string' && CONTENT_ADDRESSED_FILE_PATTERN.test(fileName)
)

export const resolveUserDataPath = (uniApi) => {
  const fromUni = uniApi?.env?.USER_DATA_PATH
  if (typeof fromUni === 'string' && fromUni.trim()) {
    return fromUni.trim().replace(/\/+$/, '')
  }
  // #ifdef MP-WEIXIN
  if (typeof wx !== 'undefined' && typeof wx?.env?.USER_DATA_PATH === 'string' && wx.env.USER_DATA_PATH.trim()) {
    return wx.env.USER_DATA_PATH.trim().replace(/\/+$/, '')
  }
  // #endif
  return ''
}

export const buildAppVersionKey = (uniApi) => {
  const parts = []
  try {
    const mpVersion = uniApi?.getAccountInfoSync?.()?.miniProgram?.version
    if (typeof mpVersion === 'string' && mpVersion.trim()) {
      parts.push(`mp:${mpVersion.trim()}`)
    }
  } catch {
    // 部分平台或开发者工具不支持 getAccountInfoSync，忽略。
  }

  let appVersion = ''
  let appVersionCode = ''
  try {
    const baseInfo = uniApi?.getAppBaseInfo?.()
    if (baseInfo && typeof baseInfo === 'object') {
      if (baseInfo.appVersion != null && String(baseInfo.appVersion).trim()) {
        appVersion = String(baseInfo.appVersion).trim()
      }
      if (baseInfo.appVersionCode != null && String(baseInfo.appVersionCode).trim()) {
        appVersionCode = String(baseInfo.appVersionCode).trim()
      }
    }
  } catch {
    // 忽略平台差异。
  }

  if (!appVersion && !appVersionCode) {
    try {
      const sysInfo = uniApi?.getSystemInfoSync?.()
      if (sysInfo && typeof sysInfo === 'object') {
        if (sysInfo.appVersion != null && String(sysInfo.appVersion).trim()) {
          appVersion = String(sysInfo.appVersion).trim()
        }
        if (sysInfo.appVersionCode != null && String(sysInfo.appVersionCode).trim()) {
          appVersionCode = String(sysInfo.appVersionCode).trim()
        }
      }
    } catch {
      // 忽略平台差异。
    }
  }

  if (appVersion || appVersionCode) {
    parts.push(`app:${appVersion}${appVersionCode ? `(${appVersionCode})` : ''}`)
  }

  return parts.join('|') || 'unknown'
}

const readCacheState = (uniApi) => {
  try {
    const raw = uniApi?.getStorageSync?.(STORAGE_KEY)
    if (!raw || typeof raw !== 'object') return null
    return {
      versionKey: typeof raw.versionKey === 'string' ? raw.versionKey : '',
      done: Boolean(raw.done),
      attempts: Number.isFinite(Number(raw.attempts)) ? Math.max(0, Number(raw.attempts)) : 0,
      files: Array.isArray(raw.files) ? raw.files.filter((item) => typeof item === 'string' && item) : []
    }
  } catch {
    return null
  }
}

const writeCacheState = (uniApi, state) => {
  try {
    uniApi?.setStorageSync?.(STORAGE_KEY, state)
  } catch {
    // 写入失败不影响主流程。
  }
}

export const initWstAvatarCache = ({ uniApi, userDataPath } = {}) => {
  const base = typeof userDataPath === 'string' && userDataPath.trim()
    ? userDataPath.trim().replace(/\/+$/, '')
    : resolveUserDataPath(uniApi)
  rootDir = base ? `${base}/${WST_AVATAR_DIR_NAME}` : ''

  const state = readCacheState(uniApi)
  cachedNames = new Set(rootDir && state ? state.files : [])
}

export const resolveWstAvatarUrl = (url) => {
  if (!rootDir || typeof url !== 'string') return url
  const fileName = wstAvatarFileName(url)
  if (fileName && cachedNames.has(fileName)) {
    return `${rootDir}/${fileName}`
  }
  return url
}

export const shouldRunPrefetch = (state, versionKey) => {
  if (!state || state.versionKey !== versionKey) return true
  if (state.done) return false
  return state.attempts < MAX_PREFETCH_ATTEMPTS
}

export const isPrefetchDone = (attempted, failed) => {
  if (attempted <= 0) return true
  return failed / attempted <= MAX_FAILURE_RATIO
}

// 仅用于单测重置模块状态。
export const __resetWstAvatarCacheForTests = () => {
  cachedNames = new Set()
  rootDir = ''
  prefetchScheduled = false
}

const mkdirRecursive = (fs, dirPath) => new Promise((resolve) => {
  if (typeof fs?.mkdir !== 'function') {
    resolve()
    return
  }
  try {
    fs.mkdir({
      dirPath,
      recursive: true,
      success: () => resolve(),
      fail: () => resolve() // 目录已存在或平台限制时交给后续写入判断。
    })
  } catch {
    resolve()
  }
})

const readDirEntries = (fs, dirPath) => new Promise((resolve) => {
  if (typeof fs?.readdir !== 'function') {
    resolve(null)
    return
  }
  try {
    fs.readdir({
      dirPath,
      success: (res) => resolve(Array.isArray(res?.files) ? res.files : []),
      fail: () => resolve(null)
    })
  } catch {
    resolve(null)
  }
})

const unlinkQuietly = (fs, filePath) => new Promise((resolve) => {
  if (!filePath || typeof fs?.unlink !== 'function') {
    resolve()
    return
  }
  try {
    fs.unlink({
      filePath,
      success: () => resolve(),
      fail: () => resolve()
    })
  } catch {
    resolve()
  }
})

const saveTempFile = (fs, tempFilePath, filePath) => new Promise((resolve, reject) => {
  if (typeof fs?.saveFile !== 'function') {
    reject(new Error('saveFile unavailable'))
    return
  }
  try {
    fs.saveFile({
      tempFilePath,
      filePath,
      success: () => resolve(),
      fail: (err) => reject(err || new Error('saveFile failed'))
    })
  } catch (err) {
    reject(err)
  }
})

const downloadSingleAvatar = (uniApi, fs, url, targetPath) => new Promise((resolve) => {
  let settled = false
  const finish = (ok) => {
    if (settled) return
    settled = true
    resolve(ok)
  }

  try {
    uniApi.downloadFile({
      url,
      filePath: targetPath,
      success: async (res) => {
        if (res?.statusCode === 200) {
          if (!res.filePath && res.tempFilePath) {
            try {
              await saveTempFile(fs, res.tempFilePath, targetPath)
              finish(true)
            } catch {
              await unlinkQuietly(fs, targetPath)
              finish(false)
            }
            return
          }
          finish(true)
          return
        }
        await unlinkQuietly(fs, res?.filePath || targetPath)
        finish(false)
      },
      fail: async () => {
        await unlinkQuietly(fs, targetPath)
        finish(false)
      }
    })
  } catch {
    unlinkQuietly(fs, targetPath).then(() => finish(false))
  }
})

export const prefetchWstAvatars = async ({
  uniApi,
  fs,
  userDataPath,
  versionKey,
  fetchUrls,
  concurrency = 3
}) => {
  const base = typeof userDataPath === 'string' && userDataPath.trim()
    ? userDataPath.trim().replace(/\/+$/, '')
    : resolveUserDataPath(uniApi)
  if (!base || !fs || typeof uniApi?.downloadFile !== 'function' || typeof fetchUrls !== 'function') {
    return { skipped: true, attempted: 0, failed: 0, done: false }
  }

  const resolvedVersionKey = versionKey || buildAppVersionKey(uniApi)
  const targetDir = `${base}/${WST_AVATAR_DIR_NAME}`
  const prevState = readCacheState(uniApi)
  const sameVersion = prevState?.versionKey === resolvedVersionKey
  const prevFiles = new Set(prevState?.files || [])
  const prevAttempts = sameVersion ? prevState.attempts : 0

  if (!shouldRunPrefetch(prevState, resolvedVersionKey)) {
    rootDir = targetDir
    cachedNames = new Set(prevFiles)
    return { skipped: true, attempted: 0, failed: 0, done: Boolean(prevState?.done) }
  }

  let response
  try {
    response = await fetchUrls()
  } catch {
    const nextState = {
      versionKey: resolvedVersionKey,
      done: false,
      attempts: prevAttempts + 1,
      files: Array.from(prevFiles)
    }
    writeCacheState(uniApi, nextState)
    return { skipped: false, attempted: 0, failed: 0, done: false }
  }

  const rawUrls = Array.isArray(response)
    ? response
    : Array.isArray(response?.urls)
      ? response.urls
      : []

  const targetByName = new Map()
  for (const url of rawUrls) {
    const fileName = wstAvatarFileName(url)
    if (fileName && !targetByName.has(fileName)) {
      targetByName.set(fileName, url)
    }
  }

  await mkdirRecursive(fs, targetDir)

  const diskEntries = await readDirEntries(fs, targetDir)
  const existingOnDisk = diskEntries ? new Set(diskEntries) : null

  const validFiles = new Set()
  const queue = []
  for (const [fileName, url] of targetByName.entries()) {
    const alreadyCached = isContentAddressedAvatar(fileName) && (prevFiles.has(fileName) || Boolean(existingOnDisk?.has(fileName)))
    if (alreadyCached) {
      validFiles.add(fileName)
    } else {
      queue.push({ fileName, url })
    }
  }

  const workerCount = Math.max(1, Math.min(concurrency, queue.length || 1))
  let cursor = 0
  let failed = 0

  const runWorker = async () => {
    while (cursor < queue.length) {
      const idx = cursor
      cursor += 1
      const item = queue[idx]
      const ok = await downloadSingleAvatar(uniApi, fs, item.url, `${targetDir}/${item.fileName}`)
      if (ok) {
        validFiles.add(item.fileName)
      } else {
        failed += 1
      }
    }
  }

  if (queue.length > 0) {
    const workers = []
    for (let i = 0; i < workerCount; i += 1) {
      workers.push(runWorker())
    }
    await Promise.all(workers)
  }

  const currentEntries = await readDirEntries(fs, targetDir)
  if (currentEntries) {
    for (const entry of currentEntries) {
      if (!targetByName.has(entry)) {
        await unlinkQuietly(fs, `${targetDir}/${entry}`)
      }
    }
  }

  const attempted = queue.length
  const done = isPrefetchDone(attempted, failed)
  const files = Array.from(validFiles).sort()
  const nextState = {
    versionKey: resolvedVersionKey,
    done,
    attempts: prevAttempts + 1,
    files
  }

  writeCacheState(uniApi, nextState)
  rootDir = targetDir
  cachedNames = new Set(files)

  return { skipped: false, attempted, failed, done }
}

const getNetworkType = (uniApi) => new Promise((resolve) => {
  if (typeof uniApi?.getNetworkType !== 'function') {
    resolve('')
    return
  }
  try {
    uniApi.getNetworkType({
      success: (res) => resolve(res?.networkType || ''),
      fail: () => resolve('')
    })
  } catch {
    resolve('')
  }
})

export const scheduleWstAvatarPrefetch = ({ uniApi, fetchUrls, delayMs = 3000 } = {}) => {
  if (prefetchScheduled) return false
  if (!uniApi || typeof uniApi.getFileSystemManager !== 'function' || typeof fetchUrls !== 'function') {
    return false
  }
  const userDataPath = resolveUserDataPath(uniApi)
  if (!userDataPath) return false

  prefetchScheduled = true

  Promise.resolve()
    .then(() => getNetworkType(uniApi))
    .then((networkType) => {
      const normalizedNetwork = String(networkType || '').toLowerCase()
      if (!normalizedNetwork || normalizedNetwork === 'none') return
      const timerFn = typeof setTimeout === 'function' ? setTimeout : null
      if (!timerFn) return
      timerFn(() => {
        try {
          const fs = uniApi.getFileSystemManager()
          prefetchWstAvatars({
            uniApi,
            fs,
            userDataPath,
            versionKey: buildAppVersionKey(uniApi),
            fetchUrls
          }).catch((err) => {
            console.warn('[wst-avatar-cache] prefetch failed:', err)
          })
        } catch (err) {
          console.warn('[wst-avatar-cache] prefetch init failed:', err)
        }
      }, delayMs)
    })
    .catch((err) => {
      console.warn('[wst-avatar-cache] network check failed:', err)
    })

  return true
}
