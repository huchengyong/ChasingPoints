// 消息 Tab 的纯逻辑：通知列表何时需要重新加载、顶部入口条目、通知时间与图标映射，以及按身份取共享计数。
import { parseDateTime } from './format.js'

export const NOTIFICATION_REFRESH_DEBOUNCE_MS = 500

// load：需要重新加载首屏；wait：该身份的加载已在进行；reuse：沿用已加载的列表。
// 只在身份变化（切号、重新登录）或 notification scope 失效时回源，避免每次切回 Tab 都请求。
export const resolveNotificationReload = ({
  identityKey,
  loadedIdentityKey,
  requestedIdentityKey,
  loadedScopeVersion,
  scopeVersion
}) => {
  if (loadedIdentityKey !== identityKey) {
    return requestedIdentityKey === identityKey ? 'wait' : 'load'
  }
  return loadedScopeVersion === scopeVersion ? 'reuse' : 'load'
}

const toCount = (value) => {
  const count = Number(value)
  return Number.isFinite(count) && count > 0 ? Math.floor(count) : 0
}

export const formatEntryCount = (value) => {
  const count = toCount(value)
  if (count === 0) return ''
  return count > 99 ? '99+' : String(count)
}

export const buildMessageEntries = ({ friendRequestCount = 0, challengeCount = 0 } = {}) => {
  const friends = toCount(friendRequestCount)
  const invites = toCount(challengeCount)
  return [
    {
      key: 'friend-requests',
      title: '好友申请',
      icon: 'personadd',
      url: '/subPages/social/friendRequests',
      countText: formatEntryCount(friends),
      accessibilityLabel: friends > 0 ? `好友申请，${formatEntryCount(friends)} 条待处理` : '好友申请'
    },
    {
      key: 'challenge-invites',
      title: '约球邀请',
      icon: 'email',
      url: '/subPages/social/challenges?tab=received',
      countText: formatEntryCount(invites),
      accessibilityLabel: invites > 0 ? `约球邀请，${formatEntryCount(invites)} 条待回应` : '约球邀请'
    }
  ]
}

// 共享计数 store 带有所属身份：切号后、新身份首次读取前，旧账号的计数不得显示。
export const ownedCount = (store, identity, count) => (
  store.matchesIdentity(identity) ? toCount(count) : 0
)

const pad2 = (value) => String(value).padStart(2, '0')

export const formatNotificationTime = (dateTime, now = new Date()) => {
  if (!dateTime) return ''
  const date = parseDateTime(dateTime)
  if (!(date instanceof Date) || Number.isNaN(date.getTime())) {
    return String(dateTime)
  }

  const hhmm = `${pad2(date.getHours())}:${pad2(date.getMinutes())}`
  const isSameDay = (a, b) => (
    a.getFullYear() === b.getFullYear()
    && a.getMonth() === b.getMonth()
    && a.getDate() === b.getDate()
  )

  if (isSameDay(date, now)) return hhmm

  const yesterday = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1)
  if (isSameDay(date, yesterday)) return `昨天 ${hhmm}`

  if (date.getFullYear() === now.getFullYear()) {
    return `${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`
  }

  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`
}

const NOTIFICATION_ICON_MAP = {
  match_result: { icon: 'flag', tone: 'info' },
  challenge: { icon: 'fire', tone: 'brand' },
  tournament: { icon: 'medal', tone: 'brand' },
  friend_request: { icon: 'personadd', tone: 'brand' },
  follow: { icon: 'star', tone: 'brand' },
  rank_change: { icon: 'bars', tone: 'info' },
  season_rollover: { icon: 'refreshempty', tone: 'info' },
  system: { icon: 'sound', tone: 'neutral' }
}

export const resolveNotificationIcon = (type) => (
  NOTIFICATION_ICON_MAP[type] || { icon: 'notification', tone: 'brand' }
)
