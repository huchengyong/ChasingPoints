export const resolvePlayingViewerUi = ({
  viewerRole = 'player1',
  canScore = true,
  canUndo = true,
  canFinish = true,
  refereeName = '',
  canRequestFinish,
  canConfirmFinish,
  canDisputeFinish,
  canWithdrawFinish,
  finishState = 'none',
  lastAction = null
} = {}) => {
  const hasFinishCapabilities = [
    canRequestFinish,
    canConfirmFinish,
    canDisputeFinish,
    canWithdrawFinish,
    finishState !== 'none',
    lastAction !== null
  ].some(value => value !== undefined && value !== false)

  const withFinishCapabilities = (base) => {
    if (!hasFinishCapabilities) return base
    const pendingHint = viewerRole === 'spectator' ? '选手正在确认结束对局' : '等待对手处理结束确认'
    return {
      ...base,
      readonlyHint: finishState === 'pending_confirmation' ? pendingHint : base.readonlyHint,
      showFinishRequestButton: !!canRequestFinish,
      showFinishConfirmButton: !!canConfirmFinish,
      showFinishDisputeButton: !!canDisputeFinish,
      showFinishWithdrawButton: !!canWithdrawFinish,
      finishState,
      lastAction
    }
  }

  if (viewerRole === 'spectator') {
    const trimmedReferee = String(refereeName || '').trim()
    return withFinishCapabilities({
      leftIdentity: '选手1',
      rightIdentity: '选手2',
      subtitleSuffix: '选手1 / 选手2',
      roleLabel: '观赛视角',
      showActionPanel: false,
      showUndoButton: false,
      showFinishButton: false,
      readonlyHint: trimmedReferee ? `本场由${trimmedReferee}负责记分` : '比分将随现场实时同步'
    })
  }

  if (viewerRole === 'referee') {
    return withFinishCapabilities({
      leftIdentity: '选手1',
      rightIdentity: '选手2',
      subtitleSuffix: '选手1 / 选手2',
      roleLabel: '裁判视角',
      showActionPanel: !!canScore,
      showUndoButton: !!canUndo,
      showFinishButton: !!canFinish,
      readonlyHint: ''
    })
  }

  return withFinishCapabilities({
    leftIdentity: '我方',
    rightIdentity: '对手',
    subtitleSuffix: '我方 / 对手',
    roleLabel: '选手视角',
    showActionPanel: !!canScore,
    showUndoButton: !!canUndo,
    showFinishButton: !!canFinish,
    readonlyHint: !canScore ? `本场由${refereeName || '裁判'}负责记分` : ''
  })
}
