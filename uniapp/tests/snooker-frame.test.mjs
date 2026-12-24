import test from 'node:test'
import assert from 'node:assert/strict'

import { resolveSnookerFinishMatchAction } from '../utils/snooker-frame.js'

test('resolveSnookerFinishMatchAction auto settles the current frame before finishing match', () => {
  assert.deepEqual(resolveSnookerFinishMatchAction({
    currentFrameStarted: true,
    myFrameScore: 52,
    opponentFrameScore: 37
  }), {
    action: 'settle_and_finish_match',
    winner: 1
  })
})

test('resolveSnookerFinishMatchAction allows finishing directly when current frame is empty or already closed', () => {
  assert.deepEqual(resolveSnookerFinishMatchAction({
    currentFrameStarted: false,
    myFrameScore: 0,
    opponentFrameScore: 0
  }), {
    action: 'finish_match'
  })

  assert.deepEqual(resolveSnookerFinishMatchAction({
    currentFrameStarted: true,
    myFrameScore: 0,
    opponentFrameScore: 0
  }), {
    action: 'finish_match'
  })
})

test('resolveSnookerFinishMatchAction blocks finishing when non-zero frame scores are tied', () => {
  assert.deepEqual(resolveSnookerFinishMatchAction({
    currentFrameStarted: true,
    myFrameScore: 41,
    opponentFrameScore: 41
  }), {
    action: 'blocked',
    message: '当前局比分相同，请撤销上一杆后再结束本场对局'
  })
})
