import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import { resolveMatchRankingRightsSummary } from '../utils/member-ranking-rights.js'
import {
  buildMatchRewardHonorWallUrl,
  MATCH_REWARD_MAX_ATTEMPTS,
  MATCH_REWARD_RETRY_DELAY_MS,
  resolveMatchRewardSummary,
  resolveMatchScoreSummaryText,
  resolveMatchStatRows,
  resolveMatchViewerOutcome,
  resolveMatchViewerWin
} from '../utils/match-result-page.js'

const matchApiSource = readFileSync(new URL('../api/match.js', import.meta.url), 'utf8')
const matchResultSource = readFileSync(new URL('../subPages/match/matchResult.vue', import.meta.url), 'utf8')

test('resolveMatchRankingRightsSummary marks highlights as recorded only when no rank detail was counted', () => {
  const summary = resolveMatchRankingRightsSummary({
    achievements: {
      break_clear: 1,
      break_100: 1
    },
    my_rank_details: [
      { label: '基础分', value: 20 }
    ]
  })

  assert.equal(summary.countedInRanking, false)
  assert.equal(summary.badgeText, '高光仅记录')
  assert.match(summary.description, /普通用户高光会保留记录，VIP用户才会按等级倍率计入/)
})

test('resolveMatchRankingRightsSummary explains counted member highlights and daily cap clipping', () => {
  const summary = resolveMatchRankingRightsSummary({
    achievements: {
      break_147: 1
    },
    my_rank_details: [
      { label: '基础分', value: 20 },
      { label: 'VIP特殊战绩分', value: 30 },
      { label: '每日封顶', value: -6 }
    ]
  })

  assert.equal(summary.countedInRanking, true)
  assert.equal(summary.capped, true)
  assert.equal(summary.badgeText, '已计入并触发封顶')
  assert.match(summary.description, /30 分特殊战绩已计入排位/)
  assert.match(summary.description, /6 分受到VIP特殊战绩单日上限影响/)
})

test('resolveMatchRankingRightsSummary falls back to base-rank explanation without achievements', () => {
  const summary = resolveMatchRankingRightsSummary({
    achievements: {},
    my_rank_details: [{ label: '基础分', value: 20 }]
  })

  assert.equal(summary.countedInRanking, false)
  assert.equal(summary.recordedAchievementsText, '')
  assert.equal(summary.title, '本场没有可计入排位的特殊战绩')
})

test('resolveMatchRewardSummary maps ready rewards into achievement and title view models', () => {
  const summary = resolveMatchRewardSummary({
    success: true,
    status: 'ready',
    list: [{
      achievement_id: 12,
      achievement_key: 'first_win',
      achievement_name: '首胜',
      description: '赢得第一场有效排位',
      icon: '/static/achievement/first-win.png',
      reward_title_id: 7,
      reward_title_name: '初露锋芒',
      unlocked_at: '2026-07-23 20:00:00'
    }]
  })

  assert.equal(summary.state, 'ready')
  assert.equal(summary.visible, true)
  assert.equal(summary.rewards.length, 1)
  assert.equal(summary.rewards[0].achievementName, '首胜')
  assert.equal(summary.rewards[0].rewardTitleName, '初露锋芒')
  assert.equal(summary.shouldRetry, false)
})

test('resolveMatchRewardSummary hides a ready empty summary', () => {
  const summary = resolveMatchRewardSummary({ success: true, status: 'ready', list: [] })

  assert.equal(summary.state, 'empty')
  assert.equal(summary.visible, false)
  assert.deepEqual(summary.rewards, [])
})

test('resolveMatchRewardSummary keeps pending distinct from empty and limits retries', () => {
  const retrying = resolveMatchRewardSummary(
    { success: true, status: 'pending', message: '正在结算', list: [] },
    { attempt: 1, maxAttempts: 3 }
  )
  const exhausted = resolveMatchRewardSummary(
    { success: true, status: 'pending', list: [] },
    { attempt: 3, maxAttempts: 3 }
  )

  assert.equal(retrying.state, 'pending')
  assert.equal(retrying.visible, true)
  assert.equal(retrying.message, '正在结算')
  assert.equal(retrying.shouldRetry, true)
  assert.equal(exhausted.state, 'pending')
  assert.equal(exhausted.shouldRetry, false)
})

test('resolveMatchRewardSummary hides the module when the API fails', () => {
  const summary = resolveMatchRewardSummary({
    success: false,
    message: '奖励数据暂不可用'
  })

  assert.equal(summary.state, 'error')
  assert.equal(summary.visible, false)
  assert.equal(summary.message, '奖励数据暂不可用')
  assert.equal(summary.shouldRetry, false)
})

test('match reward honor wall url carries the match game type', () => {
  assert.equal(
    buildMatchRewardHonorWallUrl(4),
    '/subPages/achievement/index?game_type=4&tab=career'
  )
  assert.equal(
    buildMatchRewardHonorWallUrl('unsupported'),
    '/subPages/achievement/index?game_type=3&tab=career'
  )
})

test('match result page queries the current user summary by match id and renders rewards before actions', () => {
  assert.match(matchApiSource, /getMatchRewardSummary/)
  assert.match(matchApiSource, /\/api\/match\/reward-summary/)
  assert.match(matchResultSource, /getMatchRewardSummary\(\{ match_id: matchId\.value \}\)/)
  assert.doesNotMatch(matchResultSource, /getMatchRewardSummary\(\{[^}]*user_id/)
  assert.match(matchResultSource, /v-if="rewardSummary\.visible"/)
  assert.match(matchResultSource, /rewardSummary\.state === 'pending'/)
  assert.match(matchResultSource, /MATCH_REWARD_MAX_ATTEMPTS/)
  assert.match(matchResultSource, /MATCH_REWARD_RETRY_DELAY_MS/)
  assert.match(matchResultSource, /buildMatchRewardHonorWallUrl\(matchData\.value\.game_type\)/)
  assert.ok(matchResultSource.indexOf('reward-section') < matchResultSource.indexOf('class="footer"'))
  assert.equal(MATCH_REWARD_MAX_ATTEMPTS, 3)
  assert.equal(MATCH_REWARD_RETRY_DELAY_MS, 800)
})

test('resolveMatchViewerOutcome prefers the settled result over frame scores', () => {
  // 自由局数整场认输：认输方局分领先但结果为负，胜方局分落后但结果为胜。
  assert.equal(resolveMatchViewerOutcome({ result: 2, myScore: 2, opponentScore: 1 }), 'loss')
  assert.equal(resolveMatchViewerOutcome({ result: 1, myScore: 1, opponentScore: 2 }), 'win')
  // 已结算平局不按局分判胜负。
  assert.equal(resolveMatchViewerOutcome({ result: 3, myScore: 2, opponentScore: 1 }), 'draw')
  // 旧响应缺少 result 或对局未结算时按比分判断，比分相等为平局。
  assert.equal(resolveMatchViewerOutcome({ myScore: 3, opponentScore: 1 }), 'win')
  assert.equal(resolveMatchViewerOutcome({ myScore: 1, opponentScore: 3 }), 'loss')
  assert.equal(resolveMatchViewerOutcome({ myScore: 2, opponentScore: 2 }), 'draw')
  assert.equal(resolveMatchViewerOutcome({ result: 0, myScore: 1, opponentScore: 3 }), 'loss')
  // 旧 API 仍然只回答是否获胜。
  assert.equal(resolveMatchViewerWin({ result: 3, myScore: 2, opponentScore: 1 }), false)
  assert.match(matchResultSource, /resolveMatchViewerOutcome\(\{\s*result: matchData\.value\.result/)
})

test('resolveMatchScoreSummaryText handles match concession without inverted lead copy', () => {
  assert.equal(
    resolveMatchScoreSummaryText({
      isReferee: false,
      outcome: 'loss',
      gameType: 1,
      myScore: 2,
      opponentScore: 1,
      isMatchConcession: true
    }),
    '整场认输，本场告负'
  )
  assert.equal(
    resolveMatchScoreSummaryText({
      isReferee: false,
      outcome: 'win',
      gameType: 1,
      myScore: 1,
      opponentScore: 2,
      isMatchConcession: true
    }),
    '对手整场认输，本场获胜'
  )
  assert.equal(
    resolveMatchScoreSummaryText({
      isReferee: false,
      outcome: 'win',
      gameType: 3,
      myScore: 5,
      opponentScore: 2,
      isMatchConcession: false
    }),
    '领先 3 局收下对局'
  )
  assert.equal(
    resolveMatchScoreSummaryText({
      isReferee: false,
      outcome: 'loss',
      gameType: 2,
      myScore: 10,
      opponentScore: 16,
      isMatchConcession: false
    }),
    '落后 6 分结束对局'
  )
  assert.equal(
    resolveMatchScoreSummaryText({
      isReferee: true,
      outcome: 'win',
      gameType: 2,
      myScore: 16,
      opponentScore: 13,
      isMatchConcession: false
    }),
    '本场最终比分'
  )
  assert.match(matchResultSource, /resolveMatchScoreSummaryText\(/)
})

test('resolveMatchRewardSummary resolves achievement icons stored as static paths to the CDN', () => {
  const summary = resolveMatchRewardSummary({
    success: true,
    status: 'ready',
    list: [{ achievement_id: 1, achievement_key: 'wins_1', icon: '/static/images/achievements/wins_1.png' }]
  })

  assert.equal(summary.rewards[0].icon, 'https://cdn.zhuifen.cn/static/images/achievements/wins_1.png')
})

// 标签与说明取自 backend/internal/logic/match_summary_helper.go
test('resolveMatchStatRows drops what the report already shows and keeps only the explanations that define a term', () => {
  const rows = resolveMatchStatRows([
    { label: '我的胜率', value: '58%', desc: '当前历史胜率表现' },
    { label: '对手胜率', value: '46%', desc: '用于感知本场对手强度' },
    { label: '总局数', value: '10 局', desc: '本场已完成局数' },
    { label: '本场分差', value: '4 局', desc: '以当前视角统计的领先/落后局差' },
    { label: '我的普胜局', value: '5 局', desc: '常规胜局数量' },
    { label: '我的特殊胜局', value: '2 局', desc: '炸清与接清合计' },
    { label: '结束时间', value: '2026-12-20T08:20:49Z', desc: '本场对局结束时间' }
  ], [{ label: '炸清次数', value: '2 次' }])

  assert.deepEqual(rows.map(({ label, value, desc }) => [label, value, desc]), [
    ['总局数', '10 局', ''],
    ['我的普胜局', '5 局', ''],
    ['我的特殊胜局', '2 局', '炸清与接清合计']
  ])
})

test('resolveMatchStatRows does not repeat a highlight but keeps the row when there is no such highlight', () => {
  const stats = [
    { label: '总得分', value: '29 分', desc: '双方本场合计得分' },
    { label: '最高连续得分', value: '7 分', desc: '不被对手打断的连续得分峰值' },
    { label: '记录时间', value: '2026-12-20T08:20:49Z', desc: '本场总结生成时间' }
  ]

  assert.deepEqual(
    resolveMatchStatRows(stats, [{ label: '最高连续得分', value: '7 分' }]).map(({ label, desc }) => [label, desc]),
    [['总得分', '双方本场合计得分']]
  )
  assert.deepEqual(resolveMatchStatRows(stats, []).map((item) => item.label), ['总得分', '最高连续得分'])
})

test('resolveMatchStatRows keeps the wording that marks a snooker best break as a personal record', () => {
  const rows = resolveMatchStatRows([
    { label: '我的最高单杆', value: '72 分', desc: '当前个人单杆得分上限' },
    { label: '对手最高单杆', value: '64 分', desc: '当前对手单杆得分上限' },
    { label: '我的50+次数', value: '1 次', desc: '本场个人打出 50+ 的杆数' },
    { label: '对手50+次数', value: '0 次', desc: '对手本场打出 50+ 的杆数' }
  ], [{ label: '50+次数', value: '1 次' }])

  assert.deepEqual(rows.map((item) => item.desc), ['当前个人单杆得分上限', '当前对手单杆得分上限', '', ''])
})

test('resolveMatchStatRows tolerates missing data', () => {
  assert.deepEqual(resolveMatchStatRows(), [])
  assert.deepEqual(resolveMatchStatRows(null, null), [])
  assert.deepEqual(resolveMatchStatRows([null], [null]), [])
})
