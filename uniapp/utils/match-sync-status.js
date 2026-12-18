export const resolveMatchSyncStatus = ({
  isSyncing = false,
  wsState = 'idle',
  matchStatus = 1
} = {}) => {
  if (Number(matchStatus) === 2) {
    return {
      text: '对局已结束',
      tone: 'settled',
      canRetry: false
    }
  }
  if (isSyncing) {
    return {
      text: '比分同步中',
      tone: 'syncing',
      canRetry: false
    }
  }
  if (wsState === 'open') {
    return {
      text: '实时同步中',
      tone: 'online',
      canRetry: false
    }
  }
  if (wsState === 'connecting' || wsState === 'reconnecting') {
    return {
      text: '实时连接重连中...',
      tone: 'reconnecting',
      canRetry: true
    }
  }
  return {
    text: '实时同步已断开，点击重连',
    tone: 'offline',
    canRetry: true
  }
}
