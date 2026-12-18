import request from '@/utils/request'
import {
  buildUpdateVitalityChaseConfigPayload,
  normalizeVitalityChaseConfig,
  type ChaseRedeemTier,
  type VitalityChaseConfig
} from '@/utils/vitality-chase-config'

export { createDefaultVitalityChaseConfig } from '@/utils/vitality-chase-config'
export type { ChaseRedeemTier, VitalityChaseConfig }

export interface AdminChaseVoucherGrantItem {
  grant_id: number
  match_id: number
  game_type: number
  points: number
  status: string
  chase_line_before: number
  chase_line_after: number
  opponent_id: number
  opponent_name: string
}

export interface AdminChaseVoucherItem {
  id: number
  user_id: number
  nickname: string
  match_id: number
  biz_date: string
  venue_id: number
  venue_name: string
  order_no: string
  order_start_at?: string
  order_end_at?: string
  image_urls: string[]
  images_purged: boolean
  status: string
  suspicious: boolean
  suspicious_reasons?: string
  reject_reason?: string
  reviewed_by?: number
  reviewed_at?: string
  total_points: number
  grants: AdminChaseVoucherGrantItem[]
  created_at: string
}

export interface AdminListChaseVouchersResp {
  total: number
  page: number
  page_size: number
  list: AdminChaseVoucherItem[]
}

export interface ReviveCardItem {
  id: number
  card_type: string
  source_key: string
  status: string
  expires_at: string
  used_at?: string
}

export interface ChasePointLogItem {
  id: number
  biz_type: string
  available_change: number
  pending_change: number
  available_after: number
  pending_after: number
  match_id?: number
  season_id?: number
  remark: string
  biz_date: string
  created_at: string
}

export interface ChaseRedemptionItem {
  id: number
  request_no: string
  tier_code: string
  tier_name: string
  points_cost: number
  member_days: number
  member_expires_before?: string
  member_expires_after: string
  created_at: string
}

export interface AdminGetUserVitalityChaseResp {
  user_id: number
  nickname: string
  is_member: boolean
  member_expires_at?: string
  current_vitality: number
  max_vitality: number
  available_points: number
  pending_points: number
  frozen: boolean
  frozen_reason?: string
  cards: ReviveCardItem[]
  log_total: number
  logs: ChasePointLogItem[]
  redemptions: ChaseRedemptionItem[]
}

export interface AdminVitalityChaseDailyRow {
  biz_date: string
  depleted_users: number
  cards_issued: number
  cards_used: number
  pending_points_issued: number
  approved_points: number
  invalidated_points: number
  redeemed_points: number
}

export interface AdminOrderReuseRiskItem {
  order_no: string
  venue_name: string
  reuse_count: number
  user_count: number
}

export interface AdminVitalityChaseDailyReportResp {
  circulating_available_total: number
  circulating_pending_total: number
  season_end_drop_over_300_users: number
  rows: AdminVitalityChaseDailyRow[]
  reused_orders: AdminOrderReuseRiskItem[]
}

export const getVitalityChaseConfig = async (): Promise<VitalityChaseConfig> => {
  const res = await request.get<unknown, Record<string, unknown>>('/api/admin/vitality-chase/config')
  return normalizeVitalityChaseConfig(res)
}

export const updateVitalityChaseConfig = (data: VitalityChaseConfig) => {
  return request.post('/api/admin/vitality-chase/config', buildUpdateVitalityChaseConfigPayload(data))
}

export const listAdminChaseVouchers = (params: {
  page?: number
  page_size?: number
  status?: string
  suspicious?: number
  user_id?: number
  order_no?: string
}): Promise<AdminListChaseVouchersResp> => {
  return request.get('/api/admin/chase-points/vouchers', { params })
}

export const reviewAdminChaseVoucher = (data: {
  voucher_id: number
  action: 'approve' | 'reject'
  reject_reason?: string
}) => {
  return request.post('/api/admin/chase-points/vouchers/review', data)
}

export const getAdminUserVitalityChase = (params: {
  user_id: number
  page?: number
  page_size?: number
}): Promise<AdminGetUserVitalityChaseResp> => {
  return request.get('/api/admin/chase-points/users', { params })
}

export const adjustAdminChasePoints = (data: { user_id: number; delta: number; reason: string }) => {
  return request.post('/api/admin/chase-points/adjust', data)
}

export const freezeAdminChasePoints = (data: { user_id: number; frozen: boolean; reason?: string }) => {
  return request.post('/api/admin/chase-points/freeze', data)
}

export const voidAdminMatchChasePoints = (data: { match_id: number; reason: string }) => {
  return request.post('/api/admin/chase-points/void-match', data)
}

export const getAdminVitalityChaseDailyReport = (params: {
  start_date?: string
  end_date?: string
}): Promise<AdminVitalityChaseDailyReportResp> => {
  return request.get('/api/admin/vitality-chase/daily-report', { params })
}
