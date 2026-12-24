import test from 'node:test'
import assert from 'node:assert/strict'

import {
  buildEventShareCard,
  buildHomeShareCard,
  buildMatchShareCard,
  buildPageShareCard,
  buildVenueShareCard
} from '../utils/share-card.js'

const BRAND_COVER = '/static/images/share-cover.jpg'
const LOGGED_IN_TITLE = '听说你最近又偷偷练球了？'
const LOGGED_OUT_TITLE = '记录你我在球台上的每一瞬间'

const finishedMatch = (overrides = {}) => ({
  id: 501,
  status: 2,
  visibility: 'public',
  game_type: 3,
  match_mode: 'ranked',
  is_player1: true,
  my_name: '阿伟',
  opponent_name: '小林',
  my_score: 7,
  opponent_score: 4,
  ...overrides
})

test('a public finished match shares names, score, game type and mode', () => {
  assert.deepEqual(buildMatchShareCard(finishedMatch()), {
    title: '阿伟 7:4 小林 · 中式八球排位赛',
    path: '/subPages/match/matchDetail?match_id=501&mode=spectate'
  })
})

test('the order is player 1 then player 2 even when the sharer is player 2', () => {
  const card = buildMatchShareCard(finishedMatch({
    is_player1: false,
    my_name: '小林',
    opponent_name: '阿伟',
    my_score: 4,
    opponent_score: 7
  }))

  assert.equal(card.title, '阿伟 7:4 小林 · 中式八球排位赛')
})

test('an ongoing public match shares a live title without the score', () => {
  const card = buildMatchShareCard(finishedMatch({ status: 1, game_type: 1, match_mode: 'practice' }))

  assert.equal(card.title, '阿伟 vs 小林 正在比赛 · 斯诺克')
})

// 微信不提供接收人信息，只能按分享者自己的登录状态区分文案。
test('the generic card title follows the login state of the sharer', () => {
  assert.equal(buildHomeShareCard(true).title, LOGGED_IN_TITLE)
  assert.equal(buildHomeShareCard(false).title, LOGGED_OUT_TITLE)
  assert.equal(buildHomeShareCard().title, LOGGED_OUT_TITLE)
  assert.equal(buildHomeShareCard(true).path, '/pages/index/index')
  assert.equal(buildHomeShareCard(true).imageUrl, BRAND_COVER)
})

test('a private match uses the generic title of the sharer, a public one keeps the score title', () => {
  assert.deepEqual(buildMatchShareCard(finishedMatch({ visibility: 'private' }), true), buildHomeShareCard(true))
  assert.deepEqual(buildMatchShareCard(finishedMatch({ status: 3 }), true), buildHomeShareCard(true))
  assert.deepEqual(buildMatchShareCard({}, false), buildHomeShareCard(false))
  assert.equal(buildMatchShareCard(finishedMatch(), true).title, '阿伟 7:4 小林 · 中式八球排位赛')
})

test('private, cancelled and unloaded matches fall back to the generic card', () => {
  const generic = buildHomeShareCard()
  assert.equal(generic.path, '/pages/index/index')

  assert.deepEqual(buildMatchShareCard(finishedMatch({ visibility: 'private' })), generic)
  assert.deepEqual(buildMatchShareCard(finishedMatch({ status: 3 })), generic)
  assert.deepEqual(buildMatchShareCard({}), generic)
  assert.deepEqual(buildMatchShareCard(), generic)
})

test('private cards never contain names or scores', () => {
  const card = buildMatchShareCard(finishedMatch({ visibility: 'private' }))

  assert.equal(card.title.includes('阿伟'), false)
  assert.equal(card.title.includes('7'), false)
})

// 不设图片时微信会截取当前页面：私密对局会露出昵称和比分，消息、我的页会露出个人内容。
test('cards that must hide page content use the brand cover instead of a page screenshot', () => {
  assert.equal(buildHomeShareCard().imageUrl, BRAND_COVER)
  assert.equal(buildMatchShareCard(finishedMatch({ visibility: 'private' })).imageUrl, BRAND_COVER)
  assert.equal(buildMatchShareCard(finishedMatch({ status: 3 })).imageUrl, BRAND_COVER)
  assert.equal(buildMatchShareCard().imageUrl, BRAND_COVER)
})

test('public match cards keep the page screenshot, which shows the score', () => {
  assert.equal('imageUrl' in buildMatchShareCard(finishedMatch()), false)
  assert.equal('imageUrl' in buildMatchShareCard(finishedMatch({ status: 1 })), false)
})

test('page, event and venue cards without their own picture use the brand cover', () => {
  assert.equal(buildPageShareCard('台球馆', '/subPages/venue/index').imageUrl, BRAND_COVER)
  assert.equal(buildEventShareCard({ id: 12, title: '世锦赛' }).imageUrl, BRAND_COVER)
  assert.equal(buildVenueShareCard({ id: 9, name: '星轨台球' }).imageUrl, BRAND_COVER)
  assert.equal(buildVenueShareCard({ id: 9, name: '星轨台球', images: [] }).imageUrl, BRAND_COVER)
})

test('the brand cover ships in the package as a 5:4 JPG', async () => {
  const { readFile } = await import('node:fs/promises')
  const data = await readFile(new URL(`..${BRAND_COVER}`, import.meta.url))
  assert.equal(data.readUInt16BE(0), 0xffd8)
  // 逐段跳到 SOF 段读取宽高。
  let offset = 2
  while (![0xc0, 0xc2].includes(data[offset + 1])) {
    offset += 2 + data.readUInt16BE(offset + 2)
  }
  const height = data.readUInt16BE(offset + 5)
  const width = data.readUInt16BE(offset + 7)
  assert.equal(width / height, 5 / 4)
})

test('long nicknames are truncated to eight characters', () => {
  const card = buildMatchShareCard(finishedMatch({
    my_name: '一二三四五六七八九十',
    opponent_name: '对手名字也很长很长'
  }))

  assert.equal(card.title, '一二三四五六七八… 7:4 对手名字也很长很… · 中式八球排位赛')
})

test('the public detail shape shares player 1 then player 2', () => {
  const card = buildMatchShareCard({
    id: 502,
    status: 2,
    visibility: 'public',
    game_type: 2,
    match_mode: 'ranked',
    player1_name: '发起者',
    player1_score: 9,
    player2_name: '应战者',
    player2_score: 6
  })

  assert.equal(card.title, '发起者 9:6 应战者 · 九球追分排位赛')
  assert.equal(card.path, '/subPages/match/matchDetail?match_id=502&mode=spectate')
})

test('pages that can share the generic card pass the login state of the sharer', async () => {
  const { readFile } = await import('node:fs/promises')
  const calls = {
    'pages/index/index.vue': 'buildHomeShareCard(userStore.isLoggedIn)',
    'pages/match/index.vue': 'buildHomeShareCard(userStore.isLoggedIn)',
    'pages/message/index.vue': 'buildHomeShareCard(userStore.isLoggedIn)',
    'pages/user/index.vue': 'buildHomeShareCard(userStore.isLoggedIn)',
    'subPages/season/index.vue': 'buildHomeShareCard(userStore.isLoggedIn)',
    'subPages/match/matchResult.vue': 'buildMatchShareCard(matchData.value, userStore.isLoggedIn)',
    'subPages/match/matchDetail.vue': 'buildMatchShareCard(shareSource.value, userStore.isLoggedIn)'
  }
  for (const [page, call] of Object.entries(calls)) {
    const source = await readFile(new URL(`../${page}`, import.meta.url), 'utf8')
    assert.ok(source.includes(`onShareAppMessage(() => ${call})`), `${page} 应传入分享者的登录状态`)
  }
})

// 页面接线：分享回调里调用的构造函数必须在本页导入，否则微信里点转发会直接抛 ReferenceError。
test('every page that registers a share callback imports the card builder it calls', async () => {
  const { readFile } = await import('node:fs/promises')
  const pages = [
    'pages/index/index.vue',
    'subPages/match/matchResult.vue',
    'subPages/match/matchDetail.vue',
    'subPages/venue/detail.vue',
    'pages/tournament/index.vue',
    'pages/message/index.vue',
    'pages/user/index.vue',
    'pages/match/index.vue',
    'pages/ranking/index.vue',
    'subPages/tournament/detail.vue',
    'subPages/venue/index.vue',
    'subPages/rules/index.vue',
    'subPages/rules/detail.vue',
    'subPages/rules/glossary.vue',
    'subPages/season/index.vue'
  ]
  for (const page of pages) {
    const source = await readFile(new URL(`../${page}`, import.meta.url), 'utf8')
    const calls = [...source.matchAll(/onShareAppMessage\(\(\)\s*=>\s*(\w+)\(/g)].map((match) => match[1])
    assert.ok(calls.length > 0, `${page} 应注册分享回调`)
    for (const name of calls) {
      const imported = new RegExp(`import\\s*\\{[^}]*\\b${name}\\b[^}]*\\}\\s*from\\s*'@/utils/share-card\\.js'`)
      assert.match(source, imported, `${page} 调用了 ${name} 但没有从 share-card.js 导入`)
    }
  }
})

test('venue share card falls back when venue id or name is missing and includes region and cover when present', () => {
  assert.deepEqual(buildVenueShareCard({}), buildHomeShareCard())
  assert.deepEqual(
    buildVenueShareCard({ id: 9, name: '星轨台球', city: '深圳市', district: '南山区', images: ['https://cdn.example.com/a.jpg'] }),
    {
      title: '星轨台球 · 深圳市 · 南山区',
      path: '/subPages/venue/detail?id=9',
      imageUrl: 'https://cdn.example.com/a.jpg'
    }
  )
  assert.deepEqual(
    buildVenueShareCard({ id: 10, name: '星轨二店', images: ['/local.png'] }),
    {
      title: '星轨二店 · 追分球馆',
      path: '/subPages/venue/detail?id=10',
      imageUrl: BRAND_COVER
    }
  )
})

test('public page cards keep the page path', () => {
  assert.deepEqual(buildPageShareCard('台球赛讯', '/pages/tournament/index'), {
    title: '台球赛讯 · 追分',
    path: '/pages/tournament/index',
    imageUrl: BRAND_COVER
  })
})

test('event share card links to the event and falls back before the event is loaded', () => {
  assert.deepEqual(buildEventShareCard(null), buildHomeShareCard())
  assert.deepEqual(buildEventShareCard({ id: 12 }), buildHomeShareCard())
  assert.deepEqual(
    buildEventShareCard({ id: 12, title: '世锦赛', hasCustomCover: true, coverImage: 'https://cdn.example.com/e.jpg' }),
    {
      title: '世锦赛 · 追分',
      path: '/subPages/tournament/detail?id=12',
      imageUrl: 'https://cdn.example.com/e.jpg'
    }
  )
  assert.equal(
    buildEventShareCard({ id: 12, title: '世锦赛', hasCustomCover: false, coverImage: 'https://cdn.example.com/default.jpg' }).imageUrl,
    BRAND_COVER
  )
})
