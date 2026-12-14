import type { Venue, VenueUpdateParams } from '@/api/venue'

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

export const buildVenueUpdatePayload = (form: VenueEditForm): VenueUpdateParams => {
  const canToggleStatus = form.originalStatus === 0 || form.originalStatus === 1
  const status = canToggleStatus && (form.status === 0 || form.status === 1) ? form.status : -1
  return {
    venue_id: form.venue_id,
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
    description: String(form.description || '').trim(),
    status
  }
}
