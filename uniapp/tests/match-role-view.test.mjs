import test from 'node:test'
import assert from 'node:assert/strict'

import { resolvePlayingViewerUi } from '../utils/match-role-view.js'

test('resolvePlayingViewerUi keeps referee as the sole writer', () => {
  assert.deepEqual(
    resolvePlayingViewerUi({
      viewerRole: 'referee',
      canScore: true,
      canUndo: true,
      canFinish: true,
      refereeName: '助教丙'
    }),
    {
      leftIdentity: '选手1',
      rightIdentity: '选手2',
      subtitleSuffix: '选手1 / 选手2',
      roleLabel: '裁判视角',
      showActionPanel: true,
      showUndoButton: true,
      showFinishButton: true,
      readonlyHint: ''
    }
  )
})

test('resolvePlayingViewerUi turns players into readonly viewers after referee binding', () => {
  assert.deepEqual(
    resolvePlayingViewerUi({
      viewerRole: 'player1',
      canScore: false,
      canUndo: false,
      canFinish: false,
      refereeName: '助教丙'
    }),
    {
      leftIdentity: '我方',
      rightIdentity: '对手',
      subtitleSuffix: '我方 / 对手',
      roleLabel: '选手视角',
      showActionPanel: false,
      showUndoButton: false,
      showFinishButton: false,
      readonlyHint: '本场由助教丙负责记分'
    }
  )
})

test('resolvePlayingViewerUi exposes ranked finish actions from server capabilities', () => {
  assert.deepEqual(
    resolvePlayingViewerUi({
      viewerRole: 'player2',
      canScore: false,
      canUndo: false,
      canFinish: false,
      canConfirmFinish: true,
      canDisputeFinish: true,
      finishState: 'pending_confirmation',
      lastAction: { description: '我方发起结束确认' }
    }),
    {
      leftIdentity: '我方',
      rightIdentity: '对手',
      subtitleSuffix: '我方 / 对手',
      roleLabel: '选手视角',
      showActionPanel: false,
      showUndoButton: false,
      showFinishButton: false,
      readonlyHint: '等待对手处理结束确认',
      showFinishRequestButton: false,
      showFinishConfirmButton: true,
      showFinishDisputeButton: true,
      showFinishWithdrawButton: false,
      finishState: 'pending_confirmation',
      lastAction: { description: '我方发起结束确认' }
    }
  )
})

test('resolvePlayingViewerUi uses neutral spectator hints with or without referee', () => {
  const plain = resolvePlayingViewerUi({
    viewerRole: 'spectator',
    canScore: false,
    canUndo: false,
    canFinish: false
  })
  assert.equal(plain.leftIdentity, '选手1')
  assert.equal(plain.rightIdentity, '选手2')
  assert.equal(plain.roleLabel, '观赛视角')
  assert.equal(plain.readonlyHint, '比分将随现场实时同步')

  const withRef = resolvePlayingViewerUi({
    viewerRole: 'spectator',
    canScore: false,
    canUndo: false,
    canFinish: false,
    refereeName: '助教丙'
  })
  assert.equal(withRef.readonlyHint, '本场由助教丙负责记分')

  const pending = resolvePlayingViewerUi({
    viewerRole: 'spectator',
    canScore: false,
    canUndo: false,
    canFinish: false,
    finishState: 'pending_confirmation'
  })
  assert.equal(pending.readonlyHint, '选手正在确认结束对局')
})
