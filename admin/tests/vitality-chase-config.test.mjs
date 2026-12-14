import test from 'node:test'
import assert from 'node:assert/strict'
import {
  buildUpdateVitalityChaseConfigPayload,
  createDefaultVitalityChaseConfig,
  formatChaseBizTypeLabel,
  formatShanghaiDate,
  formatSuspiciousReasons,
  formatVoucherStatusLabel,
  getDefaultDailyReportDateRange,
  normalizeVitalityChaseConfig,
  validateVitalityChaseConfig
} from '../src/utils/vitality-chase-config.ts'

test('vitality chase config normalize and validate defaults', () => {
  const defaults = createDefaultVitalityChaseConfig()
  assert.equal(defaults.max_vitality, 3)
  assert.equal(defaults.redeem_tiers.length, 2)
  assert.equal(validateVitalityChaseConfig(defaults), '')

  const normalized = normalizeVitalityChaseConfig({
    config: {
      vitality_gate_enabled: true,
      max_vitality: 5,
      redeem_tiers: [{ code: 'vip_7d', name: '7天会员', points_cost: 350, member_days: 7, enabled: true }]
    },
    updated_at: '2026-12-09T12:00:00+08:00',
    updated_by: 9
  })
  assert.equal(normalized.vitality_gate_enabled, true)
  assert.equal(normalized.max_vitality, 5)
  assert.equal(normalized.updated_by, 9)
  assert.equal(normalized.redeem_tiers[0].points_cost, 350)

  const payload = buildUpdateVitalityChaseConfigPayload(normalized)
  assert.equal('updated_at' in payload.config, false)
  assert.equal(payload.config.max_vitality, 5)
})

test('vitality chase config validation rejects invalid inputs', () => {
  const invalid = createDefaultVitalityChaseConfig()
  invalid.max_vitality = 0
  assert.match(validateVitalityChaseConfig(invalid), /活力值上限/)

  const badTime = createDefaultVitalityChaseConfig()
  badTime.chase_points_effective_at = '2026-12-09 12:00:00'
  assert.match(validateVitalityChaseConfig(badTime), /RFC3339/)

  const dupTier = createDefaultVitalityChaseConfig()
  dupTier.redeem_tiers.push({ ...dupTier.redeem_tiers[0] })
  assert.match(validateVitalityChaseConfig(dupTier), /重复/)
})

test('label formatters cover biz types, voucher statuses, and suspicious reasons', () => {
  assert.equal(formatChaseBizTypeLabel('match_pending'), '对局刷新最高（待核验）')
  assert.equal(formatVoucherStatusLabel('pending'), '待审核')
  assert.equal(
    formatSuspiciousReasons('duplicate_order_over_2_users,order_time_mismatch'),
    '同订单被超过2人使用；订单时间与对局时间不重合'
  )
})

test('daily report default range uses Asia/Shanghai business date across UTC boundaries', () => {
  // 2026-12-10 21:15 UTC = 2026-12-11 05:15 Asia/Shanghai (PST 13:15 Dec 10)
  const sample = new Date('2026-12-10T21:15:00.000Z')
  assert.equal(formatShanghaiDate(sample), '2026-12-11')
  assert.deepEqual(getDefaultDailyReportDateRange(sample), ['2026-12-05', '2026-12-11'])
})
