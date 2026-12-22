export const CHASE_REASON_TEXT = Object.freeze({
  in_placement: '你仍在定级赛中，定级完成后开始累计追分值',
  opponent_in_placement: '对手仍在定级赛中，双方定级完成后才产生追分值',
  not_new_high: '未刷新本赛季该球种最高排位分',
  not_rated: '本场未计入有效排位（如练习赛、平局或同对手当日第6场起）',
  legacy_rules: '旧规则对局不产生追分值',
  frozen: '追分值账户已冻结，本次未发放',
  feature_off: '追分值功能未开启或对局早于上线时间'
})

export const CHASE_STATUS_TEXT = Object.freeze({
  none: '未产生',
  pending_voucher: '待上传凭证',
  pending_review: '审核中',
  approved: '已入账',
  rejected: '已驳回',
  expired: '超时作废',
  voided: '已冲正作废'
})

export const VITALITY_REASON_TEXT = Object.freeze({
  winner: '胜方不消耗活力值',
  match_loss: '排位负场消耗 1 点活力值',
  placement_protected: '定级保护未扣减活力值',
  not_rated: '非有效排位未扣减活力值',
  feature_off: '活力值门槛未开启'
})

export const CHASE_BIZ_TYPE_TEXT = Object.freeze({
  match_pending: '对局刷新最高（待核验）',
  voucher_approve: '凭证核验通过',
  voucher_reject: '凭证驳回作废',
  voucher_expire: '凭证超时未传作废',
  season_qualified: '赛季达标奖励',
  season_rank: '赛季名次奖励',
  redeem_member: '兑换会员天数',
  admin_adjust: '平台手工调整',
  match_void_clawback: '无效对局扣回',
  voucher_resubmit: '重新提交开台凭证'
})

export const VITALITY_BIZ_TYPE_TEXT = Object.freeze({
  match_loss: '排位负场消耗',
  revive_card: '使用复活卡回满',
  match_void_refund: '无效对局返还'
})

export const REVIVE_CARD_TYPE_TEXT = Object.freeze({
  member_daily: '会员每日复活卡',
  checkin: '连续签到复活卡'
})

export const getChaseReasonLabel = (reasonCode = '') => {
  if (!reasonCode) return ''
  return CHASE_REASON_TEXT[reasonCode] || '未产生追分值'
}

export const getChaseStatusLabel = (status = '') => {
  return CHASE_STATUS_TEXT[status] || status || '未知状态'
}

export const getVitalityReasonLabel = (reason = '', change = 0) => {
  if (Number(change) < 0) return '排位负场 −1 活力值'
  return VITALITY_REASON_TEXT[reason] || '活力值无变化'
}

export const getChaseBizTypeLabel = (bizType = '') => {
  return CHASE_BIZ_TYPE_TEXT[bizType] || bizType || '追分值变动'
}

export const getVitalityBizTypeLabel = (bizType = '') => {
  return VITALITY_BIZ_TYPE_TEXT[bizType] || bizType || '活力值变动'
}

export const getReviveCardTypeLabel = (cardType = '') => {
  return REVIVE_CARD_TYPE_TEXT[cardType] || '复活卡'
}

export const formatVoucherCountdown = (deadlineISO = '', nowMs = Date.now()) => {
  if (!deadlineISO) return ''
  const deadlineMs = Date.parse(deadlineISO)
  if (!Number.isFinite(deadlineMs)) return ''
  const diffMs = deadlineMs - nowMs
  if (diffMs <= 0) return '已超过上传期限'
  const totalMinutes = Math.floor(diffMs / 60000)
  const hours = Math.floor(totalMinutes / 60)
  const minutes = totalMinutes % 60
  return `剩余 ${hours} 小时 ${minutes} 分钟`
}

export const canUploadChaseVoucher = (grant = null, nowMs = Date.now()) => {
  const status = String(grant?.status || '')
  if (status !== 'pending_voucher' && status !== 'rejected') return false
  const deadlineISO = grant?.upload_deadline_at || ''
  if (!deadlineISO) return true
  const deadlineMs = Date.parse(deadlineISO)
  if (Number.isFinite(deadlineMs) && deadlineMs <= nowMs) return false
  return true
}

export const formatChaseGapHint = (rankInfo = null) => {
  if (!rankInfo || !rankInfo.chase_points_enabled) return ''
  const chaseLine = Number(rankInfo.chase_line) || 0
  const gap = Math.max(0, Number(rankInfo.chase_gap) || 0)
  if (chaseLine <= 0) return ''
  if (gap === 0) {
    return `本季追分线 ${chaseLine} 分 · 下场赢球即可刷新最高赚追分值`
  }
  return `本季追分线 ${chaseLine} 分 · 再追 ${gap} 分刷新最高`
}

/**
 * 统一解析开局/约球中的活力值门槛拦截结果，不依赖 globalThis.uni。
 */
export const resolveVitalityGatePrompt = (payload = {}) => {
  const reason = payload?.block_reason || ''
  if (reason !== 'self_vitality_empty' && reason !== 'opponent_vitality_empty') {
    return null
  }
  if (reason === 'opponent_vitality_empty') {
    return {
      type: 'opponent_empty',
      title: '无法开始排位',
      message: payload.message || '对方活力值不足，可改打练习赛。'
    }
  }
  const hasCard = Boolean(payload.has_revive_card)
  const isMember = Boolean(payload.is_member)
  return {
    type: 'self_empty',
    title: '活力值不足',
    message: payload.message || (hasCard
      ? '今日活力值已耗尽，可使用复活卡回满，或改打练习赛（不受限制）。'
      : '今日活力值已耗尽，次日自动回满，练习赛不受限制。'),
    hasReviveCard: hasCard,
    availableReviveCards: Number(payload.available_revive_cards) || 0,
    isMember,
    // uni.showModal 按钮文案最多 4 个字
    confirmText: hasCard ? '用复活卡' : (isMember ? '活力中心' : '签到领卡'),
    cancelText: '打练习赛'
  }
}

export const buildRedeemRequestNo = (tierCode = '') => {
  const randomPart = Math.random().toString(36).slice(2, 10)
  return `redeem_${String(tierCode || 'vip')}_${Date.now()}_${randomPart}`
}

export const VITALITY_CHASE_RULE_SECTIONS = Object.freeze([
  {
    title: '三个核心概念（互不混淆）',
    items: [
      '排位分（V2）：只衡量个人实力、段位与榜单名次，赢加输扣，不可消费或兑换。',
      '活力值：参加排位赛的每日资格，全局各球种共用，输一场有效排位扣 1 点，每日自动回满；会员“成长值”仅用于VIP等级展示，与活力值完全独立。',
      '追分值（积分）：可兑换平台会员天数；仅当双方都完成定级后，你的排位分刷新本赛季最高时发放超出部分。'
    ]
  },
  {
    title: '活力值与复活卡规则',
    items: [
      '定级赛保护：某球种 V2 已计分不足 10 场时，输球不扣活力值，保障新人完成定级。',
      '开局门槛：仅排位赛要求双方活力值 ≥ 1；练习赛不受活力值限制。',
      '复活卡补充：活力值为 0 时可用复活卡回满（会员每日可领 1 张当日有效卡；连续签到达到指定天数也可领 1 张限时卡，具体天数见活力中心）。'
    ]
  },
  {
    title: '追分值核验与隔离底线',
    items: [
      '追分线按“用户 × 球种 × 赛季”独立记录，只升不降；掉分后再打回未超出部分不重复发放。',
      '对局产生的追分值先进入“待核验”，需在 48 小时内上传真实球馆付费开台订单截图，核验通过后转为可用。',
      '无论核验是否通过或超时作废，追分线均照常抬升；输方永远不扣追分值，活力值与追分值之间无任何换算或购买通道。'
    ]
  }
])
