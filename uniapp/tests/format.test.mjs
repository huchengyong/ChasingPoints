import test from 'node:test'
import assert from 'node:assert/strict'

import {
  formatDateOnlyLiteral,
  formatDateTime,
  formatMonthKey,
  formatRelativeTime,
  formatShortDateTime,
  getServerNow,
  parseDateTime,
  resetServerClockOffset,
  syncServerTime,
  toLocalRFC3339
} from '../utils/format.js'

const pad = (value) => String(value).padStart(2, '0')
const expectedLocal = (date) => `${date.getFullYear()}年${pad(date.getMonth() + 1)}月${pad(date.getDate())}日 ${pad(date.getHours())}:${pad(date.getMinutes())}`
const expectedLocalShort = (date) => `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
const spaceSeparated = (date) => `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`

test('formatDateTime reads RFC3339 offsets, fractional seconds, and space separated timestamps', () => {
  const iso = new Date('2026-11-10T20:28:53+08:00')
  assert.equal(formatDateTime('2026-11-10T20:28:53+08:00'), expectedLocal(iso))
  assert.equal(formatDateTime('2026-11-10T12:28:53.456Z'), expectedLocal(iso))
  assert.equal(formatShortDateTime('2026-11-10T12:28:53Z'), expectedLocalShort(iso))
  assert.equal(formatDateTime('2026-11-10 20:28:53'), expectedLocal(new Date(2026, 10, 10, 20, 28, 53)))
})

test('formatDateTime returns an empty string for unparseable input', () => {
  assert.equal(formatDateTime('not-a-date'), '')
})

test('parseDateTime and formatDateOnlyLiteral do not shift YYYY-MM-DD by UTC midnight', () => {
  const localMidnight = parseDateTime('2026-08-01')
  assert.equal(localMidnight.getFullYear(), 2026)
  assert.equal(localMidnight.getMonth(), 7)
  assert.equal(localMidnight.getDate(), 1)
  assert.equal(formatDateOnlyLiteral('2026-08-01', '.'), '2026.08.01')
})

test('toLocalRFC3339 preserves exact instant across offsets', () => {
  const instant = new Date('2026-12-14T15:30:00Z')
  const encoded = toLocalRFC3339(instant)
  assert.match(encoded, /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:00(Z|[+-]\d{2}:\d{2})$/)
  assert.equal(parseDateTime(encoded).getTime(), instant.getTime())
})

test('syncServerTime calibrates server clock offset accurately', () => {
  resetServerClockOffset()
  try {
    syncServerTime('2026-12-14T12:00:10Z', Date.parse('2026-12-14T12:00:00Z'))
    assert.equal(getServerNow(Date.parse('2026-12-14T12:00:05Z')).toISOString(), '2026-12-14T12:00:15.000Z')
  } finally {
    resetServerClockOffset()
  }
})

test('formatRelativeTime reads space separated timestamps and ISO strings', () => {
  const now = Date.now()

  assert.equal(formatRelativeTime(spaceSeparated(new Date(now - 2 * 60 * 60 * 1000)), now), '2小时前')
  assert.equal(formatRelativeTime(new Date(now - 3 * 60 * 1000).toISOString(), now), '3分钟前')
})

test('formatRelativeTime returns an empty string for unparseable input', () => {
  assert.equal(formatRelativeTime('not-a-date'), '')
  assert.equal(formatRelativeTime(''), '')
})

test('formatMonthKey uses local calendar month by default and supports explicit timezone override', () => {
  const boundaryDate = new Date('2026-03-31T16:30:00.000Z')
  const expectedLocalMonth = `${boundaryDate.getFullYear()}-${pad(boundaryDate.getMonth() + 1)}`

  assert.equal(formatMonthKey(boundaryDate), expectedLocalMonth)
  assert.equal(formatMonthKey(boundaryDate, 'Asia/Shanghai'), '2026-04')
  assert.equal(formatMonthKey(boundaryDate, 'America/Los_Angeles'), '2026-03')
})

test('formatMonthKey falls back gracefully when Intl is unavailable', () => {
  const originalIntl = globalThis.Intl

  globalThis.Intl = undefined

  try {
    assert.equal(formatMonthKey(new Date(2026, 3, 1, 8, 0, 0)), '2026-04')
  } finally {
    globalThis.Intl = originalIntl
  }
})
