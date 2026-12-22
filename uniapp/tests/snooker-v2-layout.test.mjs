import test from 'node:test'
import assert from 'node:assert/strict'

import {
  buildSnookerV2Alerts,
  buildSnookerV2MenuOptions,
  resolveSnookerStrikerSide
} from '../utils/snooker-v2-layout.js'

const playerInFrame = {
  viewerRole: 'player1',
  showInviteReferee: true,
  canChangeFormat: true,
  canScore: true,
  currentFrameStarted: true
}

test('player menu holds invite, format and both concessions while a frame is in play', () => {
  const options = buildSnookerV2MenuOptions(playerInFrame)
  assert.deepEqual(options.map((item) => item.title), ['邀请裁判', '对局赛制', '提出本局认输', '认输整场比赛'])
  assert.deepEqual(options.map((item) => item.danger), [false, false, true, true])
})

test('a pending concession request drops the frame concession but keeps conceding the match', () => {
  const options = buildSnookerV2MenuOptions({ ...playerInFrame, canChangeFormat: false, pendingConcessionActor: 2 })
  assert.deepEqual(options.map((item) => item.title), ['邀请裁判', '认输整场比赛'])
})

test('referee menu awards frames and records an agreed concession; spectator menu is empty', () => {
  const referee = buildSnookerV2MenuOptions({ viewerRole: 'referee', canScore: true, currentFrameStarted: true })
  assert.deepEqual(referee.map((item) => item.title), ['本局判给选手1', '本局判给选手2', '记录双方已接受的认输'])
  assert.deepEqual(buildSnookerV2MenuOptions({ viewerRole: 'spectator', currentFrameStarted: true }), [])
})

test('striker side follows the viewer seat: left is always the viewer', () => {
  assert.equal(resolveSnookerStrikerSide({ striker: 2, isPlayer1: true }), 1)
  assert.equal(resolveSnookerStrikerSide({ striker: 2, isPlayer1: false }), 0)
  assert.equal(resolveSnookerStrikerSide({ striker: 0 }), -1)
})

test('alerts list free ball, cue ball in hand and the miss warning', () => {
  const alerts = buildSnookerV2Alerts({ freeBallAvailable: true, cueBallInHand: true, missWarningActive: true })
  assert.deepEqual(alerts.map((item) => item.text), ['已宣告自由球', '母球 D 区手中球', '连续 Miss 警告'])
  assert.deepEqual(alerts.map((item) => item.danger), [false, false, true])
  assert.deepEqual(buildSnookerV2Alerts({}), [])
})
