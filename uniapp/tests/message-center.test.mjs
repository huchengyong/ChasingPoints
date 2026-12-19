import test from 'node:test'
import assert from 'node:assert/strict'

import {
  NOTIFICATION_REFRESH_DEBOUNCE_MS,
  buildMessageEntries,
  formatEntryCount,
  formatNotificationTime,
  ownedCount,
  resolveNotificationIcon,
  resolveNotificationReload
} from '../utils/message-center.js'

const base = {
  identityKey: '7:1',
  loadedIdentityKey: '7:1',
  requestedIdentityKey: '7:1',
  loadedScopeVersion: 3,
  scopeVersion: 3
}

test('an unchanged identity and scope reuses the loaded list', () => {
  assert.equal(resolveNotificationReload(base), 'reuse')
})

test('a bumped notification scope reloads the first page even though the identity is unchanged', () => {
  assert.equal(resolveNotificationReload({ ...base, scopeVersion: 4 }), 'load')
})

test('a first visit loads, and a request already in flight for this identity is awaited', () => {
  assert.equal(
    resolveNotificationReload({ ...base, loadedIdentityKey: '', requestedIdentityKey: '' }),
    'load'
  )
  assert.equal(
    resolveNotificationReload({ ...base, loadedIdentityKey: '', requestedIdentityKey: '7:1' }),
    'wait'
  )
})

test('a different account or auth generation always loads again', () => {
  assert.equal(resolveNotificationReload({ ...base, identityKey: '8:1' }), 'load')
  assert.equal(resolveNotificationReload({ ...base, identityKey: '7:2', requestedIdentityKey: '7:1' }), 'load')
  assert.equal(
    resolveNotificationReload({ ...base, identityKey: '8:1', loadedIdentityKey: '7:1', requestedIdentityKey: '8:1' }),
    'wait',
    'a request for the new identity is already running'
  )
})

test('count formatting caps at 99+', () => {
  assert.equal(formatEntryCount(0), '')
  assert.equal(formatEntryCount(5), '5')
  assert.equal(formatEntryCount(99), '99')
  assert.equal(formatEntryCount(100), '99+')
  assert.equal(formatEntryCount(-3), '')
  assert.equal(formatEntryCount('x'), '')
})

test('message entries point at the existing social pages and voice pending counts only to screen readers', () => {
  const entries = buildMessageEntries({ friendRequestCount: 2, challengeCount: 0 })

  assert.deepEqual(entries.map((entry) => entry.key), ['friend-requests', 'challenge-invites'])
  assert.deepEqual(entries.map((entry) => entry.url), [
    '/subPages/social/friendRequests',
    '/subPages/social/challenges?tab=received'
  ])
  assert.deepEqual(entries.map((entry) => entry.countText), ['2', ''])
  // 角标数字已表达「待处理」，不再另起可见说明；读屏仍需完整含义
  assert.equal(entries.some((entry) => 'desc' in entry), false)
  assert.equal(entries[0].accessibilityLabel, '好友申请，2 条待处理')
  assert.equal(entries[1].accessibilityLabel, '约球邀请')
  assert.equal(buildMessageEntries({ challengeCount: 120 })[1].accessibilityLabel, '约球邀请，99+ 条待回应')
})

test('message entries tolerate missing counts', () => {
  const entries = buildMessageEntries()
  assert.deepEqual(entries.map((entry) => entry.countText), ['', ''])
  assert.equal(entries[0].accessibilityLabel, '好友申请')
})

test('a count only counts for the identity its store belongs to', () => {
  const identity = { userId: 7, authGeneration: 1 }
  const owner = { matchesIdentity: (candidate) => candidate.userId === 7 && candidate.authGeneration === 1 }

  assert.equal(ownedCount(owner, identity, 4), 4)
  assert.equal(ownedCount(owner, { userId: 8, authGeneration: 1 }, 4), 0)
  assert.equal(ownedCount(owner, { userId: 7, authGeneration: 2 }, 4), 0)
  assert.equal(ownedCount(owner, identity, -1), 0)
  assert.equal(ownedCount(owner, identity, undefined), 0)
})

test('live refreshes are debounced so a burst of notifications triggers one reload', () => {
  assert.equal(NOTIFICATION_REFRESH_DEBOUNCE_MS, 500)
})

test('notification time formats same-day, yesterday, same-year and cross-year timestamps cleanly', () => {
  const now = new Date('2026-12-09T15:30:00')
  assert.equal(formatNotificationTime('2026-12-09 10:49:48', now), '10:49')
  assert.equal(formatNotificationTime('2026-12-08 09:25:10', now), '昨天 09:25')
  assert.equal(formatNotificationTime('2026-12-07 21:04:00', now), '12-07')
  assert.equal(formatNotificationTime('2025-12-31 23:59:59', now), '2025-12-31')
  assert.equal(formatNotificationTime('', now), '')
  assert.equal(formatNotificationTime('not-a-date', now), 'not-a-date')
})

test('notification icon mapping returns linear uni-icons names and semantic tones with a safe fallback', () => {
  assert.deepEqual(resolveNotificationIcon('match_result'), { icon: 'flag', tone: 'info' })
  assert.deepEqual(resolveNotificationIcon('challenge'), { icon: 'fire', tone: 'brand' })
  assert.deepEqual(resolveNotificationIcon('season_rollover'), { icon: 'refreshempty', tone: 'info' })
  assert.deepEqual(resolveNotificationIcon('friend_request'), { icon: 'personadd', tone: 'brand' })
  assert.deepEqual(resolveNotificationIcon('system'), { icon: 'sound', tone: 'neutral' })
  assert.deepEqual(resolveNotificationIcon('match_end_request'), { icon: 'notification', tone: 'brand' })
})
