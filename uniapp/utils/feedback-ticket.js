export const FEEDBACK_CATEGORY_OPTIONS = [
  {
    label: '意见反馈',
    value: 'feedback'
  },
  {
    label: '投诉',
    value: 'complaint'
  },
  {
    label: '举报',
    value: 'report'
  }
]

const FEEDBACK_CATEGORY_VALUES = new Set(FEEDBACK_CATEGORY_OPTIONS.map((item) => item.value))
const FEEDBACK_TARGET_TYPES = new Set(['venue', 'user'])

export const normalizeFeedbackCategory = (category = '') => {
  const value = String(category).trim()
  return FEEDBACK_CATEGORY_VALUES.has(value) ? value : 'feedback'
}

export const normalizeFeedbackTarget = ({ targetType = '', targetId = 0 } = {}) => {
  const normalizedType = String(targetType || '').trim().toLowerCase()
  const normalizedId = Number.parseInt(String(targetId ?? ''), 10)
  if (!FEEDBACK_TARGET_TYPES.has(normalizedType) || !Number.isInteger(normalizedId) || normalizedId <= 0) {
    return { targetType: '', targetId: 0 }
  }
  return {
    targetType: normalizedType,
    targetId: normalizedId
  }
}

export const parseFeedbackTargetOptions = (options = {}) => {
  const explicitTarget = normalizeFeedbackTarget({
    targetType: options?.target_type,
    targetId: options?.target_id
  })
  if (explicitTarget.targetType && explicitTarget.targetId > 0) {
    return explicitTarget
  }
  // 兼容旧链接只传 venue_id 的场景
  return normalizeFeedbackTarget({
    targetType: options?.venue_id ? 'venue' : '',
    targetId: options?.venue_id
  })
}

export const buildFeedbackTicketPayload = ({
  category = 'feedback',
  content = '',
  contact = '',
  targetType = '',
  targetId = 0
} = {}) => {
  const payload = {
    source: 'app',
    category: normalizeFeedbackCategory(category),
    content: String(content).trim(),
    contact: String(contact).trim()
  }
  const target = normalizeFeedbackTarget({ targetType, targetId })
  if (target.targetType && target.targetId > 0) {
    payload.target_type = target.targetType
    payload.target_id = target.targetId
  }
  return payload
}
