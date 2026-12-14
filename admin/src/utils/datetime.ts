const pad2 = (value: number): string => String(value).padStart(2, '0')

/**
 * 解析服务端下发的 RFC3339 时间戳（含 Z、±HH:MM 与可选小数秒）或本地日期时间串。
 * 不将纯日期 `YYYY-MM-DD` 交给 `new Date(...)`（避免按 UTC 零点解析导致的跨时区日期漂移）。
 */
export const parseInstant = (value: unknown): Date | null => {
  if (value instanceof Date) {
    return Number.isNaN(value.getTime()) ? null : new Date(value.getTime())
  }
  if (typeof value !== 'string') return null
  const trimmed = value.trim()
  if (!trimmed) return null

  const rfc3339 =
    /^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})(?::(\d{2})(?:\.(\d+))?)?(Z|[+-]\d{2}:?\d{2})$/i.exec(
      trimmed
    )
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
      return null
    }
    let offsetMinutes = 0
    if (tz.toUpperCase() !== 'Z') {
      const compact = tz.replace(':', '')
      const sign = compact[0] === '-' ? -1 : 1
      const tzH = Number(compact.slice(1, 3))
      const tzM = Number(compact.slice(3, 5))
      if (tzH > 23 || tzM > 59) return null
      offsetMinutes = sign * (tzH * 60 + tzM)
    }
    const utcMs = Date.UTC(year, month - 1, day, hour, minute, second, ms)
    const check = new Date(utcMs)
    if (
      check.getUTCFullYear() !== year ||
      check.getUTCMonth() !== month - 1 ||
      check.getUTCDate() !== day
    ) {
      return null
    }
    return new Date(utcMs - offsetMinutes * 60 * 1000)
  }

  const localDateTime = /^(\d{4})[-/](\d{2})[-/](\d{2})[ T](\d{2}):(\d{2})(?::(\d{2})(?:\.(\d+))?)?$/.exec(
    trimmed
  )
  if (localDateTime) {
    const year = Number(localDateTime[1])
    const month = Number(localDateTime[2])
    const day = Number(localDateTime[3])
    const hour = Number(localDateTime[4])
    const minute = Number(localDateTime[5])
    const second = localDateTime[6] ? Number(localDateTime[6]) : 0
    const ms = localDateTime[7] ? Number(localDateTime[7].slice(0, 3).padEnd(3, '0')) : 0
    const date = new Date(year, month - 1, day, hour, minute, second, ms)
    if (date.getFullYear() !== year || date.getMonth() !== month - 1 || date.getDate() !== day) {
      return null
    }
    return date
  }

  return null
}

/**
 * 按当前浏览器本地时区格式化为 `YYYY-MM-DD HH:mm:ss`。
 */
export const formatLocalDateTime = (value: unknown, fallback = '-'): string => {
  const date = parseInstant(value)
  if (!date) return fallback
  return (
    `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ` +
    `${pad2(date.getHours())}:${pad2(date.getMinutes())}:${pad2(date.getSeconds())}`
  )
}

/**
 * 按当前浏览器本地时区格式化为 `YYYY-MM-DD HH:mm`。
 */
export const formatLocalDateTimeMinute = (value: unknown, fallback = '-'): string => {
  const date = parseInstant(value)
  if (!date) return fallback
  return (
    `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ` +
    `${pad2(date.getHours())}:${pad2(date.getMinutes())}`
  )
}

/**
 * 按当前浏览器本地时区格式化为 `YYYY-MM-DD`。
 */
export const formatLocalDate = (value: unknown, fallback = '-'): string => {
  const date = parseInstant(value)
  if (!date) return fallback
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`
}

/**
 * 将后端 RFC3339 时间戳转换为当前浏览器本地 `YYYY-MM-DD HH:mm:ss` 以供 `el-date-picker` 回显。
 */
export const fromRFC3339ToPickerValue = (value: unknown): string => formatLocalDateTime(value, '')

/**
 * 将 `el-date-picker` 的本地 `YYYY-MM-DD HH:mm:ss` 或 `Date` 转为带本地时区偏移的 RFC3339 字符串提交给后端。
 */
export const toRFC3339 = (localValue: unknown): string => {
  if (typeof localValue === 'string' && !localValue.trim()) return ''
  const date = parseInstant(localValue)
  if (!date) return typeof localValue === 'string' ? localValue.trim() : ''

  const offsetMinutes = -date.getTimezoneOffset()
  const base =
    `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}T` +
    `${pad2(date.getHours())}:${pad2(date.getMinutes())}:${pad2(date.getSeconds())}`
  if (offsetMinutes === 0) return `${base}Z`
  const sign = offsetMinutes >= 0 ? '+' : '-'
  const abs = Math.abs(offsetMinutes)
  return `${base}${sign}${pad2(Math.floor(abs / 60))}:${pad2(abs % 60)}`
}

/**
 * 格式化纯日历/业务日期字面量（如 `biz_date`、`start_date`/`end_date`），不做跨时区换算。
 */
export const formatDateOnlyLiteral = (value: unknown, fallback = '-'): string => {
  if (typeof value !== 'string') return fallback
  const trimmed = value.trim()
  if (!trimmed) return fallback
  const match = /^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})$/.exec(trimmed)
  if (match) {
    return `${match[1]}-${pad2(Number(match[2]))}-${pad2(Number(match[3]))}`
  }
  return formatLocalDate(trimmed, fallback)
}
