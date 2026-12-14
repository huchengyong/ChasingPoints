/**
 * 约球时间纯逻辑：基于服务端绝对时刻同步与设备本地时区的 72 小时选时规则。
 * 与后端校验保持一致：
 * - 起止均为 RFC3339 绝对时刻；
 * - 时长 1~24 小时；
 * - 开始不晚于未来 72 小时，且结束晚于当前服务端时刻。
 */

import { formatDate, formatTime, getServerNow, parseDateTime, toLocalRFC3339 } from './format.js'

const HOUR_MS = 3600 * 1000
const DAY_MS = 24 * HOUR_MS
const MAX_ADVANCE_MS = 72 * HOUR_MS
const MIN_DURATION_HOURS = 1
const MAX_DURATION_HOURS = 24

const pad = (value) => String(value).padStart(2, '0')

export const CHALLENGE_DAY_OFFSETS = [
  { value: 0, label: '今天' },
  { value: 1, label: '明天' },
  { value: 2, label: '后天' }
]

const resolveBaseDate = (serverTime) => {
  if (serverTime) {
    const parsed = parseDateTime(serverTime)
    if (parsed instanceof Date && !Number.isNaN(parsed.getTime())) {
      return parsed
    }
  }
  return getServerNow()
}

const localDayStart = (date, dayOffset = 0) =>
  new Date(date.getFullYear(), date.getMonth(), date.getDate() + dayOffset, 0, 0, 0, 0)

const isValidStartHour = (nowDate, dayOffset, hour) => {
  const start = new Date(
    nowDate.getFullYear(),
    nowDate.getMonth(),
    nowDate.getDate() + dayOffset,
    hour,
    0,
    0,
    0
  )
  const startMs = start.getTime()
  const nowMs = nowDate.getTime()
  return (
    startMs + HOUR_MS > nowMs &&
    startMs >= nowMs - DAY_MS &&
    startMs <= nowMs + MAX_ADVANCE_MS
  )
}

export const computeScheduledDate = (serverTime, dayOffset) => {
  if (!Number.isInteger(dayOffset)) return ''
  const nowDate = resolveBaseDate(serverTime)
  return formatDate(localDayStart(nowDate, dayOffset), 'YYYY-MM-DD')
}

export const availableStartHours = (serverTime, dayOffset) => {
  const all = Array.from({ length: 24 }, (_, index) => index)
  if (!serverTime && !Number.isInteger(dayOffset)) return all
  const nowDate = resolveBaseDate(serverTime)
  const safeOffset = Number.isInteger(dayOffset) ? dayOffset : 0
  return all.filter((hour) => isValidStartHour(nowDate, safeOffset, hour))
}

export const challengeDayOptions = (serverTime) => {
  const nowDate = resolveBaseDate(serverTime)
  const options = []
  for (const offset of [0, 1, 2, 3]) {
    const hours = availableStartHours(nowDate, offset)
    if (!hours.length) continue
    const targetDay = localDayStart(nowDate, offset)
    let label = ''
    if (offset === 0) label = '今天'
    else if (offset === 1) label = '明天'
    else if (offset === 2) label = '后天'
    else label = `${targetDay.getMonth() + 1}月${targetDay.getDate()}日`
    options.push({
      value: offset,
      label,
      date: formatDate(targetDay, 'YYYY-MM-DD')
    })
  }
  return options
}

export const buildChallengeWindowFromSlot = (localDateStr, startHour, durationHours = 1) => {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(localDateStr || '').trim())
  if (!match || !Number.isInteger(startHour) || startHour < 0 || startHour > 23) {
    return { scheduledStartAt: '', scheduledEndAt: '' }
  }
  const safeDuration = Math.min(Math.max(Number(durationHours) || 1, MIN_DURATION_HOURS), MAX_DURATION_HOURS)
  const start = new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]), startHour, 0, 0, 0)
  const end = new Date(start.getTime() + safeDuration * HOUR_MS)
  return {
    scheduledStartAt: toLocalRFC3339(start),
    scheduledEndAt: toLocalRFC3339(end)
  }
}

export const defaultChallengeSlot = (serverTime) => {
  const nowDate = resolveBaseDate(serverTime)
  const nowMs = nowDate.getTime()
  for (const dayOffset of [0, 1, 2, 3]) {
    const hours = availableStartHours(nowDate, dayOffset)
    if (!hours.length) continue
    const preferred = hours.filter((hour) => {
      const start = new Date(
        nowDate.getFullYear(),
        nowDate.getMonth(),
        nowDate.getDate() + dayOffset,
        hour,
        0,
        0,
        0
      )
      return start.getTime() >= nowMs
    })
    if (dayOffset === 0 && preferred.length === 0) {
      continue
    }
    const startHour = (preferred.length ? preferred : hours)[0]
    const scheduledDate = computeScheduledDate(nowDate, dayOffset)
    const window = buildChallengeWindowFromSlot(scheduledDate, startHour, 1)
    return {
      dayOffset,
      startHour,
      durationHours: 1,
      scheduledDate,
      scheduledStartAt: window.scheduledStartAt,
      scheduledEndAt: window.scheduledEndAt
    }
  }
  const scheduledDate = computeScheduledDate(nowDate, 1)
  const window = buildChallengeWindowFromSlot(scheduledDate, 0, 1)
  return {
    dayOffset: 1,
    startHour: 0,
    durationHours: 1,
    scheduledDate,
    scheduledStartAt: window.scheduledStartAt,
    scheduledEndAt: window.scheduledEndAt
  }
}

export const dayOffsetOfDateTime = (serverTime, targetDateTime) => {
  const target = parseDateTime(targetDateTime)
  const nowDate = resolveBaseDate(serverTime)
  if (!(target instanceof Date) || Number.isNaN(target.getTime())) return null
  const todayUTC = Date.UTC(nowDate.getFullYear(), nowDate.getMonth(), nowDate.getDate())
  const targetUTC = Date.UTC(target.getFullYear(), target.getMonth(), target.getDate())
  return Math.round((targetUTC - todayUTC) / DAY_MS)
}

export const endDurationOptions = (startAt) => {
  const start = parseDateTime(startAt)
  if (!(start instanceof Date) || Number.isNaN(start.getTime())) return []
  const startDayKey = formatDate(start, 'YYYY-MM-DD')
  const options = []
  for (let hours = MIN_DURATION_HOURS; hours <= MAX_DURATION_HOURS; hours += 1) {
    const end = new Date(start.getTime() + hours * HOUR_MS)
    const endDayKey = formatDate(end, 'YYYY-MM-DD')
    const timeText = formatTime(end)
    const label = endDayKey === startDayKey ? timeText : `次日 ${timeText}`
    options.push({
      durationHours: hours,
      endAt: toLocalRFC3339(end),
      label
    })
  }
  return options
}

export const hourLabel = (hour) => `${pad(hour)}:00`
