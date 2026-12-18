import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import {
  buildH2HHistoryParams,
  buildH2HCurrentMonthKey,
  buildH2HMonthDateRange,
  shiftH2HMonthKey,
  buildH2HLoadFailureAction,
  buildH2HViewModel,
  H2H_HIDDEN_EMPTY_STATE,
  isH2HHiddenResponse,
  normalizeH2HRecordOptions,
  shouldApplyH2HHistoryResponse
} from '../utils/h2h-record.js'

test('buildH2HHistoryParams prefers opponent_id when available', () => {
  assert.deepEqual(
    buildH2HHistoryParams({
      opponentId: 18,
      fallbackOpponentId: 0,
      opponentName: '球友 A',
      page: 2,
      pageSize: 20,
      result: 1
    }),
    {
      opponent_id: 18,
      page: 2,
      page_size: 20,
      result: 1
    }
  )
})

test('buildH2HHistoryParams falls back to opponent_name for anonymous opponents', () => {
  assert.deepEqual(
    buildH2HHistoryParams({
      opponentId: 0,
      fallbackOpponentId: 0,
      opponentName: '线下朋友',
      page: 1,
      pageSize: 20,
      result: 0
    }),
    {
      opponent_name: '线下朋友',
      page: 1,
      page_size: 20
    }
  )
})

test('buildH2HHistoryParams carries target_user_id in friend mode', () => {
  assert.deepEqual(
    buildH2HHistoryParams({
      targetUserId: 52,
      opponentId: 18,
      fallbackOpponentId: 0,
      opponentName: '球友 A',
      page: 1,
      pageSize: 20,
      result: 2
    }),
    {
      target_user_id: 52,
      opponent_id: 18,
      page: 1,
      page_size: 20,
      result: 2
    }
  )
})

test('buildH2HHistoryParams includes optional RFC3339 time range for calendar requests', () => {
  assert.deepEqual(
    buildH2HHistoryParams({
      opponentId: 18,
      page: 1,
      pageSize: 100,
      startAt: '2026-04-01T00:00:00Z',
      endAt: '2026-05-01T00:00:00Z'
    }),
    {
      opponent_id: 18,
      page: 1,
      page_size: 100,
      start_at: '2026-04-01T00:00:00Z',
      end_at: '2026-05-01T00:00:00Z'
    }
  )
})

test('buildH2HMonthDateRange returns local half-open RFC3339 boundaries', () => {
  const range = buildH2HMonthDateRange('2026-04')
  const wantStart = new Date(2026, 3, 1, 0, 0, 0, 0).getTime()
  const wantEnd = new Date(2026, 4, 1, 0, 0, 0, 0).getTime()
  assert.equal(new Date(range.startAt).getTime(), wantStart)
  assert.equal(new Date(range.endAt).getTime(), wantEnd)
})

test('buildH2HCurrentMonthKey returns the local calendar month', () => {
  assert.equal(buildH2HCurrentMonthKey(new Date(2026, 3, 30, 10, 0, 0)), '2026-04')
})

test('shiftH2HMonthKey moves across year boundaries', () => {
  assert.equal(shiftH2HMonthKey('2026-01', -1), '2025-12')
  assert.equal(shiftH2HMonthKey('2026-12', 1), '2027-01')
})

test('normalizeH2HRecordOptions decodes both target user and opponent context', () => {
  assert.deepEqual(
    normalizeH2HRecordOptions({
      target_user_id: '52',
      target_name: encodeURIComponent('球友 B'),
      target_avatar: encodeURIComponent('https://img.example/b.png'),
      opponent_id: '18',
      opponent_name: encodeURIComponent('阿杰')
    }),
    {
      targetUserId: 52,
      targetName: '球友 B',
      targetAvatar: 'https://img.example/b.png',
      opponentId: 18,
      opponentName: '阿杰'
    }
  )
})

test('buildH2HViewModel keeps current self-vs-opponent copy by default', () => {
  assert.deepEqual(
    buildH2HViewModel({
      targetUserId: 0,
      targetName: '',
      opponentName: '阿杰'
    }),
    {
      isTargetMode: false,
      navigationTitle: '交锋记录 - 阿杰',
      subjectName: '你',
      winRateLabel: '你对阿杰的胜率是'
    }
  )
})

test('buildH2HViewModel switches to friend-vs-opponent copy in target mode', () => {
  assert.deepEqual(
    buildH2HViewModel({
      targetUserId: 52,
      targetName: '球友 B',
      opponentName: '阿杰'
    }),
    {
      isTargetMode: true,
      navigationTitle: '球友 B的交锋记录',
      subjectName: '球友 B',
      winRateLabel: '球友 B 对阿杰的胜率是'
    }
  )
})

test('buildH2HViewModel exposes a current-user opponent marker in friend detail mode', () => {
  assert.deepEqual(
    buildH2HViewModel({
      targetUserId: 52,
      targetName: '球友 B',
      opponentId: 18,
      opponentName: '我自己',
      currentUserId: 18
    }),
    {
      isTargetMode: true,
      navigationTitle: '球友 B的交锋记录',
      subjectName: '球友 B',
      winRateLabel: '球友 B 对我自己的胜率是',
      isOpponentMe: true
    }
  )
})

test('buildH2HLoadFailureAction requests a toast and navigateBack for target access failures', () => {
  assert.deepEqual(
    buildH2HLoadFailureAction({
      targetUserId: 52,
      error: new Error('仅可查看好友的对方战绩')
    }),
    {
      shouldNavigateBack: true,
      toastMessage: '仅可查看好友的对方战绩'
    }
  )
})

test('buildH2HLoadFailureAction ignores generic self-mode failures', () => {
  assert.equal(
    buildH2HLoadFailureAction({
      targetUserId: 0,
      error: new Error('网络请求失败')
    }),
    null
  )
})

test('isH2HHiddenResponse only treats an explicit hidden flag as hidden', () => {
  assert.equal(isH2HHiddenResponse({ success: true, hidden: true }), true)
  assert.equal(isH2HHiddenResponse({ success: true, hidden: false }), false)
  assert.equal(isH2HHiddenResponse({ success: true, stats: {} }), false)
  assert.deepEqual(H2H_HIDDEN_EMPTY_STATE, {
    title: '对方已隐藏战绩'
  })
})

test('h2h record page renders the hidden empty state instead of fake stats', () => {
  const source = readFileSync(new URL('../subPages/user/h2hRecord.vue', import.meta.url), 'utf8')

  assert.match(source, /H2H_HIDDEN_EMPTY_STATE/)
  assert.match(source, /isH2HHiddenResponse\(res\)/)
  assert.match(source, /class="hidden-wrapper" v-if="h2hHidden"/)
  assert.match(source, /h2hHidden\.value = true[\s\S]*hasMore\.value = false/)
})

test('shouldApplyH2HHistoryResponse ignores stale filter responses', () => {
  assert.equal(shouldApplyH2HHistoryResponse({
    requestId: 4,
    latestRequestId: 5
  }), false)

  assert.equal(shouldApplyH2HHistoryResponse({
    requestId: 5,
    latestRequestId: 5
  }), true)
})

test('h2h record page handles target access failures with an explicit navigateBack flow', () => {
  const source = readFileSync(new URL('../subPages/user/h2hRecord.vue', import.meta.url), 'utf8')

  assert.match(source, /buildH2HLoadFailureAction/)
  assert.match(source, /uni\.navigateBack/)
})

test('h2h record page uses view models, exposes retry copy, and links cards to match detail', () => {
  const source = readFileSync(new URL('../subPages/user/h2hRecord.vue', import.meta.url), 'utf8')

  assert.match(source, /buildH2HHeroViewModel/)
  assert.match(source, /buildH2HCalendarViewModel/)
  assert.match(source, /shouldShowH2HSummaryCard/)
  assert.match(source, /matchDetail\?match_id=\$\{matchId\}&source=history&perspective_user_id=\$\{subjectUserId\}/)
  assert.match(source, /重新加载/)
  assert.match(source, /:aria-label="getCalendarCellAriaLabel\(cell\)"/)
  assert.match(source, /胜\{\{ cell\.winCount \}\}/)
  assert.match(source, /负\{\{ cell\.lossCount \}\}/)
  assert.match(source, /平\{\{ cell\.drawCount \}\}/)
  assert.match(source, /:aria-pressed="historyViewMode === 'calendar'"/)
  assert.match(source, /showSummaryCard && !routeViewModel\.isTargetMode/)
})

test('h2h record page merges calendar and list into one month-filtered history section', () => {
  const source = readFileSync(new URL('../subPages/user/h2hRecord.vue', import.meta.url), 'utf8')
  const style = readFileSync(new URL('../subPages/user/h2hRecord.scss', import.meta.url), 'utf8')

  assert.match(source, /<text class="history-section-title">比赛历史<\/text>/)
  assert.match(source, /<view class="history-section-header">[\s\S]*<view class="history-month-row">[\s\S]*<view class="history-view-switch">/)
  assert.match(source, /historyViewMode/)
  assert.match(source, /shiftHistoryMonth/)
  assert.match(source, /pageSize = 20/)
  assert.match(source, /getH2HOverview\(buildH2HParams\(1\)\)/)
  assert.doesNotMatch(source, /getH2HStats\(/)
  assert.doesNotMatch(source, /fetchCalendarHistory|fetchMonthHistory/)
  assert.doesNotMatch(source, />全部</)
  assert.doesNotMatch(source, />胜利</)
  assert.doesNotMatch(source, />失败</)
  assert.doesNotMatch(source, />最近5场</)
  assert.match(source, /calendarViewModel\.weekdays/)
  assert.match(source, /cell\.winCount/)
  assert.match(source, /cell\.lossCount/)
  assert.match(source, /cell\.drawCount > 0/)
  assert.match(source, /class="calendar-result-dot draw"/)
  assert.doesNotMatch(source, /<view class="h2h-calendar-card"[\s\S]*?<view class="empty-wrapper compact" v-if="!hasCalendarMatches">/)
  assert.match(source, /class="history-month-button"\s+aria-label="上个月"\s+@click="shiftHistoryMonth\(-1\)"/)
  assert.match(source, /class="history-month-button"\s+aria-label="下个月"\s+@click="shiftHistoryMonth\(1\)"/)
  assert.match(style, /\.history-view-switch/)
  assert.match(style, /\.history-month-button/)
  assert.match(style, /\$success-green:\s*#18B05B;/)
  assert.match(style, /\$success-green-dark:\s*#22C55E;/)
  assert.match(style, /\$loss-red:\s*#EF4444;/)
  assert.match(style, /\.calendar-result-dot[\s\S]*&\.win[\s\S]*background-color:\s*\$success-green;/)
  assert.match(style, /\.calendar-result-dot[\s\S]*&\.lose[\s\S]*background-color:\s*\$loss-red;/)
  assert.match(style, /\.calendar-result-dot[\s\S]*&\.draw[\s\S]*background-color:\s*\$text-tertiary-light;/)
  assert.match(style, /\.calendar-result-dot\.draw\s*\{\s*background-color:\s*\$text-tertiary-dark;/)
})
