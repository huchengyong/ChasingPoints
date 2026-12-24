// 出示方匹配码的占用状态：对手扫码后收起二维码，对手离开或失联后换一张新码。
// 纯逻辑，推送由页面转发进来，展示与取码由调用方注入。

// 多等几秒，避免续期推送稍有延迟就误判对手离开。
const RELEASE_GRACE_MS = 5000

export const createMatchQrLock = ({ onLocked, onReleased, setTimer = setTimeout, clearTimer = clearTimeout }) => {
  let inviteId = ''
  let timer = null

  const stopTimer = () => {
    if (timer !== null) clearTimer(timer)
    timer = null
  }

  // 切换到新的一张码；传空表示当前没有在出示的码。
  const track = (nextInviteId = '') => {
    stopTimer()
    inviteId = String(nextInviteId || '')
  }

  const release = () => {
    track('')
    onReleased()
  }

  // 只认当前这张码的推送，旧码的迟到消息直接忽略。
  const handleState = (payload) => {
    if (!inviteId || payload?.invite_id !== inviteId) return
    if (payload.state === 'released') {
      release()
      return
    }
    if (payload.state !== 'locked') return
    stopTimer()
    onLocked()
    timer = setTimer(release, (Number(payload.expires_in_seconds) || 0) * 1000 + RELEASE_GRACE_MS)
  }

  return { track, handleState }
}
