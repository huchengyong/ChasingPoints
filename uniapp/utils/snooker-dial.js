import { SNOOKER_BALLS, getSnookerV2PotOptions } from './snooker-v2.js'

// 斯诺克 V2 彩球拨盘的纯展示逻辑：中心按钮跟随目标球，红球后外圈彩球展开供直接点选。
// 坐标以 rpx 计，舞台 600×404，中心 (300, 280)，外圈半径 224，彩球 100，中心按钮 208。

export const SNOOKER_DIAL_PAINT = ['', '#D7263D', '#F2C230', '#1E8E4E', '#8B5A2B', '#1F6FD1', '#F49AC1', '#1A1A1A']
// 中心按钮上的绿色略深，保证白字 "+3" 对比度 ≥ 4.5:1。
const HUB_PAINT = ['', '#D7263D', '#F2C230', '#1A7F45', '#8B5A2B', '#1F6FD1', '#F49AC1', '#1A1A1A']
// 黄球、粉球用深色字，其余用白字。
const INK = ['', '#FFFFFF', '#231C0B', '#FFFFFF', '#FFFFFF', '#FFFFFF', '#231C0B', '#FFFFFF']
const BALL_KEYS = ['', 'red', 'yellow', 'green', 'brown', 'blue', 'pink', 'black']
const ANGLES = [-72, -43.2, -14.4, 14.4, 43.2, 72]
const CENTER_X = 300
const CENTER_Y = 280
const RADIUS = 224
const BALL_SIZE = 100
const BLACK = '#1A1A1A'

const rgba = (hex, alpha) => {
  const value = parseInt(hex.slice(1), 16)
  return `rgba(${value >> 16},${(value >> 8) & 255},${value & 255},${alpha})`
}

const ballPosition = (value) => {
  const angle = ANGLES[value - 2] * Math.PI / 180
  return {
    left: Math.round(CENTER_X + RADIUS * Math.sin(angle) - BALL_SIZE / 2),
    top: Math.round(CENTER_Y - RADIUS * Math.cos(angle) - BALL_SIZE / 2)
  }
}

// 中心按钮外圈：卡片色留缝 + 按钮色细环 + 淡光晕；黑球在暗色下改用浅色描边。
const hubRing = (hex, pressing, isDarkMode) => {
  const edge = hex === BLACK ? (isDarkMode ? '#FFF7E1' : '#231C0B') : hex
  const gap = '0 0 0 10rpx var(--ui-surface-card)'
  if (pressing) {
    return `${gap}, 0 0 0 18rpx ${hex === BLACK ? rgba(edge, 0.6) : hex}, 0 0 0 32rpx ${rgba(edge, 0.12)}`
  }
  return `${gap}, 0 0 0 12rpx ${rgba(edge, hex === BLACK ? 0.45 : 0.7)}, 0 0 0 28rpx ${rgba(edge, 0.08)}`
}

/**
 * @param {object} options
 * @param {object} options.state normalizeSnookerV2State 的结果
 * @param {string} options.strikerLabel 当前击球方文案（我方 / 对手 / 选手1）
 * @param {boolean} [options.pressing] 中心按钮是否正被按住
 * @param {boolean} [options.isDarkMode]
 */
export const buildSnookerDialView = ({ state = {}, strikerLabel = '', pressing = false, isDarkMode = false } = {}) => {
  const options = getSnookerV2PotOptions(state)
  const colourChoice = state.ballOn === 'color_choice' && options.length > 0
  const target = !colourChoice && options.length === 1 ? options[0].value : 0
  const ended = options.length === 0
  const who = strikerLabel || '击球方'

  const balls = SNOOKER_BALLS.slice(1).map((ball) => ({
    value: ball.value,
    key: BALL_KEYS[ball.value],
    label: ball.label,
    open: colourChoice,
    disabled: !colourChoice,
    hidden: ended,
    background: SNOOKER_DIAL_PAINT[ball.value],
    color: INK[ball.value],
    ...ballPosition(ball.value),
    ariaLabel: `${ball.label}入袋，${who}加 ${ball.value} 分`
  }))

  let hub
  if (target) {
    const ball = SNOOKER_BALLS.find((item) => item.value === target)
    hub = {
      value: target,
      neutral: false,
      disabled: false,
      title: ball.label,
      sub: `+${target}`,
      background: HUB_PAINT[target],
      color: INK[target],
      shadow: hubRing(HUB_PAINT[target], pressing, isDarkMode),
      ariaLabel: `${ball.label}入袋，${who}加 ${target} 分${target === 1 && state.redsRemaining >= 2 ? '；长按记录一杆多颗红球' : ''}`
    }
  } else {
    const title = colourChoice ? '任选彩球' : (state.phase === 'ended' || state.status === 2 ? '本局结束' : '等待同步')
    hub = {
      value: 0,
      neutral: true,
      disabled: true,
      title,
      sub: '',
      background: '',
      color: '',
      shadow: 'none',
      ariaLabel: colourChoice ? '红球后任选彩球，轻点外圈彩球记分' : title
    }
  }

  let tip = ''
  if (target === 1) tip = state.redsRemaining >= 2 ? '轻点红球 +1 · 长按一杆多颗' : '轻点红球 +1'
  else if (colourChoice) tip = '轻点进袋的彩球'
  else if (target) tip = '轻点记分'

  let glow = 'transparent'
  if (target) glow = HUB_PAINT[target] === BLACK
    ? (isDarkMode ? 'rgba(255,247,225,0.06)' : 'rgba(35,28,11,0.05)')
    : rgba(HUB_PAINT[target], 0.10)

  return {
    status: ended ? hub.title : `${who}击球`,
    dot: ended ? '' : (colourChoice ? '#E0AE12' : SNOOKER_DIAL_PAINT[target]),
    tip,
    hub,
    balls,
    canMultiRed: target === 1 && state.redsRemaining >= 2,
    background: `radial-gradient(ellipse 70% 45% at 50% 52%, ${glow}, transparent 70%), var(--ui-surface-card)`
  }
}
