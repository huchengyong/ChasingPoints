import type { Venue, VenueCreateItem, VenueGeoFilter, VenueListParams, VenueListScope, VenueRewardConfig, VenueUpdateParams } from '@/api/venue'

export interface VenueEditForm {
  venue_id: number
  name: string
  city: string
  district: string
  address: string
  latitude: number
  longitude: number
  phone: string
  imagesText: string
  business_hours: string
  table_count: number
  price_range: string
  description: string
  status: number
  originalStatus: number
}

const IMAGE_URL_PATTERN = /^(https?:\/\/|\/)/

export const parseVenueImages = (raw: string | string[] | undefined | null): string[] => {
  if (Array.isArray(raw)) {
    return raw.map((item) => String(item || '').trim()).filter(Boolean)
  }
  const text = String(raw || '').trim()
  if (!text) return []
  try {
    const parsed = JSON.parse(text)
    if (!Array.isArray(parsed)) return []
    return parsed.map((item) => String(item || '').trim()).filter(Boolean)
  } catch {
    return []
  }
}

export const parseImageLines = (imagesText: string): string[] => {
  const seen = new Set<string>()
  const result: string[] = []
  for (const raw of String(imagesText || '').split(/\r?\n/)) {
    const item = raw.trim()
    if (!item || seen.has(item)) continue
    seen.add(item)
    result.push(item)
  }
  return result
}

export const createEmptyVenueForm = (): VenueEditForm => ({
  venue_id: 0,
  name: '',
  city: '',
  district: '',
  address: '',
  latitude: 0,
  longitude: 0,
  phone: '',
  imagesText: '',
  business_hours: '',
  table_count: 0,
  price_range: '',
  description: '',
  status: 1,
  originalStatus: 1
})

export const venueToEditForm = (venue: Venue): VenueEditForm => {
  const images = parseVenueImages(venue.images)
  return {
    venue_id: venue.id,
    name: venue.name || '',
    city: venue.city || '',
    district: venue.district || '',
    address: venue.address || '',
    latitude: Number(venue.latitude) || 0,
    longitude: Number(venue.longitude) || 0,
    phone: venue.phone || '',
    imagesText: images.join('\n'),
    business_hours: venue.business_hours || '',
    table_count: Number(venue.table_count) || 0,
    price_range: venue.price_range || '',
    description: venue.description || '',
    status: venue.status,
    originalStatus: venue.status
  }
}

export const validateVenueEditForm = (form: VenueEditForm): string => {
  const name = String(form.name || '').trim()
  const city = String(form.city || '').trim()
  const district = String(form.district || '').trim()
  const address = String(form.address || '').trim()
  const phone = String(form.phone || '').trim()
  const businessHours = String(form.business_hours || '').trim()
  const priceRange = String(form.price_range || '').trim()
  const description = String(form.description || '').trim()

  if (!name || name.length > 128) return '球馆名称需在 1-128 个字符以内'
  if (!city || city.length > 64) return '城市需在 1-64 个字符以内'
  if (district.length > 64) return '区域不能超过 64 个字符'
  if (!address || address.length > 256) return '详细地址需在 1-256 个字符以内'
  if (phone.length > 32) return '联系电话不能超过 32 个字符'
  if (businessHours.length > 128) return '营业时间不能超过 128 个字符'
  if (priceRange.length > 64) return '价格区间不能超过 64 个字符'
  if (description.length > 2000) return '球馆简介不能超过 2000 个字符'

  const tableCount = Number(form.table_count)
  if (!Number.isInteger(tableCount) || tableCount < 0 || tableCount > 1000) {
    return '球桌数量需在 0-1000 之间的整数'
  }

  const lat = Number(form.latitude)
  const lng = Number(form.longitude)
  if (!Number.isFinite(lat) || !Number.isFinite(lng)) {
    return '经纬度格式无效'
  }
  if ((lat === 0) !== (lng === 0)) {
    return '经纬度必须同时填写或同时留空'
  }
  if (lat !== 0 && (lat < 3.8 || lat > 53.6 || lng < 73.4 || lng > 135.1)) {
    return '经纬度不在有效服务范围内'
  }

  const images = parseImageLines(form.imagesText)
  if (images.length > 9) {
    return '球馆图片最多支持 9 张'
  }
  for (const img of images) {
    if (img.length > 512 || !IMAGE_URL_PATTERN.test(img)) {
      return '图片地址须为 http(s):// 或 / 开头的路径，且不超过 512 字符'
    }
  }

  return ''
}

export const buildVenueCreateItem = (form: VenueEditForm): VenueCreateItem => ({
  name: String(form.name || '').trim(),
  city: String(form.city || '').trim(),
  district: String(form.district || '').trim(),
  address: String(form.address || '').trim(),
  latitude: Number(form.latitude) || 0,
  longitude: Number(form.longitude) || 0,
  phone: String(form.phone || '').trim(),
  images: parseImageLines(form.imagesText),
  business_hours: String(form.business_hours || '').trim(),
  table_count: Math.trunc(Number(form.table_count) || 0),
  price_range: String(form.price_range || '').trim(),
  description: String(form.description || '').trim()
})

export const buildVenueUpdatePayload = (form: VenueEditForm): VenueUpdateParams => {
  const canToggleStatus = form.originalStatus === 0 || form.originalStatus === 1
  const status = canToggleStatus && (form.status === 0 || form.status === 1) ? form.status : -1
  return { venue_id: form.venue_id, ...buildVenueCreateItem(form), status }
}

const DATETIME_LOCAL_PATTERN = /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}(:\d{2})?$/

const parseRewardTime = (raw?: string): Date | null => {
  const text = String(raw || '').trim()
  if (!text) return null
  const normalized = DATETIME_LOCAL_PATTERN.test(text) ? `${text.replace(' ', 'T')}+08:00` : text
  const parsed = new Date(normalized)
  return Number.isNaN(parsed.getTime()) ? null : parsed
}

export const isVenueRewardConfigActive = (
  config: VenueRewardConfig | null | undefined,
  now: Date = new Date()
): boolean => {
  if (!config || !config.enabled) return false
  const startAt = parseRewardTime(config.start_at)
  if (startAt && now < startAt) return false
  const endAt = parseRewardTime(config.end_at)
  if (endAt && now > endAt) return false
  return true
}

export const buildVenueApproveConfirmMessage = (
  venueName: string,
  config: VenueRewardConfig | null | undefined,
  now: Date = new Date()
): string => {
  const generic = `确定要通过"${venueName}"的审核吗？若常玩球馆奖励活动生效，将自动给提交人发放 VIP（以奖励配置为准）。`
  if (config == null) return generic
  if (!isVenueRewardConfigActive(config, now)) {
    return `确定要通过"${venueName}"的审核吗？当前常玩球馆奖励未生效，不会发放 VIP。`
  }
  const rewardDays = Number(config.reward_days)
  if (Number.isFinite(rewardDays) && rewardDays > 0) {
    return `确定要通过"${venueName}"的审核吗？若提交人未领过常玩球馆奖励，将自动发放 ${rewardDays} 天 VIP。`
  }
  return generic
}

// 拒绝原因会原样展示给提交球馆的用户（「常玩球馆未通过」），所以按写给用户看的口吻写。
export const VENUE_REJECT_REASONS = [
  '球馆名称与门头招牌不一致',
  '详细地址不完整，请补充门牌号或楼层',
  '定位与实际地址不符',
  '该球馆已收录，无需重复提交',
  '该地点不是台球馆',
  '球馆已停业或搬迁',
  '无法核实该球馆信息'
]

export const VENUE_REJECT_REASON_MAX_LENGTH = 200

export const splitVenueRejectReason = (text: string): string[] =>
  text.split('；').map((part) => part.trim()).filter(Boolean)

/** 点选常用原因：没选过就追加，选过就去掉；手写的内容保留。 */
export const toggleVenueRejectReason = (text: string, reason: string): string => {
  const parts = splitVenueRejectReason(text)
  const next = parts.includes(reason) ? parts.filter((part) => part !== reason) : [...parts, reason]
  return next.join('；')
}

export const VENUE_STATUS_META: Record<number, { label: string; type: 'success' | 'warning' | 'danger' | 'info' }> = {
  0: { label: '隐藏', type: 'info' },
  1: { label: '已发布', type: 'success' },
  2: { label: '待审核', type: 'warning' },
  3: { label: '已拒绝', type: 'danger' }
}

export const getVenueStatusLabel = (status: number): string => VENUE_STATUS_META[status]?.label || '未知'
export const getVenueStatusType = (status: number): 'success' | 'warning' | 'danger' | 'info' =>
  VENUE_STATUS_META[status]?.type || 'info'

export interface VenueListQueryInput {
  page: number
  pageSize: number
  scope?: VenueListScope
  status?: number
  city?: string
  keyword?: string
  geoFilter?: VenueGeoFilter
}

export const buildVenueListQueryParams = (input: VenueListQueryInput): VenueListParams => {
  const params: VenueListParams = {
    page: input.page,
    page_size: input.pageSize
  }
  if (input.scope) params.scope = input.scope
  if (input.status !== undefined && input.status !== -1) params.status = input.status
  const city = String(input.city || '').trim()
  if (city) params.city = city
  const keyword = String(input.keyword || '').trim()
  if (keyword) params.keyword = keyword
  if (input.geoFilter) params.geo_filter = input.geoFilter
  return params
}

export const parseVenueListRouteQuery = (
  query: Record<string, unknown> = {}
): { keyword: string; status: number } => {
  const rawKeyword = Array.isArray(query.keyword) ? query.keyword[0] : query.keyword
  const rawStatus = Array.isArray(query.status) ? query.status[0] : query.status
  const keyword = typeof rawKeyword === 'string' ? rawKeyword.trim() : ''
  const parsedStatus =
    typeof rawStatus === 'string' || typeof rawStatus === 'number'
      ? Number.parseInt(String(rawStatus), 10)
      : Number.NaN
  const status = parsedStatus === -1 || parsedStatus === 0 || parsedStatus === 1 ? parsedStatus : 1
  return { keyword, status }
}
