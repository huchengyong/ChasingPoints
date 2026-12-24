const normalizeActor = (actor) => actor === 1 ? 1 : 2

export const resolveMatchApiActor = ({ viewerRole = 'player1', isPlayer1 = true, uiActor = 2 } = {}) => {
  const actor = normalizeActor(uiActor)
  if (viewerRole === 'referee' || isPlayer1) return actor
  return actor === 1 ? 2 : 1
}

export const resolveScoringParticipantLabel = ({ viewerRole = 'player1', uiActor = 2 } = {}) => {
  const actor = normalizeActor(uiActor)
  if (viewerRole === 'referee') return actor === 1 ? '选手1' : '选手2'
  return actor === 1 ? '我方' : '对手'
}

export const buildRoundWinActionOptions = ({ gameType, viewerRole = 'player1', uiActor = 2 } = {}) => {
  const label = resolveScoringParticipantLabel({ viewerRole, uiActor })
  if (gameType === 4) {
    return [
      { type: 'normal', score: 1, title: `${label}普胜`, desc: `本局计给${label}` },
      { type: 'small_gold', score: 1, title: `${label}小金`, desc: `${label}金球直接制胜` },
      { type: 'big_gold', score: 1, title: `${label}大金`, desc: `${label}开球直接制胜` }
    ]
  }
  return [
    { type: 'normal', score: 1, title: `${label}普胜`, desc: `本局计给${label}` },
    { type: 'break_clear', score: 1, title: `${label}炸清`, desc: `${label}直接清台获胜` },
    { type: 'continue_clear', score: 1, title: `${label}接清`, desc: `${label}连续清台获胜` }
  ]
}

// 九球追分的赢法与分值，服务端按同一张表校验。
const JIUQIU_WINS = [
  { type: 'normal', score: 4, title: '普胜' },
  { type: 'small_gold', score: 7, title: '小金' },
  { type: 'big_gold', score: 10, title: '大金' }
]

export const buildJiuqiuWinOptions = ({ viewerRole = 'player1', uiActor = 2 } = {}) => {
  const label = resolveScoringParticipantLabel({ viewerRole, uiActor })
  return JIUQIU_WINS.map(win => ({ ...win, desc: `+${win.score}`, ariaLabel: `${label}${win.title}，加 ${win.score} 分` }))
}

// 结束确认的处理结果不改变比分，只能用服务端的文字说明。
const FINISH_RESULT_ACTIONS = ['finish_dispute', 'finish_withdraw', 'finish_expired']

/**
 * 九球追分比分下方的最近一次得分；win 的 actor 是得分方，foul 的 actor 是犯规方、得分归另一方。
 * @param {object} options
 * @param {object|null} options.lastAction 服务端的 last_action，actor 固定为选手1 / 选手2
 * @param {boolean} [options.isPlayer1] 左侧是否为选手1，裁判与观赛时恒为 true
 * @param {string[]} [options.labels] 左右两侧的称呼
 * @returns {{ side: number, text: string, isFoul: boolean } | null} side：0 左、1 右、-1 居中的文字说明
 */
export const resolveJiuqiuLastScore = ({ lastAction, isPlayer1 = true, labels = ['我方', '对手'] } = {}) => {
  const { action_type: type, actor, score_change: score, description } = lastAction || {}
  if (FINISH_RESULT_ACTIONS.includes(type)) return description ? { side: -1, text: description, isFoul: false } : null
  if (!['win', 'foul'].includes(type) || ![1, 2].includes(actor) || !(score > 0)) return null
  const actorSide = actor === (isPlayer1 ? 1 : 2) ? 0 : 1
  if (type === 'foul') return { side: 1 - actorSide, text: `${labels[actorSide]}犯规 +${score}`, isFoul: true }
  const title = JIUQIU_WINS.find(win => win.score === score)?.title
  return { side: actorSide, text: title ? `${title} +${score}` : `+${score}`, isFoul: false }
}
