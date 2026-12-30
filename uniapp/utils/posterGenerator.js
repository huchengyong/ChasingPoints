/**
 * 海报生成工具
 * 使用 Canvas 绘制分享海报
 */

import UQRCode from 'uqrcodejs'
import { buildEntryLink } from './entry-link.js'
import { formatShortDateTime } from './format.js'
import { getGameTypeLabel } from './game-types.js'
import { resolvePosterStats } from './match-result-page.js'
import { resolveMemberIdentity } from './member-identity.js'
import { DEFAULT_USER_AVATAR } from './user-profile.js'

const QR_QUIET_MODULES = 2

// 两列数据卡：卡片区 60–690（宽 630），左右各留 60，列间距 20。
const POSTER_CARD_LEFT = 60
const POSTER_CARD_GAP = 20
const POSTER_CARD_WIDTH = (630 - POSTER_CARD_GAP) / 2

/**
 * 海报二维码指向哪个入口：公开对局去对局页，私密或缺失（按私密处理）去首页。
 */
export function resolvePosterQrTarget(data = {}) {
  const matchId = Number(data.match_id || 0)
  return data.visibility === 'public' && matchId > 0
    ? { url: buildEntryLink({ type: 'match', value: matchId }), caption: '微信扫码查看这场比赛' }
    : { url: buildEntryLink(), caption: '微信扫码打开追分' }
}

// 用 uqrcodejs 的模块矩阵逐格画到海报画布上，四周留出静默区。
function drawQrModules(ctx, url, { x, y, size }) {
  const qr = new UQRCode({ data: url, size: 200, margin: 0 })
  qr.make()
  const count = qr.moduleCount
  const unit = size / (count + QR_QUIET_MODULES * 2)
  ctx.setFillStyle('#ffffff')
  ctx.fillRect(x, y, size, size)
  ctx.setFillStyle('#0f172a')
  for (let row = 0; row < count; row += 1) {
    for (let col = 0; col < count; col += 1) {
      if (qr.isBlack(row, col)) {
        ctx.fillRect(
          x + (col + QR_QUIET_MODULES) * unit,
          y + (row + QR_QUIET_MODULES) * unit,
          unit,
          unit
        )
      }
    }
  }
}

// 二维码画不出来只跳过它，海报照常生成。
export function drawPosterQrCode(ctx, url, box) {
  try {
    drawQrModules(ctx, url, box)
    return true
  } catch (error) {
    console.error('绘制海报二维码失败', error)
    return false
  }
}

/**
 * 绘制圆角矩形
 */
function drawRoundRect(ctx, x, y, w, h, r) {
  ctx.beginPath()
  ctx.moveTo(x + r, y)
  ctx.arcTo(x + w, y, x + w, y + h, r)
  ctx.arcTo(x + w, y + h, x, y + h, r)
  ctx.arcTo(x, y + h, x, y, r)
  ctx.arcTo(x, y, x + w, y, r)
  ctx.closePath()
}

/**
 * 绘制圆形头像
 */
function drawCircleImage(ctx, imgPath, x, y, r) {
  ctx.save()
  ctx.beginPath()
  ctx.arc(x + r, y + r, r, 0, Math.PI * 2)
  ctx.clip()
  ctx.drawImage(imgPath, x, y, r * 2, r * 2)
  ctx.restore()
}

/**
 * 绘制居中文字
 */
function drawCenterText(ctx, text, y, fontSize, color) {
  ctx.setFontSize(fontSize)
  ctx.setFillStyle(color)
  ctx.setTextAlign('center')
  ctx.fillText(text, 375, y)
  ctx.setTextAlign('left')
}

function getToneColors(tone) {
  switch (tone) {
    case 'gold':
      return { accent: '#f59e0b', soft: 'rgba(245, 158, 11, 0.18)' }
    case 'emerald':
    case 'green':
      return { accent: '#10b981', soft: 'rgba(16, 185, 129, 0.16)' }
    case 'red':
      return { accent: '#ef4444', soft: 'rgba(239, 68, 68, 0.16)' }
    case 'purple':
      return { accent: '#8b5cf6', soft: 'rgba(139, 92, 246, 0.16)' }
    case 'orange':
      return { accent: '#f97316', soft: 'rgba(249, 115, 22, 0.16)' }
    case 'cyan':
      return { accent: '#06b6d4', soft: 'rgba(6, 182, 212, 0.16)' }
    case 'slate':
      return { accent: '#94a3b8', soft: 'rgba(148, 163, 184, 0.16)' }
    case 'blue':
    default:
      return { accent: '#3b82f6', soft: 'rgba(59, 130, 246, 0.16)' }
  }
}

function truncateText(text, maxLength = 10) {
  if (!text) return ''
  return text.length > maxLength ? `${text.slice(0, maxLength - 1)}…` : text
}

// 会员模板按分享者的外观档位配色（暖黑金，与 DESIGN.md「高价值表面」一致）。
const MEMBER_POSTER_THEMES = {
  standard: {
    background: ['#1E180D', '#141109'],
    card: 'rgba(30,24,13,0.78)',
    glowPrimary: 'rgba(224,174,18,0.14)',
    glowSecondary: 'rgba(224,174,18,0.08)',
    title: '#F0C542',
    subtitle: '#D7C89B',
    chipBackground: 'rgba(224,174,18,0.16)',
    chipText: '#F0C542',
    brand: '#F0C542'
  },
  advanced: {
    background: ['#2E2209', '#141109'],
    card: 'rgba(36,26,8,0.78)',
    glowPrimary: 'rgba(240,197,66,0.20)',
    glowSecondary: 'rgba(224,174,18,0.10)',
    title: '#F5CF5A',
    subtitle: '#E2D3A5',
    chipBackground: 'rgba(240,197,66,0.20)',
    chipText: '#F5CF5A',
    brand: '#F5CF5A'
  },
  premium: {
    background: ['#3C2B08', '#8F6507'],
    card: 'rgba(20,14,4,0.72)',
    glowPrimary: 'rgba(253,233,166,0.18)',
    glowSecondary: 'rgba(253,233,166,0.10)',
    title: '#FDE9A6',
    subtitle: '#F0DEB0',
    chipBackground: 'rgba(253,233,166,0.20)',
    chipText: '#FDE9A6',
    brand: '#FDE9A6'
  }
}

// 普通用户的海报同样用暖黑底，只配中性暖色；金色标题与光晕留给会员档位，品牌名始终是品牌金。
// PK 海报不分会员，也用这套。
const FREE_POSTER_THEME = {
  background: ['#1E180D', '#141109'],
  card: 'rgba(30,24,13,0.78)',
  glowPrimary: 'rgba(255,247,225,0.05)',
  glowSecondary: 'rgba(255,247,225,0.03)',
  title: '#D7C89B',
  subtitle: '#9F926E',
  chipBackground: 'rgba(255,247,225,0.08)',
  chipText: '#D7C89B',
  brand: '#F0C542'
}

// VIP 标识在海报上的样式，对应客户端组件的三档（标准浅底、进阶金底、尊享暖黑金）。
const POSTER_BADGE_STYLES = {
  standard: { fill: 'rgba(224,174,18,0.22)', gradient: null, stroke: '#E0AE12', text: '#F0C542' },
  advanced: { fill: '#D9A617', gradient: ['#D9A617', '#BB8400'], stroke: 'rgba(187,132,0,0.6)', text: '#FFFFFF' },
  premium: { fill: '#3C2B08', gradient: ['#3C2B08', '#6B4A07'], stroke: '#C69200', text: '#F0C542' }
}

// 会员模板在标准模板的头部卡片里多出的高度，卡片下方所有内容整体下移。
const MEMBER_HEADER_EXTRA = 124
const POSTER_AVATAR_RADIUS = 44
const POSTER_AVATAR_CENTER_Y = 322
const POSTER_FRAME_RATIO = 156 / 96

/**
 * 战绩海报用哪套模板，由服务端在请求时刻解析的会员字段决定：
 * 分享者是有效会员 → 会员模板（档位配色、头像框、VIP 标识）；否则保持标准模板。
 * 对手是会员时两套模板都要在对手一侧展示 VIP 标识。字段缺失按非会员处理。
 */
export function resolveMatchPosterTemplate(data = {}) {
  const mine = resolveMemberIdentity({ vipLevel: data?.my_vip_level, rankLevel: data?.my_rank_level })
  const opponent = resolveMemberIdentity({ vipLevel: data?.opponent_vip_level })
  const member = mine.showBadge
  return {
    member,
    tier: member ? mine.tier : '',
    theme: member ? MEMBER_POSTER_THEMES[mine.tier] : FREE_POSTER_THEME,
    headerExtra: member ? MEMBER_HEADER_EXTRA : 0,
    myBadge: member ? { text: mine.badgeText, tier: mine.tier } : null,
    frameUrl: member ? mine.frameUrl : '',
    opponentBadge: opponent.showBadge ? { text: opponent.badgeText, tier: opponent.tier } : null
  }
}

/**
 * 读取海报要画的图片；失败只返回空串，调用方跳过这一项，不让一张图拖垮整张海报。
 */
export function loadPosterImage(src) {
  if (!src) return Promise.resolve('')
  return new Promise((resolve) => {
    uni.getImageInfo({
      src,
      success: (res) => resolve(res?.path || ''),
      fail: () => resolve('')
    })
  })
}

function drawVipBadge(ctx, centerX, centerY, badge, scale = 1) {
  const style = POSTER_BADGE_STYLES[badge.tier] || POSTER_BADGE_STYLES.standard
  const width = Math.round(88 * scale)
  const height = Math.round(34 * scale)
  const x = centerX - width / 2
  const y = centerY - height / 2
  drawRoundRect(ctx, x, y, width, height, height / 2)
  if (style.gradient) {
    const grd = ctx.createLinearGradient(x, y, x + width, y + height)
    grd.addColorStop(0, style.gradient[0])
    grd.addColorStop(1, style.gradient[1])
    ctx.setFillStyle(grd)
  } else {
    ctx.setFillStyle(style.fill)
  }
  ctx.fill()
  drawRoundRect(ctx, x, y, width, height, height / 2)
  ctx.setStrokeStyle(style.stroke)
  ctx.stroke()
  ctx.setFontSize(Math.round(22 * scale))
  ctx.setFillStyle(style.text)
  ctx.setTextAlign('center')
  ctx.fillText(badge.text, centerX, y + Math.round(25 * scale))
  ctx.setTextAlign('left')
}

// 头像读不到时画名字首字的占位圆，海报仍然完整。
function drawAvatarOrPlaceholder(ctx, imagePath, name, centerX, centerY, radius) {
  if (imagePath) {
    drawCircleImage(ctx, imagePath, centerX - radius, centerY - radius, radius)
    return
  }
  ctx.beginPath()
  ctx.arc(centerX, centerY, radius, 0, Math.PI * 2)
  ctx.setFillStyle('rgba(255,255,255,0.14)')
  ctx.fill()
  ctx.setFontSize(radius)
  ctx.setFillStyle('#f8fafc')
  ctx.setTextAlign('center')
  ctx.fillText(String(name || '我').slice(0, 1), centerX, centerY + radius * 0.35)
  ctx.setTextAlign('left')
}

function drawTextBlock(ctx, text, x, y, maxCharsPerLine, lineHeight, maxLines, color, fontSize) {
  const content = text || ''
  ctx.setFillStyle(color)
  ctx.setFontSize(fontSize)
  for (let index = 0; index < maxLines; index += 1) {
    const start = index * maxCharsPerLine
    if (start >= content.length) break
    let line = content.slice(start, start + maxCharsPerLine)
    if (index === maxLines - 1 && content.length > start + maxCharsPerLine) {
      line = `${line.slice(0, Math.max(maxCharsPerLine - 1, 1))}…`
    }
    ctx.fillText(line, x, y + lineHeight * index)
  }
}

function splitPosterLines(text, maxCharsPerLine, maxLines) {
  const content = text || ''
  const lines = []

  for (let index = 0; index < maxLines; index += 1) {
    const start = index * maxCharsPerLine
    if (start >= content.length) break
    let line = content.slice(start, start + maxCharsPerLine)
    if (index === maxLines - 1 && content.length > start + maxCharsPerLine) {
      line = `${line.slice(0, Math.max(maxCharsPerLine - 1, 1))}…`
    }
    lines.push(line)
  }

  return lines
}

export function resolvePkSummaryLayout(summaryText) {
  const cardY = 790
  const titleY = cardY + 50
  const firstLineY = cardY + 102
  const lineHeight = 44
  const bottomPadding = 34
  const summaryLines = splitPosterLines(
    summaryText || '真实对局数据越多，PK 报表越有说服力。',
    20,
    2
  )
  const lineCount = Math.max(summaryLines.length, 1)
  const cardHeight = firstLineY - cardY + (lineCount - 1) * lineHeight + bottomPadding

  return {
    cardY,
    cardHeight,
    titleY,
    summaryLines: summaryLines.map((line, index) => ({
      text: line,
      y: firstLineY + lineHeight * index
    }))
  }
}

function drawSummaryCard(ctx, item, x, y, w, h, textShift = 0) {
  const { accent, soft } = getToneColors(item.tone)
  drawRoundRect(ctx, x, y, w, h, 24)
  ctx.setFillStyle(soft)
  ctx.fill()

  ctx.setFillStyle(accent)
  ctx.fillRect(x, y, 10, h)

  ctx.setFontSize(22)
  ctx.setFillStyle('#94a3b8')
  ctx.fillText(item.label || '--', x + 28, y + 42 + textShift)

  ctx.setFontSize(34)
  ctx.setFillStyle('#f8fafc')
  ctx.fillText(item.value || '--', x + 28, y + 94 + textShift)

  if (item.desc) {
    // 卡片内文字区宽 w - 28 - 20；按 18 号字算一行能放的字数，只画一行，超出省略，不越出卡片右缘和底边。
    drawTextBlock(ctx, item.desc, x + 28, y + 132, Math.floor((w - 48) / 18), 28, 1, '#cbd5e1', 18)
  }
}

// 一段数据：标题紧贴下方两列卡片；没有数据时整段不画。
function drawCardSection(ctx, title, items, top) {
  if (!items.length) return
  ctx.setFontSize(30)
  ctx.setFillStyle('#f8fafc')
  ctx.fillText(title, POSTER_CARD_LEFT, top + 28)
  items.forEach((item, index) => {
    const col = index % 2
    const row = Math.floor(index / 2)
    // 整行都没有说明时文字下移居中，卡片下半截不留空；同一行保持对齐。
    const rowHasDesc = items.slice(row * 2, row * 2 + 2).some((card) => card.desc)
    drawSummaryCard(ctx, item, POSTER_CARD_LEFT + col * (POSTER_CARD_WIDTH + POSTER_CARD_GAP), top + 56 + row * 170, POSTER_CARD_WIDTH, 146, rowHasDesc ? 0 : 12)
  })
}

/**
 * 生成对局战绩海报
 * 分享者是有效会员时使用会员模板，否则使用标准模板；对手是会员时两套模板都展示其 VIP 标识。
 * @param {string} canvasId Canvas ID
 * @param {Object} data 对局数据
 * @returns {Promise<string>} 海报图片临时路径
 */
export async function generateMatchPoster(canvasId, data) {
  const template = resolveMatchPosterTemplate(data)
  // 图片读取失败只会缺这一项（框、头像用占位），不会让会员模板整体失败。
  const images = template.member
    ? {
      avatar: await loadPosterImage(data.my_avatar || DEFAULT_USER_AVATAR),
      frame: await loadPosterImage(template.frameUrl),
      opponentAvatar: await loadPosterImage(data.opponent_avatar || DEFAULT_USER_AVATAR)
    }
    : {}
  return drawMatchPoster(canvasId, data, template, images)
}

function drawMatchPoster(canvasId, data, template, images) {
  return new Promise((resolve, reject) => {
    const ctx = uni.createCanvasContext(canvasId)
    const W = 750
    const theme = template.theme
    const dy = template.headerExtra
    const highlights = Array.isArray(data.summary_highlights) ? data.summary_highlights.slice(0, 4) : []
    const stats = resolvePosterStats(data.summary_stats).slice(0, 6)

    // 高度跟着内容走，没有数据的区块不占位置。
    const hRows = Math.ceil(highlights.length / 2)
    const sRows = Math.ceil(stats.length / 2)
    const statsTop = 572 + dy + (hRows ? 56 + hRows * 170 + 20 : 0)
    const statsEnd = statsTop + (sRows ? 56 + sRows * 170 : 0)
    // 底部还要放二维码，最后一行数据卡下面留够空间。
    const H = statsEnd + 240

    const gameTypeName = data.game_type_name || getGameTypeLabel(data.game_type)
    const rankChange = Number(data.rank_change || 0)
    // 练习赛不计排位，标签显示对局类型；没有 match_mode 的旧数据保持显示排位变化。
    const rankChangeLabel = data.match_mode === 'practice'
      ? '练习赛'
      : rankChange > 0 ? `排位 +${rankChange}` : rankChange < 0 ? `排位 ${rankChange}` : '排位 ±0'
    const resultColor = data.result === '胜利' ? '#22c55e' : data.result === '失利' ? '#f97316' : '#cbd5e1'

    const grd = ctx.createLinearGradient(0, 0, W, H)
    grd.addColorStop(0, theme.background[0])
    grd.addColorStop(1, theme.background[1])
    ctx.setFillStyle(grd)
    ctx.fillRect(0, 0, W, H)

    ctx.setFillStyle(theme.glowPrimary)
    ctx.beginPath()
    ctx.arc(640, 110, 180, 0, Math.PI * 2)
    ctx.fill()
    ctx.setFillStyle(theme.glowSecondary)
    ctx.beginPath()
    ctx.arc(80, 220, 140, 0, Math.PI * 2)
    ctx.fill()

    drawCenterText(ctx, '追分 · 对局战报', 84, 30, theme.title)
    drawCenterText(ctx, gameTypeName, 126, 24, theme.subtitle)

    drawRoundRect(ctx, 40, 170, 670, 300 + dy, 32)
    ctx.setFillStyle(theme.card)
    ctx.fill()

    drawRoundRect(ctx, 60, 194, 132, 48, 24)
    ctx.setFillStyle('rgba(255,255,255,0.08)')
    ctx.fill()
    ctx.setFontSize(24)
    ctx.setFillStyle(resultColor)
    ctx.setTextAlign('center')
    ctx.fillText(data.result || '已完赛', 126, 228)

    drawRoundRect(ctx, 558, 194, 112, 48, 24)
    ctx.setFillStyle(theme.chipBackground)
    ctx.fill()
    ctx.setFillStyle(theme.chipText)
    ctx.fillText(rankChangeLabel, 614, 228)

    if (template.member) {
      // 会员模板：分享者头像 + 段位头像框 + VIP 标识；对手是会员时同样标出 VIP 标识。
      drawAvatarOrPlaceholder(ctx, images.avatar, data.my_name, 156, POSTER_AVATAR_CENTER_Y, POSTER_AVATAR_RADIUS)
      if (images.frame) {
        const frameSize = Math.round(POSTER_AVATAR_RADIUS * 2 * POSTER_FRAME_RATIO)
        ctx.drawImage(images.frame, 156 - frameSize / 2, POSTER_AVATAR_CENTER_Y - frameSize / 2, frameSize, frameSize)
      }
      drawVipBadge(ctx, 156, POSTER_AVATAR_CENTER_Y + POSTER_AVATAR_RADIUS + 6, template.myBadge)
      drawAvatarOrPlaceholder(ctx, images.opponentAvatar, data.opponent_name, 594, POSTER_AVATAR_CENTER_Y, POSTER_AVATAR_RADIUS)
      if (template.opponentBadge) {
        drawVipBadge(ctx, 594, POSTER_AVATAR_CENTER_Y + POSTER_AVATAR_RADIUS + 6, template.opponentBadge)
      }
      ctx.setTextAlign('center')
    } else if (template.opponentBadge) {
      // 标准模板：只在对手名字上方标出 VIP 标识（缩小一档，夹在排位标签与名字之间）。
      drawVipBadge(ctx, 594, 264, template.opponentBadge, 0.85)
      ctx.setTextAlign('center')
    }

    ctx.setFillStyle('#f8fafc')
    ctx.setFontSize(28)
    ctx.fillText(truncateText(data.my_name || '我', 7), 156, 306 + dy)
    ctx.fillText(truncateText(data.opponent_name || '对手', 7), 594, 306 + dy)

    ctx.setFontSize(86)
    ctx.setFillStyle('#f8fafc')
    ctx.fillText(String(data.my_score || 0), 172, 392 + dy)
    ctx.setFontSize(42)
    ctx.setFillStyle('#64748b')
    ctx.fillText(':', 375, 382 + dy)
    ctx.setFontSize(86)
    ctx.setFillStyle('#f8fafc')
    ctx.fillText(String(data.opponent_score || 0), 578, 392 + dy)
    ctx.setTextAlign('left')

    ctx.setFontSize(22)
    ctx.setFillStyle('#94a3b8')
    ctx.fillText('我的得分', 100, 438 + dy)
    ctx.fillText('对手得分', 514, 438 + dy)

    ctx.setStrokeStyle('rgba(255,255,255,0.08)')
    ctx.beginPath()
    ctx.moveTo(70, 438 + dy)
    ctx.lineTo(680, 438 + dy)
    ctx.stroke()

    const rawTime = data.match_time || data.date || ''
    const displayTime = rawTime ? (formatShortDateTime(rawTime) || rawTime) : '--'
    drawCenterText(ctx, `对局时间 ${displayTime}`, 510 + dy, 22, '#cbd5e1')

    drawCardSection(ctx, '本场亮点', highlights, 572 + dy)
    drawCardSection(ctx, '本场数据', stats, statsTop)

    const qrTarget = resolvePosterQrTarget(data)
    // 二维码和两行旁注都在「追分」品牌行（约 H-84 起）之上，避免重叠。
    if (drawPosterQrCode(ctx, qrTarget.url, { x: 60, y: H - 216, size: 120 })) {
      ctx.setFontSize(22)
      ctx.setFillStyle('#cbd5e1')
      ctx.fillText(qrTarget.caption, 204, H - 176)
      ctx.setFontSize(18)
      ctx.setFillStyle('#64748b')
      ctx.fillText('微信扫一扫进入小程序', 204, H - 140)
    }

    drawCenterText(ctx, '追分', H - 54, 30, theme.brand)

    // 绘制完成
    ctx.draw(false, () => {
      setTimeout(() => {
        uni.canvasToTempFilePath({
          canvasId: canvasId,
          x: 0,
          y: 0,
          width: W,
          height: H,
          destWidth: W,
          destHeight: H,
          quality: 1,
          success: (res) => resolve(res.tempFilePath),
          fail: (err) => reject(err)
        })
      }, 300)
    })
  })
}

/**
 * 生成 PK 报表海报
 * @param {string} canvasId Canvas ID
 * @param {Object} data PK 报表数据
 * @returns {Promise<string>} 海报图片临时路径
 */
export function generatePkReportPoster(canvasId, data) {
  return new Promise((resolve, reject) => {
    const ctx = uni.createCanvasContext(canvasId)
    const theme = FREE_POSTER_THEME
    const W = 750
    const H = 1080

    const grd = ctx.createLinearGradient(0, 0, 0, H)
    grd.addColorStop(0, theme.background[0])
    grd.addColorStop(1, theme.background[1])
    ctx.setFillStyle(grd)
    ctx.fillRect(0, 0, W, H)

    drawCenterText(ctx, '追分 · PK 报表', 86, 28, theme.title)
    drawCenterText(ctx, data.gameTypeLabel || '真实交锋数据', 132, 22, theme.subtitle)

    // 交手报告只指向首页，避免把某个对手的对局带进公开页面。
    const qrTarget = resolvePosterQrTarget({})
    if (drawPosterQrCode(ctx, qrTarget.url, { x: 596, y: 28, size: 108 })) {
      ctx.setFontSize(18)
      ctx.setFillStyle(theme.title)
      ctx.fillText('扫码打开追分', 596, 162)
    }

    ctx.setTextAlign('center')
    ctx.setFontSize(28)
    ctx.setFillStyle('#ffffff')
    ctx.fillText(data.myName || '我', 190, 250)
    ctx.fillText(data.opponentName || '对手', 560, 250)

    ctx.setFontSize(80)
    ctx.setFillStyle('#22c55e')
    ctx.fillText(String(data.myWins || 0), 190, 380)
    ctx.setFontSize(42)
    ctx.setFillStyle(theme.subtitle)
    ctx.fillText(':', 375, 368)
    ctx.setFontSize(80)
    ctx.setFillStyle('#f8fafc')
    ctx.fillText(String(data.opponentWins || 0), 560, 380)

    ctx.setFontSize(24)
    ctx.setFillStyle(theme.title)
    ctx.fillText('历史交锋胜场', 375, 430)
    ctx.setTextAlign('left')

    drawRoundRect(ctx, 60, 500, 630, 250, 24)
    ctx.setFillStyle('rgba(255,255,255,0.08)')
    ctx.fill()

    const metrics = [
      ['总场次', String(data.totalMatches || 0)],
      ['我的胜率', data.winRateLabel || '0.00%'],
      ['平均分差', data.avgScoreDiffLabel || '0.0'],
      ['最长连胜', String(data.maxWinStreak || 0)]
    ]

    metrics.forEach(([label, value], index) => {
      const col = index % 2
      const row = Math.floor(index / 2)
      const x = 110 + col * 280
      const y = 570 + row * 110
      ctx.setFontSize(22)
      ctx.setFillStyle(theme.title)
      ctx.fillText(label, x, y)
      ctx.setFontSize(36)
      ctx.setFillStyle('#ffffff')
      ctx.fillText(value, x, y + 48)
    })

    const summaryLayout = resolvePkSummaryLayout(data.summaryText)

    drawRoundRect(ctx, 60, summaryLayout.cardY, 630, summaryLayout.cardHeight, 24)
    ctx.setFillStyle('rgba(224,174,18,0.12)')
    ctx.fill()
    ctx.setFontSize(24)
    ctx.setFillStyle(theme.brand)
    ctx.fillText('系统结论', 100, summaryLayout.titleY)
    ctx.setFontSize(28)
    ctx.setFillStyle('#ffffff')
    summaryLayout.summaryLines.forEach((line) => {
      ctx.fillText(line.text, 100, line.y)
    })

    drawCenterText(ctx, '仅统计真实线下对局，不代表线上比赛结果', 1000, 22, theme.title)

    ctx.draw(false, () => {
      setTimeout(() => {
        uni.canvasToTempFilePath({
          canvasId,
          quality: 1,
          success: (res) => resolve(res.tempFilePath),
          fail: (err) => reject(err)
        })
      }, 300)
    })
  })
}

/**
 * 保存海报到相册
 * @param {string} tempFilePath 临时文件路径
 */
export function savePosterToAlbum(tempFilePath) {
  return new Promise((resolve, reject) => {
    uni.saveImageToPhotosAlbum({
      filePath: tempFilePath,
      success: () => {
        uni.showToast({ title: '保存成功', icon: 'success' })
        resolve()
      },
      fail: (err) => {
        if (err.errMsg && err.errMsg.indexOf('auth deny') !== -1) {
          uni.showModal({
            title: '提示',
            content: '需要您授权保存图片到相册',
            success: (res) => {
              if (res.confirm) {
                uni.openSetting()
              }
            }
          })
        } else {
          uni.showToast({ title: '保存失败', icon: 'none' })
        }
        reject(err)
      }
    })
  })
}
