import test from 'node:test'
import assert from 'node:assert/strict'

import { resolveMatchSyncStatus } from '../utils/match-sync-status.js'

test('resolveMatchSyncStatus reflects settled, syncing, online, reconnecting, and offline states truthfully', () => {
  assert.deepEqual(resolveMatchSyncStatus({ isSyncing: false, wsState: 'open', matchStatus: 2 }), {
    text: '对局已结束',
    tone: 'settled',
    canRetry: false
  })
  assert.deepEqual(resolveMatchSyncStatus({ isSyncing: true, wsState: 'closed', matchStatus: 1 }), {
    text: '比分同步中',
    tone: 'syncing',
    canRetry: false
  })
  assert.deepEqual(resolveMatchSyncStatus({ isSyncing: false, wsState: 'open', matchStatus: 1 }), {
    text: '实时同步中',
    tone: 'online',
    canRetry: false
  })
  assert.deepEqual(resolveMatchSyncStatus({ isSyncing: false, wsState: 'connecting', matchStatus: 1 }), {
    text: '实时连接重连中...',
    tone: 'reconnecting',
    canRetry: true
  })
  assert.deepEqual(resolveMatchSyncStatus({ isSyncing: false, wsState: 'reconnecting', matchStatus: 1 }), {
    text: '实时连接重连中...',
    tone: 'reconnecting',
    canRetry: true
  })
  assert.deepEqual(resolveMatchSyncStatus({ isSyncing: false, wsState: 'closed', matchStatus: 1 }), {
    text: '实时同步已断开，点击重连',
    tone: 'offline',
    canRetry: true
  })
  assert.deepEqual(resolveMatchSyncStatus({ isSyncing: false, wsState: 'error', matchStatus: 1 }), {
    text: '实时同步已断开，点击重连',
    tone: 'offline',
    canRetry: true
  })
})
