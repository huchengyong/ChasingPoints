import test from 'node:test'
import assert from 'node:assert/strict'

import { buildMatchActionPayload, isUsableMatchSnapshot } from '../utils/match-action.js'

test('buildMatchActionPayload appends client_action_id and base_revision to write payloads', () => {
  const payload = buildMatchActionPayload({
    match_id: 18,
    actor: 2,
    score: 7
  }, 12, () => 'action-123')

  assert.deepEqual(payload, {
    match_id: 18,
    actor: 2,
    score: 7,
    client_action_id: 'action-123',
    base_revision: 12
  })
})

test('buildMatchActionPayload falls back to revision 0 when client has not synced yet', () => {
  const payload = buildMatchActionPayload({
    match_id: 19
  }, undefined, () => 'action-456')

  assert.equal(payload.client_action_id, 'action-456')
  assert.equal(payload.base_revision, 0)
})

test('isUsableMatchSnapshot rejects zero-value backend snapshots and mismatched match ids', () => {
  assert.equal(isUsableMatchSnapshot(null, 93), false)
  assert.equal(isUsableMatchSnapshot({}, 93), false)
  assert.equal(isUsableMatchSnapshot({ match_id: 0, status: 0, server_revision: 0, can_score: false, can_undo: false }, 93), false)
  assert.equal(isUsableMatchSnapshot({ match_id: 94, status: 1, can_score: true }, 93), false)
  assert.equal(isUsableMatchSnapshot({ match_id: 93, status: 1, can_score: true, can_undo: true }, 93), true)
  // 局部快照（未携带 match_id 但有明确状态或修订号）继续放行。
  assert.equal(isUsableMatchSnapshot({ status: 2, server_revision: 6 }, 93), true)
})
