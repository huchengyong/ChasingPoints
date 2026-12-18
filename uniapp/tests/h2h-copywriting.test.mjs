import test from 'node:test'
import assert from 'node:assert/strict'

import {
  resolveAdvantageLevel,
  buildH2HTitle,
  buildH2HSubtitle,
  buildPrimaryActionText,
  buildEvidenceTextList
} from '../utils/h2h-copywriting.js'

test('resolveAdvantageLevel downgrades copy for tiny samples', () => {
  assert.equal(
    resolveAdvantageLevel({ totalMatches: 1, myWins: 1, opponentWins: 0 }),
    'slight_lead'
  )
})

test('resolveAdvantageLevel distinguishes clear leads for larger samples', () => {
  assert.equal(
    resolveAdvantageLevel({ totalMatches: 12, myWins: 9, opponentWins: 3 }),
    'clear_lead'
  )
})

test('buildH2HTitle uses relationship copy instead of raw percentages', () => {
  assert.equal(
    buildH2HTitle({
      totalMatches: 8,
      myWins: 5,
      opponentWins: 3,
      opponentName: '阿杰'
    }),
    '你对阿杰略占上风'
  )
})

test('buildH2HSubtitle shows recent form without repeating total record', () => {
  assert.equal(
    buildH2HSubtitle({
      myWins: 5,
      opponentWins: 3,
      recentHistory: [
        { result: 1 },
        { result: 1 },
        { result: 2 },
        { result: 1 },
        { result: 1 }
      ]
    }),
    '近 5 场 4 胜 1 负'
  )
  assert.equal(buildH2HSubtitle({ myWins: 0, opponentWins: 0, recentHistory: [] }), '')
})

test('buildPrimaryActionText maps balanced records to final match copy', () => {
  assert.equal(buildPrimaryActionText('balanced'), '约一场决胜局')
})

test('buildEvidenceTextList returns empty array when total_matches is 0 and recentHistory is empty', () => {
  assert.deepEqual(
    buildEvidenceTextList({
      stats: { total_matches: 0, avg_score_diff: 0, max_win_streak: 0 },
      recentHistory: []
    }),
    []
  )
})

