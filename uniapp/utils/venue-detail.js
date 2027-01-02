export const hasValidVenueCoordinate = (venue = {}) => {
  const lat = Number(venue?.latitude)
  const lng = Number(venue?.longitude)
  return Number.isFinite(lat) && Number.isFinite(lng) && lat !== 0 && lng !== 0
}

export const parseVenueDetailOptions = (options = {}) => {
  const venueId = Number.parseInt(options?.id || options?.venue_id || '0', 10) || 0
  const lat = Number.parseFloat(options?.lat ?? options?.latitude ?? '')
  const lng = Number.parseFloat(options?.lng ?? options?.longitude ?? '')
  const hasCoords = Number.isFinite(lat) && Number.isFinite(lng) && lat !== 0 && lng !== 0
  return {
    venueId,
    latitude: hasCoords ? lat : 0,
    longitude: hasCoords ? lng : 0
  }
}

export const buildVenueDetailUrl = (venueId, coords = {}) => {
  const id = Number.parseInt(venueId, 10) || 0
  const lat = Number(coords?.latitude)
  const lng = Number(coords?.longitude)
  if (Number.isFinite(lat) && Number.isFinite(lng) && lat !== 0 && lng !== 0) {
    return `/subPages/venue/detail?id=${id}&lat=${lat}&lng=${lng}`
  }
  return `/subPages/venue/detail?id=${id}`
}

export const buildVenueDetailQuery = (venueId, coords = {}) => {
  const query = { venue_id: Number.parseInt(venueId, 10) || 0 }
  const lat = Number(coords?.latitude)
  const lng = Number(coords?.longitude)
  if (Number.isFinite(lat) && Number.isFinite(lng) && lat !== 0 && lng !== 0) {
    query.latitude = lat
    query.longitude = lng
  }
  return query
}

export const formatVenueDistance = (meters) => {
  const value = Number(meters)
  if (!Number.isFinite(value) || value <= 0) return ''
  if (value < 1000) return `${Math.round(value)}m`
  return `${(value / 1000).toFixed(1)}km`
}

export const formatVenueRegion = (venue = {}) => {
  const city = String(venue?.city || '').trim()
  const district = String(venue?.district || '').trim()
  if (city && district && city !== district) {
    return `${city} · ${district}`
  }
  return city || district
}

export const formatVenueFullAddress = (venue = {}) => {
  const city = String(venue?.city || '').trim()
  const district = String(venue?.district || '').trim()
  const address = String(venue?.address || '').trim()
  if (!address) {
    return `${city}${district && district !== city ? district : ''}`
  }
  const parts = []
  if (city && !address.startsWith(city)) {
    parts.push(city)
  }
  if (district && district !== city && !address.includes(district)) {
    parts.push(district)
  }
  parts.push(address)
  return parts.join('')
}

export const buildVenueHighlights = (venue = {}) => {
  const items = []
  const tableCount = Number(venue?.table_count) || 0
  if (tableCount > 0) {
    items.push({ key: 'tables', label: `${tableCount} 台球桌` })
  }
  const priceRange = String(venue?.price_range || '').trim()
  if (priceRange) {
    items.push({ key: 'price', label: priceRange })
  }
  const businessHours = String(venue?.business_hours || '').trim()
  if (businessHours) {
    items.push({ key: 'hours', label: businessHours })
  }
  return items
}

export const buildVenueFeedbackPrefill = ({ venueName = '' } = {}) => {
  const name = String(venueName || '').trim()
  if (!name) return ''
  return `【球馆信息纠错】球馆：${name}\n需更正的内容：`
}

export const buildVenueFeedbackUrl = (venue = {}) => {
  const id = Number.parseInt(venue?.id, 10) || 0
  const name = String(venue?.name || '').trim()
  if (!name) {
    return '/subPages/help/feedback'
  }
  if (id > 0) {
    return `/subPages/help/feedback?category=feedback&target_type=venue&target_id=${id}&venue_name=${encodeURIComponent(name)}`
  }
  return `/subPages/help/feedback?category=feedback&venue_name=${encodeURIComponent(name)}`
}

export const buildVenueShareSummary = (venue = {}) => {
  const name = String(venue?.name || '').trim()
  if (!name) return '追分 · 发现身边好球馆'
  const region = formatVenueRegion(venue)
  const address = formatVenueFullAddress(venue)
  const lines = [region ? `${name}（${region}）` : name]
  if (address) lines.push(`地址：${address}`)
  if (venue?.business_hours) lines.push(`营业时间：${String(venue.business_hours).trim()}`)
  return lines.join('\n')
}
