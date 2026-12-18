import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  formatChallengeDayLabel,
  formatChallengeSchedule,
  formatChallengeExpiry,
  isChallengeExpired,
  resolveChallengeQuickCard
} from '../utils/challenge-view.js'
import { toLocalRFC3339 } from '../utils/format.js'

const localIso = (y, m, d, h, min = 0) => toLocalRFC3339(new Date(y, m - 1, d, h, min, 0, 0))

test('day label follows local calendar date across midnight and years', () => {
  assert.equal(formatChallengeDayLabel(localIso(2026, 8, 25, 16), localIso(2026, 8, 25, 21)), '今天')
  assert.equal(formatChallengeDayLabel(localIso(2026, 8, 25, 23), localIso(2026, 8, 26, 0, 30)), '昨天')
  assert.equal(formatChallengeDayLabel(localIso(2026, 8, 26, 10), localIso(2026, 8, 25, 12)), '明天')
  assert.equal(formatChallengeDayLabel(localIso(2026, 8, 27, 10), localIso(2026, 8, 25, 12)), '8月27日')
  assert.equal(formatChallengeDayLabel(localIso(2026, 8, 25, 10), localIso(2026, 8, 27, 12)), '8月25日')
  assert.equal(formatChallengeDayLabel(localIso(2025, 12, 31, 10), localIso(2027, 1, 2, 12)), '2025年12月31日')
})

test('schedule line composes local day and HH:mm range including overnight', () => {
  assert.equal(
    formatChallengeSchedule(
      { scheduled_start_at: localIso(2026, 8, 25, 16), scheduled_end_at: localIso(2026, 8, 25, 17) },
      localIso(2026, 8, 25, 12)
    ),
    '今天 16:00—17:00'
  )
  assert.equal(
    formatChallengeSchedule(
      { scheduled_start_at: localIso(2026, 8, 25, 23), scheduled_end_at: localIso(2026, 8, 26, 1) },
      localIso(2026, 8, 26, 0, 30)
    ),
    '昨天 23:00—次日 01:00'
  )
})

test('expiry copy formats local +12h expiry instant and 已失效 after expiry', () => {
  const expiresAt = localIso(2026, 8, 26, 5, 0)
  assert.equal(formatChallengeExpiry({ expires_at: expiresAt }, localIso(2026, 8, 25, 21)), '明天 05:00 失效')
  assert.equal(formatChallengeExpiry({ expires_at: expiresAt }, localIso(2026, 8, 26, 0, 30)), '今天 05:00 失效')
  assert.equal(formatChallengeExpiry({ expires_at: expiresAt }, localIso(2026, 8, 26, 5, 0)), '已失效')
  assert.equal(isChallengeExpired({ expires_at: '2026-08-26T05:00:00+08:00' }, '2026-08-25T21:00:00Z'), true)
  assert.equal(isChallengeExpired({ expires_at: '2026-08-26T05:00:00+08:00' }, '2026-08-25T20:59:59Z'), false)
})

test('quick card flags challenges that wait on me and links to the right page', () => {
  const serverTime = localIso(2026, 8, 25, 12)
  const opponentEntered = resolveChallengeQuickCard({
    id: 5,
    status: 1,
    from_user_id: 7,
    from_nickname: '阿杰',
    to_user_id: 18,
    waiting_user_id: 7,
    game_type: 3,
    match_mode: 'ranked',
    scheduled_start_at: localIso(2026, 8, 25, 16),
    scheduled_end_at: localIso(2026, 8, 25, 17)
  }, { userId: 18, serverTime })

  assert.equal(opponentEntered.title, '对方已进入，等你开始')
  assert.equal(opponentEntered.needsAction, true)
  assert.equal(opponentEntered.subText, '阿杰 · 中式八球 · 排位 · 今天 16:00—17:00')
  assert.equal(opponentEntered.actionLabel, '进入')
  assert.equal(opponentEntered.url, '/subPages/match/challengeWaiting?challenge_id=5')

  const sent = resolveChallengeQuickCard({ id: 6, status: 0, from_user_id: 18, to_nickname: '球友 B', game_type: 2, match_mode: 'practice' }, { userId: 18 })
  assert.equal(sent.title, '等待对方回应')
  assert.equal(sent.needsAction, false)
  assert.equal(sent.subText, '球友 B · 九球追分 · 练习')

  const received = resolveChallengeQuickCard({ id: 7, status: 0, from_user_id: 9, from_nickname: '老王' }, { userId: 18 })
  assert.equal(received.title, '收到约球邀请')
  assert.equal(received.needsAction, true)

  const started = resolveChallengeQuickCard({ id: 8, status: 6, from_user_id: 18, match_id: 42 }, { userId: 18 })
  assert.equal(started.matchId, 42)
  assert.equal(started.challengeId, 8)
  assert.equal(started.actionLabel, '继续比赛')
  assert.equal(started.url, '/subPages/match/playing?match_id=42')

  assert.equal(resolveChallengeQuickCard(null), null)
  assert.equal(resolveChallengeQuickCard({ id: 9, status: 4 }, { userId: 18 }), null)
})
