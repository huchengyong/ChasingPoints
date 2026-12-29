import { formatRewardDuration, isFavoriteVenueRewardClaimable } from './favorite-venue-reward.js'

const trimValue = (value) => (typeof value === 'string' ? value.trim() : '')
const normalizeAreaId = (value) => {
  const areaId = Number(value)
  return Number.isFinite(areaId) && areaId > 0 ? areaId : 0
}
const REGION_SUFFIXES = ['特别行政区', '维吾尔自治区', '壮族自治区', '回族自治区', '自治区', '自治州', '地区', '省', '市', '盟', '区', '县']

export const normalizeRegionName = (name) => {
  const trimmed = trimValue(name)
  if (!trimmed) return ''
  for (const suffix of REGION_SUFFIXES) {
    if (trimmed.endsWith(suffix) && trimmed.length > suffix.length) {
      return trimmed.slice(0, -suffix.length)
    }
  }
  return trimmed
}

export const findRegionOptionIndex = (options = [], name = '') => {
  const target = trimValue(name)
  if (!target || !Array.isArray(options)) return -1

  const exactIndex = options.findIndex(item => normalizeAreaId(item?.area_id) > 0 && trimValue(item?.name) === target)
  if (exactIndex !== -1) return exactIndex

  const normalizedTarget = normalizeRegionName(target)
  if (!normalizedTarget) return -1

  return options.findIndex(item => (
    normalizeAreaId(item?.area_id) > 0 && normalizeRegionName(item?.name) === normalizedTarget
  ))
}

// 高德对直辖市返回空 city，而 dou_area 的二级是「北京市」，所以 city 为空时用省名匹配城市。
export const resolveRegionIndexesByNames = async ({ province, city, district } = {}, loadOptions) => {
  if (typeof loadOptions !== 'function') return null

  const provinces = await loadOptions(0)
  const provinceIndex = findRegionOptionIndex(provinces, province)
  if (provinceIndex === -1) return null

  const provinceOption = provinces[provinceIndex]
  const cities = await loadOptions(provinceOption.area_id)
  const cityIndex = findRegionOptionIndex(cities, trimValue(city) || trimValue(province))
  if (cityIndex === -1) return null

  const cityOption = cities[cityIndex]
  const districts = await loadOptions(cityOption.area_id)
  const hasValidDistrict = Array.isArray(districts) && districts.some(item => normalizeAreaId(item?.area_id) > 0)
  if (!hasValidDistrict) {
    return [provinceIndex, cityIndex, 0]
  }

  const districtIndex = findRegionOptionIndex(districts, district)
  if (districtIndex === -1) return null

  return [provinceIndex, cityIndex, districtIndex]
}

export const buildVenueRegionSelection = (areaPath = []) => {
  const normalizedPath = Array.isArray(areaPath)
    ? areaPath.filter(item => item && trimValue(item.name))
    : []
  const names = normalizedPath.map(item => trimValue(item.name)).filter(Boolean)

  return {
    areaIds: normalizedPath.map(item => normalizeAreaId(item.area_id)).filter(Boolean),
    regionText: names.join(' '),
    city: names[1] || '',
    district: names[2] || ''
  }
}

// 球馆坐标取提交人的当前位置，误差过大会让后来的人在店里也签不了到（签到限 300 米）。
export const MAX_VENUE_LOCATION_ERROR_METERS = 100

// onSiteLocation 是用户在店内提交时的位置，只有微信小程序会传。
export const buildVenueSubmitPayload = (form = {}, onSiteLocation = null) => ({
  name: trimValue(form.name),
  city: trimValue(form.city),
  district: trimValue(form.district),
  address: trimValue(form.address),
  ...(onSiteLocation
    ? { latitude: onSiteLocation.latitude, longitude: onSiteLocation.longitude, on_site: true }
    : {})
})

// 球馆页只有在常玩球馆奖励可领取时才提VIP，否则只说明普通审核流程。
export const resolveVenueSubmitIntro = (rewardStatus = {}, { requiresOnSite = false } = {}) => {
  const requirement = requiresOnSite
    ? '请在球馆里提交，你当时的位置会保存为球馆坐标'
    : '填写球馆真实的位置信息'
  if (isFavoriteVenueRewardClaimable(rewardStatus)) {
    return {
      title: `免费领取 ${formatRewardDuration(rewardStatus.reward_days || 30)}`,
      desc: `${requirement}，审核通过后会自动发放VIP。虚假信息将不予通过。`
    }
  }

  return {
    title: '',
    desc: `${requirement}，审核通过后会展示给附近球友。虚假信息将不予通过。`
  }
}

export const resolveVenueSubmitCopy = (missingRequiredLabels = []) => {
  if (missingRequiredLabels.length > 0) {
    return {
      title: `未填：${missingRequiredLabels.join('、')}`,
      tip: ''
    }
  }

  return {
    title: '',
    tip: ''
  }
}
