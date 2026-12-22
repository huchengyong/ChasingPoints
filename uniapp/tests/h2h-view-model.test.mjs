import test from 'node:test'
import assert from 'node:assert/strict'

import {
  buildH2HCalendarViewModel,
  buildH2HHeroViewModel,
  buildH2HMatchCards,
  resolveH2HPageStatus,
  shouldShowH2HSummaryCard
} from '../utils/h2h-view-model.js'

test('buildH2HHeroViewModel exposes title, subtitle and badges from stats/history', () => {
  const viewModel = buildH2HHeroViewModel({
    stats: {
      total_matches: 8,
      my_wins: 5,
      opponent_wins: 3,
      avg_score_diff: 1.8,
      max_win_streak: 3
    },
    opponent: {
      name: '阿杰',
      avatar: 'https://img.example/a.png'
    },
    history: [
      { id: 1, result: 1 },
      { id: 2, result: 1 },
      { id: 3, result: 2 },
      { id: 4, result: 1 },
      { id: 5, result: 1 }
    ],
    subjectName: '你',
    subjectAvatar: 'https://img.example/me.png'
  })

  assert.equal(viewModel.title, '你对阿杰略占上风')
  assert.equal(viewModel.subtitle, '近 5 场 4 胜 1 负')
  assert.equal(viewModel.scoreText, '5 : 3')
  assert.deepEqual(viewModel.badges, ['近期强势'])
  assert.equal(viewModel.badges.some((badge) => badge.includes('连胜')), false)
})

test('buildH2HHeroViewModel omits streak badge even when max_win_streak is zero', () => {
  const viewModel = buildH2HHeroViewModel({
    stats: {
      total_matches: 0,
      my_wins: 0,
      opponent_wins: 0,
      avg_score_diff: 0,
      max_win_streak: 0
    },
    opponent: { name: '阿杰' },
    history: []
  })

  assert.deepEqual(viewModel.badges, ['等待首场交锋'])
})

test('buildH2HHeroViewModel uses single-match momentum badges instead of 五五开 for 1-0 or 0-1 samples', () => {
  const wonFirst = buildH2HHeroViewModel({
    stats: { total_matches: 1, my_wins: 1, opponent_wins: 0 },
    opponent: { name: '代勇' },
    history: [{ id: 93, result: 1 }]
  })
  const lostFirst = buildH2HHeroViewModel({
    stats: { total_matches: 1, my_wins: 0, opponent_wins: 1 },
    opponent: { name: '柯秉中' },
    history: [{ id: 93, result: 2 }]
  })

  assert.equal(wonFirst.title, '你对代勇略占上风')
  assert.deepEqual(wonFirst.badges, ['先下一城'])
  assert.equal(lostFirst.title, '你对柯秉中略处下风')
  assert.deepEqual(lostFirst.badges, ['首战惜败'])
})

import { toLocalRFC3339 } from '../utils/format.js'

const localIso = (y, m, d, h) => toLocalRFC3339(new Date(y, m - 1, d, h, 0, 0, 0))

test('buildH2HCalendarViewModel aggregates same-day wins and losses', () => {
  const calendar = buildH2HCalendarViewModel([
    { id: 1, result: 1, match_time: localIso(2026, 4, 15, 10) },
    { id: 2, result: 1, match_time: localIso(2026, 4, 15, 12) },
    { id: 3, result: 2, match_time: localIso(2026, 4, 15, 14) },
    { id: 4, result: 2, match_time: localIso(2026, 4, 17, 18) }
  ], { monthKey: '2026-04' })

  assert.equal(calendar.title, '2026年4月')
  assert.equal(calendar.cells.length, 42)

  const day15 = calendar.cells.find((cell) => cell.dateKey === '2026-04-15')
  assert.equal(day15.day, 15)
  assert.equal(day15.isCurrentMonth, true)
  assert.equal(day15.winCount, 2)
  assert.equal(day15.lossCount, 1)
  assert.equal(day15.matchCount, 3)
  assert.deepEqual(day15.matchIds, [1, 2, 3])

  const leadingCell = calendar.cells[0]
  assert.equal(leadingCell.dateKey, '2026-03-29')
  assert.equal(leadingCell.isCurrentMonth, false)
})

test('buildH2HMatchCards only tags dominant wins and heavy losses', () => {
  const cards = buildH2HMatchCards([
    {
      id: 10,
      game_type_name: '中八',
      my_score: 7,
      opponent_score: 5,
      result: 1,
      match_time: '2026-03-28T10:00:00Z'
    },
    {
      id: 11,
      game_type_name: '中八',
      my_score: 7,
      opponent_score: 1,
      result: 1,
      match_time: '2026-03-28T11:00:00Z'
    },
    {
      id: 12,
      game_type_name: '中八',
      my_score: 1,
      opponent_score: 7,
      result: 2,
      match_time: '2026-03-28T12:00:00Z'
    },
    {
      id: 13,
      game_type_name: '中八',
      my_score: 4,
      opponent_score: 4,
      result: 3,
      match_time: '2026-03-28T13:00:00Z'
    }
  ])

  assert.equal(cards[0].scoreText, '7 : 5')
  assert.equal(cards[0].diffText, '+2')
  assert.deepEqual(cards[0].tags, [])
  assert.deepEqual(cards[1].tags, ['大胜'])
  assert.deepEqual(cards[2].tags, ['被压制'])
  assert.deepEqual(cards[3].tags, [])
})

test('resolveH2HPageStatus returns partial when only stats are available', () => {
  assert.equal(
    resolveH2HPageStatus({
      statsLoaded: true,
      historyLoaded: false,
      totalMatches: 6,
      historyLength: 0,
      hasError: true
    }),
    'partial'
  )
})

test('resolveH2HPageStatus returns empty when there are no matches', () => {
  assert.equal(
    resolveH2HPageStatus({
      statsLoaded: true,
      historyLoaded: true,
      totalMatches: 0,
      historyLength: 0,
      hasError: false
    }),
    'empty'
  )
})

test('resolveH2HPageStatus prefers partial over ready when stale loaded flags meet a fresh error', () => {
  assert.equal(
    resolveH2HPageStatus({
      statsLoaded: true,
      historyLoaded: true,
      totalMatches: 6,
      historyLength: 6,
      hasError: true
    }),
    'partial'
  )
})

test('shouldShowH2HSummaryCard hides hero when stats are unavailable in partial states', () => {
  assert.equal(
    shouldShowH2HSummaryCard({
      pageStatus: 'partial',
      statsLoaded: false
    }),
    false
  )
  assert.equal(
    shouldShowH2HSummaryCard({
      pageStatus: 'partial',
      statsLoaded: true
    }),
    true
  )
})
