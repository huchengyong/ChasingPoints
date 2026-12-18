import { formatRelativeTime } from './format.js'
import { normalizeVipLevel } from './member-identity.js'

const HIDDEN_TITLE = '对方已隐藏战绩'
const BATTLE_SECTION_TITLE = '对方战绩'

const decodeQueryValue = (value = '') => {
  if (!value) return ''

  try {
    return decodeURIComponent(value)
  } catch {
    return String(value)
  }
}

export const normalizeFriendHomepageOptions = (options = {}) => ({
  opponentId: Number(options.opponent_id || 0),
  opponentName: decodeQueryValue(options.opponent_name),
  opponentAvatar: decodeQueryValue(options.opponent_avatar),
  rankName: decodeQueryValue(options.rank_name),
  vipLevel: normalizeVipLevel(options.vip_level),
  rankLevel: Math.max(0, Math.trunc(Number(options.rank_level)) || 0)
})

export const buildFriendHomepageSummary = ({
  stats = {},
  lastMatchAt = '',
  hidden = false,
  formatRelativeTime: relativeFormatter = formatRelativeTime
} = {}) => {
  if (hidden) {
    return {
      hasMatches: false,
      heroTitle: '',
      heroDesc: '',
      totalMatchesText: '',
      recordText: '',
      recentMatchText: '',
      emptyTitle: '',
      emptyDesc: '',
      battleSectionTitle: BATTLE_SECTION_TITLE,
      hiddenTitle: HIDDEN_TITLE
    }
  }

  const totalMatches = Number(
    stats.total_matches ??
    stats.totalMatches ??
    stats.total_opponents ??
    stats.totalOpponents ??
    0
  ) || 0
  const totalWins = Number(
    stats.total_wins ??
    stats.totalWins ??
    stats.my_wins ??
    stats.myWins ??
    0
  ) || 0
  const relativeTime = lastMatchAt ? relativeFormatter(lastMatchAt) : ''
  const recentMatchLabel = relativeTime || '暂无记录'
  const hasMatches = totalMatches > 0

  return {
    hasMatches,
    heroTitle: '',
    heroDesc: '',
    totalMatchesText: `真实对局 ${totalMatches} 场`,
    recordText: `累计胜场 ${totalWins} 场`,
    recentMatchText: `最近更新 ${recentMatchLabel}`,
    emptyTitle: hasMatches ? '' : '暂无战绩',
    emptyDesc: '',
    battleSectionTitle: BATTLE_SECTION_TITLE,
    hiddenTitle: HIDDEN_TITLE
  }
}

export const fetchFriendHomepageData = async ({
  params = {},
  getStats,
  getHistory
} = {}) => {
  if (typeof getStats !== 'function' || typeof getHistory !== 'function') {
    throw new TypeError('fetchFriendHomepageData requires getStats and getHistory functions')
  }

  const [statsRes, historyRes] = await Promise.all([
    getStats(params),
    getHistory({ ...params, page: 1, page_size: 1 })
  ])

  return {
    statsRes: statsRes || {},
    historyRes: historyRes || {}
  }
}
