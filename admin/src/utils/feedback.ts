import type { AdminFeedbackTicket } from '@/api/feedback'

export const formatFeedbackTargetLabel = (
  ticket: Pick<AdminFeedbackTicket, 'target_type' | 'target_type_text' | 'target_id' | 'target_name'> | null | undefined
): string => {
  const targetType = String(ticket?.target_type || '').trim()
  const targetId = Number(ticket?.target_id || 0)
  if (!targetType || !Number.isInteger(targetId) || targetId <= 0) {
    return '-'
  }
  const typeLabel =
    String(ticket?.target_type_text || '').trim() ||
    (targetType === 'venue' ? '球馆' : targetType === 'user' ? '用户' : targetType)
  const targetName = String(ticket?.target_name || '').trim()
  if (targetName) {
    return `${targetName} (#${targetId})`
  }
  return `${typeLabel} #${targetId}`
}

export const buildVenueTargetRoute = (venueId: number) => ({
  path: '/venues/list',
  query: {
    keyword: `#${Math.trunc(Number(venueId) || 0)}`,
    status: '-1'
  }
})
