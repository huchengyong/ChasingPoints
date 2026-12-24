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

/**
 * 九球追分、中式八球与美式九球的「···」菜单项。
 * 整场认输由调用方按赛制判断；裁判没有自己的一方，分别给出两位选手的入口。
 */
export const buildMatchMenuOptions = ({ viewerRole = 'player1', showInviteReferee = false, canConcedeMatch = false } = {}) => {
  const options = showInviteReferee ? [{ key: 'invite_referee', title: '邀请裁判' }] : []
  if (!canConcedeMatch) return options
  if (viewerRole !== 'referee') return [...options, { key: 'concede_match', title: '认输整场比赛' }]
  return [...options, { key: 'concede_match_1', title: '选手1认输整场比赛' }, { key: 'concede_match_2', title: '选手2认输整场比赛' }]
}

// 九球追分、中式八球与美式九球 0:0 尚未记分时不能结束结算，仅向无裁判接管的发起方开放「取消对局」入口，
// 既避免开错模式或临时不打时卡死，也不给已产生比分的排位赛留逃跑口子。
export const canCancelUnscoredMatch = ({
  viewerRole = '',
  refereeBound = false,
  finishState = 'none',
  matchStatus = 1,
  gameType = 0,
  myScore = 0,
  opponentScore = 0,
  canFinish = false,
  canRequestFinish = false
} = {}) => {
  if (Number(matchStatus) === 2 || Number(matchStatus) === 3) return false
  if (viewerRole !== 'player1' || refereeBound || finishState === 'pending_confirmation') return false
  if (![2, 3, 4].includes(Number(gameType))) return false
  if (Number(myScore) !== 0 || Number(opponentScore) !== 0) return false
  return !canFinish && !canRequestFinish
}
