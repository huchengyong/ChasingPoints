import test from 'node:test'
import assert from 'node:assert/strict'

import { createMatchQrLock } from '../utils/match-qr-lock.js'

const setup = () => {
  const events = []
  const timers = new Map()
  let nextTimer = 1
  const lock = createMatchQrLock({
    onLocked: () => events.push('locked'),
    onReleased: () => events.push('released'),
    setTimer: (callback, delay) => { timers.set(nextTimer, { callback, delay }); return nextTimer++ },
    clearTimer: (id) => timers.delete(id)
  })
  lock.track('current')
  return { lock, events, timers }
}
const locked = { invite_id: 'current', state: 'locked', expires_in_seconds: 60 }

test('a renewal restarts the countdown and silence swaps the code once', () => {
  const { lock, events, timers } = setup()
  lock.handleState(locked)
  lock.handleState(locked)
  assert.equal(timers.size, 1)
  const [timer] = timers.values()
  assert.ok(timer.delay > 60000)
  timer.callback()
  assert.deepEqual(events, ['locked', 'locked', 'released'])
  lock.handleState({ ...locked, state: 'released' })
  assert.equal(events.length, 3)
})

test('events for another code or after closing are ignored and closing stops the countdown', () => {
  const { lock, events, timers } = setup()
  lock.handleState({ ...locked, invite_id: 'old' })
  lock.handleState(locked)
  lock.track('')
  lock.handleState(locked)
  assert.deepEqual(events, ['locked'])
  assert.equal(timers.size, 0)
})
