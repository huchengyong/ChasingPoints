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

// 中式八球与美式九球每局只记一胜，三种胜法只说明这一局怎么赢的，服务端按同一组胜法校验。
const POOL_WINS = {
  3: [
    { type: 'normal', title: '普胜' },
    { type: 'continue_clear', title: '接清' },
    { type: 'break_clear', title: '炸清' }
  ],
  4: [
    { type: 'normal', title: '普胜' },
    { type: 'small_gold', title: '小金' },
    { type: 'big_gold', title: '大金' }
  ]
}

export const buildPoolWinOptions = ({ gameType, viewerRole = 'player1', uiActor = 2 } = {}) => {
  const label = resolveScoringParticipantLabel({ viewerRole, uiActor })
  return (POOL_WINS[gameType] || []).map(win => ({ ...win, score: 1, ariaLabel: `${label}${win.title}，赢下本局` }))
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

const resolveFinishNote = ({ action_type: type, description } = {}) => (
  FINISH_RESULT_ACTIONS.includes(type) && description ? { side: -1, text: description, isFoul: false } : null
)

/**
 * 九球追分比分下方的最近一次得分；win 的 actor 是得分方，foul 的 actor 是犯规方、得分归另一方。
 * @param {object} options
 * @param {object|null} options.lastAction 服务端的 last_action，actor 固定为选手1 / 选手2
 * @param {boolean} [options.isPlayer1] 左侧是否为选手1，裁判与观赛时恒为 true
 * @param {string[]} [options.labels] 左右两侧的称呼
 * @returns {{ side: number, text: string, isFoul: boolean } | null} side：0 左、1 右、-1 居中的文字说明
 */
export const resolveJiuqiuLastScore = ({ lastAction, isPlayer1 = true, labels = ['我方', '对手'] } = {}) => {
  const { action_type: type, actor, score_change: score } = lastAction || {}
  if (!['win', 'foul'].includes(type) || ![1, 2].includes(actor) || !(score > 0)) return resolveFinishNote(lastAction || {})
  const actorSide = actor === (isPlayer1 ? 1 : 2) ? 0 : 1
  if (type === 'foul') return { side: 1 - actorSide, text: `${labels[actorSide]}犯规 +${score}`, isFoul: true }
  const title = JIUQIU_WINS.find(win => win.score === score)?.title
  return { side: actorSide, text: title ? `${title} +${score}` : `+${score}`, isFoul: false }
}

/** 中式八球与美式九球比分下方的上一局胜法，返回值同 resolveJiuqiuLastScore；服务端只在描述里给出特殊胜法。 */
export const resolvePoolLastWin = ({ gameType, lastAction, isPlayer1 = true } = {}) => {
  const { action_type: type, actor, description = '' } = lastAction || {}
  if (type !== 'win' || ![1, 2].includes(actor)) return resolveFinishNote(lastAction || {})
  const wins = POOL_WINS[gameType] || []
  const win = wins.find(item => item.type !== 'normal' && description.includes(item.title)) || wins[0]
  return win ? { side: actor === (isPlayer1 ? 1 : 2) ? 0 : 1, text: win.title, isFoul: false } : null
}
