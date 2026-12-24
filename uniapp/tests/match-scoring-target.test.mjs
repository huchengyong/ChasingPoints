import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

import {
  buildJiuqiuWinOptions,
  buildRoundWinActionOptions,
  resolveJiuqiuLastScore,
  resolveMatchApiActor,
  resolveScoringParticipantLabel
} from '../utils/match-scoring-target.js'

test('match scoring actor keeps referee fixed and converts both player perspectives', () => {
  assert.equal(resolveMatchApiActor({ viewerRole: 'referee', isPlayer1: true, uiActor: 1 }), 1)
  assert.equal(resolveMatchApiActor({ viewerRole: 'referee', isPlayer1: true, uiActor: 2 }), 2)
  assert.equal(resolveMatchApiActor({ viewerRole: 'player1', isPlayer1: true, uiActor: 1 }), 1)
  assert.equal(resolveMatchApiActor({ viewerRole: 'player1', isPlayer1: true, uiActor: 2 }), 2)
  assert.equal(resolveMatchApiActor({ viewerRole: 'player2', isPlayer1: false, uiActor: 1 }), 2)
  assert.equal(resolveMatchApiActor({ viewerRole: 'player2', isPlayer1: false, uiActor: 2 }), 1)
})

test('referee options use fixed participant labels for both round-win game types', () => {
  const chineseEightBall = buildRoundWinActionOptions({ gameType: 3, viewerRole: 'referee', uiActor: 1 })
  const americanNineBall = buildRoundWinActionOptions({ gameType: 4, viewerRole: 'referee', uiActor: 2 })

  assert.deepEqual(chineseEightBall.map(item => item.title), ['选手1普胜', '选手1炸清', '选手1接清'])
  assert.deepEqual(americanNineBall.map(item => item.title), ['选手2普胜', '选手2小金', '选手2大金'])
})

test('jiuqiu options keep the buttons short and name the scorer for screen readers', () => {
  const options = buildJiuqiuWinOptions({ viewerRole: 'referee', uiActor: 1 })
  assert.deepEqual(options.map(item => [item.type, item.score, item.title, item.desc]), [
    ['normal', 4, '普胜', '+4'],
    ['small_gold', 7, '小金', '+7'],
    ['big_gold', 10, '大金', '+10']
  ])
  assert.deepEqual(options.map(item => item.ariaLabel), ['选手1普胜，加 4 分', '选手1小金，加 7 分', '选手1大金，加 10 分'])
  assert.equal(buildJiuqiuWinOptions()[0].ariaLabel, '对手普胜，加 4 分')
})

test('the last jiuqiu score sits under whoever got the points, for both players', () => {
  const win = { action_type: 'win', actor: 1, score_change: 7 }
  assert.deepEqual(resolveJiuqiuLastScore({ lastAction: win }), { side: 0, text: '小金 +7', isFoul: false })
  assert.deepEqual(resolveJiuqiuLastScore({ lastAction: win, isPlayer1: false }), { side: 1, text: '小金 +7', isFoul: false })

  // foul 的 actor 是犯规方，得分归另一方。
  const foul = { action_type: 'foul', actor: 2, score_change: 1 }
  assert.deepEqual(resolveJiuqiuLastScore({ lastAction: foul }), { side: 0, text: '对手犯规 +1', isFoul: true })
  assert.deepEqual(resolveJiuqiuLastScore({ lastAction: foul, isPlayer1: false }), { side: 1, text: '我方犯规 +1', isFoul: true })
  assert.deepEqual(
    resolveJiuqiuLastScore({ lastAction: foul, labels: ['选手1', '选手2'] }),
    { side: 0, text: '选手2犯规 +1', isFoul: true }
  )
})

test('the last jiuqiu score explains a refused finish and ignores everything else', () => {
  assert.deepEqual(
    resolveJiuqiuLastScore({ lastAction: { action_type: 'finish_dispute', actor: 2, score_change: 0, description: '对手提出异议' } }),
    { side: -1, text: '对手提出异议', isFoul: false }
  )
  assert.deepEqual(
    resolveJiuqiuLastScore({ lastAction: { action_type: 'win', actor: 2, score_change: 5 } }),
    { side: 1, text: '+5', isFoul: false },
    'an unknown score still shows the points'
  )
  for (const lastAction of [
    null,
    undefined,
    { action_type: 'round_start', actor: 1, score_change: 0, description: '开始第1局' },
    { action_type: 'finish_request', actor: 1, score_change: 0, description: '我方发起结束确认' },
    { action_type: 'win', actor: 0, score_change: 4 }
  ]) assert.equal(resolveJiuqiuLastScore({ lastAction }), null)
})

test('participant labels follow the viewer', () => {
  assert.equal(resolveScoringParticipantLabel({ viewerRole: 'player1', uiActor: 1 }), '我方')
})

test('playing page exposes referee controls for all four game types without fixed actor 2 writes', () => {
  const page = readFileSync(new URL('../subPages/match/playing.vue', import.meta.url), 'utf8')

  assert.match(page, /isRoundWinMode && isReferee/)
  assert.match(page, /refereeRoundWinGroups/)
  assert.match(page, /gameType\.value === 3 \|\| gameType\.value === 4/)
  assert.match(page, /refereeJiuqiuGroups/)
  assert.match(page, /actor: convertActor\(actor\)/)
  assert.doesNotMatch(page, /actor: convertActor\(2\)/)
})
