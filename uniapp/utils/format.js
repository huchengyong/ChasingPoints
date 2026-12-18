/**
 * 格式化与时间解析工具函数（全端统一解析 RFC3339 绝对时刻并按设备本地时区展示）
 */

const pad2 = (value) => String(value).padStart(2, '0')

let serverClockOffsetMs = 0

/**
 * 解析日期输入：
 * - RFC3339（Z 或 ±HH:MM / ±HHMM，支持小数秒）按绝对时刻解析；
 * - 无偏移 "YYYY-MM-DD HH:mm[:ss]" 按设备本地时间分量解析；
 * - 纯日历 "YYYY-MM-DD" 按本地零点解析（避免 JS new Date('YYYY-MM-DD') 按 UTC 零点解析导致的减一天问题）。
 */
export const parseDateTime = (dateTime) => {
  if (dateTime instanceof Date) return new Date(dateTime.getTime())
  if (typeof dateTime === 'number') return Number.isFinite(dateTime) ? new Date(dateTime) : new Date(NaN)
  if (typeof dateTime !== 'string') return new Date(NaN)

  const trimmed = dateTime.trim()
  if (!trimmed) return new Date(NaN)

  const rfc3339 = /^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})(?::(\d{2})(?:\.(\d+))?)?(Z|[+-]\d{2}:?\d{2})$/i.exec(trimmed)
  if (rfc3339) {
    const year = Number(rfc3339[1])
    const month = Number(rfc3339[2])
    const day = Number(rfc3339[3])
    const hour = Number(rfc3339[4])
    const minute = Number(rfc3339[5])
    const second = rfc3339[6] ? Number(rfc3339[6]) : 0
    const ms = rfc3339[7] ? Number(rfc3339[7].slice(0, 3).padEnd(3, '0')) : 0
    const tz = rfc3339[8]
    if (month < 1 || month > 12 || day < 1 || day > 31 || hour > 23 || minute > 59 || second > 59) {
      return new Date(NaN)
    }
    let offsetMinutes = 0
    if (tz.toUpperCase() !== 'Z') {
      const normalizedTz = tz.replace(':', '')
      const sign = normalizedTz[0] === '-' ? -1 : 1
      const tzHour = Number(normalizedTz.slice(1, 3))
      const tzMin = Number(normalizedTz.slice(3, 5))
      if (tzHour > 23 || tzMin > 59) return new Date(NaN)
      offsetMinutes = sign * (tzHour * 60 + tzMin)
    }
    const utcMs = Date.UTC(year, month - 1, day, hour, minute, second, ms)
    const candidate = new Date(utcMs)
    if (
      candidate.getUTCFullYear() !== year ||
      candidate.getUTCMonth() !== month - 1 ||
      candidate.getUTCDate() !== day
    ) {
      return new Date(NaN)
    }
    return new Date(utcMs - offsetMinutes * 60 * 1000)
  }

  const localDateTime = /^(\d{4})[-/](\d{2})[-/](\d{2})[ T](\d{2}):(\d{2})(?::(\d{2})(?:\.(\d+))?)?$/.exec(trimmed)
  if (localDateTime) {
    const year = Number(localDateTime[1])
    const month = Number(localDateTime[2])
    const day = Number(localDateTime[3])
    const hour = Number(localDateTime[4])
    const minute = Number(localDateTime[5])
    const second = localDateTime[6] ? Number(localDateTime[6]) : 0
    const ms = localDateTime[7] ? Number(localDateTime[7].slice(0, 3).padEnd(3, '0')) : 0
    const candidate = new Date(year, month - 1, day, hour, minute, second, ms)
    if (
      candidate.getFullYear() !== year ||
      candidate.getMonth() !== month - 1 ||
      candidate.getDate() !== day
    ) {
      return new Date(NaN)
    }
    return candidate
  }

  const dateOnly = /^(\d{4})[-/](\d{2})[-/](\d{2})$/.exec(trimmed)
  if (dateOnly) {
    const year = Number(dateOnly[1])
    const month = Number(dateOnly[2])
    const day = Number(dateOnly[3])
    const candidate = new Date(year, month - 1, day, 0, 0, 0, 0)
    if (
      candidate.getFullYear() !== year ||
      candidate.getMonth() !== month - 1 ||
      candidate.getDate() !== day
    ) {
      return new Date(NaN)
    }
    return candidate
  }

  return new Date(NaN)
}

/**
 * 以服务端 RFC3339 时间校准本地时钟偏移（毫秒），消除设备本地时钟偏差影响。
 */
export const syncServerTime = (serverTime, localNowMs = Date.now()) => {
  const parsed = parseDateTime(serverTime)
  if (!(parsed instanceof Date) || Number.isNaN(parsed.getTime())) return null
  serverClockOffsetMs = parsed.getTime() - localNowMs
  return serverClockOffsetMs
}

export const getServerNow = (localNowMs = Date.now()) => new Date(localNowMs + serverClockOffsetMs)
export const getServerClockOffsetMs = () => serverClockOffsetMs
export const resetServerClockOffset = () => {
  serverClockOffsetMs = 0
}

/**
 * 将日期时间格式化为带当前设备本地偏移的 RFC3339 字符串。
 */
export const toLocalRFC3339 = (dateTime = new Date()) => {
  const date = parseDateTime(dateTime)
  if (!(date instanceof Date) || Number.isNaN(date.getTime())) return ''

  const year = date.getFullYear()
  const month = pad2(date.getMonth() + 1)
  const day = pad2(date.getDate())
  const hours = pad2(date.getHours())
  const minutes = pad2(date.getMinutes())
  const seconds = pad2(date.getSeconds())

  const offsetMinutes = -date.getTimezoneOffset()
  if (offsetMinutes === 0) {
    return `${year}-${month}-${day}T${hours}:${minutes}:${seconds}Z`
  }
  const sign = offsetMinutes >= 0 ? '+' : '-'
  const abs = Math.abs(offsetMinutes)
  const offsetHour = pad2(Math.floor(abs / 60))
  const offsetMin = pad2(abs % 60)
  return `${year}-${month}-${day}T${hours}:${minutes}:${seconds}${sign}${offsetHour}:${offsetMin}`
}

/**
 * 格式化相对时间
 * @param {string|Date|number} dateTime 日期时间
 * @returns {string} 格式化后的相对时间字符串
 */
export const formatRelativeTime = (dateTime, nowInput = Date.now()) => {
  if (!dateTime) return ''

  const nowMs = nowInput instanceof Date ? nowInput.getTime() : Number(nowInput)
  const date = parseDateTime(dateTime)
  if (!(date instanceof Date) || Number.isNaN(date.getTime()) || !Number.isFinite(nowMs)) return ''

  const diff = nowMs - date.getTime()
  const seconds = Math.floor(diff / 1000)
  const minutes = Math.floor(seconds / 60)
  const hours = Math.floor(minutes / 60)
  const days = Math.floor(hours / 24)
  const months = Math.floor(days / 30)
  const years = Math.floor(days / 365)

  if (seconds < 60) {
    return '刚刚'
  } else if (minutes < 60) {
    return `${minutes}分钟前`
  } else if (hours < 24) {
    return `${hours}小时前`
  } else if (days < 30) {
    return `${days}天前`
  } else if (months < 12) {
    return `${months}个月前`
  } else {
    return `${years}年前`
  }
}

/**
 * 按设备本地时区格式化日期
 * @param {string|Date|number} dateTime 日期时间
 * @param {string} format 格式化模板，默认 'YYYY年MM月DD日'
 * @returns {string}
 */
export const formatDate = (dateTime, format = 'YYYY年MM月DD日') => {
  if (!dateTime) return ''

  const date = parseDateTime(dateTime)
  if (!(date instanceof Date) || Number.isNaN(date.getTime())) return ''

  const year = date.getFullYear()
  const month = pad2(date.getMonth() + 1)
  const day = pad2(date.getDate())
  const hours = pad2(date.getHours())
  const minutes = pad2(date.getMinutes())
  const seconds = pad2(date.getSeconds())

  return format
    .replace('YYYY', year)
    .replace('MM', month)
    .replace('DD', day)
    .replace('HH', hours)
    .replace('mm', minutes)
    .replace('ss', seconds)
}

/**
 * 按设备本地时区格式化日期时间（YYYY年MM月DD日 HH:mm）
 */
export const formatDateTime = (dateTime) => formatDate(dateTime, 'YYYY年MM月DD日 HH:mm')

/**
 * 按设备本地时区格式化短日期时间（YYYY-MM-DD HH:mm）
 */
export const formatShortDateTime = (dateTime) => formatDate(dateTime, 'YYYY-MM-DD HH:mm')

/**
 * 按设备本地时区格式化完整日期时间（YYYY-MM-DD HH:mm:ss）
 */
export const formatFullDateTime = (dateTime) => formatDate(dateTime, 'YYYY-MM-DD HH:mm:ss')

/**
 * 按设备本地时区格式化时分（HH:mm）
 */
export const formatTime = (dateTime) => formatDate(dateTime, 'HH:mm')

/**
 * 按设备本地时区格式化时分秒（HH:mm:ss）
 */
export const formatHMS = (dateTime) => formatDate(dateTime, 'HH:mm:ss')

/**
 * 格式化纯日历日期字面量（如赛季 start_date/end_date、全局业务日 biz_date），不做跨时区偏移换算。
 */
export const formatDateOnlyLiteral = (value, sep = '-') => {
  const raw = String(value || '').trim()
  if (!raw) return ''
  const match = /^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})$/.exec(raw)
  if (match) {
    return `${match[1]}${sep}${pad2(match[2])}${sep}${pad2(match[3])}`
  }
  return formatDate(raw, `YYYY${sep}MM${sep}DD`)
}

/**
 * 生成设备本地（或指定时区）下的 YYYY-MM 月份键
 * @param {string|Date|number} dateTime
 * @param {string} [timeZone]
 * @returns {string}
 */
export const formatMonthKey = (dateTime, timeZone) => {
  if (!dateTime) return ''

  const date = parseDateTime(dateTime)
  if (!(date instanceof Date) || Number.isNaN(date.getTime())) return ''

  if (!timeZone || typeof Intl === 'undefined' || typeof Intl?.DateTimeFormat !== 'function') {
    const year = date.getFullYear()
    const month = pad2(date.getMonth() + 1)
    return `${year}-${month}`
  }

  const formatter = new Intl.DateTimeFormat('zh-CN', {
    timeZone,
    year: 'numeric',
    month: '2-digit'
  })

  const parts = formatter.formatToParts(date)
  const year = parts.find(part => part.type === 'year')?.value || ''
  const month = String(parts.find(part => part.type === 'month')?.value || '').padStart(2, '0')
  if (!year || !month) return ''

  return `${year}-${month}`
}

export default {
  parseDateTime,
  syncServerTime,
  getServerNow,
  getServerClockOffsetMs,
  resetServerClockOffset,
  toLocalRFC3339,
  formatRelativeTime,
  formatDate,
  formatDateTime,
  formatShortDateTime,
  formatFullDateTime,
  formatTime,
  formatHMS,
  formatDateOnlyLiteral,
  formatMonthKey
}
