// 分享卡片：只依据页面已经加载的数据同步生成，不在分享时发请求。
// 公开对局带比分与球种；私密、已取消或数据未加载时退回通用卡片。
// 不设 imageUrl 时微信会截取当前页面，可能露出私密比分或个人消息；
// 只有公开对局有意保留截图（页面顶部就是比分），其余卡片没有自己的图片就用品牌封面。
import { buildSpectateRoute } from './entry-link.js'
import { getGameTypeLabel } from './game-types.js'

const LOGGED_IN_TITLE = '听说你最近又偷偷练球了？'
const LOGGED_OUT_TITLE = '记录你我在球台上的每一瞬间'
const HOME_PATH = '/pages/index/index'
const BRAND_COVER = '/static/images/share-cover.jpg'
const NAME_LIMIT = 8

const truncateName = (name) => {
  const text = String(name || '').trim() || '球友'
  const chars = Array.from(text)
  return chars.length > NAME_LIMIT ? `${chars.slice(0, NAME_LIMIT).join('')}…` : text
}

// 微信不提供接收人信息，isLoggedIn 是分享者自己的登录状态；不传时用未登录文案。
export const buildHomeShareCard = (isLoggedIn = false) => ({
  title: isLoggedIn ? LOGGED_IN_TITLE : LOGGED_OUT_TITLE,
  path: HOME_PATH,
  imageUrl: BRAND_COVER
})

// 公开页面的固定卡片：path 必须是未登录也能打开的页面。
export const buildPageShareCard = (title, path) => ({
  title: `${title} · 追分`,
  path,
  imageUrl: BRAND_COVER
})

export const buildEventShareCard = (event) => {
  const eventId = Number(event?.id || 0)
  const title = String(event?.title || '').trim()
  if (!eventId || !title) {
    return buildHomeShareCard()
  }
  const card = buildPageShareCard(title, `/subPages/tournament/detail?id=${eventId}`)
  if (event.hasCustomCover && /^https?:\/\//.test(event.coverImage)) {
    card.imageUrl = event.coverImage
  }
  return card
}

export const buildMatchShareCard = (detail = {}, isLoggedIn = false) => {
  const matchId = Number(detail.match_id || detail.id || 0)
  if (!matchId || detail.visibility !== 'public' || Number(detail.status) === 3) {
    return buildHomeShareCard(isLoggedIn)
  }

  // 统一成选手 1/选手 2 的顺序，与公开详情的第三方视角一致，不因分享者身份交换。
  // 公开详情给 player1_*；参与者详情只给 is_player1 + my_*/opponent_*。
  const isPublicShape = detail.player1_name !== undefined || detail.player1_score !== undefined
  const isPlayer1 = detail.is_player1 === true
  const player1Name = truncateName(isPublicShape
    ? detail.player1_name
    : (isPlayer1 ? detail.my_name : detail.opponent_name))
  const player2Name = truncateName(isPublicShape
    ? detail.player2_name
    : (isPlayer1 ? detail.opponent_name : detail.my_name))
  const player1Score = Number(isPublicShape
    ? detail.player1_score
    : (isPlayer1 ? detail.my_score : detail.opponent_score)) || 0
  const player2Score = Number(isPublicShape
    ? detail.player2_score
    : (isPlayer1 ? detail.opponent_score : detail.my_score)) || 0

  const gameType = getGameTypeLabel(detail.game_type)
  const title = Number(detail.status) === 2
    ? `${player1Name} ${player1Score}:${player2Score} ${player2Name} · ${gameType}${detail.match_mode === 'practice' ? '练习赛' : '排位赛'}`
    : `${player1Name} vs ${player2Name} 正在比赛 · ${gameType}`

  return {
    title,
    path: buildSpectateRoute(matchId)
  }
}

export const buildVenueShareCard = (venue = {}) => {
  const venueId = Number(venue?.id || 0)
  const name = String(venue?.name || '').trim()
  if (!venueId || !name) {
    return buildHomeShareCard()
  }
  const city = String(venue?.city || '').trim()
  const district = String(venue?.district || '').trim()
  const region = city && district && city !== district ? `${city} · ${district}` : (city || district)
  const card = {
    title: region ? `${name} · ${region}` : `${name} · 追分球馆`,
    path: `/subPages/venue/detail?id=${venueId}`,
    imageUrl: BRAND_COVER
  }
  const firstImage = Array.isArray(venue?.images) ? String(venue.images[0] || '').trim() : ''
  if (/^https?:\/\//.test(firstImage)) {
    card.imageUrl = firstImage
  }
  return card
}
