/**
 * 约球展示纯逻辑：消费 RFC3339 绝对时刻，按服务端时钟偏移校准并在设备本地时区生成「今天/明天/昨天/月日」与失效文案。
 */

import { formatTime, getServerNow, parseDateTime } from './format.js'
import { GAME_TYPE_LABEL_MAP } from './game-types.js'

const resolveNowDate = (serverTime) => {
  if (serverTime) {
    const parsed = parseDateTime(serverTime)
    if (parsed instanceof Date && !Number.isNaN(parsed.getTime())) {
      return parsed
    }
  }
  return getServerNow()
}

/**
 * 相对日期文案：今天/明天/昨天/月日（跨年带年份），按设备本地日历计算。
 * @param {string|Date|number} targetDateTime 目标时刻或纯日期
 * @param {string|Date|number} [serverTime] 服务端当前时间
 */
export const formatChallengeDayLabel = (targetDateTime, serverTime = '') => {
  const target = parseDateTime(targetDateTime)
  const now = resolveNowDate(serverTime)
  if (!(target instanceof Date) || Number.isNaN(target.getTime())) {
    return ''
  }
  const sameYear = target.getFullYear() === now.getFullYear()
  const dayDiff = Math.round(
    (Date.UTC(target.getFullYear(), target.getMonth(), target.getDate()) -
      Date.UTC(now.getFullYear(), now.getMonth(), now.getDate())) / 86400000
  )
  if (dayDiff === 0) return '今天'
  if (dayDiff === 1) return '明天'
  if (dayDiff === -1) return '昨天'
  if (sameYear) return `${target.getMonth() + 1}月${target.getDate()}日`
  return `${target.getFullYear()}年${target.getMonth() + 1}月${target.getDate()}日`
}

/**
 * 卡片/详情的本地预约时间行：`今天 16:00—17:00` 或 `今天 23:00—次日 00:00`。
 */
export const formatChallengeSchedule = (challenge = {}, serverTime = '') => {
  const start = parseDateTime(challenge?.scheduled_start_at)
  const end = parseDateTime(challenge?.scheduled_end_at)
  if (!(start instanceof Date) || Number.isNaN(start.getTime())) return ''
  const day = formatChallengeDayLabel(start, serverTime)
  const startTime = formatTime(start)
  if (!(end instanceof Date) || Number.isNaN(end.getTime())) {
    return `${day} ${startTime}`
  }
  const sameLocalDay =
    start.getFullYear() === end.getFullYear() &&
    start.getMonth() === end.getMonth() &&
    start.getDate() === end.getDate()
  if (sameLocalDay) {
    return `${day} ${startTime}—${formatTime(end)}`
  }
  const daySpan = Math.round(
    (Date.UTC(end.getFullYear(), end.getMonth(), end.getDate()) -
      Date.UTC(start.getFullYear(), start.getMonth(), start.getDate())) / 86400000
  )
  const endSuffix = daySpan === 1 ? `次日 ${formatTime(end)}` : `${formatChallengeDayLabel(end, serverTime)} ${formatTime(end)}`
  return `${day} ${startTime}—${endSuffix}`
}

export const isChallengeExpired = (challenge = {}, serverTime = '') => {
  const expiry = parseDateTime(challenge?.expires_at)
  if (!(expiry instanceof Date) || Number.isNaN(expiry.getTime())) return false
  const now = resolveNowDate(serverTime)
  return now.getTime() >= expiry.getTime()
}

/**
 * 失效提示：未开局且未过期 → 「明天 05:00 失效」（设备本地时区）；过期 → 「已失效」。
 */
export const formatChallengeExpiry = (challenge = {}, serverTime = '') => {
  if (!challenge?.expires_at) return ''
  const now = resolveNowDate(serverTime)
  const expiry = parseDateTime(challenge.expires_at)
  if (!(expiry instanceof Date) || Number.isNaN(expiry.getTime())) return '已失效'
  if (now.getTime() >= expiry.getTime()) return '已失效'
  return `${formatChallengeDayLabel(expiry, now)} ${formatTime(expiry)} 失效`
}

/**
 * 主 Tab 的约球待办卡：需要我处理（对方已进入、收到邀请）时 needsAction 为 true。
 * 不认识的状态返回 null，页面不展示空卡。
 */
export const resolveChallengeQuickCard = (challenge, { userId = 0, serverTime = '' } = {}) => {
  if (!challenge) return null
  const status = Number(challenge.status)
  const viewerId = Number(userId) || 0
  const waitingUserId = Number(challenge.waiting_user_id) || 0
  const isSender = Number(challenge.from_user_id) === viewerId

  let title = ''
  let needsAction = false
  if (status === 6) {
    title = '对局进行中'
  } else if (status === 1) {
    if (waitingUserId === viewerId) {
      title = '你已进入，等待对方'
    } else if (waitingUserId > 0) {
      title = '对方已进入，等你开始'
      needsAction = true
    } else {
      title = '已约好，待进入'
    }
  } else if (status === 0) {
    title = isSender ? '等待对方回应' : '收到约球邀请'
    needsAction = !isSender
  }
  if (!title) return null

  const matchId = status === 6 ? Number(challenge.match_id) || 0 : 0
  const opponentName = (isSender ? challenge.to_nickname : challenge.from_nickname) || '球友'
  return {
    challengeId: Number(challenge.id) || 0,
    title,
    needsAction,
    subText: [
      opponentName,
      GAME_TYPE_LABEL_MAP[challenge.game_type] || '台球',
      challenge.match_mode === 'practice' ? '练习' : '排位',
      formatChallengeSchedule(challenge, serverTime)
    ].filter(Boolean).join(' · '),
    matchId,
    actionLabel: matchId > 0 ? '继续比赛' : '进入',
    url: matchId > 0
      ? `/subPages/match/playing?match_id=${matchId}`
      : `/subPages/match/challengeWaiting?challenge_id=${challenge.id}`
  }
}
