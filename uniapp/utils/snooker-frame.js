// 结束整场前先结算仍在进行的当前局。只有旧版规则的存量对局会带着未结算的局走到这里，
// 新规则对局由服务端保证当前局已结束。
export const resolveSnookerFinishMatchAction = ({
  currentFrameStarted,
  myFrameScore,
  opponentFrameScore
} = {}) => {
  const myScore = Number(myFrameScore) || 0
  const opponentScore = Number(opponentFrameScore) || 0

  if (!currentFrameStarted || (myScore === 0 && opponentScore === 0)) {
    return { action: 'finish_match' }
  }
  if (myScore === opponentScore) {
    return {
      action: 'blocked',
      message: '当前局比分相同，请撤销上一杆后再结束本场对局'
    }
  }
  return {
    action: 'settle_and_finish_match',
    winner: myScore > opponentScore ? 1 : 2
  }
}
