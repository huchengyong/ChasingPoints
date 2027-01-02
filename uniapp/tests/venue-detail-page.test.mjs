import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import {
  buildVenueDetailQuery,
  buildVenueDetailUrl,
  buildVenueFeedbackPrefill,
  buildVenueFeedbackUrl,
  buildVenueHighlights,
  buildVenueShareSummary,
  formatVenueDistance,
  formatVenueFullAddress,
  formatVenueRegion,
  hasValidVenueCoordinate,
  parseVenueDetailOptions
} from '../utils/venue-detail.js'

const source = readFileSync(
  new URL('../subPages/venue/detail.vue', import.meta.url),
  'utf8'
)
const scssSource = readFileSync(
  new URL('../subPages/venue/detail.scss', import.meta.url),
  'utf8'
)

test('venue detail page reads route params from onLoad instead of current page internals', () => {
  assert.match(source, /import\s*\{[^}]*\bonLoad\b[^}]*\}\s*from\s*'@dcloudio\/uni-app'/)
  assert.match(source, /onLoad\(\(options(?:\s*=\s*\{\})?\)\s*=>\s*\{[\s\S]*venueId\.value\s*=/)
  assert.doesNotMatch(source, /getCurrentPages\(\)/)
  assert.doesNotMatch(source, /currentPage\.options\.id/)
})

test('venue detail page wires share, memberAvatar, res.message, and DESIGN.md palette rules', () => {
  assert.match(source, /buildVenueShareCard/)
  assert.match(source, /memberAvatar\.vue/)
  assert.doesNotMatch(source, /res\.msg/)
  assert.doesNotMatch(scssSource, /\*(?:\s*\{|::before|::after)/)
  assert.doesNotMatch(scssSource, /#F8FAFC|248,\s*250,\s*252|15,\s*23,\s*42|148,\s*163,\s*184/i)
  assert.match(source, /\$\{count\} 人次签到/)
  assert.doesNotMatch(source, /人次到访|暂无打卡|次打卡记录|contact-label/)
})

test('venue detail page keeps card info-only and moves navigation and calling to action bar', () => {
  assert.doesNotMatch(source, /nav-guide-strip|已录入精确位置|去导航/)
  assert.doesNotMatch(scssSource, /nav-guide-/)

  const contactCardMatch = source.match(/<!-- 位置与联系卡 -->[\s\S]*?<!-- 最近到访卡 -->/)
  assert.ok(contactCardMatch, '应包含位置与联系卡区块')
  const contactCard = contactCardMatch[0]
  assert.doesNotMatch(contactCard, /callPhone|openNavigation|拨打/)
  assert.match(contactCard, /@tap="copyAddress"/)
  assert.match(contactCard, /@tap="copyPhone"/)
  assert.match(source, /const copyPhone\s*=/)

  const actionBarMatch = source.match(/<!-- 底部固定操作栏 -->[\s\S]*?<!-- 错误状态 -->/)
  assert.ok(actionBarMatch, '应包含底部固定操作栏区块')
  const actionBar = actionBarMatch[0]
  assert.match(actionBar, /@tap="openNavigation"/)
  assert.match(actionBar, /@tap="callPhone"/)
  assert.match(source, /暂未录入精确坐标，可复制地址导航/)
})

test('all builds send a precise location with check-in only when the venue has coordinates', () => {
  const checkin = source.match(/const doCheckin = async \(\) => \{[\s\S]*?\n\}\n/)[0]
  assert.doesNotMatch(checkin, /#ifdef MP-WEIXIN/)
  assert.match(checkin, /if \(hasValidCoord\.value\) \{\s*const located = await locateOnSite\(\{ uniApi: uni, action: '签到' \}\)\s*if \(!located\) return\s*Object\.assign\(params, located\.location\)\s*\}/)
})

test('parseVenueDetailOptions and buildVenueDetailUrl handle coordinates safely', () => {
  assert.deepEqual(parseVenueDetailOptions({ id: '12', lat: '22.54', lng: '113.91' }), {
    venueId: 12,
    latitude: 22.54,
    longitude: 113.91
  })
  assert.deepEqual(parseVenueDetailOptions({ venue_id: '7', lat: '0', lng: '113.91' }), {
    venueId: 7,
    latitude: 0,
    longitude: 0
  })
  assert.equal(buildVenueDetailUrl(7, { latitude: 22.54, longitude: 113.91 }), '/subPages/venue/detail?id=7&lat=22.54&lng=113.91')
  assert.equal(buildVenueDetailUrl(7, { latitude: 0, longitude: 0 }), '/subPages/venue/detail?id=7')
  assert.deepEqual(buildVenueDetailQuery(7, { latitude: 22.54, longitude: 113.91 }), {
    venue_id: 7,
    latitude: 22.54,
    longitude: 113.91
  })
  assert.deepEqual(buildVenueDetailQuery(7, {}), { venue_id: 7 })
})

test('venue detail formatting helpers omit empty placeholders and format fields cleanly', () => {
  assert.equal(hasValidVenueCoordinate({ latitude: 22.54, longitude: 113.91 }), true)
  assert.equal(hasValidVenueCoordinate({ latitude: 0, longitude: 113.91 }), false)
  assert.equal(formatVenueDistance(0), '')
  assert.equal(formatVenueDistance(480), '480m')
  assert.equal(formatVenueDistance(1540), '1.5km')
  assert.equal(formatVenueRegion({ city: '深圳市', district: '南山区' }), '深圳市 · 南山区')
  assert.equal(formatVenueRegion({ city: '上海市', district: '上海市' }), '上海市')
  assert.equal(formatVenueFullAddress({ city: '深圳市', district: '南山区', address: '科苑路 8 号' }), '深圳市南山区科苑路 8 号')
  assert.equal(formatVenueFullAddress({ city: '深圳市', district: '南山区', address: '深圳市南山区科苑路 8 号' }), '深圳市南山区科苑路 8 号')

  assert.deepEqual(buildVenueHighlights({ table_count: 0, price_range: '', business_hours: '' }), [])
  assert.deepEqual(
    buildVenueHighlights({ table_count: 16, price_range: '48元/小时', business_hours: '10:00-02:00' }).map((i) => i.label),
    ['16 台球桌', '48元/小时', '10:00-02:00']
  )

  assert.equal(buildVenueFeedbackPrefill({ venueName: '星轨台球' }), '【球馆信息纠错】球馆：星轨台球\n需更正的内容：')
  assert.doesNotMatch(buildVenueFeedbackPrefill({ venueName: '星轨台球', venueId: 7 }), /ID:/)
  assert.equal(
    buildVenueFeedbackUrl({ id: 7, name: '星轨台球' }),
    '/subPages/help/feedback?category=feedback&target_type=venue&target_id=7&venue_name=%E6%98%9F%E8%BD%A8%E5%8F%B0%E7%90%83'
  )
  assert.equal(
    buildVenueFeedbackUrl({ id: 0, name: '星轨台球' }),
    '/subPages/help/feedback?category=feedback&venue_name=%E6%98%9F%E8%BD%A8%E5%8F%B0%E7%90%83'
  )
  assert.match(buildVenueShareSummary({ name: '星轨台球', city: '深圳市', district: '南山区', address: '科苑路 8 号' }), /星轨台球（深圳市 · 南山区）/)
})
