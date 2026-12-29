import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { readPagesJson } from './helpers/pages-json.mjs'

import {
  buildVenueRegionSelection,
  buildVenueSubmitPayload,
  findRegionOptionIndex,
  normalizeRegionName,
  resolveRegionIndexesByNames,
  resolveVenueSubmitCopy,
  resolveVenueSubmitIntro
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

test('buildVenueSubmitPayload marks the coordinates as taken on site', () => {
  assert.deepEqual(buildVenueSubmitPayload({
    name: '星轨台球',
    city: '上海市',
    district: '浦东新区',
    address: '世纪大道 100 号'
  }, { latitude: 31.234583, longitude: 121.507572 }), {
    name: '星轨台球',
    city: '上海市',
    district: '浦东新区',
    address: '世纪大道 100 号',
    latitude: 31.234583,
    longitude: 121.507572,
    on_site: true
  })
})

test('resolveVenueSubmitCopy guides missing fields and omits duplicate reward tip when ready', () => {
  assert.deepEqual(resolveVenueSubmitCopy([], { enabled: true, reward_days: 30, status: 'not_started' }), {
    title: '',
    tip: ''
  })

  assert.deepEqual(resolveVenueSubmitCopy([]), {
    title: '',
    tip: ''
  })

  assert.deepEqual(resolveVenueSubmitCopy([], { enabled: true, reward_days: 30, status: 'reward_granted' }), {
    title: '',
    tip: ''
  })

  assert.deepEqual(resolveVenueSubmitCopy(['球馆名称', '详细地址'], { enabled: true, reward_days: 30 }), {
    title: '未填：球馆名称、详细地址',
    tip: ''
  })
})

test('resolveVenueSubmitIntro uses the configured reward duration only when claimable', () => {
  const claimable = resolveVenueSubmitIntro({ enabled: true, reward_days: 14, status: 'not_started' })
  assert.equal(claimable.title, '免费领取 14 天VIP')
  assert.match(claimable.desc, /VIP/)
  assert.equal('sectionTip' in claimable, false)

  assert.equal(resolveVenueSubmitIntro({ enabled: false, reward_days: 30, status: 'not_started' }).title, '')
  assert.doesNotMatch(resolveVenueSubmitIntro({ enabled: true, reward_days: 30, status: 'reward_granted' }).desc, /VIP/)
})

test('resolveVenueSubmitIntro tells mini program users up front that they must be in the venue', () => {
  for (const status of ['not_started', 'reward_granted']) {
    const reward = { enabled: true, reward_days: 30, status }
    assert.match(resolveVenueSubmitIntro(reward, { requiresOnSite: true }).desc, /^请在球馆里提交，你当时的位置会保存为球馆坐标，审核通过后/)
    assert.doesNotMatch(resolveVenueSubmitIntro(reward).desc, /坐标/)
  }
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
