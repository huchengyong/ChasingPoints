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

export const normalizePickedLocation = (result = {}) => {
  const latitude = Number(result?.latitude)
  const longitude = Number(result?.longitude)
  if (!Number.isFinite(latitude) || !Number.isFinite(longitude) || latitude === 0 || longitude === 0) {
    return null
  }

  return {
    latitude,
    longitude,
    name: trimValue(result.name),
    address: trimValue(result.address)
  }
}

const COUNTRY_PREFIX_PATTERN = /^(?:中华人民共和国|中国)\s*/
const DISTRICT_TOKEN_PATTERN = /^[\u4e00-\u9fa5]{1,8}(?:自治县|新区|林区|区|县|市|旗)/
const PROVINCE_SUFFIX_VARIANTS = ['特别行政区', '维吾尔自治区', '壮族自治区', '回族自治区', '自治区', '省', '市']
const CITY_SUFFIX_VARIANTS = ['自治州', '地区', '市', '盟', '州']
const DISTRICT_SUFFIX_VARIANTS = ['自治县', '新区', '林区', '区', '县', '市', '旗']

const stripCountryPrefix = (address = '') => trimValue(address).replace(COUNTRY_PREFIX_PATTERN, '').trim()

const matchRegionOptionPrefix = (text, options = [], { suffixVariants = [], allowBareRoot = false } = {}) => {
  const source = trimValue(text)
  if (!source || !Array.isArray(options)) return null

  const matches = []
  options.forEach((option, index) => {
    const exactName = trimValue(option?.name)
    if (normalizeAreaId(option?.area_id) <= 0 || !exactName) return

    const candidates = [{ text: exactName, priority: 3 }]
    const seen = new Set([exactName])
    const root = normalizeRegionName(exactName)

    if (root) {
      for (const suffix of suffixVariants) {
        const variant = `${root}${suffix}`
        if (!seen.has(variant)) {
          seen.add(variant)
          candidates.push({ text: variant, priority: 2 })
        }
      }
      if (allowBareRoot && root.length >= 2 && !seen.has(root)) {
        seen.add(root)
        candidates.push({ text: root, priority: 1 })
      }
    }

    for (const candidate of candidates) {
      if (source.startsWith(candidate.text)) {
        matches.push({
          index,
          option,
          matchedText: candidate.text,
          priority: candidate.priority
        })
      }
    }
  })

  if (matches.length === 0) return null

  matches.sort((a, b) => (
    b.matchedText.length - a.matchedText.length
    || b.priority - a.priority
    || a.index - b.index
  ))
  return matches[0]
}

const findOtherDistrictIndex = (districts = []) => {
  if (!Array.isArray(districts)) return -1
  return districts.findIndex(item => (
    normalizeAreaId(item?.area_id) > 0 && ['其它区', '其他区'].includes(trimValue(item?.name))
  ))
}

const hasExplicitDistrictToken = (text = '') => DISTRICT_TOKEN_PATTERN.test(trimValue(text))

// 直辖市省级名称不带「市」（如「上海」「上海市」），按长度从长到短匹配才能先去掉完整名称。
export const stripRegionPrefix = (address, regionNames = []) => {
  let rest = stripCountryPrefix(address)
  if (!Array.isArray(regionNames)) return rest

  const candidates = [...new Set(regionNames.map(trimValue))]
    .filter(Boolean)
    .sort((a, b) => b.length - a.length)

  while (candidates.length) {
    const prefix = candidates.find(name => rest.startsWith(name))
    if (!prefix) break
    rest = rest.slice(prefix.length)
    candidates.splice(candidates.indexOf(prefix), 1)
  }

  return rest.trim()
}

export const shouldAutoFillValue = (currentValue = '', lastAutoFilledValue = '') => {
  const current = trimValue(currentValue)
  if (!current) return true

  const lastAuto = trimValue(lastAutoFilledValue)
  return Boolean(lastAuto && current === lastAuto)
}

export const resolvePickedDetailAddress = (picked = {}, regionNames = [], extraPrefixes = []) => {
  const rawAddress = stripCountryPrefix(picked?.address)
  if (!rawAddress) return ''

  const prefixes = [
    ...(Array.isArray(regionNames) ? regionNames : []),
    ...(Array.isArray(extraPrefixes) ? extraPrefixes : [])
  ]
    .map(trimValue)
    .filter(Boolean)

  if (prefixes.length === 0) return rawAddress

  const stripped = stripRegionPrefix(rawAddress, prefixes)
  return stripped || trimValue(picked?.name) || rawAddress
}

export const resolveRegionFromAddress = async (address = '', loadOptions) => {
  if (typeof loadOptions !== 'function') return null

  const cleaned = stripCountryPrefix(address)
  if (!cleaned) return null

  const provinces = await loadOptions(0)
  const provinceMatch = matchRegionOptionPrefix(cleaned, provinces, {
    suffixVariants: PROVINCE_SUFFIX_VARIANTS,
    allowBareRoot: true
  })
  if (!provinceMatch) return null

  let rest = cleaned.slice(provinceMatch.matchedText.length).trim()
  const matchedPrefixes = [provinceMatch.option.name, provinceMatch.matchedText]

  const cities = await loadOptions(provinceMatch.option.area_id)
  const cityMatch = matchRegionOptionPrefix(rest, cities, {
    suffixVariants: CITY_SUFFIX_VARIANTS,
    allowBareRoot: true
  })

  let cityIndex = -1
  let cityOption = null
  if (cityMatch) {
    cityIndex = cityMatch.index
    cityOption = cityMatch.option
    rest = rest.slice(cityMatch.matchedText.length).trim()
    matchedPrefixes.push(cityOption.name, cityMatch.matchedText)
  } else {
    cityIndex = findRegionOptionIndex(cities, provinceMatch.option.name)
    if (cityIndex === -1) return null
    cityOption = cities[cityIndex]
    matchedPrefixes.push(cityOption.name)
    if (rest.startsWith('市辖区')) {
      rest = rest.slice('市辖区'.length).trim()
      matchedPrefixes.push('市辖区')
    }
  }

  const districts = await loadOptions(cityOption.area_id)
  const hasValidDistrict = Array.isArray(districts) && districts.some(item => normalizeAreaId(item?.area_id) > 0)
  if (!hasValidDistrict) {
    return {
      indexes: [provinceMatch.index, cityIndex, 0],
      matchedPrefixes: [...new Set(matchedPrefixes.filter(Boolean))]
    }
  }

  const districtMatch = matchRegionOptionPrefix(rest, districts, {
    suffixVariants: DISTRICT_SUFFIX_VARIANTS,
    allowBareRoot: false
  })
  if (districtMatch) {
    matchedPrefixes.push(districtMatch.option.name, districtMatch.matchedText)
    return {
      indexes: [provinceMatch.index, cityIndex, districtMatch.index],
      matchedPrefixes: [...new Set(matchedPrefixes.filter(Boolean))]
    }
  }

  return {
    indexes: null,
    partialIndexes: [provinceMatch.index, cityIndex],
    districts,
    matchedPrefixes: [...new Set(matchedPrefixes.filter(Boolean))],
    remainingAddress: rest
  }
}

export const resolveLocationRegion = async ({ address = '', latitude, longitude } = {}, { loadOptions, reverseGeocode } = {}) => {
  if (typeof loadOptions !== 'function') return null

  try {
    let addressResult = null
    if (trimValue(address)) {
      addressResult = await resolveRegionFromAddress(address, loadOptions)
      if (addressResult?.indexes) {
        return {
          indexes: addressResult.indexes,
          matchedPrefixes: addressResult.matchedPrefixes || []
        }
      }
    }

    let geoRes = null
    const coords = normalizePickedLocation({ latitude, longitude })
    if (coords && typeof reverseGeocode === 'function') {
      geoRes = await Promise.resolve(reverseGeocode(coords)).catch(() => null)
      if (geoRes?.success) {
        const indexes = await resolveRegionIndexesByNames(geoRes, loadOptions)
        if (indexes) {
          return {
            indexes,
            matchedPrefixes: [...new Set([geoRes.province, geoRes.city, geoRes.district].map(trimValue).filter(Boolean))]
          }
        }

        if (trimValue(geoRes.district)) {
          const provinces = await loadOptions(0)
          const provinceIndex = findRegionOptionIndex(provinces, geoRes.province)
          if (provinceIndex !== -1) {
            const cities = await loadOptions(provinces[provinceIndex].area_id)
            const cityIndex = findRegionOptionIndex(cities, trimValue(geoRes.city) || trimValue(geoRes.province))
            if (cityIndex !== -1) {
              const districts = await loadOptions(cities[cityIndex].area_id)
              const otherIndex = findOtherDistrictIndex(districts)
              if (otherIndex !== -1) {
                return {
                  indexes: [provinceIndex, cityIndex, otherIndex],
                  matchedPrefixes: [...new Set([
                    provinces[provinceIndex].name,
                    cities[cityIndex].name,
                    geoRes.province,
                    geoRes.city,
                    geoRes.district
                  ].map(trimValue).filter(Boolean))]
                }
              }
            }
          }
        }
      }
    }

    if (addressResult?.partialIndexes) {
      const otherIndex = findOtherDistrictIndex(addressResult.districts)
      if (otherIndex !== -1 && (trimValue(geoRes?.district) || hasExplicitDistrictToken(addressResult.remainingAddress))) {
        return {
          indexes: [addressResult.partialIndexes[0], addressResult.partialIndexes[1], otherIndex],
          matchedPrefixes: addressResult.matchedPrefixes || []
        }
      }
    }

    return null
  } catch {
    return null
  }
}

export const buildVenueSubmitPayload = (form = {}) => {
  const payload = {
    name: trimValue(form.name),
    city: trimValue(form.city),
    district: trimValue(form.district),
    address: trimValue(form.address)
  }
  const location = normalizePickedLocation(form.location)
  if (location) {
    payload.latitude = location.latitude
    payload.longitude = location.longitude
  }
  return payload
}

// 球馆页只有在常玩球馆奖励可领取时才提VIP，否则只说明普通审核流程。
export const resolveVenueSubmitIntro = (rewardStatus = {}) => {
  if (isFavoriteVenueRewardClaimable(rewardStatus)) {
    return {
      title: `免费领取 ${formatRewardDuration(rewardStatus.reward_days || 30)}`,
      desc: '填写球馆真实的位置信息，审核通过后会自动发放VIP。虚假信息将不予通过。',
      sectionTip: '请填写球馆名称、地区和详细地址，审核通过后会自动发放VIP。'
    }
  }

  return {
    title: '提交常去球馆',
    desc: '填写球馆真实的位置信息，审核通过后会展示给附近球友。虚假信息将不予通过。',
    sectionTip: '请填写球馆名称、地区和详细地址，审核通过后会展示给附近球友。'
  }
}

export const resolveVenueSubmitCopy = (missingRequiredLabels = [], rewardStatus = {}) => {
  if (missingRequiredLabels.length > 0) {
    return {
      title: `还有 ${missingRequiredLabels.length} 项未填写`,
      tip: `请先填写：${missingRequiredLabels.join('、')}`
    }
  }

  return {
    title: '确认常玩球馆后提交',
    tip: isFavoriteVenueRewardClaimable(rewardStatus)
      ? `首次有效补充并审核通过，送 ${formatRewardDuration(rewardStatus.reward_days || 30)}。`
      : '审核通过后会展示给附近球友。'
  }
}
