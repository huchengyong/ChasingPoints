import { SNOOKER_BALLS, getSnookerV2PotOptions } from './snooker-v2.js'

// 斯诺克 V2 彩球拨盘的纯展示逻辑：中心按钮跟随目标球。
// 裁判逐杆记录，红球后外圈彩边直接展开；选手单向给对手记分，轻点红球 +1，
// 记过红球后可按住红球展开彩边，滑到彩边上松手记分，在别处松手回到红球；台面还有红球时，每次选彩球前都要先记红球。
// 六种彩球是贴在中心按钮边框上的彩边，从正上方起顺时针各占 60°：黄、绿、咖啡、蓝、粉、黑。
// 彩边只在能选彩球时出现，其余时候隐藏。
// 坐标以 rpx 计，舞台 448×448，中心 (224, 224)，中心按钮 224。

export const SNOOKER_DIAL_PAINT = ['', '#D7263D', '#F2C230', '#1E8E4E', '#8B5A2B', '#1F6FD1', '#F49AC1', '#1A1A1A']
// 中心按钮上的绿色略深，保证白字 "+3" 对比度 ≥ 4.5:1。
const HUB_PAINT = ['', '#D7263D', '#F2C230', '#1A7F45', '#8B5A2B', '#1F6FD1', '#F49AC1', '#1A1A1A']
// 黄球、粉球用深色字，其余用白字。
const INK = ['', '#FFFFFF', '#231C0B', '#FFFFFF', '#FFFFFF', '#FFFFFF', '#231C0B', '#FFFFFF']
const BALL_KEYS = ['', 'red', 'yellow', 'green', 'brown', 'blue', 'pink', 'black']
const STAGE_SIZE = 448
const CENTER = STAGE_SIZE / 2
const HUB_RADIUS = 112
const SEGMENT_ANGLE = 60
// 彩边宽度：平时、按下、展开、滑到。
const RING_IDLE = 12
const RING_PRESSED = 26
const RING_OPEN = 92
const RING_ACTIVE = 108
const BLACK = '#1A1A1A'
// 滑选时手指越过中心按钮边缘即选中，滑过头也算，太远视为取消。
const PICK_MAX_DISTANCE = 340

/**
 * 滑选：手指位置对应的彩球分值，在中心按钮上或离得太远时返回 0。
 * @param {{ clientX: number, clientY: number }} touch
 * @param {{ left: number, top: number, width: number }} rect 拨盘舞台的屏幕位置
 */
export const pickSnookerDialBall = (touch, rect) => {
  if (!touch || !rect?.width) return 0
  const scale = STAGE_SIZE / rect.width
  const dx = (touch.clientX - rect.left) * scale - CENTER
  const dy = CENTER - (touch.clientY - rect.top) * scale
  const distance = Math.hypot(dx, dy)
  if (!(distance > HUB_RADIUS && distance <= PICK_MAX_DISTANCE)) return 0
  const angle = (Math.atan2(dx, dy) * 180 / Math.PI + 360) % 360
  return Math.floor(angle / SEGMENT_ANGLE) + 2
}

// 犯规扇面：以犯规按钮为圆心，向左展开半圈，从上到下各占 45°：4、5、6、7 分。长度以 rpx 计。
const FOUL_PENALTIES = [4, 5, 6, 7]
const FOUL_SEGMENT_ANGLE = 45
const FOUL_BUTTON_SIZE = 104
const FOUL_OPEN_RADIUS = 172
const FOUL_ACTIVE_RADIUS = 190

/**
 * 犯规滑选：手指位置对应的罚分；在按钮上、按钮右侧、离得太远或低于最低罚分时返回 0。
 * @param {{ clientX: number, clientY: number }} touch
 * @param {{ left: number, top: number, width: number }} rect 犯规按钮的屏幕位置
 * @param {number} minimum 当前目标球的最低罚分
 */
export const pickSnookerFoulPenalty = (touch, rect, minimum = 4) => {
  if (!touch || !rect?.width) return 0
  const scale = FOUL_BUTTON_SIZE / rect.width
  const dx = (touch.clientX - rect.left) * scale - FOUL_BUTTON_SIZE / 2
  const dy = FOUL_BUTTON_SIZE / 2 - (touch.clientY - rect.top) * scale
  const distance = Math.hypot(dx, dy)
  if (!(distance > FOUL_BUTTON_SIZE / 2 && distance <= PICK_MAX_DISTANCE)) return 0
  const angle = Math.atan2(-dx, dy) * 180 / Math.PI
  if (angle < 0) return 0
  const value = FOUL_PENALTIES[Math.min(3, Math.floor(angle / FOUL_SEGMENT_ANGLE))]
  return value >= minimum ? value : 0
}

/** 犯规扇面的四段：分值文字中心点相对犯规按钮圆心。 */
export const buildSnookerFoulFan = ({ open = false, active = 0, minimum = 4 } = {}) => FOUL_PENALTIES.map((value, index) => {
  const angle = (index + 0.5) * FOUL_SEGMENT_ANGLE * Math.PI / 180
  const radius = (FOUL_BUTTON_SIZE / 2 + FOUL_OPEN_RADIUS) / 2 + 6
  const picked = open && value === active
  return {
    value,
    active: picked,
    disabled: value < minimum,
    scale: Number(((open ? (picked ? FOUL_ACTIVE_RADIUS : FOUL_OPEN_RADIUS) : FOUL_BUTTON_SIZE / 2) / FOUL_ACTIVE_RADIUS).toFixed(4)),
    x: Math.round(-radius * Math.sin(angle)),
    y: Math.round(-radius * Math.cos(angle))
  }
})

const rgba = (hex, alpha) => {
  const value = parseInt(hex.slice(1), 16)
  return `rgba(${value >> 16},${(value >> 8) & 255},${value & 255},${alpha})`
}

// 彩边按最宽时的外径绘制，再缩放到当前宽度；中心部分被按钮盖住。
const segmentLayout = (value, thickness) => {
  const index = value - 2
  const angle = (index + 0.5) * SEGMENT_ANGLE * Math.PI / 180
  const radius = HUB_RADIUS + RING_OPEN / 2
  return {
    rotate: index * SEGMENT_ANGLE,
    scale: Number(((HUB_RADIUS + thickness) / (HUB_RADIUS + RING_ACTIVE)).toFixed(4)),
    // 分值文字的中心点。
    x: Math.round(CENTER + radius * Math.sin(angle)),
    y: Math.round(CENTER - radius * Math.cos(angle))
  }
}

/**
 * @param {object} options
 * @param {object} options.state normalizeSnookerV2State 的结果
 * @param {string} options.strikerLabel 得分方文案（对手 / 选手1 / 选手2），选手视角只用于无障碍文案
 * @param {boolean} [options.oneWay] 选手视角：只给对手记分，不要求逐杆记录
 * @param {boolean} [options.waiting] 选手视角：等对手记完最后一颗红球后的彩球，中心按钮不可点
 * @param {boolean} [options.colorsOpen] 选手视角下是否正按住红球展开彩边
 * @param {number} [options.activeBall] 滑选时手指所在的彩球分值，0 表示不在彩边上
 * @param {boolean} [options.pressing] 中心按钮是否正被按住
 * @param {boolean} [options.isDarkMode]
 */
export const buildSnookerDialView = ({ state = {}, strikerLabel = '', oneWay = false, waiting = false, colorsOpen = false, activeBall = 0, pressing = false, isDarkMode = false } = {}) => {
  const options = getSnookerV2PotOptions(state)
  // 选手视角下，台面还有红球时中心按钮始终是红球，不论上一杆记了什么。
  const redStaysOn = oneWay && options.length > 0 && state.redsRemaining > 0 && ['red', 'color_choice'].includes(state.ballOn)
  const needsRed = redStaysOn && state.ballOn === 'red'
  const colourChoice = redStaysOn ? (colorsOpen && !needsRed) : (state.ballOn === 'color_choice' && options.length > 0)
  const sliding = redStaysOn && colourChoice
  const target = waiting ? 0 : (colourChoice ? (sliding ? activeBall : 0) : (redStaysOn ? 1 : (options.length === 1 ? options[0].value : 0)))
  const ended = options.length === 0
  const canOpenColors = redStaysOn && !needsRed && !colourChoice
  const ringHidden = !colourChoice && !canOpenColors
  const who = strikerLabel || '击球方'

  const ringThickness = (active) => {
    if (ringHidden) return 0
    if (active) return RING_ACTIVE
    if (colourChoice) return RING_OPEN
    return pressing ? RING_PRESSED : RING_IDLE
  }
  const balls = SNOOKER_BALLS.slice(1).map((ball) => ({
    value: ball.value,
    key: BALL_KEYS[ball.value],
    label: ball.label,
    open: colourChoice,
    active: sliding && ball.value === activeBall,
    disabled: !colourChoice,
    hidden: ringHidden,
    background: SNOOKER_DIAL_PAINT[ball.value],
    color: INK[ball.value],
    // 暗色卡片上给黑色彩边描浅边。
    shadow: isDarkMode && SNOOKER_DIAL_PAINT[ball.value] === BLACK ? 'inset 0 0 0 2rpx rgba(255,247,225,0.45)' : 'none',
    ...segmentLayout(ball.value, ringThickness(sliding && ball.value === activeBall)),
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
      ariaLabel: redStaysOn ? '收起彩边' : '彩球没进'
    }
  } else {
    const title = waiting ? '等待中' : (colourChoice ? '任选彩球' : (state.phase === 'ended' || state.status === 2 ? '本局结束' : '等待同步'))
    hub = {
      value: 0,
      neutral: true,
      disabled: true,
      title,
      sub: '',
      background: '',
      color: '',
      ariaLabel: colourChoice ? '红球后任选彩球，轻点外圈彩边记分' : title
    }
  }

  let tip = ''
  if (waiting) tip = '等对手记完彩球'
  else if (sliding) tip = '滑到彩边上松手记分'
  else if (redStaysOn && !needsRed) tip = '轻点红球 +1，按住滑选彩球'
  else if (target === 1) tip = '轻点红球 +1'
  else if (colourChoice) tip = '轻点进袋的彩球'
  else if (target) tip = '轻点记分'

  let glow = 'transparent'
  if (target) glow = HUB_PAINT[target] === BLACK
    ? (isDarkMode ? 'rgba(255,247,225,0.06)' : 'rgba(35,28,11,0.05)')
    : rgba(HUB_PAINT[target], 0.10)

  return {
    // 选手两端界面相同，点按一律给对方加分，不标轮到谁。
    status: ended ? hub.title : (oneWay ? '' : `${who}击球`),
    dot: ended || oneWay ? '' : (colourChoice && !target ? '#E0AE12' : SNOOKER_DIAL_PAINT[target]),
    tip,
    open: colourChoice,
    canOpenColors,
    needsRed,
    hub,
    balls,
    background: `radial-gradient(ellipse 70% 45% at 50% 52%, ${glow}, transparent 70%), var(--ui-surface-card)`
  }
}

/** 单杆的彩球展示：红球阶段一行、清彩一行，没有入袋的行不出现。 */
export const buildSnookerBreakRows = (breakBalls = []) => [false, true]
  .map((clearance) => breakBalls
    .filter(item => Boolean(item.clearance) === clearance && item.count > 0 && SNOOKER_DIAL_PAINT[item.value])
    .map(item => ({
      key: `${clearance ? 'clearance' : 'reds'}-${item.value}`,
      count: item.count,
      background: SNOOKER_DIAL_PAINT[item.value],
      color: INK[item.value]
    })))
  .filter(row => row.length > 0)
