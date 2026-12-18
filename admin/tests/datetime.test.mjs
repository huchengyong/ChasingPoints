import test from 'node:test'
import assert from 'node:assert/strict'
import {
  formatDateOnlyLiteral,
  formatLocalDate,
  formatLocalDateTime,
  formatLocalDateTimeMinute,
  fromRFC3339ToPickerValue,
  parseInstant,
  toRFC3339,
} from '../src/utils/datetime.ts'

test('parseInstant parses RFC3339 offsets, fractional seconds, and local strings', () => {
  const z = parseInstant('2026-12-10T00:00:00Z')
  const offset = parseInstant('2026-12-10T08:00:00+08:00')
  const frac = parseInstant('2026-12-10T00:00:00.125Z')
  assert.ok(z && offset && frac)
  assert.equal(z.getTime(), offset.getTime())
  assert.equal(frac.getTime(), z.getTime() + 125)
  assert.equal(parseInstant('invalid-time'), null)
  assert.equal(parseInstant(''), null)
})

test('formatLocalDateTime renders device local calendar without hardcoding UTC+8', () => {
  const iso = '2026-06-15T12:30:45Z'
  const d = new Date(iso)
  const pad = (n) => String(n).padStart(2, '0')
  const expected = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
  const expectedMinute = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
  const expectedDate = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`

  assert.equal(formatLocalDateTime(iso), expected)
  assert.equal(formatLocalDateTimeMinute(iso), expectedMinute)
  assert.equal(formatLocalDate(iso), expectedDate)
  assert.equal(formatLocalDateTime(''), '-')
})

test('fromRFC3339ToPickerValue and toRFC3339 preserve the exact instant across round trips', () => {
  const iso = '2026-10-01T14:15:30Z'
  const pickerValue = fromRFC3339ToPickerValue(iso)
  assert.match(pickerValue, /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/)

  const roundTripped = toRFC3339(pickerValue)
  assert.match(roundTripped, /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(Z|[+-]\d{2}:\d{2})$/)
  assert.equal(new Date(roundTripped).getTime(), new Date(iso).getTime())
  assert.equal(toRFC3339(''), '')
})

test('formatDateOnlyLiteral keeps pure date literals independent of timezone', () => {
  assert.equal(formatDateOnlyLiteral('2026-01-01'), '2026-01-01')
  assert.equal(formatDateOnlyLiteral('2026-12-13'), '2026-12-13')
  assert.equal(formatDateOnlyLiteral('2026/1/5'), '2026-01-05')
  assert.equal(formatDateOnlyLiteral('2026-01-01T16:00:00Z'), formatLocalDate('2026-01-01T16:00:00Z'))
  assert.equal(formatDateOnlyLiteral(''), '-')
})
