import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { readPagesJson } from './helpers/pages-json.mjs'

import {
  buildVenueRegionSelection,
  buildVenueSubmitPayload,
  findRegionOptionIndex,
  normalizePickedLocation,
  normalizeRegionName,
  resolveLocationRegion,
  resolvePickedDetailAddress,
  resolveRegionFromAddress,
  resolveRegionIndexesByNames,
  resolveVenueSubmitCopy,
  resolveVenueSubmitIntro,
  shouldAutoFillValue,
  stripRegionPrefix
} from '../utils/venue-submit.js'

test('buildVenueSubmitPayload only keeps basic venue fields', () => {
  const payload = buildVenueSubmitPayload({
    name: '  星轨台球  ',
    city: ' 深圳 ',
    district: ' 南山区 ',
    address: ' 科苑路 8 号 ',
    phone: '13800138000',
    business_hours: '10:00-23:00',
    table_count: '18',
    price_range: '30-60 元/小时',
    description: '社区球房'
  })

  assert.deepEqual(payload, {
    name: '星轨台球',
    city: '深圳',
    district: '南山区',
    address: '科苑路 8 号'
  })
})

test('buildVenueSubmitPayload adds picked coordinates when location is valid', () => {
  const payload = buildVenueSubmitPayload({
    name: '星轨台球',
    city: '上海市',
    district: '浦东新区',
    address: '世纪大道 100 号',
    location: { latitude: '31.234583', longitude: 121.507572, name: '星轨台球', address: '上海市浦东新区世纪大道100号' }
  })

  assert.deepEqual(payload, {
    name: '星轨台球',
    city: '上海市',
    district: '浦东新区',
    address: '世纪大道 100 号',
    latitude: 31.234583,
    longitude: 121.507572
  })
})

test('buildVenueSubmitPayload drops invalid picked coordinates', () => {
  const base = {
    name: '星轨台球',
    city: '上海市',
    district: '浦东新区',
    address: '世纪大道 100 号'
  }
  const expected = { ...base }

  assert.deepEqual(buildVenueSubmitPayload({ ...base, location: null }), expected)
  assert.deepEqual(buildVenueSubmitPayload({ ...base, location: { latitude: 0, longitude: 0 } }), expected)
  assert.deepEqual(buildVenueSubmitPayload({ ...base, location: { latitude: 'abc', longitude: 'abc' } }), expected)
})

test('normalizePickedLocation only keeps finite non-zero coordinates', () => {
  assert.deepEqual(
    normalizePickedLocation({ name: ' 星轨台球 ', address: ' 世纪大道100号 ', latitude: '31.234583', longitude: 121.507572 }),
    { latitude: 31.234583, longitude: 121.507572, name: '星轨台球', address: '世纪大道100号' }
  )
  assert.equal(normalizePickedLocation(null), null)
  assert.equal(normalizePickedLocation({ latitude: 0, longitude: 121.5 }), null)
  assert.equal(normalizePickedLocation({ latitude: 31.2, longitude: 0 }), null)
  assert.equal(normalizePickedLocation({ latitude: 'abc', longitude: 121.5 }), null)
})

test('stripRegionPrefix removes the leading region names once each', () => {
  assert.equal(
    stripRegionPrefix('上海市浦东新区世纪大道100号', ['上海市', '上海市', '浦东新区']),
    '世纪大道100号'
  )
  assert.equal(
    stripRegionPrefix('广东省深圳市南山区科苑路8号', ['广东省', '深圳市', '南山区']),
    '科苑路8号'
  )
  assert.equal(stripRegionPrefix('科苑路8号', ['广东省', '深圳市', '南山区']), '科苑路8号')
})

test('stripRegionPrefix prefers longer region names for municipalities', () => {
  const shanghai = ['上海', '上海市', '浦东新区']
  const beijing = ['北京', '北京市', '朝阳区']

  assert.equal(stripRegionPrefix('上海市浦东新区世纪大道100号', shanghai), '世纪大道100号')
  assert.equal(stripRegionPrefix('北京市朝阳区建国路88号', beijing), '建国路88号')
  assert.equal(stripRegionPrefix('浦东新区世纪大道100号', shanghai), '世纪大道100号')
  assert.equal(stripRegionPrefix('上海市浦东新区世纪大道100号', []), '上海市浦东新区世纪大道100号')
})

test('resolveVenueSubmitCopy guides missing fields and omits duplicate reward tip when ready', () => {
  assert.deepEqual(resolveVenueSubmitCopy([], { enabled: true, reward_days: 30, status: 'not_started' }), {
    title: '确认常玩球馆后提交',
    tip: ''
  })

  assert.deepEqual(resolveVenueSubmitCopy([]), {
    title: '确认常玩球馆后提交',
    tip: ''
  })

  assert.deepEqual(resolveVenueSubmitCopy([], { enabled: true, reward_days: 30, status: 'reward_granted' }), {
    title: '确认常玩球馆后提交',
    tip: ''
  })

  assert.deepEqual(resolveVenueSubmitCopy(['球馆名称', '详细地址'], { enabled: true, reward_days: 30 }), {
    title: '还有 2 项未填写',
    tip: '请先填写：球馆名称、详细地址'
  })
})

test('resolveVenueSubmitIntro uses the configured reward duration only when claimable', () => {
  const claimable = resolveVenueSubmitIntro({ enabled: true, reward_days: 14, status: 'not_started' })
  assert.equal(claimable.title, '免费领取 14 天VIP')
  assert.match(claimable.desc, /VIP/)
  assert.equal('sectionTip' in claimable, false)

  assert.equal(resolveVenueSubmitIntro({ enabled: false, reward_days: 30, status: 'not_started' }).title, '提交常去球馆')
  assert.doesNotMatch(resolveVenueSubmitIntro({ enabled: true, reward_days: 30, status: 'reward_granted' }).desc, /VIP/)
})

test('buildVenueRegionSelection maps province city district path into display and payload fields', () => {
  const selection = buildVenueRegionSelection([
    { area_id: 19, name: '广东省' },
    { area_id: 321, name: '深圳市' },
    { area_id: 2723, name: '南山区' }
  ])

  assert.deepEqual(selection, {
    areaIds: [19, 321, 2723],
    regionText: '广东省 深圳市 南山区',
    city: '深圳市',
    district: '南山区'
  })
})

test('buildVenueRegionSelection keeps city when district is absent', () => {
  const selection = buildVenueRegionSelection([
    { area_id: 1, name: '北京' },
    { area_id: 36, name: '北京市' }
  ])

  assert.deepEqual(selection, {
    areaIds: [1, 36],
    regionText: '北京 北京市',
    city: '北京市',
    district: ''
  })
})

test('normalizeRegionName strips administrative suffixes once while keeping root name', () => {
  assert.equal(normalizeRegionName(' 广东省 '), '广东')
  assert.equal(normalizeRegionName('广西壮族自治区'), '广西')
  assert.equal(normalizeRegionName('香港特别行政区'), '香港')
  assert.equal(normalizeRegionName('延边朝鲜族自治州'), '延边朝鲜族')
  assert.equal(normalizeRegionName('市'), '市')
})

test('findRegionOptionIndex matches exact names first and falls back to normalized names', () => {
  const options = [
    { area_id: 0, name: '暂无数据' },
    { area_id: 1, name: '北京' },
    { area_id: 19, name: '广东省' }
  ]

  assert.equal(findRegionOptionIndex(options, '暂无数据'), -1)
  assert.equal(findRegionOptionIndex(options, '北京'), 1)
  assert.equal(findRegionOptionIndex(options, '北京市'), 1)
  assert.equal(findRegionOptionIndex(options, '广东'), 2)
})

test('resolveRegionIndexesByNames resolves municipality, standard province, missing district, and no-district cases', async () => {
  const areaTree = {
    0: [
      { area_id: 1, name: '北京' },
      { area_id: 19, name: '广东省' }
    ],
    1: [{ area_id: 36, name: '北京市' }],
    36: [
      { area_id: 37, name: '东城区' },
      { area_id: 38, name: '朝阳区' }
    ],
    19: [
      { area_id: 231, name: '深圳市' },
      { area_id: 246, name: '东莞市' }
    ],
    231: [
      { area_id: 2100, name: '罗湖区' },
      { area_id: 2101, name: '南山区' }
    ],
    246: [{ area_id: 0, name: '暂无下级地区' }]
  }
  const loadOptions = async (parentId) => areaTree[parentId] || []

  assert.deepEqual(
    await resolveRegionIndexesByNames({ province: '北京市', city: '', district: '东城区' }, loadOptions),
    [0, 0, 0]
  )
  assert.deepEqual(
    await resolveRegionIndexesByNames({ province: '广东省', city: '深圳市', district: '南山区' }, loadOptions),
    [1, 0, 1]
  )
  assert.equal(
    await resolveRegionIndexesByNames({ province: '广东省', city: '深圳市', district: '不存在区' }, loadOptions),
    null
  )
  assert.deepEqual(
    await resolveRegionIndexesByNames({ province: '广东省', city: '东莞市', district: '南城街道' }, loadOptions),
    [1, 1, 0]
  )
  assert.equal(
    await resolveRegionIndexesByNames({ province: '不存在省', city: '某市', district: '某区' }, loadOptions),
    null
  )
})

const createExtendedAreaLoader = () => {
  const areaTree = {
    0: [
      { area_id: 1, name: '北京' },
      { area_id: 9, name: '上海' },
      { area_id: 11, name: '浙江省' },
      { area_id: 19, name: '广东省' },
      { area_id: 31, name: '新疆维吾尔自治区' }
    ],
    1: [{ area_id: 36, name: '北京市' }],
    36: [
      { area_id: 37, name: '东城区' },
      { area_id: 38, name: '朝阳区' }
    ],
    9: [{ area_id: 109, name: '上海市' }],
    109: [
      { area_id: 121, name: '浦东新区' },
      { area_id: 129, name: '崇明县' },
      { area_id: 130, name: '其它区' }
    ],
    11: [{ area_id: 131, name: '杭州市' }],
    131: [
      { area_id: 1101, name: '西湖区' },
      { area_id: 1109, name: '其它区' }
    ],
    19: [
      { area_id: 231, name: '深圳市' },
      { area_id: 246, name: '东莞市' }
    ],
    231: [
      { area_id: 2100, name: '罗湖区' },
      { area_id: 2101, name: '南山区' }
    ],
    246: [{ area_id: 0, name: '暂无下级地区' }],
    31: [{ area_id: 370, name: '和田地区' }],
    370: [
      { area_id: 3701, name: '和田市' },
      { area_id: 3702, name: '和田县' }
    ]
  }
  return async (parentId) => areaTree[parentId] || []
}

test('resolveRegionFromAddress parses municipality, country prefix, standard province, no-district city, suffix variants, and sibling collisions', async () => {
  const loadOptions = createExtendedAreaLoader()

  assert.deepEqual(
    await resolveRegionFromAddress('上海市浦东新区张江镇祖冲之路2288弄展讯中心2幢102A', loadOptions),
    {
      indexes: [1, 0, 0],
      matchedPrefixes: ['上海', '上海市', '浦东新区']
    }
  )

  assert.deepEqual(
    await resolveRegionFromAddress('中国广东省深圳市南山区科苑路8号', loadOptions),
    {
      indexes: [3, 0, 1],
      matchedPrefixes: ['广东省', '深圳市', '南山区']
    }
  )

  assert.deepEqual(
    await resolveRegionFromAddress('广东省东莞市南城街道鸿福路100号', loadOptions),
    {
      indexes: [3, 1, 0],
      matchedPrefixes: ['广东省', '东莞市']
    }
  )

  assert.deepEqual(
    await resolveRegionFromAddress('上海市崇明区城桥镇八一路1号', loadOptions),
    {
      indexes: [1, 0, 1],
      matchedPrefixes: ['上海', '上海市', '崇明县', '崇明区']
    }
  )

  assert.deepEqual(
    await resolveRegionFromAddress('新疆维吾尔自治区和田地区和田市迎宾路1号', loadOptions),
    {
      indexes: [4, 0, 0],
      matchedPrefixes: ['新疆维吾尔自治区', '和田地区', '和田市']
    }
  )

  assert.deepEqual(
    await resolveRegionFromAddress('新疆维吾尔自治区和田地区和田县巴格其镇1号', loadOptions),
    {
      indexes: [4, 0, 1],
      matchedPrefixes: ['新疆维吾尔自治区', '和田地区', '和田县']
    }
  )

  // 不允许裸区名误匹配道路名称，且应返回 partialIndexes 供后续兜底
  const partialRoad = await resolveRegionFromAddress('广东省深圳市南山路88号', loadOptions)
  assert.equal(partialRoad.indexes, null)
  assert.deepEqual(partialRoad.partialIndexes, [3, 0])
  assert.equal(partialRoad.remainingAddress, '南山路88号')
})

test('resolveLocationRegion skips reverseGeocode when address resolves, falls back on missing prefix, and handles errors or 其它区', async () => {
  const loadOptions = createExtendedAreaLoader()

  let reverseCalls = 0
  const direct = await resolveLocationRegion(
    {
      address: '上海市浦东新区张江镇祖冲之路2288弄展讯中心2幢102A',
      latitude: 31.204,
      longitude: 121.602
    },
    {
      loadOptions,
      reverseGeocode: async () => {
        reverseCalls++
        return null
      }
    }
  )
  assert.equal(reverseCalls, 0)
  assert.deepEqual(direct, {
    indexes: [1, 0, 0],
    matchedPrefixes: ['上海', '上海市', '浦东新区']
  })

  // 地址无省市区前缀时回退逆地理编码
  const fallback = await resolveLocationRegion(
    {
      address: '张江镇祖冲之路2288弄',
      latitude: 31.204,
      longitude: 121.602
    },
    {
      loadOptions,
      reverseGeocode: async () => ({
        success: true,
        province: '上海市',
        city: '',
        district: '浦东新区'
      })
    }
  )
  assert.deepEqual(fallback, {
    indexes: [1, 0, 0],
    matchedPrefixes: ['上海市', '浦东新区']
  })

  // 逆地理编码抛错或返回失败时安全返回 null（且不误判普通路名为 其它区）
  const failed = await resolveLocationRegion(
    {
      address: '浙江省杭州市下沙路100号',
      latitude: 30.3,
      longitude: 120.3
    },
    {
      loadOptions,
      reverseGeocode: async () => {
        throw new Error('404 not found')
      }
    }
  )
  assert.equal(failed, null)

  // dou_area 未收录新设区（如钱塘区），地址携带显式区名时兜底选中「其它区」
  const otherDistrictFromAddress = await resolveLocationRegion(
    {
      address: '浙江省杭州市钱塘区下沙街道学林街1号',
      latitude: 30.3,
      longitude: 120.3
    },
    {
      loadOptions,
      reverseGeocode: async () => null
    }
  )
  assert.deepEqual(otherDistrictFromAddress, {
    indexes: [2, 0, 1],
    matchedPrefixes: ['浙江省', '杭州市']
  })
})

test('resolvePickedDetailAddress strips region prefixes when available and keeps address when region is missing', () => {
  assert.equal(
    resolvePickedDetailAddress(
      { name: '球引力自助台球馆', address: '上海市浦东新区张江镇祖冲之路2288弄展讯中心2幢102A' },
      ['上海', '上海市', '浦东新区']
    ),
    '张江镇祖冲之路2288弄展讯中心2幢102A'
  )

  assert.equal(
    resolvePickedDetailAddress(
      { name: '某台球馆', address: '中国上海市崇明区城桥镇八一路1号' },
      ['上海', '上海市', '崇明县'],
      ['崇明区']
    ),
    '城桥镇八一路1号'
  )

  assert.equal(
    resolvePickedDetailAddress(
      { name: '未知区球馆', address: '中国某省某市某路88号' },
      []
    ),
    '某省某市某路88号'
  )

  assert.equal(
    resolvePickedDetailAddress(
      { name: '仅行政区中心点', address: '上海市浦东新区' },
      ['上海', '上海市', '浦东新区']
    ),
    '仅行政区中心点'
  )
})

test('shouldAutoFillValue allows filling empty or unchanged auto-filled values and preserves user edits', () => {
  assert.equal(shouldAutoFillValue('', ''), true)
  assert.equal(shouldAutoFillValue('  ', '旧球馆'), true)
  assert.equal(shouldAutoFillValue('球引力自助台球馆', '球引力自助台球馆'), true)
  assert.equal(shouldAutoFillValue('球引力自助台球馆（张江店）', '球引力自助台球馆'), false)
})

test('venue submit page uses 添加球馆 naming and removes eyebrow copy', () => {
  const submitSource = readFileSync(new URL('../subPages/venue/submit.vue', import.meta.url), 'utf8')
  const submitScss = readFileSync(new URL('../subPages/venue/submit.scss', import.meta.url), 'utf8')
  const pagesJson = readPagesJson()

  const venuePkg = pagesJson.subPackages.find((pkg) => pkg.root === 'subPages/venue')
  const submitPage = venuePkg?.pages.find((page) => page.path === 'submit')
  assert.equal(submitPage?.style?.navigationBarTitleText, '添加球馆')

  assert.doesNotMatch(submitSource, /绑定常玩球馆|提交常玩球馆|intro-eyebrow/)
  assert.doesNotMatch(submitScss, /intro-eyebrow/)
  assert.match(submitSource, /submitting \? '提交中\.\.\.' : '添加球馆'/)
})
