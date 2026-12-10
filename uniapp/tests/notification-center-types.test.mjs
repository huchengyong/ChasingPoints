import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import { resolveNotificationIcon } from '../utils/message-center.js'

const source = [
  readFileSync(new URL('../pages/message/index.vue', import.meta.url), 'utf8'),
  readFileSync(new URL('../pages/message/index.scss', import.meta.url), 'utf8')
].join('\n')

test('notification center maps all real backend notification types with linear icons and tone styles', () => {
  assert.deepEqual(resolveNotificationIcon('challenge'), { icon: 'fire', tone: 'success' })
  assert.deepEqual(resolveNotificationIcon('tournament'), { icon: 'medal', tone: 'brand' })
  assert.deepEqual(resolveNotificationIcon('friend_request'), { icon: 'personadd', tone: 'brand' })
  assert.deepEqual(resolveNotificationIcon('follow'), { icon: 'star', tone: 'brand' })
  assert.deepEqual(resolveNotificationIcon('match_result'), { icon: 'flag', tone: 'info' })
  assert.deepEqual(resolveNotificationIcon('rank_change'), { icon: 'bars', tone: 'info' })
  assert.deepEqual(resolveNotificationIcon('season_rollover'), { icon: 'refreshempty', tone: 'success' })
  assert.deepEqual(resolveNotificationIcon('system'), { icon: 'sound', tone: 'neutral' })
  assert.deepEqual(resolveNotificationIcon('unknown'), { icon: 'notification', tone: 'brand' })
  assert.match(source, /resolveNotificationIcon\(/)
  assert.match(source, /&\.tone-brand\s*\{/)
  assert.match(source, /&\.tone-info\s*\{/)
  assert.match(source, /&\.tone-success\s*\{/)
  assert.match(source, /&\.tone-neutral\s*\{/)
})
