import { resolveCdnAssetUrl } from './cdn-asset.js'
import { buildHonorWallUrl } from './honor-wall.js'

const TIME_STAT_LABELS = ['结束时间', '记录时间']
// 战报顶部已经展示双方胜率、局差和对局时间，「本场数据」不再重复。
const HERO_STAT_LABELS = new Set(['我的胜率', '对手胜率', '本场分差', ...TIME_STAT_LABELS])
// 只有名字说不清统计口径的数据才保留说明。
const EXPLAINED_STAT_LABELS = new Set(['我的特殊胜局', '总得分', '我的最高单杆', '对手最高单杆'])

const resolveStatDesc = (item) => (EXPLAINED_STAT_LABELS.has(item.label) ? item.desc : '')

export const MATCH_REWARD_MAX_ATTEMPTS = 3
export const MATCH_REWARD_RETRY_DELAY_MS = 800

const normalizeRewardItem = (item = {}) => ({
  id: Number(item.achievement_id || 0),
  key: item.achievement_key || '',
  achievementName: item.achievement_name || '新成就',
  description: item.description || '这项成就已永久记录到荣誉墙',
  icon: resolveCdnAssetUrl(item.icon || ''),
  rewardTitleId: Number(item.reward_title_id || 0),
  rewardTitleName: item.reward_title_name || '',
  unlockedAt: item.unlocked_at || ''
})

export const resolveMatchRewardSummary = (response = {}, { attempt = 1, maxAttempts = MATCH_REWARD_MAX_ATTEMPTS } = {}) => {
  const status = String(response?.status || '').toLowerCase()
  const rewards = Array.isArray(response?.list) ? response.list.map(normalizeRewardItem) : []

  if (status === 'pending') {
    return {
      state: 'pending',
      visible: true,
      rewards: [],
      message: response?.message || '本场荣誉奖励仍在处理中',
      shouldRetry: attempt < maxAttempts
    }
  }

  if (response?.success && status === 'ready' && rewards.length > 0) {
    return {
      state: 'ready',
      visible: true,
      rewards,
      message: `本场首次解锁 ${rewards.length} 项荣誉`,
      shouldRetry: false
    }
  }

  if (response?.success && status === 'ready') {
    return {
      state: 'empty',
      visible: false,
      rewards: [],
      message: '',
      shouldRetry: false
    }
  }

  return {
    state: 'error',
    visible: false,
    rewards: [],
    message: response?.message || '奖励摘要暂时不可用',
    shouldRetry: false
  }
}

// 「本场数据」只留战报其他位置没有的数据；「本场亮点」里已有的同名数据也不再列一遍。
export const resolveMatchStatRows = (stats, highlights) => {
  const highlightLabels = new Set((Array.isArray(highlights) ? highlights : []).map((item) => item?.label))
  return (Array.isArray(stats) ? stats : [])
    .filter((item) => item && !HERO_STAT_LABELS.has(item.label) && !highlightLabels.has(item.label))
    .map((item) => ({ ...item, desc: resolveStatDesc(item) }))
}

// 战绩海报的「本场数据」：顶部已有对局时间，不再放时间卡；说明的取舍与战报页一致。
export const resolvePosterStats = (stats) => (Array.isArray(stats) ? stats : [])
  .filter((item) => item && !TIME_STAT_LABELS.includes(item.label))
  .map((item) => ({ ...item, desc: resolveStatDesc(item) }))

export const buildMatchRewardHonorWallUrl = (gameType) => buildHonorWallUrl({ gameType })

// 已结算结果优先：整场认输时胜方可能局分较少；旧响应缺少 result 时按比分判断。
export const resolveMatchViewerOutcome = ({ result, myScore, opponentScore } = {}) => {
  const settled = Number(result)
  if (settled === 1) return 'win'
  if (settled === 2) return 'loss'
  if (settled === 3) return 'draw'
  const mine = Number(myScore || 0)
  const theirs = Number(opponentScore || 0)
  if (mine === theirs) return 'draw'
  return mine > theirs ? 'win' : 'loss'
}

export const resolveMatchViewerWin = (payload = {}) => resolveMatchViewerOutcome(payload) === 'win'

// 赛果页比分下方摘要：整场认输按认输语义展示，避免局分方向与胜负相反时出现误导文案。
export const resolveMatchScoreSummaryText = ({
  isReferee = false,
  outcome = '',
  gameType = 3,
  myScore = 0,
  opponentScore = 0,
  isMatchConcession = false
} = {}) => {
  const isNineBall = Number(gameType) === 2
  if (isReferee) return isNineBall ? '本场最终比分' : '本场最终局数'
  if (outcome === 'draw') return isNineBall ? '双方比分持平' : '双方局数持平'
  if (isMatchConcession) {
    return outcome === 'win' ? '对手整场认输，本场获胜' : '整场认输，本场告负'
  }
  const mine = Number(myScore || 0)
  const theirs = Number(opponentScore || 0)
  const gap = Math.abs(mine - theirs)
  const unit = isNineBall ? '分' : '局'
  if (outcome === 'win') {
    if (mine <= theirs || gap === 0) return '本场获胜'
    return `领先 ${gap} ${unit}收下对局`
  }
  if (mine >= theirs || gap === 0) return '本场告负'
  return `落后 ${gap} ${unit}结束对局`
}
