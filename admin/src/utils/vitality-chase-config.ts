export interface ChaseRedeemTier {
  code: string
  name: string
  points_cost: number
  member_days: number
  enabled: boolean
}

export interface VitalityChaseConfig {
  vitality_gate_enabled: boolean
  vitality_gate_effective_at: string
  chase_points_enabled: boolean
  chase_points_effective_at: string
  max_vitality: number
  member_daily_card_enabled: boolean
  checkin_streak_days: number
  checkin_card_valid_days: number
  voucher_upload_deadline_hours: number
  voucher_retention_days: number
  season_qualified_reward: number
  season_rank1_reward: number
  season_rank2_reward: number
  season_rank3_reward: number
  season_rank4_to_10_reward: number
  redeem_tiers: ChaseRedeemTier[]
  updated_at?: string
  updated_by?: number
}

export function createDefaultVitalityChaseConfig(): VitalityChaseConfig {
  return {
    vitality_gate_enabled: false,
    vitality_gate_effective_at: '',
    chase_points_enabled: false,
    chase_points_effective_at: '',
    max_vitality: 3,
    member_daily_card_enabled: true,
    checkin_streak_days: 3,
    checkin_card_valid_days: 3,
    voucher_upload_deadline_hours: 48,
    voucher_retention_days: 90,
    season_qualified_reward: 100,
    season_rank1_reward: 1000,
    season_rank2_reward: 600,
    season_rank3_reward: 400,
    season_rank4_to_10_reward: 200,
    redeem_tiers: [
      { code: 'vip_7d', name: '7天会员', points_cost: 300, member_days: 7, enabled: true },
      { code: 'vip_30d', name: '30天会员', points_cost: 1000, member_days: 30, enabled: true }
    ]
  }
}

function asInt(value: unknown, fallback: number): number {
  const n = Number(value)
  return Number.isFinite(n) ? Math.trunc(n) : fallback
}

function asString(value: unknown, fallback = ''): string {
  return typeof value === 'string' ? value.trim() : fallback
}

export function normalizeVitalityChaseConfig(raw: Record<string, unknown> | null | undefined): VitalityChaseConfig {
  const defaults = createDefaultVitalityChaseConfig()
  const payload = (raw && typeof raw === 'object' && 'config' in raw && raw.config && typeof raw.config === 'object'
    ? raw.config
    : raw) as Record<string, unknown> | undefined

  if (!payload || typeof payload !== 'object') {
    return defaults
  }

  const rawTiers = Array.isArray(payload.redeem_tiers) ? payload.redeem_tiers : defaults.redeem_tiers
  const tiers: ChaseRedeemTier[] = rawTiers
    .filter((item): item is Record<string, unknown> => Boolean(item && typeof item === 'object'))
    .map((item) => ({
      code: asString(item.code),
      name: asString(item.name),
      points_cost: asInt(item.points_cost, 0),
      member_days: asInt(item.member_days, 0),
      enabled: Boolean(item.enabled)
    }))

  return {
    vitality_gate_enabled: Boolean(payload.vitality_gate_enabled),
    vitality_gate_effective_at: asString(payload.vitality_gate_effective_at),
    chase_points_enabled: Boolean(payload.chase_points_enabled),
    chase_points_effective_at: asString(payload.chase_points_effective_at),
    max_vitality: asInt(payload.max_vitality, defaults.max_vitality),
    member_daily_card_enabled:
      payload.member_daily_card_enabled === undefined ? defaults.member_daily_card_enabled : Boolean(payload.member_daily_card_enabled),
    checkin_streak_days: asInt(payload.checkin_streak_days, defaults.checkin_streak_days),
    checkin_card_valid_days: asInt(payload.checkin_card_valid_days, defaults.checkin_card_valid_days),
    voucher_upload_deadline_hours: asInt(payload.voucher_upload_deadline_hours, defaults.voucher_upload_deadline_hours),
    voucher_retention_days: asInt(payload.voucher_retention_days, defaults.voucher_retention_days),
    season_qualified_reward: asInt(payload.season_qualified_reward, defaults.season_qualified_reward),
    season_rank1_reward: asInt(payload.season_rank1_reward, defaults.season_rank1_reward),
    season_rank2_reward: asInt(payload.season_rank2_reward, defaults.season_rank2_reward),
    season_rank3_reward: asInt(payload.season_rank3_reward, defaults.season_rank3_reward),
    season_rank4_to_10_reward: asInt(payload.season_rank4_to_10_reward, defaults.season_rank4_to_10_reward),
    redeem_tiers: tiers.length > 0 ? tiers : defaults.redeem_tiers,
    updated_at: asString(raw?.updated_at),
    updated_by: asInt(raw?.updated_by, 0)
  }
}

export function buildUpdateVitalityChaseConfigPayload(cfg: VitalityChaseConfig): { config: Omit<VitalityChaseConfig, 'updated_at' | 'updated_by'> } {
  return {
    config: {
      vitality_gate_enabled: Boolean(cfg.vitality_gate_enabled),
      vitality_gate_effective_at: asString(cfg.vitality_gate_effective_at),
      chase_points_enabled: Boolean(cfg.chase_points_enabled),
      chase_points_effective_at: asString(cfg.chase_points_effective_at),
      max_vitality: Math.trunc(cfg.max_vitality),
      member_daily_card_enabled: Boolean(cfg.member_daily_card_enabled),
      checkin_streak_days: Math.trunc(cfg.checkin_streak_days),
      checkin_card_valid_days: Math.trunc(cfg.checkin_card_valid_days),
      voucher_upload_deadline_hours: Math.trunc(cfg.voucher_upload_deadline_hours),
      voucher_retention_days: Math.trunc(cfg.voucher_retention_days),
      season_qualified_reward: Math.trunc(cfg.season_qualified_reward),
      season_rank1_reward: Math.trunc(cfg.season_rank1_reward),
      season_rank2_reward: Math.trunc(cfg.season_rank2_reward),
      season_rank3_reward: Math.trunc(cfg.season_rank3_reward),
      season_rank4_to_10_reward: Math.trunc(cfg.season_rank4_to_10_reward),
      redeem_tiers: (cfg.redeem_tiers || []).map((t) => ({
        code: asString(t.code),
        name: asString(t.name),
        points_cost: Math.trunc(t.points_cost),
        member_days: Math.trunc(t.member_days),
        enabled: Boolean(t.enabled)
      }))
    }
  }
}

const RFC3339_REGEX = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?(Z|[+-]\d{2}:\d{2})$/

export function validateVitalityChaseConfig(cfg: VitalityChaseConfig): string {
  if (!Number.isInteger(cfg.max_vitality) || cfg.max_vitality < 1 || cfg.max_vitality > 50) {
    return '活力值上限需为 1 到 50 的整数'
  }
  if (!Number.isInteger(cfg.checkin_streak_days) || cfg.checkin_streak_days < 1 || cfg.checkin_streak_days > 30) {
    return '连续签到天数需为 1 到 30 的整数'
  }
  if (!Number.isInteger(cfg.checkin_card_valid_days) || cfg.checkin_card_valid_days < 1 || cfg.checkin_card_valid_days > 30) {
    return '签到复活卡有效天数需为 1 到 30 的整数'
  }
  if (!Number.isInteger(cfg.voucher_upload_deadline_hours) || cfg.voucher_upload_deadline_hours < 1 || cfg.voucher_upload_deadline_hours > 168) {
    return '凭证上传时限需为 1 到 168 小时'
  }
  if (!Number.isInteger(cfg.voucher_retention_days) || cfg.voucher_retention_days < 1 || cfg.voucher_retention_days > 365) {
    return '凭证截图保留天数需为 1 到 365 天'
  }
  const rewardFields = [
    cfg.season_qualified_reward,
    cfg.season_rank1_reward,
    cfg.season_rank2_reward,
    cfg.season_rank3_reward,
    cfg.season_rank4_to_10_reward
  ]
  if (rewardFields.some((v) => !Number.isInteger(v) || v < 0)) {
    return '赛季追分值奖励不能为负数'
  }
  if (cfg.vitality_gate_effective_at && (!RFC3339_REGEX.test(cfg.vitality_gate_effective_at) || Number.isNaN(Date.parse(cfg.vitality_gate_effective_at)))) {
    return '活力值上线时间格式需为 RFC3339（例如 2026-12-10T00:00:00+08:00）'
  }
  if (cfg.chase_points_effective_at && (!RFC3339_REGEX.test(cfg.chase_points_effective_at) || Number.isNaN(Date.parse(cfg.chase_points_effective_at)))) {
    return '追分值上线时间格式需为 RFC3339（例如 2026-12-10T00:00:00+08:00）'
  }
  if (!Array.isArray(cfg.redeem_tiers) || cfg.redeem_tiers.length === 0) {
    return '请至少配置一个会员兑换档位'
  }
  const seen = new Set<string>()
  for (const tier of cfg.redeem_tiers) {
    const code = asString(tier.code)
    const name = asString(tier.name)
    if (!code || !name) {
      return '兑换档位编码和名称不能为空'
    }
    if (seen.has(code)) {
      return `兑换档位编码重复: ${code}`
    }
    seen.add(code)
    if (!Number.isInteger(tier.points_cost) || tier.points_cost <= 0 || !Number.isInteger(tier.member_days) || tier.member_days <= 0) {
      return `档位 ${name} 的追分值与会员天数必须为正整数`
    }
  }
  return ''
}

export function formatChaseBizTypeLabel(bizType: string): string {
  const map: Record<string, string> = {
    match_pending: '对局刷新最高（待核验）',
    voucher_approve: '开台凭证核验通过',
    voucher_reject: '开台凭证驳回作废',
    voucher_expire: '凭证超时未传作废',
    season_qualified: '赛季达标奖励',
    season_rank: '赛季名次奖励',
    redeem_member: '兑换会员天数',
    admin_adjust: '后台手工调整',
    match_void_clawback: '对局作废扣回',
    voucher_resubmit: '重新提交开台凭证'
  }
  return map[bizType] || bizType
}

export function formatVoucherStatusLabel(status: string): string {
  const map: Record<string, string> = {
    pending: '待审核',
    approved: '已通过',
    rejected: '已驳回'
  }
  return map[status] || status
}

export function formatSuspiciousReasons(raw: string): string {
  if (!raw) return ''
  const map: Record<string, string> = {
    duplicate_order_over_2_users: '同订单被超过2人使用',
    order_time_mismatch: '订单时间与对局时间不重合'
  }
  return raw
    .split(',')
    .map((k) => map[k.trim()] || k.trim())
    .filter(Boolean)
    .join('；')
}

const SHANGHAI_OFFSET_MS = 8 * 60 * 60 * 1000

export function formatShanghaiDate(date: Date = new Date()): string {
  const shifted = new Date(date.getTime() + SHANGHAI_OFFSET_MS)
  const y = shifted.getUTCFullYear()
  const m = String(shifted.getUTCMonth() + 1).padStart(2, '0')
  const d = String(shifted.getUTCDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

export function getDefaultDailyReportDateRange(now: Date = new Date(), spanDays = 7): [string, string] {
  const days = Math.max(1, Math.trunc(spanDays))
  const start = new Date(now.getTime() - (days - 1) * 86400 * 1000)
  return [formatShanghaiDate(start), formatShanghaiDate(now)]
}
