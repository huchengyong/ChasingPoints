import test from 'node:test'
import assert from 'node:assert/strict'

import { buildSnookerDialView, pickSnookerDialBall } from '../utils/snooker-dial.js'
import { normalizeSnookerV2State } from '../utils/snooker-v2.js'

const stateOf = (overrides = {}) => normalizeSnookerV2State({
  snooker_rules_version: 2,
  snooker_phase: 'reds',
  snooker_ball_on: 'red',
  snooker_striker: 1,
  snooker_reds_remaining: 6,
  current_frame_started: true,
  ...overrides
})

test('red ball on: the hub is red +1 for the striker, colours stay closed and disabled', () => {
  const view = buildSnookerDialView({ state: stateOf(), strikerLabel: '我方' })
  assert.equal(view.status, '我方击球')
  assert.equal(view.hub.value, 1)
  assert.equal(view.hub.title, '红球')
  assert.equal(view.hub.sub, '+1')
  assert.equal(view.hub.background, '#D7263D')
  assert.equal(view.hub.disabled, false)
  assert.equal(view.tip, '轻点红球 +1')
  assert.equal(view.balls.length, 6)
  assert.ok(view.balls.every((ball) => !ball.open && ball.disabled && ball.hidden))
  assert.match(view.background, /rgba\(215,38,61,0\.1\)/)
})

test('the red hub label names the scorer', () => {
  const view = buildSnookerDialView({ state: stateOf({ snooker_reds_remaining: 1 }), strikerLabel: '对手' })
  assert.match(view.hub.ariaLabel, /对手加 1 分$/)
})

test('after a red every colour opens at full size and the hub becomes a neutral, disabled prompt', () => {
  const view = buildSnookerDialView({ state: stateOf({ snooker_phase: 'color_after_red', snooker_ball_on: 'color_choice' }), strikerLabel: '我方' })
  assert.equal(view.hub.title, '任选彩球')
  assert.equal(view.hub.neutral, true)
  assert.equal(view.hub.disabled, true)
  assert.equal(view.tip, '轻点进袋的彩球')
  assert.deepEqual(view.balls.map((ball) => ball.value), [2, 3, 4, 5, 6, 7])
  assert.ok(view.balls.every((ball) => ball.open && !ball.disabled))
  assert.equal(view.balls[3].ariaLabel, '蓝球入袋，我方加 5 分')
  assert.match(view.background, /transparent, transparent 70%/)
})

test('in the clearance the hub takes the colour on, with readable ink', () => {
  const yellow = buildSnookerDialView({ state: stateOf({ snooker_phase: 'colors', snooker_ball_on: 'yellow', snooker_reds_remaining: 0 }) })
  assert.deepEqual([yellow.hub.value, yellow.hub.title, yellow.hub.sub, yellow.hub.color], [2, '黄球', '+2', '#231C0B'])
  assert.equal(yellow.tip, '轻点记分')
  const green = buildSnookerDialView({ state: stateOf({ snooker_phase: 'colors', snooker_ball_on: 'green', snooker_reds_remaining: 0 }) })
  assert.equal(green.hub.background, '#1A7F45', 'hub green is darkened for white text contrast')
  assert.equal(green.balls[1].background, '#1E8E4E')
})

test('black hub uses a theme-aware edge and glow', () => {
  const state = stateOf({ snooker_phase: 'colors', snooker_ball_on: 'black', snooker_reds_remaining: 0 })
  const light = buildSnookerDialView({ state })
  const dark = buildSnookerDialView({ state, isDarkMode: true, pressing: true })
  assert.match(light.background, /rgba\(35,28,11,0\.05\)/)
  assert.match(dark.background, /rgba\(255,247,225,0\.06\)/)
  assert.match(dark.balls[5].shadow, /rgba\(255,247,225,0\.45\)/)
  assert.equal(light.balls[5].shadow, 'none')
})

test('a finished frame hides the colours and disables the hub', () => {
  const view = buildSnookerDialView({ state: stateOf({ snooker_phase: 'ended', snooker_ball_on: '' }), strikerLabel: '我方' })
  assert.equal(view.hub.title, '本局结束')
  assert.equal(view.hub.disabled, true)
  assert.equal(view.status, '本局结束')
  assert.equal(view.dot, '')
  assert.ok(view.balls.every((ball) => ball.hidden))
})

test('the six colours split the hub border evenly, clockwise from the top', () => {
  const scales = (options) => buildSnookerDialView({ state: stateOf({ snooker_phase: 'color_after_red', snooker_ball_on: 'color_choice' }), strikerLabel: '对手', oneWay: true, ...options }).balls.map((ball) => ball.scale)
  const { balls } = buildSnookerDialView({ state: stateOf() })
  assert.deepEqual(balls.map((ball) => ball.rotate), [0, 60, 120, 180, 240, 300])
  assert.equal(balls[0].x + balls[5].x, 448, 'left and right mirror each other')
  assert.equal(balls[0].y + balls[2].y, 448, 'top and bottom mirror each other')
  const [idle] = scales()
  const [pressed] = scales({ pressing: true })
  const open = scales({ colorsOpen: true, activeBall: 5 })
  assert.ok(idle < pressed && pressed < open[0] && open[0] < open[3], 'the ring grows when pressed, opened and picked')
  assert.equal(open[3], 1, 'the picked colour is drawn at full size')
  assert.equal(new Set(scales()).size, 1)
})

test('one-way scoring always shows the red, and opens the colours only after a recorded red', () => {
  const fresh = buildSnookerDialView({ state: stateOf(), strikerLabel: '对手', oneWay: true, colorsOpen: true, activeBall: 5 })
  assert.deepEqual([fresh.hub.value, fresh.canOpenColors, fresh.needsRed, fresh.tip], [1, false, true, '轻点红球 +1'])
  assert.ok(fresh.balls.every((ball) => !ball.open && !ball.active && ball.disabled), 'no red recorded yet')
  const state = stateOf({ snooker_phase: 'color_after_red', snooker_ball_on: 'color_choice' })
  const closed = buildSnookerDialView({ state, strikerLabel: '对手', oneWay: true })
  assert.deepEqual([closed.status, closed.hub.value, closed.hub.disabled, closed.canOpenColors], ['', 1, false, true])
  assert.equal(closed.tip, '轻点红球 +1，按住滑选彩球')
  assert.ok(closed.balls.every((ball) => !ball.open && ball.disabled))

  const open = buildSnookerDialView({ state, strikerLabel: '对手', oneWay: true, colorsOpen: true })
  assert.deepEqual([open.hub.title, open.hub.action, open.hub.disabled, open.canOpenColors], ['取消', 'close', false, false])
  assert.ok(open.balls.every((ball) => ball.open && !ball.disabled))
})

test('one-way scoring after the last red opens the colours and offers a missed-colour hub', () => {
  const view = buildSnookerDialView({ state: stateOf({ snooker_phase: 'color_after_red', snooker_ball_on: 'color_choice', snooker_reds_remaining: 0 }), strikerLabel: '对手', oneWay: true })
  assert.deepEqual([view.hub.title, view.hub.action, view.hub.disabled], ['没进', 'miss', false])
  assert.ok(view.balls.every((ball) => ball.open))
})

test('waiting for the last colour shows a disabled hub without the yellow ball or the ring', () => {
  const state = stateOf({ snooker_phase: 'colors', snooker_ball_on: 'yellow', snooker_reds_remaining: 0 })
  const view = buildSnookerDialView({ state, strikerLabel: '对手', oneWay: true, waiting: true })
  assert.deepEqual([view.hub.value, view.hub.title, view.hub.sub, view.hub.neutral, view.hub.disabled], [0, '等待中', '', true, true])
  assert.equal(view.tip, '等对手记完彩球')
  assert.equal(view.status, '')
  assert.ok(view.balls.every((ball) => ball.hidden && ball.disabled))
  assert.match(view.background, /transparent, transparent 70%/)
})

test('the colour ring shows only while a colour can be chosen', () => {
  const afterRed = { snooker_phase: 'color_after_red', snooker_ball_on: 'color_choice' }
  const clearance = { snooker_phase: 'colors', snooker_ball_on: 'yellow', snooker_reds_remaining: 0 }
  const cases = [
    ['no red recorded yet', {}, {}, true],
    ['holding too early', {}, { pressing: true, colorsOpen: true }, true],
    ['red recorded', afterRed, {}, false],
    ['colours open', afterRed, { colorsOpen: true }, false],
    ['colour after the last red', { ...afterRed, snooker_reds_remaining: 0 }, {}, false],
    ['clearance', clearance, {}, true]
  ]
  for (const [name, state, options, hidden] of cases) {
    const { balls } = buildSnookerDialView({ state: stateOf(state), strikerLabel: '对手', oneWay: true, ...options })
    assert.ok(balls.every((ball) => ball.hidden === hidden), name)
  }
})

test('sliding picks the nearest colour past the hub and nothing elsewhere', () => {
  const rect = { left: 88, top: 228, width: 224, height: 224 }
  const { balls } = buildSnookerDialView({ state: stateOf(), strikerLabel: '对手', oneWay: true })
  for (const ball of balls) {
    assert.equal(pickSnookerDialBall({ clientX: 88 + ball.x / 2, clientY: 228 + ball.y / 2 }, rect), ball.value, ball.label)
    // 只看方向：沿同一方向拖到 6 倍远仍是这颗球。
    assert.equal(pickSnookerDialBall({ clientX: 200 + (ball.x - 224) * 3, clientY: 340 + (ball.y - 224) * 3 }, rect), ball.value, `${ball.label} from far away`)
  }
  assert.equal(pickSnookerDialBall({ clientX: 199, clientY: 270 }, rect), 7, 'just left of the top is black')
  assert.equal(pickSnookerDialBall({ clientX: 200, clientY: 340 }, rect), 0, 'on the hub')
  assert.equal(pickSnookerDialBall({ clientX: 200, clientY: 285 }, rect), 0, 'still on the hub edge')
  assert.equal(pickSnookerDialBall({ clientX: 164, clientY: 403 }, null), 0, 'not measured yet')
})

test('the hub previews the colour under the finger', () => {
  const view = buildSnookerDialView({ state: stateOf({ snooker_phase: 'color_after_red', snooker_ball_on: 'color_choice' }), strikerLabel: '对手', oneWay: true, colorsOpen: true, activeBall: 5 })
  assert.deepEqual([view.hub.title, view.hub.sub, view.tip], ['蓝球', '+5', '滑到彩边上松手记分'])
  assert.deepEqual(view.balls.filter((ball) => ball.active).map((ball) => ball.value), [5])
})
