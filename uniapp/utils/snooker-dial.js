import { SNOOKER_BALLS, getSnookerV2PotOptions } from './snooker-v2.js'

// 斯诺克 V2 彩球拨盘的纯展示逻辑：中心按钮跟随目标球。
// 裁判逐杆记录，红球后外圈彩球直接展开；选手单向给对手记分，轻点红球 +1，
// 随时可按住红球展开彩球，滑到彩球上松手记分，在别处松手回到红球。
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
const STAGE_WIDTH = 600
// 滑选时手指离中心多远才算选中彩球：越过中心按钮即可，滑过头也算，太远视为取消。
const PICK_MIN_DISTANCE = 130
const PICK_MAX_DISTANCE = 340
const PICK_MAX_ANGLE = 90

/**
 * 滑选：手指位置对应的彩球分值，不在任何彩球方向上时返回 0。
 * @param {{ clientX: number, clientY: number }} touch
 * @param {{ left: number, top: number, width: number }} rect 拨盘舞台的屏幕位置
 */
export const pickSnookerDialBall = (touch, rect) => {
  if (!touch || !rect?.width) return 0
  const scale = STAGE_WIDTH / rect.width
  const dx = (touch.clientX - rect.left) * scale - CENTER_X
  const dy = CENTER_Y - (touch.clientY - rect.top) * scale
  const distance = Math.hypot(dx, dy)
  const angle = Math.atan2(dx, dy) * 180 / Math.PI
  if (!(distance >= PICK_MIN_DISTANCE && distance <= PICK_MAX_DISTANCE && Math.abs(angle) <= PICK_MAX_ANGLE)) return 0
  const nearest = ANGLES.reduce((best, item, index) => (Math.abs(item - angle) < Math.abs(ANGLES[best] - angle) ? index : best), 0)
  return nearest + 2
}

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
 * @param {string} options.strikerLabel 得分方文案（对手 / 选手1 / 选手2）
 * @param {boolean} [options.oneWay] 选手视角：只给对手记分，不要求逐杆记录
 * @param {boolean} [options.colorsOpen] 选手视角下是否正按住红球展开彩球
 * @param {number} [options.activeBall] 滑选时手指所在的彩球分值，0 表示不在彩球上
 * @param {boolean} [options.pressing] 中心按钮是否正被按住
 * @param {boolean} [options.isDarkMode]
 */
export const buildSnookerDialView = ({ state = {}, strikerLabel = '', oneWay = false, colorsOpen = false, activeBall = 0, pressing = false, isDarkMode = false } = {}) => {
  const options = getSnookerV2PotOptions(state)
  // 选手视角下，台面还有红球时中心按钮始终是红球，不论上一杆记了什么。
  const redStaysOn = oneWay && options.length > 0 && state.redsRemaining > 0 && ['red', 'color_choice'].includes(state.ballOn)
  const colourChoice = redStaysOn ? colorsOpen : (state.ballOn === 'color_choice' && options.length > 0)
  const sliding = redStaysOn && colourChoice
  const target = colourChoice ? (sliding ? activeBall : 0) : (redStaysOn ? 1 : (options.length === 1 ? options[0].value : 0))
  const ended = options.length === 0
  const who = strikerLabel || '击球方'

  const balls = SNOOKER_BALLS.slice(1).map((ball) => ({
    value: ball.value,
    key: BALL_KEYS[ball.value],
    label: ball.label,
    open: colourChoice,
    active: sliding && ball.value === activeBall,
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
      ariaLabel: `${ball.label}入袋，${who}加 ${target} 分`
    }
  } else if (oneWay && colourChoice) {
    // 展开后的中心按钮：按住滑选时表示松手取消；最后一颗红球之后表示彩球没进。
    hub = {
      value: 0,
      action: redStaysOn ? 'close' : 'miss',
      neutral: true,
      disabled: false,
      title: redStaysOn ? '取消' : '没进',
      sub: '',
      background: '',
      color: '',
      shadow: 'none',
      ariaLabel: redStaysOn ? '收起彩球' : `${who}彩球没进，换我打`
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
  if (sliding) tip = '滑到彩球上松手记分'
  else if (redStaysOn) tip = '轻点红球 +1，长按选彩球'
  else if (target === 1) tip = '轻点红球 +1'
  else if (colourChoice) tip = '轻点进袋的彩球'
  else if (target) tip = '轻点记分'

  let glow = 'transparent'
  if (target) glow = HUB_PAINT[target] === BLACK
    ? (isDarkMode ? 'rgba(255,247,225,0.06)' : 'rgba(35,28,11,0.05)')
    : rgba(HUB_PAINT[target], 0.10)

  return {
    status: ended ? hub.title : (oneWay ? `给${who}记分` : `${who}击球`),
    dot: ended ? '' : (colourChoice && !target ? '#E0AE12' : SNOOKER_DIAL_PAINT[target]),
    tip,
    canOpenColors: redStaysOn && !colourChoice,
    hub,
    balls,
    background: `radial-gradient(ellipse 70% 45% at 50% 52%, ${glow}, transparent 70%), var(--ui-surface-card)`
  }
}
