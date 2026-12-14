import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  availableStartHours,
  buildChallengeWindowFromSlot,
  challengeDayOptions,
  computeScheduledDate,
  dayOffsetOfDateTime,
  defaultChallengeSlot,
  endDurationOptions,
  hourLabel
} from '../utils/challenge-time.js'
import { toLocalRFC3339 } from '../utils/format.js'

const localIso = (y, m, d, h, min = 0) => toLocalRFC3339(new Date(y, m - 1, d, h, min, 0, 0))

test('computeScheduledDate shifts by local day offset', () => {
  const base = localIso(2026, 8, 25, 15, 20)
  assert.equal(computeScheduledDate(base, 0), '2026-08-25')
  assert.equal(computeScheduledDate(base, 1), '2026-08-26')
  assert.equal(computeScheduledDate(localIso(2026, 8, 31, 23, 0), 2), '2026-09-02')
  assert.equal(computeScheduledDate(base, Number.NaN), '')
})

test('availableStartHours enforces 72h advance window in local timezone', () => {
  const base = localIso(2026, 8, 25, 15, 20)
  assert.equal(availableStartHours(base, 0)[0], 15)
  assert.equal(availableStartHours(base, 1).length, 24)
  assert.equal(availableStartHours(base, 2).length, 24)
  // 第 3 天仅保留 <= now + 72h 的时段（00:00..15:00）
  assert.deepEqual(availableStartHours(base, 3).slice(-1), [15])
  assert.equal(challengeDayOptions(base).length, 4)
})

test('defaultChallengeSlot picks next full local hour and generates RFC3339 schedule window', () => {
  const afternoon = defaultChallengeSlot(localIso(2026, 8, 25, 15, 20))
  assert.equal(afternoon.dayOffset, 0)
  assert.equal(afternoon.startHour, 16)
  assert.equal(afternoon.scheduledDate, '2026-08-25')
  assert.equal(
    new Date(afternoon.scheduledEndAt).getTime() - new Date(afternoon.scheduledStartAt).getTime(),
    3600 * 1000
  )

  const exactHour = defaultChallengeSlot(localIso(2026, 8, 25, 16, 0))
  assert.equal(exactHour.dayOffset, 0)
  assert.equal(exactHour.startHour, 16)

  const lateNight = defaultChallengeSlot(localIso(2026, 8, 25, 23, 20))
  assert.equal(lateNight.dayOffset, 1)
  assert.equal(lateNight.startHour, 0)
  assert.equal(lateNight.scheduledDate, '2026-08-26')
})

test('dayOffsetOfDateTime computes local day difference reliably', () => {
  const now = localIso(2026, 8, 25, 23, 0)
  assert.equal(dayOffsetOfDateTime(now, localIso(2026, 8, 26, 1, 0)), 1)
  assert.equal(dayOffsetOfDateTime(now, localIso(2026, 8, 25, 23, 30)), 0)
})

test('endDurationOptions supports 1..24 hours with next-day prefix across midnight', () => {
  const options = endDurationOptions(localIso(2026, 8, 25, 23, 0))
  assert.equal(options.length, 24)
  assert.equal(options[0].durationHours, 1)
  assert.equal(options[0].label, '次日 00:00')
  assert.equal(hourLabel(9), '09:00')

  const built = buildChallengeWindowFromSlot('2026-08-25', 22, 2)
  assert.equal(new Date(built.scheduledEndAt).getTime() - new Date(built.scheduledStartAt).getTime(), 2 * 3600 * 1000)
})
