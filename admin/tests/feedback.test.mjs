import test from 'node:test'
import assert from 'node:assert/strict'

import { buildVenueTargetRoute, formatFeedbackTargetLabel } from '../src/utils/feedback.ts'

test('formatFeedbackTargetLabel formats resolved names, fallbacks, and empty targets', () => {
  assert.equal(
    formatFeedbackTargetLabel({
      target_type: 'venue',
      target_type_text: '球馆',
      target_id: 7,
      target_name: '星轨台球'
    }),
    '星轨台球 (#7)'
  )
  assert.equal(
    formatFeedbackTargetLabel({
      target_type: 'user',
      target_id: 66,
      target_name: ''
    }),
    '用户 #66'
  )
  assert.equal(
    formatFeedbackTargetLabel({
      target_type: 'venue',
      target_id: 999
    }),
    '球馆 #999'
  )
  assert.equal(formatFeedbackTargetLabel({}), '-')
  assert.equal(formatFeedbackTargetLabel({ target_type: 'venue', target_id: 0 }), '-')
})

test('buildVenueTargetRoute targets venue list with exact id keyword and all statuses', () => {
  assert.deepEqual(buildVenueTargetRoute(7), {
    path: '/venues/list',
    query: {
      keyword: '#7',
      status: '-1'
    }
  })
})
