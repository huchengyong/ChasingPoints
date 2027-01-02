import assert from 'node:assert/strict'
import test from 'node:test'
import { readFileSync } from 'node:fs'

import {
  buildFeedbackTicketPayload,
  FEEDBACK_CATEGORY_OPTIONS,
  normalizeFeedbackCategory,
  normalizeFeedbackTarget,
  parseFeedbackTargetOptions
} from '../utils/feedback-ticket.js'

const feedbackPageSource = readFileSync(
  new URL('../subPages/help/feedback.vue', import.meta.url),
  'utf8'
)

test('normalizeFeedbackCategory falls back to feedback for unknown values', () => {
  assert.equal(normalizeFeedbackCategory('complaint'), 'complaint')
  assert.equal(normalizeFeedbackCategory('report'), 'report')
  assert.equal(normalizeFeedbackCategory('unknown'), 'feedback')
  assert.equal(normalizeFeedbackCategory(''), 'feedback')
})

test('normalizeFeedbackTarget and parseFeedbackTargetOptions handle explicit and legacy venue params', () => {
  assert.deepEqual(normalizeFeedbackTarget({ targetType: 'VENUE', targetId: '7' }), {
    targetType: 'venue',
    targetId: 7
  })
  assert.deepEqual(normalizeFeedbackTarget({ targetType: 'user', targetId: 66 }), {
    targetType: 'user',
    targetId: 66
  })
  assert.deepEqual(normalizeFeedbackTarget({ targetType: 'match', targetId: 7 }), {
    targetType: '',
    targetId: 0
  })
  assert.deepEqual(normalizeFeedbackTarget({ targetType: 'venue', targetId: 0 }), {
    targetType: '',
    targetId: 0
  })
  assert.deepEqual(parseFeedbackTargetOptions({ target_type: 'venue', target_id: '12' }), {
    targetType: 'venue',
    targetId: 12
  })
  assert.deepEqual(parseFeedbackTargetOptions({ venue_id: '7' }), {
    targetType: 'venue',
    targetId: 7
  })
  assert.deepEqual(parseFeedbackTargetOptions({}), {
    targetType: '',
    targetId: 0
  })
})

test('buildFeedbackTicketPayload trims content and contact and only includes valid targets', () => {
  assert.deepEqual(
    buildFeedbackTicketPayload({
      category: 'complaint',
      content: '  对处理结果有异议  ',
      contact: '  13800000000  '
    }),
    {
      source: 'app',
      category: 'complaint',
      content: '对处理结果有异议',
      contact: '13800000000'
    }
  )

  assert.deepEqual(
    buildFeedbackTicketPayload({
      category: 'feedback',
      content: '营业时间改为 10:00-02:00',
      targetType: 'venue',
      targetId: 7
    }),
    {
      source: 'app',
      category: 'feedback',
      content: '营业时间改为 10:00-02:00',
      contact: '',
      target_type: 'venue',
      target_id: 7
    }
  )

  assert.deepEqual(
    buildFeedbackTicketPayload({
      category: 'feedback',
      content: '无有效目标',
      targetType: 'venue',
      targetId: 0
    }),
    {
      source: 'app',
      category: 'feedback',
      content: '无有效目标',
      contact: ''
    }
  )
})

test('feedback page forwards structured target fields in submit payload', () => {
  assert.match(feedbackPageSource, /parseFeedbackTargetOptions\(options\)/)
  assert.match(feedbackPageSource, /targetType:\s*targetType\.value/)
  assert.match(feedbackPageSource, /targetId:\s*targetId\.value/)
})

test('feedback category options explicitly cover complaints and reports', () => {
  assert.deepEqual(
    FEEDBACK_CATEGORY_OPTIONS.map((item) => item.value),
    ['feedback', 'complaint', 'report']
  )
  assert.ok(FEEDBACK_CATEGORY_OPTIONS.some((item) => item.label.includes('投诉')))
  assert.ok(FEEDBACK_CATEGORY_OPTIONS.some((item) => item.label.includes('举报')))
})
