import test from 'node:test'
import assert from 'node:assert/strict'

import {
  buildVenueApproveConfirmMessage,
  buildVenueUpdatePayload,
  isVenueRewardConfigActive,
  parseImageLines,
  parseVenueImages,
  toggleVenueRejectReason,
  validateVenueEditForm,
  venueToEditForm
} from '../src/utils/venue-form.ts'

const baseVenue = (overrides = {}) => ({
  id: 12,
  name: '星轨台球俱乐部',
  address: '科苑路 8 号',
  city: '深圳市',
  district: '南山区',
  latitude: 22.5408,
  longitude: 113.9172,
  phone: '0755-12345678',
  images: JSON.stringify(['https://cdn.example.com/1.jpg', '/static/v2.png']),
  business_hours: '10:00-02:00',
  table_count: 18,
  price_range: '38-68 元/小时',
  description: '中式八球俱乐部',
  status: 1,
  geo_status: 1,
  owner_user_id: 1,
  reject_reason: '',
  created_at: '2026-12-10 10:00:00',
  ...overrides
})

test('parseVenueImages handles JSON strings, arrays, and invalid JSON gracefully', () => {
  assert.deepEqual(parseVenueImages('["https://a.com/1.jpg", ""]'), ['https://a.com/1.jpg'])
  assert.deepEqual(parseVenueImages(['/a.png', ' ']), ['/a.png'])
  assert.deepEqual(parseVenueImages('not-json'), [])
  assert.deepEqual(parseVenueImages(''), [])
})

test('venueToEditForm and buildVenueUpdatePayload round-trip fields and guard pending status', () => {
  const form = venueToEditForm(baseVenue())
  assert.equal(form.imagesText, 'https://cdn.example.com/1.jpg\n/static/v2.png')
  assert.equal(validateVenueEditForm(form), '')

  const payload = buildVenueUpdatePayload({ ...form, name: ' 星轨旗舰店 ', status: 0 })
  assert.equal(payload.name, '星轨旗舰店')
  assert.equal(payload.status, 0)
  assert.deepEqual(payload.images, ['https://cdn.example.com/1.jpg', '/static/v2.png'])

  const pendingForm = venueToEditForm(baseVenue({ status: 2 }))
  const pendingPayload = buildVenueUpdatePayload({ ...pendingForm, status: 1 })
  assert.equal(pendingPayload.status, -1)
})

test('validateVenueEditForm rejects invalid coordinates, table count, and image urls', () => {
  const valid = venueToEditForm(baseVenue())
  assert.match(validateVenueEditForm({ ...valid, name: '  ' }), /球馆名称/)
  assert.match(validateVenueEditForm({ ...valid, table_count: -1 }), /球桌数量/)
  assert.match(validateVenueEditForm({ ...valid, latitude: 22.5, longitude: 0 }), /同时填写/)
  assert.match(validateVenueEditForm({ ...valid, latitude: 1.0, longitude: 113.9 }), /有效服务范围/)
  assert.match(validateVenueEditForm({ ...valid, imagesText: 'ftp://bad.example/a.jpg' }), /图片地址/)
  assert.match(
    validateVenueEditForm({
      ...valid,
      imagesText: Array.from({ length: 10 }, (_, idx) => `/img-${idx}.jpg`).join('\n')
    }),
    /9 张/
  )
  assert.deepEqual(parseImageLines(' /a.jpg \n\n/a.jpg\nhttps://b.com/2.jpg '), ['/a.jpg', 'https://b.com/2.jpg'])
})

test('buildVenueApproveConfirmMessage reflects reward config status and window', () => {
  const baseConfig = {
    enabled: true,
    popup_enabled: false,
    reward_days: 30,
    welcome_reward_enabled: true,
    welcome_reward_days: 7,
    start_at: '',
    end_at: ''
  }
  const now = new Date('2026-12-17T12:00:00+08:00')

  assert.match(buildVenueApproveConfirmMessage('星轨球馆', null, now), /以奖励配置为准/)
  assert.match(buildVenueApproveConfirmMessage('星轨球馆', { ...baseConfig, enabled: false }, now), /不会发放 VIP/)
  assert.match(
    buildVenueApproveConfirmMessage('星轨球馆', { ...baseConfig, start_at: '2026-12-18 00:00:00' }, now),
    /不会发放 VIP/
  )
  assert.match(
    buildVenueApproveConfirmMessage('星轨球馆', { ...baseConfig, end_at: '2026-12-17T11:59:59+08:00' }, now),
    /不会发放 VIP/
  )
  assert.match(
    buildVenueApproveConfirmMessage(
      '星轨球馆',
      { ...baseConfig, start_at: '2026-12-17 00:00:00', end_at: '2026-12-18T00:00:00+08:00' },
      now
    ),
    /自动发放 30 天 VIP/
  )
  assert.equal(isVenueRewardConfigActive({ ...baseConfig, reward_days: 0 }, now), true)
  assert.match(buildVenueApproveConfirmMessage('星轨球馆', { ...baseConfig, reward_days: 0 }, now), /以奖励配置为准/)
})

test('常用拒绝原因可多选、可取消，手写内容保留', () => {
  const one = toggleVenueRejectReason('', '该地点不是台球馆')
  assert.equal(one, '该地点不是台球馆')
  const two = toggleVenueRejectReason(`${one}； 二楼招牌已拆 `, '定位与实际地址不符')
  assert.equal(two, '该地点不是台球馆；二楼招牌已拆；定位与实际地址不符')
  assert.equal(toggleVenueRejectReason(two, '该地点不是台球馆'), '二楼招牌已拆；定位与实际地址不符')
  assert.equal(toggleVenueRejectReason('该地点不是台球馆', '该地点不是台球馆'), '')
})
