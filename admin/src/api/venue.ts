import request from '@/utils/request'

export interface Venue {
  id: number
  name: string
  address: string
  city: string
  district: string
  latitude: number
  longitude: number
  phone: string
  images: string
  business_hours: string
  table_count: number
  price_range: string
  description: string
  status: number
  geo_status: number
  geo_source: string
  owner_user_id: number
  reject_reason: string
  created_at: string
}

export type VenueListScope = 'review' | 'catalog'
export type VenueGeoFilter = '' | 'located' | 'unlocated'

export interface VenueListParams {
  page?: number
  page_size?: number
  status?: number
  scope?: VenueListScope
  city?: string
  keyword?: string
  geo_filter?: VenueGeoFilter
}

export interface VenueListResult {
  code: number
  success: boolean
  message: string
  total: number
  list: Venue[]
}

export interface ReviewParams {
  venue_id: number
  status: number // 1:通过 3:拒绝
  reject_reason?: string
}

export interface VenueRewardConfig {
  enabled: boolean
  popup_enabled: boolean
  reward_days: number
  welcome_reward_enabled: boolean
  welcome_reward_days: number
  start_at: string
  end_at: string
}

export interface VenueRewardRecord {
  id: number
  user_id: number
  user_nickname: string
  user_phone: string
  venue_id: number
  venue_name: string
  reward_days: number
  member_expires_at_before: string
  member_expires_at_after: string
  granted_at: string
}

export interface VenueUpdateParams {
  venue_id: number
  name: string
  city: string
  district?: string
  address: string
  latitude?: number
  longitude?: number
  phone?: string
  images?: string[]
  business_hours?: string
  table_count?: number
  price_range?: string
  description?: string
  status?: number
}

export type VenueCreateItem = Omit<VenueUpdateParams, 'venue_id' | 'status'>

export interface VenueBatchCreateParams {
  status: number // 0:隐藏 1:已发布
  venues: VenueCreateItem[] // 每次最多 100 家
}

export interface VenueBatchCreateResult {
  code: number
  success: boolean
  message: string
  created_count: number
  failures: { index: number; message: string }[] // index 对应请求 venues 的下标
}

// 获取球馆列表（管理员）
export const getVenueList = (params: VenueListParams = {}): Promise<VenueListResult> => {
  return request.get('/api/admin/venue/list', { params })
}

// 获取球馆筛选城市列表（管理员）
export const getVenueCities = (): Promise<{ code: number; success: boolean; message: string; list: string[] }> => {
  return request.get('/api/admin/venue/cities')
}

// 审核球馆
export const reviewVenue = (data: ReviewParams): Promise<{ code: number; success: boolean; message: string }> => {
  return request.post('/api/admin/venue/review', data)
}

// 更新球馆资料（管理员）
export const updateVenue = (data: VenueUpdateParams): Promise<{ code: number; success: boolean; message: string }> => {
  return request.post('/api/admin/venue/update', data)
}

// 录入球馆（管理员），单个录入与 Excel 导入共用
export const batchCreateVenues = (data: VenueBatchCreateParams): Promise<VenueBatchCreateResult> => {
  return request.post('/api/admin/venue/batch-create', data)
}

export const getVenueRewardConfig = (): Promise<{ code: number; success: boolean; message: string } & VenueRewardConfig> => {
  return request.get('/api/admin/venue/reward-config')
}

export const updateVenueRewardConfig = (data: VenueRewardConfig): Promise<{ code: number; success: boolean; message: string }> => {
  return request.post('/api/admin/venue/reward-config', data)
}

export const getVenueRewardRecordList = (
  params: { page?: number; page_size?: number } = {}
): Promise<{ code: number; success: boolean; message: string; total: number; list: VenueRewardRecord[] }> => {
  return request.get('/api/admin/venue/reward-records', { params })
}
