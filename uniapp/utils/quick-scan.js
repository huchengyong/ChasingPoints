// 统一扫码流程：中间扫码按钮、首页「扫描对手二维码」和赛果页「再来一局」共用。
// 先扫码，再按码类型进入确认页（subPages/match/scanConfirm）：对手匹配码确认球种与对局类型后开局，裁判码预览后确认执裁。
// 纯逻辑（只用相对路径引用）：会话、预览接口和 uni API 都由调用方注入，接线见 quick-scan-entry.js。
import { buildSpectateRoute } from './entry-link.js'
import { resolveMatchScanPayload, scanAndResolveMatchCode } from './match-scan.js'
import { normalizeStartMatchOptions } from './start-match.js'

export const SCAN_CONFIRM_ROUTE = '/subPages/match/scanConfirm'
export const MANUAL_CODE_ROUTE = '/subPages/match/manualCode'

const LOGIN_ROUTE = '/pages/login/login'

const sameIdentity = (left, right) => (
  left.userId === right.userId && left.authGeneration === right.authGeneration
)

const buildRematchPreset = (rematch) => {
  const options = normalizeStartMatchOptions({ matchMode: rematch.match_mode, visibility: rematch.visibility })
  return {
    gameType: Number(rematch.game_type) || 0,
    matchMode: options.match_mode,
    visibility: options.visibility
  }
}

export const createQuickScan = ({
  uniApi,
  getSession,
  previewMatchInvite,
  resolveMatchInviteCode,
  releaseMatchInvite = async () => {},
  scan = scanAndResolveMatchCode
}) => {
  let scanning = false
  // 凭证只在内存里交给确认页使用一次，不进路由、本地存储或日志。
  let handoff = null
  let manualRematch = null
  // 匹配码在服务端被本机占用；同一张码可能被重复扫到，最后一个持有方离开时才释放。
  const inviteHolds = new Map()

  const readIdentity = () => {
    const session = getSession()
    return session.isLoggedIn
      ? { userId: Number(session.userId) || 0, authGeneration: Number(session.authGeneration) }
      : null
  }

  const isCurrent = (identity) => {
    const current = readIdentity()
    return Boolean(current) && sameIdentity(identity, current)
  }

  const holdInvite = (inviteToken, identity) => {
    inviteHolds.set(inviteToken, { identity, count: (inviteHolds.get(inviteToken)?.count || 0) + 1 })
  }

  const releaseInvite = (inviteToken) => {
    const held = inviteHolds.get(inviteToken)
    if (!held) return
    if (held.count > 1) {
      inviteHolds.set(inviteToken, { ...held, count: held.count - 1 })
      return
    }
    inviteHolds.delete(inviteToken)
    // 换了账号就不能替旧账号释放，交给服务端超时。
    if (isCurrent(held.identity)) Promise.resolve(releaseMatchInvite(inviteToken)).catch(() => {})
  }

  // 先占新、再放旧：重复扫到同一张码时不会中途释放。
  const setHandoff = (next) => {
    const previous = handoff
    if (next?.inviteToken) holdInvite(next.inviteToken, next.identity)
    handoff = next
    if (previous?.inviteToken) releaseInvite(previous.inviteToken)
  }

  const toast = (title) => uniApi.showToast({ title, icon: 'none' })

  const openConfirmPage = (replace) => {
    const options = {
      url: SCAN_CONFIRM_ROUTE,
      fail: () => {
        setHandoff(null)
        toast('打开确认页失败，请重试')
      }
    }
    if (replace) uniApi.redirectTo(options)
    else uniApi.navigateTo(options)
  }

  const completeResolvedResult = ({ result, identity, rematch, replace, silentError = false }) => {
    if (!isCurrent(identity)) return { type: 'stale' }
    if (result.type === 'cancelled') return result
    if (result.type === 'error') {
      if (!silentError) toast(result.message || '扫码失败')
      return result
    }

    if (result.type === 'open_match') {
      const target = { url: buildSpectateRoute(result.matchId) }
      if (replace && typeof uniApi.redirectTo === 'function') uniApi.redirectTo(target)
      else uniApi.navigateTo(target)
      return { type: 'spectate' }
    }

    if (result.type === 'join_referee') {
      setHandoff({ identity, mode: 'referee', refereeJoin: result.refereeJoin, preset: null, rematch: null })
      openConfirmPage(replace)
      return { type: 'confirm', mode: 'referee' }
    }

    const expectedOpponentId = Number(rematch?.opponent_id) || 0
    const scannedOpponentId = Number(result.opponent?.id) || 0
    if (expectedOpponentId > 0 && scannedOpponentId > 0 && scannedOpponentId !== expectedOpponentId) {
      holdInvite(result.inviteToken, identity)
      releaseInvite(result.inviteToken)
      if (!silentError) toast('请扫描指定对手的匹配码')
      return { type: 'mismatch', message: '请扫描指定对手的匹配码' }
    }

    setHandoff({
      identity,
      mode: 'start',
      inviteToken: result.inviteToken,
      opponent: result.opponent,
      vitalityGateEnabled: Boolean(result.vitalityGateEnabled),
      preset: rematch ? buildRematchPreset(rematch) : null,
      rematch
    })
    openConfirmPage(replace)
    return { type: 'confirm', mode: 'start' }
  }

  // rematch：赛果页「再来一局」传入上一场的上下文，只接受原对手的匹配码；replace：确认页重新扫码时替换自身。
  const start = async ({ rematch = null, replace = false } = {}) => {
    if (scanning) return { type: 'busy' }
    const identity = readIdentity()
    if (!identity) {
      uniApi.navigateTo({ url: LOGIN_ROUTE })
      return { type: 'login' }
    }

    scanning = true
    try {
      const result = await scan({ uniApi, previewMatchInvite, resolveMatchInviteCode })
      return completeResolvedResult({ result, identity, rematch, replace })
    } finally {
      scanning = false
    }
  }

  // 手动输入匹配码/二维码内容兜底：复用同一套解析、身份隔离与内存交接。
  const submitCode = async (rawValue, { rematch = null, replace = false, silentError = false } = {}) => {
    if (scanning) return { type: 'busy' }
    const identity = readIdentity()
    if (!identity) {
      uniApi.navigateTo({ url: LOGIN_ROUTE })
      return { type: 'login' }
    }

    scanning = true
    try {
      const result = await resolveMatchScanPayload({
        rawValue,
        previewMatchInvite,
        resolveMatchInviteCode
      })
      return completeResolvedResult({ result, identity, rematch, replace, silentError })
    } finally {
      scanning = false
    }
  }

  // 打开手动输入匹配码页面；若有「再来一局」上下文，仅经内存交接。
  const openManualInput = ({ rematch = null, replace = false } = {}) => {
    const identity = readIdentity()
    if (!identity) {
      uniApi.navigateTo({ url: LOGIN_ROUTE })
      return { type: 'login' }
    }
    manualRematch = rematch ? { identity, rematch } : null
    const options = {
      url: MANUAL_CODE_ROUTE,
      fail: () => {
        manualRematch = null
        toast('打开输入页失败，请重试')
      }
    }
    if (replace) uniApi.redirectTo(options)
    else uniApi.navigateTo(options)
    return { type: 'manual' }
  }

  const takeManualRematch = (identity) => {
    const pending = manualRematch
    manualRematch = null
    if (!pending || !identity) return null
    const current = { userId: Number(identity.userId) || 0, authGeneration: Number(identity.authGeneration) }
    return sameIdentity(pending.identity, current) ? pending.rematch : null
  }

  // 只交给扫码时的身份；取走或身份不符都会清掉，凭证不会滞留。取走后由确认页负责调用 releaseInvite。
  const takeHandoff = (identity) => {
    const pending = handoff
    handoff = null
    if (!pending) return null
    const current = { userId: Number(identity?.userId) || 0, authGeneration: Number(identity?.authGeneration) }
    if (sameIdentity(pending.identity, current)) return pending
    releaseInvite(pending.inviteToken)
    return null
  }

  // 承接页（入口链接）兑换成功后交接凭证，不走扫码；身份已变化时丢弃。
  const handoffResolved = ({ identity, inviteToken, opponent, vitalityGateEnabled = false } = {}) => {
    if (!inviteToken || !isCurrent(identity)) return false
    setHandoff({
      identity: { userId: Number(identity.userId) || 0, authGeneration: Number(identity.authGeneration) },
      mode: 'start',
      inviteToken,
      opponent,
      vitalityGateEnabled: Boolean(vitalityGateEnabled),
      preset: null,
      rematch: null
    })
    return true
  }

  return { start, submitCode, openManualInput, takeManualRematch, takeHandoff, handoffResolved, releaseInvite }
}
