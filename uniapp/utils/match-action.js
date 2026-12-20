let actionSequence = 0

export const createMatchActionId = () => {
  actionSequence = (actionSequence + 1) % 1000000
  const timePart = Date.now().toString(36)
  const sequencePart = actionSequence.toString(36).padStart(4, '0')
  const randomPart = Math.random().toString(36).slice(2, 8)
  return `ma_${timePart}_${sequencePart}_${randomPart}`
}

export const buildMatchActionPayload = (payload = {}, baseRevision = 0, createActionId = createMatchActionId) => ({
  ...payload,
  client_action_id: createActionId(),
  base_revision: Number.isFinite(Number(baseRevision)) ? Number(baseRevision) : 0
})

// 过滤服务端未填充的值类型零值快照（如 match_id: 0, status: 0, can_score: false）与跨场快照，
// 防止业务拒绝（例如无可撤销操作）把正在进行的记分页覆盖成只读态。
export const isUsableMatchSnapshot = (snapshot, expectedMatchId = 0) => {
  if (!snapshot || typeof snapshot !== 'object' || Array.isArray(snapshot)) return false
  const hasMatchId = snapshot.match_id !== undefined && snapshot.match_id !== null
  if (hasMatchId) {
    const snapMatchId = Number(snapshot.match_id)
    if (!Number.isFinite(snapMatchId) || snapMatchId <= 0) return false
    const expected = Number(expectedMatchId)
    if (Number.isFinite(expected) && expected > 0 && snapMatchId !== expected) return false
    return true
  }
  const hasMeaningfulStatus = typeof snapshot.status === 'number' && snapshot.status > 0
  const hasViewerRole = typeof snapshot.viewer_role === 'string' && snapshot.viewer_role.trim() !== ''
  const hasRevision = typeof snapshot.server_revision === 'number' && snapshot.server_revision > 0
  const hasFormat = Boolean(snapshot.match_format || snapshot.snooker_format)
  return hasMeaningfulStatus || hasViewerRole || hasRevision || hasFormat
}
