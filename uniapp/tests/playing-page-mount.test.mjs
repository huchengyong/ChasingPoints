import test from 'node:test'
import assert from 'node:assert/strict'

import { createPageHarness, createUniRecorder } from './helpers/page-harness.mjs'

const GLOBAL_KEY = '__PLAYING_PAGE__'

const stubSources = {
	'@dcloudio/uni-app': `
const register = (name) => (callback) => globalThis.${GLOBAL_KEY}.hooks[name].push(callback)
export const onLoad = register('onLoad')
export const onShow = register('onShow')
export const onHide = register('onHide')
`,
	'@/store/user.js': `export const useUserStore = () => globalThis.${GLOBAL_KEY}.user\n`,
	'@/store/rank.js': `export const useRankStore = () => ({ invalidate() {} })\n`,
	'@/store/activity.js': `export const useActivityStore = () => ({ markDirty() {} })\n`,
	'@/utils/websocket.js': `
export const WS_MESSAGE_TYPES = {
	SCORE_UPDATE: 'score_update',
	ROUND_END: 'round_end',
	ROUND_START: 'round_start',
	MATCH_END: 'match_end',
	MATCH_ROLE_CHANGED: 'match_role_changed',
	MATCH_FINISH_REQUEST: 'match_finish_request',
	MATCH_FINISH_CONFIRM: 'match_finish_confirm',
	MATCH_FINISH_DISPUTE: 'match_finish_dispute',
	MATCH_FINISH_WITHDRAW: 'match_finish_withdraw',
	MATCH_FINISH_EXPIRED: 'match_finish_expired',
	MATCH_FINISH_TIMEOUT: 'match_finish_timeout',
	SYNC: 'sync'
}
export const matchWS = globalThis.${GLOBAL_KEY}.ws
`,
	'@/api/match.js': `
const noop = async () => ({})
export const endRound = (payload) => (
	typeof globalThis.${GLOBAL_KEY}.endRound === 'function'
		? globalThis.${GLOBAL_KEY}.endRound(payload)
		: Promise.resolve({})
)
export const startNextRound = noop
export const matchFoul = (payload) => {
	globalThis.${GLOBAL_KEY}.fouls.push(payload)
	return Promise.resolve({ success: true })
}
export const matchUndo = (payload) => (
	typeof globalThis.${GLOBAL_KEY}.matchUndo === 'function'
		? globalThis.${GLOBAL_KEY}.matchUndo(payload)
		: Promise.resolve({})
)
export const cancelMatch = (payload) => (
	typeof globalThis.${GLOBAL_KEY}.cancelMatch === 'function'
		? globalThis.${GLOBAL_KEY}.cancelMatch(payload)
		: Promise.resolve({ success: true })
)
export const concedeMatch = (payload) => {
	globalThis.${GLOBAL_KEY}.concedes.push(payload)
	return Promise.resolve(globalThis.${GLOBAL_KEY}.concedeResponse || { success: true })
}
export const finishMatch = noop
export const requestFinishMatch = noop
export const confirmFinishMatch = noop
export const disputeFinishMatch = noop
export const withdrawFinishMatch = noop
export const getMatchRefereeQRCode = noop
export const snookerFrameAction = async (payload) => {
	globalThis.${GLOBAL_KEY}.frameActions.push(payload)
	return globalThis.${GLOBAL_KEY}.frameActionResponse?.(payload) || { success: true }
}
export const updateSnookerFormat = noop
export const updateMatchFormat = (payload) => (
	typeof globalThis.${GLOBAL_KEY}.updateMatchFormat === 'function'
		? globalThis.${GLOBAL_KEY}.updateMatchFormat(payload)
		: Promise.resolve({})
)
export const getMatchDetail = () => globalThis.${GLOBAL_KEY}.detail()
export const getCurrentMatch = () => Promise.resolve(globalThis.${GLOBAL_KEY}.currentMatch)
export const snookerStroke = (payload) => {
	globalThis.${GLOBAL_KEY}.strokes.push(payload)
	return Promise.resolve({ success: true })
}
`,
	'@/utils/local-qrcode.js': 'export const renderLocalQRCode = () => {}\nexport const waitForQRCodeCanvasReady = async (fn) => { if (typeof fn === "function") await fn() }\n',
	'@/utils/page-theme.js': `
import { ref } from 'vue'
export const usePageTheme = () => ({ isDarkMode: ref(false) })
`,
	'@/components/memberAvatar.vue': `
import { h } from 'vue'
export default {
	props: {
		avatar: { type: String, default: '' },
		userId: { type: [Number, String], default: 0 },
		vipLevel: { type: [Number, String], default: 0 },
		rankLevel: { type: [Number, String], default: 0 },
		size: { type: Number, default: 72 }
	},
	render() {
		return h('span', { class: 'member-avatar-stub' })
	}
}
`
}

const realModules = [
	'@/utils/match-sync-status.js',
	'@/utils/slide-to-confirm.js',
	'@/utils/finish-countdown.js',
	'@/utils/match-navigation.js',
	'@/utils/match-action.js',
	'@/utils/match-role-view.js',
	'@/utils/match-scoring-target.js',
	'@/utils/snooker-frame.js',
	'@/utils/snooker-v2.js',
	'@/utils/snooker-dial.js',
	'@/utils/snooker-v2-layout.js',
	'@/utils/user-profile.js',
	'@/utils/rank-cache.js',
	'@/utils/snooker-match-format.js',
	'@/utils/pool-match-format.js'
]

const harness = createPageHarness({
	pageFile: 'subPages/match/playing.vue',
	globalKey: GLOBAL_KEY,
	stubSources,
	realModules,
	customElements: ['view', 'text', 'image', 'canvas', 'picker-view', 'picker-view-column', 'button', 'uni-icons']
})

const buildMatch = (overrides = {}) => ({
	id: 7,
	game_type: 1,
	status: 1,
	is_player1: true,
	viewer_role: 'player1',
	my_score: 10,
	opponent_score: 4,
	current_frame_my_score: 10,
	current_frame_opponent_score: 4,
	current_frame_started: true,
	my_max_score: 30,
	opponent_max_score: 20,
	my_name: '我',
	opponent_name: '对手',
	server_revision: 5,
	snooker_rules_version: 2,
	snooker_phase: 'reds',
	snooker_ball_on: 'red',
	snooker_striker: 1,
	snooker_reds_remaining: 5,
	...overrides
})

const mountPlaying = async (match, uniOverrides = {}, contextOverrides = {}) => {
	const recorder = createUniRecorder({
		getSystemInfoSync: () => ({ statusBarHeight: 20 }),
		// 拨盘舞台 224×224px，中心按钮圆心在 (200, 340)；犯规按钮 52×52px，圆心在 (350, 340)；滑块轨道 356px、滑块 48px，四周留边 4px。
		createSelectorQuery: () => ({ select: (selector) => ({ boundingClientRect: (callback) => ({ exec: () => callback?.(selector.includes('is-foul') ? { left: 324, top: 314, width: 52, height: 52 } : { left: 88, top: 228, width: 224, height: 224 }) }) }), exec: (callback) => callback?.([{ width: 356, top: 0 }, { width: 48, top: 4 }]) }),
		...uniOverrides
	})
	const wsHandlers = new Map()
	const wsStateListeners = new Set()
	let currentWsState = contextOverrides.initialWsState || 'open'
	const context = {
		hooks: { onLoad: [], onShow: [], onHide: [] },
		user: { userId: 1, authGeneration: 1, isLoggedIn: true, userInfo: { id: 1, nickname: '我' } },
		detail: contextOverrides.detail || (async () => ({ success: true, match })),
		currentMatch: { success: true, match: { id: 7 } },
		strokes: [],
		frameActions: [],
		fouls: [],
		concedes: [],
		concedeResponse: contextOverrides.concedeResponse,
		updateMatchFormat: contextOverrides.updateMatchFormat,
		endRound: contextOverrides.endRound,
		matchUndo: contextOverrides.matchUndo,
		frameActionResponse: contextOverrides.frameActionResponse,
		cancelMatch: contextOverrides.cancelMatch,
		emitWs(type, data) {
			;(wsHandlers.get(type) || []).forEach((fn) => fn(data))
		},
		setWsState(nextState) {
			currentWsState = nextState
			wsStateListeners.forEach((fn) => fn(nextState))
		},
		ws: {
			on(type, fn) {
				if (!wsHandlers.has(type)) wsHandlers.set(type, [])
				wsHandlers.get(type).push(fn)
			},
			off(type, fn) {
				const list = wsHandlers.get(type)
				if (!list) return
				const idx = list.indexOf(fn)
				if (idx >= 0) list.splice(idx, 1)
			},
			getState: () => currentWsState,
			onStateChange(fn) {
				wsStateListeners.add(fn)
				return () => wsStateListeners.delete(fn)
			},
			connect: async () => {},
			disconnect() {},
			isConnected: () => currentWsState === 'open',
			requestSync() {},
			setTargetActive() {}
		}
	}
	const mounted = await harness.mountPage({ context, uni: recorder.uni })
	context.hooks.onLoad.forEach((callback) => callback({ match_id: '7' }))
	context.hooks.onShow.forEach((callback) => callback())
	await mounted.flushPromises()
	await mounted.flushPromises()
	return { ...mounted, context, recorder }
}

const findButton = (page, text) => page.wrapper.findAll('button').find((button) => button.text().includes(text))

test('the break is drawn as balls under the side that is scoring, with the clearance on its own row', async () => {
	const breakBalls = [
		{ value: 1, count: 15 }, { value: 7, count: 15 },
		{ value: 2, count: 1, clearance: true }, { value: 3, count: 1, clearance: true }
	]
	for (const [striker, side] of [[1, 0], [2, 1]]) {
		const page = await mountPlaying(buildMatch({
			snooker_striker: striker, snooker_phase: 'colors', snooker_ball_on: 'brown',
			snooker_reds_remaining: 0, snooker_current_break: 125, snooker_break_balls: breakBalls
		}))
		try {
			const sides = page.wrapper.findAll('.snooker-board__break')
			assert.equal(sides.length, 2)
			assert.equal(sides[1 - side].text(), '')
			assert.equal(sides[side].attributes('aria-label'), '单杆 125 分')
			assert.deepEqual(
				sides[side].findAll('.snooker-board__break-row').map((row) => row.findAll('.snooker-board__break-ball').map((ball) => ball.text())),
				[['15', '15'], ['1', '1']]
			)
		} finally {
			await page.cleanup()
		}
	}
})

test('snooker v2 board shows frame scores and reds left, and a tap on the red dial hub records exactly one red', async () => {
	const page = await mountPlaying(buildMatch({ snooker_reds_remaining: 8, snooker_striker: 2 }))
	try {
		const content = page.wrapper.text()
		const board = page.wrapper.find('[data-snooker-board]')
		assert.ok(board.exists(), 'V2 uses the player-view scoreboard')
		assert.equal(board.findAll('.snooker-board__name .member-avatar-stub').length, 2, 'avatars sit with the names above the scores')
		assert.equal(board.findAll('.is-scores .member-avatar-stub').length, 0)
		assert.match(board.text(), /局分 \d+ : \d+/)
		assert.doesNotMatch(board.text(), /单杆/)
		assert.equal(board.findAll('.snooker-board__break-ball').length, 0, 'an empty break shows nothing')
		assert.match(board.text(), /剩余红球\s*8/)
		assert.doesNotMatch(content, /记分操作|当前局比分|邀请裁判扫码|局与比赛决定|当前击球：/)
		assert.ok(page.wrapper.find('[data-match-menu]').exists(), 'secondary actions live in the ··· menu')
		assert.ok(findButton(page, '撤销上一杆'), 'undo sits inside the dial card')
		assert.ok(!page.wrapper.findAll('button.undo-btn').length, 'the footer undo is not repeated')
		assert.doesNotMatch(content, /换我打|轮到我|我方犯规|给对手记分|没进球/, 'both players see the same page, with no turn wording')
		assert.ok(findButton(page, '犯规'))
		assert.doesNotMatch(content, /上手结束|记录犯规/)
		assert.match(content, /轻点红球 \+1/)

		const hub = page.wrapper.find('[data-snooker-dial-hub]')
		assert.match(hub.text(), /红球\s*\+1/)
		await hub.trigger('touchstart')
		await hub.trigger('click')
		await page.flushPromises()

		assert.equal(page.context.strokes.length, 1)
		assert.equal(page.context.strokes[0].actor, 2)
		assert.equal(page.context.strokes[0].potted_reds, 1)
		assert.equal(page.recorder.callsOf('showActionSheet').length, 0, 'tapping red does not open the count sheet')
	} finally {
		await page.cleanup()
	}
})

test('snooker v2 board stops claiming the score is synced while the live connection is down', async () => {
	const page = await mountPlaying(buildMatch({ snooker_reds_remaining: 8 }))
	try {
		const sync = () => page.wrapper.find('.snooker-board__sync').text()
		assert.equal(sync(), '已同步')
		page.context.setWsState('closed')
		await page.flushPromises()
		assert.equal(sync(), '未连接')
		page.context.setWsState('open')
		await page.flushPromises()
		assert.equal(sync(), '已同步')
	} finally {
		await page.cleanup()
	}
})

test('a player scores the opponent directly while the board still says it is my turn', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 1 }))
	try {
		await page.wrapper.find('[data-snooker-dial-hub]').trigger('click')
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 1)
		assert.equal(page.context.strokes[0].actor, 2)
		assert.equal(page.context.strokes[0].potted_reds, 1)
	} finally {
		await page.cleanup()
	}
})

test('after a red the next red needs no colour first', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 2, snooker_phase: 'color_after_red', snooker_ball_on: 'color_choice' }))
	try {
		const hub = page.wrapper.find('[data-snooker-dial-hub]')
		assert.match(hub.text(), /红球\s*\+1/)
		await hub.trigger('touchstart')
		await hub.trigger('click')
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 1)
		assert.equal(page.context.strokes[0].ball_on_value, 1)
		assert.equal(page.context.strokes[0].potted_reds, 1)
	} finally {
		await page.cleanup()
	}
})

// 蓝色彩边在中心左下方。
const ON_BLUE = { clientX: 164, clientY: 403 }
const AFTER_RED = { snooker_phase: 'color_after_red', snooker_ball_on: 'color_choice' }
const holdRed = async (page) => {
	const hub = page.wrapper.find('[data-snooker-dial-hub]')
	await hub.trigger('touchstart')
	await hub.trigger('longpress')
	return hub
}

test('holding the red opens the colours; sliding to one and letting go scores it and returns to the red', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 2, ...AFTER_RED }))
	try {
		assert.match(page.wrapper.text(), /轻点红球 \+1，按住滑选彩球/)
		const blue = page.wrapper.find('button[aria-label="蓝球入袋，对手加 5 分"]')
		assert.ok(!blue.classes().includes('is-open'), 'colours stay closed until the red is held')
		const hub = await holdRed(page)
		assert.ok(blue.classes().includes('is-open'))
		assert.match(hub.text(), /取消/)
		assert.match(page.wrapper.text(), /滑到彩边上松手记分/)
		await hub.trigger('touchmove', { touches: [ON_BLUE] })
		assert.match(hub.text(), /蓝球\s*\+5/, 'the centre names the ball under the finger')
		assert.ok(blue.classes().includes('is-active'))
		assert.equal(page.context.strokes.length, 0, 'nothing is scored before letting go')
		await hub.trigger('touchend')
		await hub.trigger('click')
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 1)
		assert.equal(page.context.strokes[0].actor, 2)
		assert.equal(page.context.strokes[0].ball_on_value, 5)
		assert.equal(page.context.strokes[0].ball_on_potted, true)
		assert.equal(page.context.strokes[0].potted_reds, 0)
		assert.match(hub.text(), /红球\s*\+1/, 'the red button comes back')
		assert.ok(!blue.classes().includes('is-open'))
	} finally {
		await page.cleanup()
	}
})

// 红球圆心在 (200, 340)。
const ON_RED = { clientX: 200, clientY: 340 }

test('dragging the red opens the colours at once, without waiting for the long-press', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 2, ...AFTER_RED }))
	const taken = () => page.recorder.callsOf('vibrateShort').map((item) => item.options?.type)
	try {
		const hub = page.wrapper.find('[data-snooker-dial-hub]')
		const blue = page.wrapper.find('button[aria-label="蓝球入袋，对手加 5 分"]')
		await hub.trigger('touchstart', { touches: [ON_RED] })
		await hub.trigger('touchmove', { touches: [{ clientX: 192, clientY: 346 }] })
		assert.ok(!blue.classes().includes('is-open'), 'a shaky tap is not a drag')
		await hub.trigger('touchmove', { touches: [{ clientX: 190, clientY: 352 }] })
		assert.ok(blue.classes().includes('is-open'))
		await hub.trigger('touchmove', { touches: [ON_BLUE] })
		assert.deepEqual(taken(), ['medium', 'light'])
		// 部分平台在拖动后仍补发 longpress 和 click。
		await hub.trigger('longpress')
		assert.equal(page.context.strokes.length, 0, 'a late long-press neither scores nor closes the colours')
		await hub.trigger('touchend', { changedTouches: [ON_BLUE] })
		await hub.trigger('click')
		await page.flushPromises()
		assert.deepEqual(page.context.strokes.map((item) => item.ball_on_value), [5])

		// 拖过头：方向不变就仍是这颗球。
		await hub.trigger('touchstart', { touches: [ON_RED] })
		await hub.trigger('touchmove', { touches: [ON_BLUE] })
		await hub.trigger('touchmove', { touches: [{ clientX: 60, clientY: 585 }] })
		await hub.trigger('touchend', { changedTouches: [{ clientX: 60, clientY: 585 }] })
		await page.flushPromises()
		assert.deepEqual(page.context.strokes.splice(1).map((item) => item.ball_on_value), [5])

		// 快速一划：没有中间的移动事件，按松手位置记分。
		await hub.trigger('touchstart', { touches: [ON_RED] })
		await hub.trigger('touchend', { changedTouches: [ON_BLUE] })
		await page.flushPromises()
		assert.deepEqual(page.context.strokes.map((item) => item.ball_on_value), [5, 5])
	} finally {
		await page.cleanup()
	}
})

test('dragging the red picks no colour before a red is recorded, nor after the frame moved on', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 2 }))
	try {
		const hub = page.wrapper.find('[data-snooker-dial-hub]')
		const blue = () => page.wrapper.find('button[aria-label="蓝球入袋，对手加 5 分"]')
		await hub.trigger('touchstart', { touches: [ON_RED] })
		await hub.trigger('touchmove', { touches: [ON_BLUE] })
		assert.ok(!blue().classes().includes('is-open'))

		// 点完红球马上按住：记分结果在按住期间才回来，继续拖动即可展开。
		page.context.emitWs('sync', buildMatch({ match_id: 7, server_revision: 6, snooker_striker: 2, ...AFTER_RED }))
		await page.flushPromises()
		await hub.trigger('touchmove', { touches: [ON_BLUE] })
		assert.ok(blue().classes().includes('is-active'))

		// 局面再次推进后彩边收起，同一次按住不再展开。
		page.context.emitWs('sync', buildMatch({ match_id: 7, server_revision: 7, snooker_striker: 2, ...AFTER_RED, snooker_reds_remaining: 4 }))
		await page.flushPromises()
		await hub.trigger('touchmove', { touches: [ON_BLUE] })
		assert.ok(!blue().classes().includes('is-open'))
		await hub.trigger('touchend', { changedTouches: [ON_BLUE] })
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 0)
	} finally {
		await page.cleanup()
	}
})

test('the dial vibrates on a red, on opening the colours, on each colour reached and on scoring it', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 2, ...AFTER_RED }))
	const taken = () => page.recorder.callsOf('vibrateShort').map((item) => item.options?.type)
	try {
		const hub = await holdRed(page)
		assert.deepEqual(taken(), ['medium'])
		await hub.trigger('touchmove', { touches: [ON_BLUE] })
		await hub.trigger('touchmove', { touches: [{ ...ON_BLUE, clientX: ON_BLUE.clientX + 2 }] })
		assert.deepEqual(taken(), ['medium', 'light'], 'staying on one colour does not buzz again')
		await hub.trigger('touchmove', { touches: [{ clientX: 200, clientY: 340 }] })
		await hub.trigger('touchmove', { touches: [ON_BLUE] })
		assert.equal(taken().length, 3)
		await hub.trigger('touchend')
		await hub.trigger('click')
		await page.flushPromises()
		assert.equal(taken().length, 4)
		await hub.trigger('touchstart')
		await hub.trigger('touchend')
		await hub.trigger('click')
		await page.flushPromises()
		assert.deepEqual([page.context.strokes.length, taken().length], [2, 5], 'a tapped red buzzes once')
	} finally {
		await page.cleanup()
	}
})

test('while reds remain, a colour needs a recorded red first', async () => {
	// 还没记红球；以及对手刚轮到上手，红球是上一方记的。
	for (const extra of [{ snooker_striker: 2 }, { snooker_striker: 1, ...AFTER_RED }]) {
		const page = await mountPlaying(buildMatch(extra))
		try {
			assert.doesNotMatch(page.wrapper.text(), /滑选彩球/)
			const hub = await holdRed(page)
			await hub.trigger('touchmove', { touches: [ON_BLUE] })
			await hub.trigger('touchend')
			await hub.trigger('click')
			await page.flushPromises()
			assert.equal(page.context.strokes.length, 0, 'the hold scores neither a red nor a colour')
			assert.match(hub.text(), /红球\s*\+1/)
			assert.ok(page.recorder.callsOf('showToast').some((item) => item.options?.title === '先记一颗红球，再选彩球'))
			await hub.trigger('touchstart')
			await hub.trigger('touchend')
			await hub.trigger('click')
			await page.flushPromises()
			assert.deepEqual([page.context.strokes.length, page.context.strokes[0].potted_reds], [1, 1], 'a tap still records the red')
		} finally {
			await page.cleanup()
		}
	}
})

test('letting go of a held red anywhere but on a colour scores nothing and returns to the red', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 2, ...AFTER_RED }))
	try {
		const releases = [
			async () => {},
			async (hub) => {
				await hub.trigger('touchmove', { touches: [ON_BLUE] })
				await hub.trigger('touchmove', { touches: [{ clientX: 200, clientY: 340 }] })
			}
		]
		for (const slide of releases) {
			const hub = await holdRed(page)
			await slide(hub)
			await hub.trigger('touchend')
			await hub.trigger('click')
			await page.flushPromises()
			assert.match(hub.text(), /红球\s*\+1/)
		}
		const hub = await holdRed(page)
		await hub.trigger('touchmove', { touches: [ON_BLUE] })
		await hub.trigger('touchcancel')
		assert.match(hub.text(), /红球\s*\+1/, 'an interrupted touch is not a pick')
		assert.equal(page.context.strokes.length, 0)
	} finally {
		await page.cleanup()
	}
})

test('a pushed frame change while holding drops the pick', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 2, ...AFTER_RED }))
	try {
		const hub = await holdRed(page)
		await hub.trigger('touchmove', { touches: [ON_BLUE] })
		page.context.emitWs('sync', buildMatch({ match_id: 7, server_revision: 6, snooker_striker: 1 }))
		await page.flushPromises()
		await hub.trigger('touchend')
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 0)
	} finally {
		await page.cleanup()
	}
})

test('after the last red the hub records a missed colour in one tap, without asking which ball', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 2, snooker_phase: 'color_after_red', snooker_ball_on: 'color_choice', snooker_reds_remaining: 0 }))
	try {
		const hub = page.wrapper.find('[data-snooker-dial-hub]')
		assert.match(hub.text(), /没进/)
		await hub.trigger('click')
		await page.flushPromises()
		assert.equal(page.context.strokes[0].outcome, 'no_score')
		assert.equal(page.context.strokes[0].actor, 2)
		assert.equal(page.recorder.callsOf('showActionSheet').length, 0)
		assert.deepEqual(page.recorder.callsOf('vibrateShort').map((item) => item.options.type), ['light'])
	} finally {
		await page.cleanup()
	}
})

test('my phone waits for the colour after my last red and shows yellow only once it is settled', async () => {
	const lastColour = { snooker_striker: 1, snooker_phase: 'color_after_red', snooker_ball_on: 'color_choice', snooker_reds_remaining: 0 }
	// 对手记了彩球（仍轮我方）或记了没进（换对手），都会进入清彩。
	for (const striker of [1, 2]) {
		const page = await mountPlaying(buildMatch(lastColour))
		try {
			const hub = page.wrapper.find('[data-snooker-dial-hub]')
			assert.equal(hub.text(), '等待中')
			assert.equal(hub.attributes('disabled'), '')
			assert.equal(page.wrapper.find('.snooker-dial__tip').text(), '等对手记完彩球')
			await hub.trigger('touchstart')
			await hub.trigger('longpress')
			await hub.trigger('touchend')
			await hub.trigger('click')
			await page.flushPromises()
			assert.equal(page.context.strokes.length, 0)

			page.context.emitWs('sync', buildMatch({ match_id: 7, server_revision: 6, snooker_striker: striker, snooker_phase: 'colors', snooker_ball_on: 'yellow', snooker_reds_remaining: 0 }))
			await page.flushPromises()
			assert.match(hub.text(), /黄球\s*\+2/)
			await hub.trigger('touchstart')
			await hub.trigger('click')
			await page.flushPromises()
			assert.deepEqual(page.context.strokes.map((item) => [item.actor, item.ball_on_value]), [[2, 2]])
		} finally {
			await page.cleanup()
		}
	}
})

test('closed colour dots do not score while a red is on', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 2 }))
	try {
		const blue = page.wrapper.find('button[aria-label="蓝球入袋，对手加 5 分"]')
		assert.ok(!blue.classes().includes('is-open'))
		await blue.trigger('click')
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 0)
	} finally {
		await page.cleanup()
	}
})

test('in the clearance the player only taps the ball that went in', async () => {
	const page = await mountPlaying(buildMatch({ snooker_phase: 'colors', snooker_ball_on: 'green', snooker_reds_remaining: 0, snooker_striker: 2 }))
	try {
		const hub = page.wrapper.find('[data-snooker-dial-hub]')
		assert.match(hub.text(), /绿球\s*\+3/)
		await hub.trigger('click')
		await page.flushPromises()
		assert.equal(page.context.strokes.at(-1).ball_on_value, 3)
		assert.equal(page.context.strokes.at(-1).ball_on_potted, true)

		await holdRed(page)
		await page.flushPromises()
		assert.deepEqual([page.context.strokes.length, page.recorder.callsOf('vibrateShort').length], [2, 2], 'a held ball scores and buzzes like a tap')

		assert.doesNotMatch(page.wrapper.text(), /上手结束|换我打/)
		assert.doesNotMatch(page.wrapper.text(), /记录自由球/, 'no free ball button until one is declared')
	} finally {
		await page.cleanup()
	}
})

test('a turn change while holding the foul button drops the pick, and my own free ball is never offered to me', async () => {
	const page = await mountPlaying(buildMatch({ snooker_free_ball_available: true }))
	try {
		assert.doesNotMatch(page.wrapper.text(), /上手结束|记录自由球/)
		const foul = await holdFoul(page)
		await foul.trigger('touchmove', { touches: [FOUL_POINTS[5]] })
		page.context.emitWs('sync', buildMatch({ match_id: 7, server_revision: 6, snooker_striker: 2 }))
		await page.flushPromises()
		await foul.trigger('touchend')
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 0)
	} finally {
		await page.cleanup()
	}
})

test('referees can record misses, pots and fouls for the current striker on either side', async () => {
	for (const striker of [1, 2]) {
		const page = await mountPlaying(buildMatch({ viewer_role: 'referee', referee_bound: true, can_score: true, snooker_striker: striker }))
		try {
			assert.ok(findButton(page, '记录犯规'))
			assert.ok(page.wrapper.find('[data-snooker-dial-hub]').exists())
			await findButton(page, '上手结束').trigger('click')
			await page.flushPromises()
			assert.equal(page.context.strokes[0].outcome, 'no_score')
			assert.equal(page.context.strokes[0].actor, striker)
			assert.deepEqual(page.recorder.callsOf('vibrateShort').map((item) => item.options.type), ['light'])
		} finally {
			await page.cleanup()
		}
	}
})

// 犯规扇面在按钮左侧，从上到下是 4、5、6、7。
const FOUL_POINTS = { 4: { clientX: 325, clientY: 280 }, 5: { clientX: 290, clientY: 315 }, 6: { clientX: 290, clientY: 365 }, 7: { clientX: 325, clientY: 400 } }
const holdFoul = async (page) => {
	const foul = page.wrapper.find('[data-snooker-foul]')
	await foul.trigger('touchstart')
	await foul.trigger('longpress')
	return foul
}

test('a player holds the foul button and slides to 4-7 to give the opponent the penalty, with no sheet', async () => {
	// 自己犯规：记分牌上写着对方在击球时也能记。
	for (const extra of [{}, { snooker_striker: 2, ...AFTER_RED }]) {
		const page = await mountPlaying(buildMatch(extra))
		const taken = () => page.recorder.callsOf('vibrateShort').map((item) => item.options?.type)
		try {
			const foul = await holdFoul(page)
			assert.ok(page.wrapper.find('.snooker-dial__foul-segment').classes().includes('is-open'))
			assert.match(page.wrapper.text(), /滑到罚分上松手记录/)
			assert.equal(page.wrapper.find('[data-snooker-v2-foul-editor]').exists(), false)
			for (const value of [4, 5, 6, 7]) {
				await foul.trigger('touchmove', { touches: [FOUL_POINTS[value]] })
				assert.match(page.wrapper.find('.snooker-dial__tip').text(), new RegExp(`犯规 ${value} 分`))
			}
			await foul.trigger('touchmove', { touches: [FOUL_POINTS[5]] })
			assert.equal(page.context.strokes.length, 0, 'nothing is recorded before letting go')
			await foul.trigger('touchend')
			await foul.trigger('click')
			await page.flushPromises()
			assert.deepEqual(taken(), ['medium', 'light', 'light', 'light', 'light', 'light', 'light'])
			assert.equal(page.context.strokes.length, 1)
			const { outcome, actor, penalty, ball_on_value: ballOn, foul_resolution: resolution, reds_removed: reds } = page.context.strokes[0]
			assert.deepEqual({ outcome, actor, penalty, ballOn, resolution, reds }, { outcome: 'foul', actor: 1, penalty: 5, ballOn: 1, resolution: 'incoming_plays', reds: 0 })
			assert.ok(!page.wrapper.find('.snooker-dial__foul-segment').classes().includes('is-open'))
		} finally {
			await page.cleanup()
		}
	}
})

// 犯规按钮圆心在 (350, 340)。
const ON_FOUL = { clientX: 350, clientY: 340 }

test('dragging the foul button opens the penalties at once, without waiting for the long-press', async () => {
	const page = await mountPlaying(buildMatch())
	const taken = () => page.recorder.callsOf('vibrateShort').map((item) => item.options?.type)
	const isOpen = () => page.wrapper.find('.snooker-dial__foul-segment').classes().includes('is-open')
	const penalties = () => page.context.strokes.map((item) => [item.outcome, item.penalty])
	try {
		const foul = page.wrapper.find('[data-snooker-foul]')
		await foul.trigger('touchstart', { touches: [ON_FOUL] })
		await foul.trigger('touchmove', { touches: [{ clientX: 342, clientY: 346 }] })
		assert.ok(!isOpen(), 'a shaky tap is not a drag')
		await foul.trigger('touchmove', { touches: [{ clientX: 338, clientY: 344 }] })
		assert.ok(isOpen())
		await foul.trigger('touchmove', { touches: [FOUL_POINTS[6]] })
		assert.deepEqual(taken(), ['medium', 'light'])
		await foul.trigger('longpress')
		assert.deepEqual(taken(), ['medium', 'light'], 'a late long-press changes nothing')
		await foul.trigger('touchend', { changedTouches: [FOUL_POINTS[6]] })
		await foul.trigger('click')
		await page.flushPromises()
		assert.deepEqual(penalties(), [['foul', 6]])
		assert.equal(page.recorder.callsOf('showToast').some((item) => /滑选罚分/.test(item.options?.title)), false)

		// 快速一划：没有中间的移动事件，按松手位置记录。
		await foul.trigger('touchstart', { touches: [ON_FOUL] })
		await foul.trigger('touchend', { changedTouches: [FOUL_POINTS[4]] })
		await page.flushPromises()
		assert.deepEqual(penalties(), [['foul', 6], ['foul', 4]])

		// 拖过头：方向不变就仍是这档罚分。
		await foul.trigger('touchstart', { touches: [ON_FOUL] })
		await foul.trigger('touchend', { changedTouches: [{ clientX: 50, clientY: 465 }] })
		await page.flushPromises()
		assert.deepEqual(page.context.strokes.splice(2).map((item) => item.penalty), [6])

		// 拖出去又回到按钮上松手：不记录。
		await foul.trigger('touchstart', { touches: [ON_FOUL] })
		await foul.trigger('touchmove', { touches: [FOUL_POINTS[5]] })
		await foul.trigger('touchend', { changedTouches: [ON_FOUL] })
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 2)
	} finally {
		await page.cleanup()
	}
})

test('once the frame moves on, the same press does not reopen the penalties', async () => {
	const page = await mountPlaying(buildMatch())
	try {
		const foul = page.wrapper.find('[data-snooker-foul]')
		await foul.trigger('touchstart', { touches: [ON_FOUL] })
		await foul.trigger('touchmove', { touches: [FOUL_POINTS[6]] })
		page.context.emitWs('sync', buildMatch({ match_id: 7, server_revision: 6, ...AFTER_RED, snooker_reds_remaining: 4 }))
		await page.flushPromises()
		await foul.trigger('touchmove', { touches: [FOUL_POINTS[6]] })
		assert.ok(!page.wrapper.find('.snooker-dial__foul-segment').classes().includes('is-open'))
		await foul.trigger('touchend', { changedTouches: [FOUL_POINTS[6]] })
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 0)
	} finally {
		await page.cleanup()
	}
})

test('my own foul on the colour after the last red can still be recorded while my phone waits', async () => {
	const page = await mountPlaying(buildMatch({ snooker_striker: 1, ...AFTER_RED, snooker_reds_remaining: 0 }))
	try {
		const foul = await holdFoul(page)
		await foul.trigger('touchmove', { touches: [FOUL_POINTS[4]] })
		await foul.trigger('touchend')
		await page.flushPromises()
		assert.deepEqual(page.context.strokes.map((item) => [item.outcome, item.actor, item.penalty]), [['foul', 1, 4]])
	} finally {
		await page.cleanup()
	}
})

test('letting go of the foul button off the penalties, or only tapping it, records nothing', async () => {
	const page = await mountPlaying(buildMatch())
	try {
		for (const point of [null, { clientX: 350, clientY: 340 }, { clientX: 420, clientY: 340 }]) {
			const foul = await holdFoul(page)
			if (point) {
				await foul.trigger('touchmove', { touches: [FOUL_POINTS[6]] })
				await foul.trigger('touchmove', { touches: [point] })
			}
			await foul.trigger('touchend')
			await foul.trigger('click')
		}
		const foul = await holdFoul(page)
		await foul.trigger('touchmove', { touches: [FOUL_POINTS[6]] })
		await foul.trigger('touchcancel')
		await foul.trigger('touchstart')
		await foul.trigger('touchend')
		await foul.trigger('click')
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 0)
		assert.ok(page.recorder.callsOf('showToast').some((item) => item.options?.title === '按住犯规，滑选罚分'))
	} finally {
		await page.cleanup()
	}
})

test('penalties below the ball on cannot be picked', async () => {
	const page = await mountPlaying(buildMatch({ snooker_phase: 'colors', snooker_ball_on: 'pink', snooker_reds_remaining: 0 }))
	try {
		const foul = await holdFoul(page)
		assert.deepEqual(page.wrapper.findAll('.snooker-dial__foul-segment').map((item) => item.classes().includes('is-disabled')), [true, true, false, false])
		await foul.trigger('touchmove', { touches: [FOUL_POINTS[5]] })
		await foul.trigger('touchend')
		await foul.trigger('click')
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 0)
	} finally {
		await page.cleanup()
	}
})

test('referees keep the full foul sheet', async () => {
	const page = await mountPlaying(buildMatch({ viewer_role: 'referee', referee_bound: true, can_score: true, snooker_phase: 'colors', snooker_ball_on: 'blue', snooker_reds_remaining: 0 }))
	try {
		assert.equal(page.wrapper.find('[data-snooker-foul]').exists(), false)
		await findButton(page, '记录犯规').trigger('click')
		await page.flushPromises()
		const sheet = page.wrapper.find('[data-snooker-v2-foul-editor]')
		assert.match(sheet.text(), /选手1犯规[\s\S]*罚分加给选手2[\s\S]*由选手1从现状继续/)
		assert.doesNotMatch(sheet.text(), /犯规时离台红球/, 'no reds left, so no reds-removed counter')
		assert.equal(sheet.findAll('button').find((button) => button.text() === '4 分').attributes('disabled'), '')
		await sheet.findAll('button').find((button) => button.text().includes('确认')).trigger('click')
		await page.flushPromises()
		assert.deepEqual([page.context.strokes[0].actor, page.context.strokes[0].penalty], [1, 5])
		assert.deepEqual(page.recorder.callsOf('vibrateShort').map((item) => item.options.type), ['light'])
	} finally {
		await page.cleanup()
	}
})

test('the board shows points left on the table and says when a lead can no longer be caught', async () => {
	const clearance = { snooker_phase: 'colors', snooker_ball_on: 'pink', snooker_reds_remaining: 0 }
	const cases = [
		// [我方, 对手, 已超分, 可认输]；粉、黑还剩 13 分。
		[20, 33, false, false],
		[20, 34, true, true],
		[34, 20, true, false]
	]
	for (const [mine, theirs, over, concede] of cases) {
		const page = await mountPlaying(buildMatch({ ...clearance, current_frame_my_score: mine, current_frame_opponent_score: theirs }))
		try {
			const board = page.wrapper.find('[data-snooker-board]').text()
			assert.match(board, /剩余分数\s*13/)
			assert.equal(board.includes('已超分'), over, `${mine}:${theirs}`)
			assert.equal(page.wrapper.find('.finish-slider.is-concede').exists(), concede, `${mine}:${theirs}`)
		} finally {
			await page.cleanup()
		}
	}
	const referee = await mountPlaying(buildMatch({ ...clearance, viewer_role: 'referee', referee_bound: true, can_score: true, current_frame_my_score: 0, current_frame_opponent_score: 40 }))
	try {
		assert.match(referee.wrapper.find('[data-snooker-board]').text(), /已超分/)
		assert.equal(referee.wrapper.find('.finish-slider.is-concede').exists(), false, 'only a player can concede')
	} finally {
		await referee.cleanup()
	}
})

const OVER_SCORED = { can_finish: false, snooker_phase: 'colors', snooker_ball_on: 'pink', snooker_reds_remaining: 0, current_frame_my_score: 0, current_frame_opponent_score: 40, my_score: 0, opponent_score: 0, snooker_format: 'free' }
const NEXT_FRAME = {
	match_id: 7, status: 1, server_revision: 7, viewer_role: 'player1', can_score: true, can_undo: false, can_finish: true,
	my_score: 0, opponent_score: 1, current_frame_started: true, current_frame_my_score: 0, current_frame_opponent_score: 0,
	current_round: 2, total_rounds: 1, snooker_rules_version: 2, snooker_format: 'free', snooker_phase: 'reds', snooker_ball_on: 'red',
	snooker_striker: 2, snooker_visit_no: 1, snooker_reds_remaining: 15
}
const BEFORE_CONCESSION = { ...NEXT_FRAME, ...OVER_SCORED, server_revision: 8, current_round: 1, total_rounds: 0, can_undo: true, can_finish: false, snooker_striker: 1 }

// 滑块轨道可拖动 300px。
const slideFinishThumb = async (page, distance) => {
	const thumb = page.wrapper.find('.finish-slider-thumb')
	await thumb.trigger('touchstart', { touches: [{ clientX: 20 }] })
	await thumb.trigger('touchmove', { touches: [{ clientX: 20 + distance / 2 }] })
	await thumb.trigger('touchmove', { touches: [{ clientX: 20 + distance }] })
	await thumb.trigger('touchend')
	await page.flushPromises()
}

test('sliding to the end concedes the frame, buzzes on grab and at the end, and goes straight to the next one with an undo', async () => {
	const undone = []
	const page = await mountPlaying(buildMatch(OVER_SCORED), {}, {
		frameActionResponse: () => ({ success: true, accepted: true, server_revision: 7, snapshot: NEXT_FRAME }),
		matchUndo: async (payload) => {
			undone.push(payload)
			return { success: true, accepted: true, server_revision: 8, snapshot: BEFORE_CONCESSION }
		}
	})
	const buzzes = () => page.recorder.callsOf('vibrateShort').map((item) => item.options?.type)
	try {
		const slider = page.wrapper.find('.finish-slider.is-concede')
		assert.match(slider.text(), /右滑认输本局/)
		assert.equal(findButton(page, '认输'), undefined)
		assert.deepEqual(page.wrapper.findAll('button').filter((button) => button.text().includes('撤销')).map((button) => button.text()), ['撤销'], 'undo moves next to the slider')

		await slideFinishThumb(page, 200)
		assert.equal(page.context.frameActions.length, 0, 'letting go halfway does nothing')
		assert.deepEqual(buzzes(), ['light'], 'grabbing the thumb buzzes; letting go halfway adds nothing')

		await slideFinishThumb(page, 300)
		assert.deepEqual(buzzes(), ['light', 'light', 'medium'])
		assert.equal(page.recorder.callsOf('showModal').length, 0)
		const [action] = page.context.frameActions
		assert.deepEqual([action.actor, action.action, action.start_next_frame], [1, 'concede_frame', true])
		assert.equal(page.wrapper.find('.finish-slider').exists(), false)
		assert.match(page.wrapper.find('[data-concede-undo]').text(), /已认输，第 2 局开始/)
		assert.equal(findButton(page, '撤销上一杆'), undefined)
		assert.equal(findButton(page, '结束整场对局'), undefined, 'one control at a time while the undo is counting down')

		await page.wrapper.find('.concede-undo__btn').trigger('click')
		await page.flushPromises()
		assert.equal(undone[0].base_revision, 7)
		assert.equal(page.wrapper.find('[data-concede-undo]').exists(), false)
		assert.ok(page.wrapper.find('.finish-slider.is-concede').exists(), 'back to where the frame was')
	} finally {
		await page.cleanup()
	}
})

test('the concession undo goes away when its time is up or the opponent plays on', async (t) => {
	for (const ending of ['timeout', 'opponent']) {
		const page = await mountPlaying(buildMatch(OVER_SCORED), {}, {
			frameActionResponse: () => ({ success: true, accepted: true, server_revision: 7, snapshot: NEXT_FRAME })
		})
		try {
			t.mock.timers.enable({ apis: ['setTimeout'] })
			await slideFinishThumb(page, 300)
			t.mock.timers.tick(4900)
			await page.flushPromises()
			assert.ok(page.wrapper.find('[data-concede-undo]').exists())
			if (ending === 'timeout') t.mock.timers.tick(100)
			else {
				page.context.emitWs('score_update', {
					...NEXT_FRAME, server_revision: 8, player1_score: 0, player2_score: 1, current_frame_player1_score: 1, current_frame_player2_score: 0,
					can_undo: true, can_finish: false
				})
			}
			await page.flushPromises()
			assert.equal(page.wrapper.find('[data-concede-undo]').exists(), false, ending)
			assert.equal(!!findButton(page, '撤销上一杆'), ending === 'opponent')
			assert.equal(!!findButton(page, '结束整场对局'), ending === 'timeout', 'an unplayed frame does not lock the match open')
		} finally {
			t.mock.timers.reset()
			await page.cleanup()
		}
	}
})

// 微信读屏（旁白 / TalkBack）开启时，滑动操作都有可点按的入口。
const mountWithScreenReader = async (match, { pick = -1, confirm = true, open = true, onAsk } = {}) => {
	const asked = []
	const sheet = (options) => { asked.push(options.itemList); onAsk?.(page); pick < 0 ? options.fail?.({}) : options.success({ tapIndex: pick }) }
	const modal = (options) => { asked.push(options); onAsk?.(page); options.success({ confirm }) }
	const page = await mountPlaying(match, {
		checkIsOpenAccessibility: ({ success }) => success({ open }),
		showActionSheet: sheet,
		showModal: modal
	}, { frameActionResponse: () => ({ success: true, accepted: true, server_revision: 7, snapshot: NEXT_FRAME }) })
	return Object.assign(page, { asked })
}
const moveFrameOn = (page) => page.context.emitWs('sync', buildMatch({ match_id: 7, server_revision: 6, ...AFTER_RED, snooker_reds_remaining: 4 }))

test('with a screen reader on, a colour is picked from a menu', async () => {
	const page = await mountWithScreenReader(buildMatch({ snooker_striker: 2, ...AFTER_RED }), { pick: 3 })
	try {
		await findButton(page, '选彩球').trigger('click')
		await page.flushPromises()
		assert.deepEqual(page.asked, [['黄球 2 分', '绿球 3 分', '咖啡球 4 分', '蓝球 5 分', '粉球 6 分', '黑球 7 分']])
		assert.deepEqual(page.context.strokes.map((item) => [item.outcome, item.ball_on_value]), [['pot', 5]])
	} finally {
		await page.cleanup()
	}
	const beforeRed = await mountWithScreenReader(buildMatch({ snooker_striker: 2 }))
	try {
		assert.equal(findButton(beforeRed, '选彩球'), undefined, 'a colour still needs a recorded red first')
	} finally {
		await beforeRed.cleanup()
	}
})

test('with a screen reader on, tapping the foul button offers only the allowed penalties', async () => {
	const page = await mountWithScreenReader(buildMatch({ snooker_phase: 'colors', snooker_ball_on: 'pink', snooker_reds_remaining: 0 }), { pick: 1 })
	try {
		const foul = page.wrapper.find('[data-snooker-foul]')
		assert.equal(foul.attributes('aria-label'), '犯规，选择罚分')
		await foul.trigger('touchstart', { touches: [ON_FOUL] })
		await foul.trigger('touchend', { changedTouches: [ON_FOUL] })
		await foul.trigger('click')
		await page.flushPromises()
		assert.deepEqual(page.asked, [['犯规 6 分', '犯规 7 分']])
		assert.deepEqual(page.context.strokes.map((item) => [item.outcome, item.actor, item.penalty]), [['foul', 1, 7]])
	} finally {
		await page.cleanup()
	}
})

test('with a screen reader on, tapping the slider says what happens and asks first', async () => {
	for (const confirm of [false, true]) {
		const page = await mountWithScreenReader(buildMatch(OVER_SCORED), { confirm })
		try {
			const thumb = page.wrapper.find('.finish-slider-thumb')
			assert.equal(thumb.attributes('aria-label'), '认输本局')
			assert.equal(thumb.attributes('aria-role'), 'button', 'WeChat only reads aria-role')
			await thumb.trigger('click')
			await page.flushPromises()
			assert.deepEqual([page.asked[0].title, page.asked[0].content], ['认输本局', '本局判给对手，直接开始下一局。'])
			assert.deepEqual(page.context.frameActions.map((item) => item.action), confirm ? ['concede_frame'] : [])
		} finally {
			await page.cleanup()
		}
	}
})

test('a menu answered after the frame moved on, or cancelled, records nothing', async () => {
	for (const options of [{ pick: 1, onAsk: moveFrameOn }, { pick: -1 }]) {
		const page = await mountWithScreenReader(buildMatch({ snooker_striker: 2, ...AFTER_RED }), options)
		try {
			await page.wrapper.find('[data-snooker-foul]').trigger('click')
			await page.flushPromises()
			assert.equal(page.asked.length, 1)
			assert.equal(page.context.strokes.length, 0)
			assert.equal(page.recorder.callsOf('showToast').some((item) => item.options?.title === '局面已更新，请重试'), !!options.onAsk)
		} finally {
			await page.cleanup()
		}
	}
	const page = await mountWithScreenReader(buildMatch(OVER_SCORED), { onAsk: moveFrameOn })
	try {
		await page.wrapper.find('.finish-slider-thumb').trigger('click')
		await page.flushPromises()
		assert.equal(page.context.frameActions.length, 0)
	} finally {
		await page.cleanup()
	}
})

test('without a screen reader, nothing extra shows and tapping keeps its usual meaning', async () => {
	const page = await mountWithScreenReader(buildMatch({ snooker_striker: 2, ...AFTER_RED }), { open: false })
	try {
		assert.equal(findButton(page, '选彩球'), undefined)
		await page.wrapper.find('[data-snooker-foul]').trigger('click')
		assert.ok(page.recorder.callsOf('showToast').some((item) => item.options?.title === '按住犯规，滑选罚分'))
	} finally {
		await page.cleanup()
	}
	const over = await mountWithScreenReader(buildMatch(OVER_SCORED), { open: false })
	try {
		await over.wrapper.find('.finish-slider-thumb').trigger('click')
		assert.deepEqual([over.asked.length, over.context.frameActions.length], [0, 0])
		assert.match(over.wrapper.find('.finish-slider').text(), /右滑认输本局/)
	} finally {
		await over.cleanup()
	}
})

test('a failed concession undo can be tried again', async () => {
	const page = await mountPlaying(buildMatch(OVER_SCORED), {}, {
		frameActionResponse: () => ({ success: true, accepted: true, server_revision: 7, snapshot: NEXT_FRAME }),
		matchUndo: async () => { throw new Error('offline') }
	})
	try {
		await slideFinishThumb(page, 300)
		await page.wrapper.find('.concede-undo__btn').trigger('click')
		await page.flushPromises()
		const button = page.wrapper.find('.concede-undo__btn')
		assert.ok(button.exists())
		assert.equal(button.attributes('disabled'), undefined)
	} finally {
		await page.cleanup()
	}
})

test('on the deciding frame the slider says the match will end', async () => {
	const page = await mountPlaying(buildMatch({ ...OVER_SCORED, snooker_format: 'race_to', snooker_target_wins: 2, opponent_score: 1 }))
	try {
		assert.match(page.wrapper.find('.finish-slider.is-concede').text(), /认输，结束比赛/)
	} finally {
		await page.cleanup()
	}
})

test('the opponent is told about the concession and lands in the new frame', async () => {
	const page = await mountPlaying(buildMatch({ my_score: 0, opponent_score: 0, snooker_format: 'free' }))
	try {
		page.context.emitWs('round_end', { ...NEXT_FRAME, player1_score: 1, player2_score: 0, winner: 1, round_number: 1, current_frame_player1_score: 0, current_frame_player2_score: 0 })
		await page.flushPromises()
		assert.ok(page.recorder.callsOf('showToast').some((item) => item.options?.title === '对手认输，第2局开始'))
		assert.equal(page.recorder.callsOf('showLoading').length, 0)
		assert.ok(page.wrapper.find('[data-snooker-dial-hub]').exists())
		assert.equal(page.wrapper.find('[data-concede-undo]').exists(), false)
	} finally {
		await page.cleanup()
	}
})

test('a declared free ball shows the free-ball entry for the opponent', async () => {
	const page = await mountPlaying(buildMatch({ snooker_free_ball_available: true, snooker_striker: 2 }))
	try {
		assert.ok(findButton(page, '记录自由球'))
	} finally {
		await page.cleanup()
	}
})

test('a free ball with red on asks one result question and reports the true red as a red count', async () => {
	const picks = [0, 2]
	const sheets = []
	const page = await mountPlaying(buildMatch({ snooker_free_ball_available: true, snooker_striker: 2 }), {
		showActionSheet: ({ itemList, success }) => {
			sheets.push(itemList)
			success({ tapIndex: picks.shift() })
		}
	})
	try {
		await findButton(page, '记录自由球').trigger('click')
		await page.flushPromises()

		assert.equal(sheets.length, 2, 'nominate the free ball, then pick one result')
		assert.deepEqual(sheets[1], ['仅自由球入袋', '仅真实目标球入袋', '自由球与真实目标球同时入袋', '均未入袋'])
		assert.equal(page.context.strokes.length, 1)
		assert.equal(page.context.strokes[0].potted_reds, 1)
		assert.equal(page.context.strokes[0].free_ball_potted, true)
		assert.equal(page.context.strokes[0].ball_on_potted, false)
		assert.deepEqual(page.recorder.callsOf('vibrateShort').map((item) => item.options.type), ['light'])
	} finally {
		await page.cleanup()
	}
})

test('nothing but a loading state shows until the match detail says which game and rules apply', async () => {
	let resolveDetail
	const page = await mountPlaying(null, {}, { detail: () => new Promise((resolve) => { resolveDetail = resolve }) })
	try {
		assert.match(page.wrapper.text(), /正在加载对局/)
		assert.doesNotMatch(page.wrapper.text(), /中式八球|对手普胜|红球|结束/)
		assert.equal(page.wrapper.find('.scoreboard-card').exists(), false)
		assert.equal(page.wrapper.find('.action-panel').exists(), false)
		assert.equal(page.wrapper.find('.footer').exists(), false)

		resolveDetail({ success: true, match: buildMatch() })
		await page.flushPromises()
		await page.flushPromises()
		assert.equal(page.wrapper.find('[data-page-state]').exists(), false)
		assert.equal(page.wrapper.find('[data-snooker-board]').exists(), true)
		assert.equal(page.wrapper.find('.scoreboard-card').exists(), false)
	} finally {
		await page.cleanup()
	}
})

test('a finished match leaves for history without ever showing a scoring page', async () => {
	const page = await mountPlaying(buildMatch({ status: 2 }), { switchTab: () => {}, navigateTo: () => {} })
	try {
		assert.equal(page.wrapper.find('.main-content').exists(), false)
	} finally {
		await page.cleanup()
	}
})

test('a failed first load offers a retry, while a failed refresh keeps the score on screen', async () => {
	let fail = true
	const page = await mountPlaying(null, {}, {
		detail: async () => {
			if (fail) throw new Error('offline')
			return { success: true, match: buildMatch() }
		}
	})
	try {
		assert.match(page.wrapper.text(), /对局加载失败/)
		assert.equal(page.wrapper.find('.main-content').exists(), false)

		fail = false
		await findButton(page, '重试').trigger('click')
		await page.flushPromises()
		await page.flushPromises()
		assert.equal(page.wrapper.find('[data-snooker-board]').exists(), true)

		fail = true
		page.context.hooks.onShow.forEach((callback) => callback())
		await page.flushPromises()
		await page.flushPromises()
		assert.doesNotMatch(page.wrapper.text(), /对局加载失败/)
		assert.equal(page.wrapper.find('[data-snooker-board]').exists(), true)
	} finally {
		await page.cleanup()
	}
})

test('an unfinished match on the old snooker rules can no longer score but can still be settled and finished', async () => {
	for (const isPlayer1 of [true, false]) {
		const settled = []
		const page = await mountPlaying(buildMatch({
			snooker_rules_version: 1,
			is_player1: isPlayer1,
			viewer_role: isPlayer1 ? 'player1' : 'player2'
		}), {
			showModal: ({ success }) => success?.({ confirm: true })
		}, {
			endRound: async (payload) => {
				settled.push(payload)
				return { success: true, current_frame_started: false }
			}
		})
		try {
			assert.match(page.wrapper.text(), /旧版斯诺克已停止记分/)
			assert.equal(page.wrapper.find('.action-panel').exists(), false)
			assert.equal(findButton(page, '开始下一局'), undefined)
			assert.ok(findButton(page, '撤销'))
			assert.ok(findButton(page, '结束'))

			// 当前局 10:4，我方领先；服务端的 actor 1 固定是选手1。
			await findButton(page, '结算本局').trigger('click')
			await page.flushPromises()
			assert.equal(settled.length, 1)
			assert.equal(settled[0].winner, isPlayer1 ? 1 : 2)
		} finally {
			await page.cleanup()
		}
	}
})

test('a tied frame on the old rules hides the settle button', async () => {
	const page = await mountPlaying(buildMatch({ snooker_rules_version: 1, current_frame_my_score: 4 }))
	try {
		assert.equal(findButton(page, '结算本局'), undefined)
		assert.ok(findButton(page, '撤销'))
	} finally {
		await page.cleanup()
	}
})

test('scoring shows no success toast because the score itself changes, but a rejected score still says why', async () => {
	for (const response of [{ success: true }, { success: false, message: '比分已变化' }]) {
		const page = await mountPlaying(buildMatch({ game_type: 3, snooker_rules_version: 0 }), {}, { endRound: async () => response })
		try {
			await findButton(page, '普胜').trigger('click')
			await page.flushPromises()
			page.context.emitWs('round_end', { match_id: 7, server_revision: 6, my_score: 10, opponent_score: 5, winner: 2, actor: 'opponent', current_round: 2 })
			await page.flushPromises()
			assert.deepEqual(page.recorder.callsOf('showToast').map((item) => item.options?.title), response.success ? [] : ['比分已变化'])
			await new Promise((resolve) => setTimeout(resolve, 350))
		} finally {
			await page.cleanup()
		}
	}

	const page = await mountPlaying(buildMatch())
	try {
		await page.wrapper.find('[data-snooker-dial-hub]').trigger('click')
		await page.flushPromises()
		assert.equal(page.context.strokes.length, 1)
		assert.deepEqual(page.recorder.callsOf('showToast'), [])
	} finally {
		await page.cleanup()
	}
})

test('non-snooker matches hide the single-break stat and the snooker panel', async () => {
	const page = await mountPlaying(buildMatch({ game_type: 3, snooker_rules_version: 0, my_max_score: 0, opponent_max_score: 0 }))
	try {
		const content = page.wrapper.text()
		assert.doesNotMatch(content, /单杆/)
	} finally {
		await page.cleanup()
	}
})

test('match_finish_confirm push with status=2 navigates to matchResult instead of dead-ending on playing page', async () => {
	const page = await mountPlaying(buildMatch({ game_type: 3, match_mode: 'ranked', snooker_rules_version: 0 }))
	try {
		page.context.emitWs('match_finish_confirm', {
			server_revision: 8,
			snapshot: {
				id: 7,
				status: 2,
				match_mode: 'ranked',
				server_revision: 8,
				my_score: 2,
				opponent_score: 1
			}
		})
		await page.flushPromises()

		const navCalls = page.recorder.callsOf('navigateTo')
		assert.equal(navCalls.length, 1)
		assert.equal(navCalls[0].options.url, '/subPages/match/matchResult?match_id=7')
	} finally {
		await page.cleanup()
	}
})

test('status chip reflects live WebSocket disconnects', async () => {
	const page = await mountPlaying(buildMatch({ snooker_rules_version: 1, my_score: 0, opponent_score: 0 }))
	try {
		assert.match(page.wrapper.text(), /实时同步中/)

		page.context.setWsState('closed')
		await page.flushPromises()
		assert.match(page.wrapper.text(), /实时同步已断开，点击重连/)
	} finally {
		await page.cleanup()
	}
})

test('peer round_end push updates can_finish and readonly panel copy distinguishes player from spectator', async () => {
	const page = await mountPlaying(buildMatch({
		game_type: 3,
		match_mode: 'practice',
		match_format: 'free',
		snooker_rules_version: 0,
		my_score: 0,
		opponent_score: 0,
		can_score: true,
		can_undo: true,
		can_finish: false,
		can_request_finish: false
	}))
	try {
		assert.doesNotMatch(page.wrapper.text(), /结束整场对局/)

		page.context.emitWs('round_end', {
			match_id: 7,
			server_revision: 6,
			player1_score: 1,
			player2_score: 0,
			current_round: 2,
			winner: 1,
			actor: 'me',
			can_finish: true,
			can_request_finish: false,
			can_change_match_format: false,
			status: 1
		})
		await page.flushPromises()
		assert.match(page.wrapper.text(), /结束整场对局/)

		page.context.emitWs('match_finish_request', {
			server_revision: 7,
			snapshot: {
				id: 7,
				status: 1,
				server_revision: 7,
				viewer_role: 'player1',
				can_score: false,
				can_undo: false,
				can_finish: false,
				finish_state: 'pending_confirmation',
				finish_requested_by: 1,
				can_withdraw_finish: true
			}
		})
		await page.flushPromises()
		assert.match(page.wrapper.text(), /等待结束确认/)
		assert.doesNotMatch(page.wrapper.text(), /当前为只读观赛/)

		page.context.emitWs('sync', {
			match_id: 7,
			status: 3,
			server_revision: 8,
			player1_score: 1,
			player2_score: 0
		})
		await page.flushPromises()
		const toasts = page.recorder.callsOf('showToast')
		assert.ok(toasts.some((item) => item.options?.title === '对局已取消'))
		assert.ok(page.recorder.callsOf('switchTab').length > 0 || page.recorder.callsOf('reLaunch').length > 0)
		await new Promise((resolve) => setTimeout(resolve, 350))
	} finally {
		await page.cleanup()
	}
})

test('spectator view hides win rate, shows observer countdown, and routes finished match to public matchDetail', async () => {
	const page = await mountPlaying(buildMatch({
		game_type: 3,
		match_mode: 'ranked',
		snooker_rules_version: 0,
		viewer_role: 'spectator',
		referee_bound: false,
		can_score: false,
		can_undo: false,
		can_finish: false,
		can_request_finish: false,
		my_score: 1,
		opponent_score: 0
	}))
	try {
		assert.match(page.wrapper.text(), /当前为只读观赛/)
		assert.match(page.wrapper.text(), /比分将随现场实时同步/)
		assert.doesNotMatch(page.wrapper.text(), /请等待裁判完成记分操作/)
		assert.doesNotMatch(page.wrapper.text(), /胜率/)

		page.context.emitWs('match_finish_request', {
			server_revision: 6,
			snapshot: {
				id: 7,
				status: 1,
				server_revision: 6,
				viewer_role: 'spectator',
				player1_score: 1,
				player2_score: 0,
				finish_state: 'pending_confirmation',
				finish_requested_by: 1,
				finish_request_remaining_seconds: 25,
				can_withdraw_finish: false,
				can_confirm_finish: false,
				can_dispute_finish: false
			}
		})
		await page.flushPromises()
		assert.match(page.wrapper.text(), /选手申请结束对局/)
		assert.doesNotMatch(page.wrapper.text(), /确认期已满/)

		page.context.emitWs('match_finish_confirm', {
			server_revision: 7,
			snapshot: {
				id: 7,
				status: 2,
				match_mode: 'ranked',
				viewer_role: 'spectator',
				server_revision: 7,
				player1_score: 1,
				player2_score: 0
			}
		})
		await page.flushPromises()
		const navCalls = page.recorder.callsOf('navigateTo')
		assert.equal(navCalls.length, 1)
		assert.equal(navCalls[0].options.url, '/subPages/match/matchDetail?match_id=7&mode=spectate')
	} finally {
		await page.cleanup()
	}
})

const buildNineBall = (overrides = {}) => buildMatch({
	game_type: 2,
	snooker_rules_version: 0,
	my_name: '小周',
	opponent_name: '老王',
	my_score: 23,
	opponent_score: 18,
	can_score: true,
	can_undo: true,
	can_finish: true,
	last_action: { action_type: 'win', actor: 2, score_change: 7, description: '对手小金，得7分' },
	...overrides
})
const lastScores = (page) => page.wrapper.find('[data-last-score]').findAll('.snooker-board__cell').map((cell) => cell.text())

test('nine-ball player page is one score board and one dial, with nothing said twice', async () => {
	const page = await mountPlaying(buildNineBall())
	try {
		const board = page.wrapper.find('.snooker-board')
		assert.deepEqual(board.findAll('.snooker-board__score').map((score) => score.text()), ['23', '18'])
		assert.ok(board.findAll('.snooker-board__score').every((score) => score.classes('is-active')), 'no side is dimmed as waiting')
		assert.match(board.text(), /分差\s*5/)
		assert.match(board.text(), /已同步/)
		assert.deepEqual(lastScores(page), ['', '小金 +7'])

		const panel = page.wrapper.find('[data-nine-panel]')
		assert.deepEqual(panel.findAll('button').map((button) => button.text().replace(/\s+/g, '')), [
			'普胜+4', '小金+7', '大金+10', '对手犯规我方+1', '撤销上一次'
		])
		assert.match(panel.text(), /记到对手/)
		assert.equal(page.wrapper.findAll('button.undo-btn').length, 0, 'the footer undo is not repeated')
		assert.ok(findButton(page, '结束本场对局'))
		assert.doesNotMatch(page.wrapper.text(), /第 \d+ 局|局分|剩余|单杆|胜率|选手视角|最近操作|记分操作|邀请裁判|区分我方得分/)
	} finally {
		await page.cleanup()
	}
})

test('one tap on the nine-ball dial scores with a light vibration, always from the tapping player\'s side', async () => {
	for (const isPlayer1 of [true, false]) {
		const wins = []
		const page = await mountPlaying(buildNineBall({ is_player1: isPlayer1, viewer_role: isPlayer1 ? 'player1' : 'player2' }), {}, {
			endRound: async (payload) => {
				wins.push(payload)
				return { success: true }
			}
		})
		try {
			// 服务端的 actor 1 固定是选手1。
			const opponent = isPlayer1 ? 2 : 1
			for (const name of ['普胜', '小金', '大金']) {
				await findButton(page, name).trigger('click')
				await page.flushPromises()
			}
			assert.deepEqual(wins.map((item) => [item.winner, item.win_type, item.score]), [
				[opponent, 'normal', 4], [opponent, 'small_gold', 7], [opponent, 'big_gold', 10]
			])

			await findButton(page, '对手犯规').trigger('click')
			await page.flushPromises()
			assert.deepEqual(page.context.fouls.map((item) => item.actor), [opponent], 'the opponent fouled, so the point is mine')

			assert.deepEqual(page.recorder.callsOf('vibrateShort').map((item) => item.options.type), Array(4).fill('light'))
			assert.deepEqual(page.recorder.callsOf('showToast'), [], 'the score itself is the feedback')
		} finally {
			await page.cleanup()
		}
	}
})

test('the last nine-ball score follows live updates and disappears again after undo', async () => {
	const page = await mountPlaying(buildNineBall({ my_score: 0, opponent_score: 0, can_finish: false, last_action: null }))
	try {
		const undo = () => page.wrapper.find('.snooker-dial__undo')
		assert.deepEqual(lastScores(page), ['', ''])
		assert.equal(undo().classes('is-hidden'), true, 'nothing to undo yet')

		page.context.emitWs('score_update', {
			match_id: 7, server_revision: 6, player1_score: 1, player2_score: 0, current_round: 1, can_finish: true,
			last_action: { action_type: 'foul', actor: 2, score_change: 1, description: '对手犯规，我方得1分' }
		})
		await page.flushPromises()
		assert.deepEqual(lastScores(page), ['对手犯规 +1', ''])
		assert.equal(page.wrapper.find('[data-last-score] .snooker-board__cell').attributes('aria-label'), '我方 对手犯规 +1')
		assert.equal(page.wrapper.find('.snooker-board__last-score').classes('is-foul'), true)
		assert.equal(undo().classes('is-hidden'), false)

		page.context.emitWs('score_update', { match_id: 7, server_revision: 7, player1_score: 0, player2_score: 0, current_round: 1, can_finish: false, last_action: null })
		await page.flushPromises()
		assert.deepEqual(lastScores(page), ['', ''])
		assert.equal(undo().classes('is-hidden'), true)

		page.context.emitWs('match_finish_dispute', {
			server_revision: 8,
			last_action: { action_type: 'finish_dispute', actor: 2, score_change: 0, description: '对手提出异议' }
		})
		await page.flushPromises()
		assert.equal(page.wrapper.find('[data-last-score]').text(), '对手提出异议')
		await new Promise((resolve) => setTimeout(resolve, 350))
	} finally {
		await page.cleanup()
	}
})

test('the nine-ball referee records either player side by side with fixed player numbers', async () => {
	const wins = []
	const page = await mountPlaying(buildNineBall({ viewer_role: 'referee', referee_bound: true, referee_name: '小李' }), {}, {
		endRound: async (payload) => {
			wins.push(payload)
			return { success: true }
		}
	})
	try {
		assert.equal(page.wrapper.find('[data-match-menu]').exists(), false, 'nothing left for the menu')
		assert.match(page.wrapper.text(), /本场裁判：小李/)
		assert.doesNotMatch(page.wrapper.text(), /我方|对手/)
		for (const actor of [1, 2]) {
			const column = page.wrapper.find(`[data-referee-actor="${actor}"]`)
			assert.match(column.text(), new RegExp(`选手${actor}`))
			for (const button of column.findAll('button')) {
				await button.trigger('click')
				await page.flushPromises()
			}
		}
		assert.deepEqual(wins.map((item) => [item.winner, item.win_type, item.score]), [
			[1, 'normal', 4], [1, 'small_gold', 7], [1, 'big_gold', 10],
			[2, 'normal', 4], [2, 'small_gold', 7], [2, 'big_gold', 10]
		])
		assert.deepEqual(page.context.fouls.map((item) => item.actor), [1, 2])
	} finally {
		await page.cleanup()
	}
})

test('the nine-ball menu invites a referee, and watching or being refereed hides the dial', async () => {
	const sheets = []
	const page = await mountPlaying(buildNineBall(), {
		showActionSheet: ({ itemList, success }) => {
			sheets.push(itemList)
			success({ tapIndex: 0 })
		}
	})
	try {
		await page.wrapper.find('[data-match-menu]').trigger('click')
		await page.flushPromises()
		assert.deepEqual(sheets, [['邀请裁判']])
		assert.match(page.wrapper.text(), /让球童、助教或第三方扫码后接管本场记分/)
	} finally {
		await page.cleanup()
	}

	for (const [viewer, readonlyText, scorer] of [
		[{ viewer_role: 'player1', referee_bound: true, referee_name: '小李' }, /本场由小李负责记分/, /我方[\s\S]*对手/],
		[{ viewer_role: 'spectator', referee_bound: false }, /当前为只读观赛/, /选手1[\s\S]*选手2/]
	]) {
		const watching = await mountPlaying(buildNineBall({ ...viewer, can_score: false, can_undo: false, can_finish: false }))
		try {
			assert.match(watching.wrapper.text(), readonlyText)
			assert.match(watching.wrapper.find('.snooker-board').text(), scorer)
			assert.deepEqual(lastScores(watching), ['', '小金 +7'])
			assert.equal(watching.wrapper.find('[data-nine-panel]').exists(), false)
			assert.equal(watching.wrapper.find('[data-match-menu]').exists(), false)
		} finally {
			await watching.cleanup()
		}
	}
})

test('an empty nine-ball undo never locks the page, and only the initiator can cancel at 0:0', async () => {
	const cancelCalls = []
	const page = await mountPlaying(buildNineBall({
		match_mode: 'ranked',
		my_score: 0,
		opponent_score: 4,
		can_finish: false,
		can_request_finish: true
	}), {
		showModal: ({ success }) => success?.({ confirm: true })
	}, {
		matchUndo: async () => ({
			success: false,
			accepted: false,
			message: '没有可撤销的操作',
			snapshot: {
				match_id: 0,
				status: 0,
				server_revision: 0,
				viewer_role: '',
				can_score: false,
				can_undo: false,
				can_finish: false
			}
		}),
		cancelMatch: async (payload) => {
			cancelCalls.push(payload)
			return { success: true, message: '对局已取消' }
		}
	})
	try {
		assert.equal(findButton(page, '取消对局'), undefined)

		// 对方已先撤销：收到零值 snapshot 后仍保持可记分，不得锁死为只读。
		await page.wrapper.find('.snooker-dial__undo').trigger('click')
		await page.flushPromises()
		assert.ok(findButton(page, '普胜'))
		assert.doesNotMatch(page.wrapper.text(), /当前为只读/)

		page.context.emitWs('score_update', { match_id: 7, server_revision: 6, player1_score: 0, player2_score: 0, current_round: 1, can_undo: true, can_finish: false, can_request_finish: false, last_action: null })
		await page.flushPromises()
		assert.ok(findButton(page, '普胜'))

		// 发起方确认取消对局后调用 /api/match/cancel。
		const cancelBtn = findButton(page, '取消对局')
		assert.ok(cancelBtn, '0:0 nine-ball initiator must see 取消对局 button')
		await cancelBtn.trigger('click')
		await page.flushPromises()
		assert.deepEqual(cancelCalls, [{ match_id: 7 }])
		await new Promise((resolve) => setTimeout(resolve, 350))
	} finally {
		await page.cleanup()
	}

	const joiner = await mountPlaying(buildNineBall({ is_player1: false, viewer_role: 'player2', my_score: 0, opponent_score: 0, can_finish: false, last_action: null }))
	try {
		assert.equal(findButton(joiner, '取消对局'), undefined)
		assert.match(joiner.wrapper.text(), /尚未记分/)
	} finally {
		await joiner.cleanup()
	}
})

// 中式八球与美式九球共用同一页，只有胜法名称和中心球不同。
const POOL_GAMES = [
	{ gameType: 3, name: '中式八球', wins: [['普胜', 'normal'], ['接清', 'continue_clear'], ['炸清', 'break_clear']] },
	{ gameType: 4, name: '美式九球', wins: [['普胜', 'normal'], ['小金', 'small_gold'], ['大金', 'big_gold']] }
]
const buildPool = (overrides = {}) => buildMatch({
	game_type: 3,
	snooker_rules_version: 0,
	my_name: '小周',
	opponent_name: '老王',
	match_mode: 'ranked',
	match_format: 'race_to',
	target_wins: 7,
	my_score: 3,
	opponent_score: 4,
	can_score: true,
	can_undo: true,
	can_finish: false,
	can_request_finish: false,
	last_action: { action_type: 'win', actor: 2, score_change: 1, description: '对手炸清，赢下本局' },
	...overrides
})
const LAST_FRAME = { match_mode: 'practice', my_score: 4, opponent_score: 6 }
const SETTLED = { success: true, server_revision: 6, snapshot: { id: 7, status: 2, server_revision: 6, my_score: 4, opponent_score: 7, can_score: false, can_undo: false, can_finish: false } }
const buttonNames = (wrapper) => wrapper.findAll('button').map((button) => button.text().replace(/\s+/g, ''))
const dimmed = (page) => page.wrapper.findAll('[data-nine-panel] .is-dimmed').map((button) => button.text())
const mountPoolRecording = async (match, contextOverrides = {}) => {
	const wins = []
	const page = await mountPlaying(match, {}, { endRound: async (payload) => { wins.push(payload); return SETTLED }, ...contextOverrides })
	return Object.assign(page, { wins })
}

test('both pool games are one score board and one dial, with the format on the board and nothing said twice', async () => {
	for (const { gameType, name, wins } of POOL_GAMES) {
		const page = await mountPlaying(buildPool({ game_type: gameType, last_action: { action_type: 'win', actor: 2, score_change: 1, description: `对手${wins[2][0]}，赢下本局` } }))
		try {
			assert.equal(page.wrapper.find('.game-title').text(), name)
			const board = page.wrapper.find('.snooker-board')
			assert.deepEqual(board.findAll('.snooker-board__score').map((score) => score.text()), ['3', '4'])
			assert.deepEqual(board.findAll('.is-scores .snooker-board__cell').map((cell) => cell.attributes('aria-label')), ['我方 3 局', '对手 4 局'])
			assert.equal(board.find('[data-pool-format]').text(), '抢 7')
			assert.equal(board.findAll('button').length, 0, 'the format can no longer change')
			assert.deepEqual(lastScores(page), ['', wins[2][0]])

			const panel = page.wrapper.find('[data-nine-panel]')
			assert.deepEqual(buttonNames(panel), [...wins.map(([title]) => title), '撤销上一局'])
			assert.equal(panel.find('.is-normal').classes('is-eight'), gameType === 3)
			assert.equal(page.wrapper.find('.footer').findAll('button').length, 0, 'a race ends by itself')
			assert.doesNotMatch(page.wrapper.text(), /\+1|犯规|胜率|选手视角|最近操作|记分操作|对局赛制|129|分差|明确判定/)
		} finally {
			await page.cleanup()
		}
	}
})

test('one tap on the pool dial records the opponent\'s win with a light vibration, from either phone', async () => {
	for (const { gameType, wins } of POOL_GAMES) {
		for (const isPlayer1 of [true, false]) {
			const sent = []
			const page = await mountPlaying(buildPool({ game_type: gameType, is_player1: isPlayer1, viewer_role: isPlayer1 ? 'player1' : 'player2' }), {}, {
				endRound: async (payload) => { sent.push(payload); return { success: true } }
			})
			try {
				for (const [title] of wins) {
					await findButton(page, title).trigger('click')
					await page.flushPromises()
				}
				assert.deepEqual(sent.map((item) => [item.winner, item.win_type, item.score]), wins.map(([, type]) => [isPlayer1 ? 2 : 1, type, 1]))
				assert.deepEqual(page.recorder.callsOf('vibrateShort').map((item) => item.options.type), Array(3).fill('light'))
				assert.deepEqual(page.recorder.callsOf('showToast'), [], 'the score itself is the feedback')
			} finally {
				await page.cleanup()
			}
		}
	}
})

test('a second tap while the first is still being saved does nothing', async () => {
	const sent = []
	let respond
	const page = await mountPlaying(buildPool(), {}, {
		endRound: (payload) => { sent.push(payload); return new Promise((resolve) => { respond = resolve }) }
	})
	try {
		await findButton(page, '普胜').trigger('click')
		await findButton(page, '炸清').trigger('click')
		assert.deepEqual(sent.map((item) => item.win_type), ['normal'])
		assert.equal(page.recorder.callsOf('vibrateShort').length, 1)
		respond({ success: true })
		await page.flushPromises()
		await findButton(page, '炸清').trigger('click')
		assert.deepEqual(sent.map((item) => item.win_type), ['normal', 'break_clear'])
		respond({ success: true })
		await page.flushPromises()
	} finally {
		await page.cleanup()
	}
})

test('a frame that would end the match at once is only recorded after a full slide', async () => {
	const page = await mountPoolRecording(buildPool(LAST_FRAME))
	const buzzes = () => page.recorder.callsOf('vibrateShort').map((item) => item.options.type)
	try {
		assert.equal(page.wrapper.find('.finish-slider').exists(), false)
		await findButton(page, '普胜').trigger('click')
		await page.flushPromises()
		assert.equal(page.wins.length, 0)
		assert.deepEqual(dimmed(page), ['接清', '炸清'])
		const footer = page.wrapper.find('.footer')
		assert.equal(footer.classes('is-pinned'), true)
		assert.match(footer.text(), /取消[\s\S]*滑动结束 4 : 7 ››[\s\S]*结束后立即结算，不能撤销/)

		await slideFinishThumb(page, 200)
		assert.equal(page.wins.length, 0, 'letting go halfway does nothing')
		await findButton(page, '炸清').trigger('click')
		assert.deepEqual(dimmed(page), ['普胜', '接清'], 'another way of winning can still be picked')

		await slideFinishThumb(page, 300)
		assert.deepEqual(page.wins.map((item) => [item.winner, item.win_type, item.score, item.base_revision]), [[2, 'break_clear', 1, 5]])
		assert.deepEqual(buzzes(), ['light', 'light', 'light', 'light', 'medium'], 'each tap and grab, then the end of the track')
		assert.deepEqual(page.recorder.callsOf('navigateTo').map((item) => item.options.url), ['/subPages/match/matchResult?match_id=7'])
		assert.deepEqual(buttonNames(page.wrapper.find('.footer')), ['查看本场战报', '返回首页'])
	} finally {
		await page.cleanup()
	}
})

test('cancel, undo or a change from the other phone drops the waiting last frame', async () => {
	for (const drop of [
		(page) => findButton(page, '取消').trigger('click'),
		(page) => page.wrapper.find('.snooker-dial__undo').trigger('click'),
		(page) => page.context.emitWs('score_update', { match_id: 7, server_revision: 6, player1_score: 4, player2_score: 5, current_round: 10, last_action: null }),
		// 裁判接管不改变修订号，选手随即只读。
		(page, match) => {
			Object.assign(match, { referee_bound: true, referee_name: '小李', can_score: false, can_undo: false })
			page.context.emitWs('match_role_changed')
		}
	]) {
		const match = buildPool(LAST_FRAME)
		const page = await mountPoolRecording(match)
		try {
			await findButton(page, '普胜').trigger('click')
			assert.ok(page.wrapper.find('.finish-slider').exists())
			await drop(page, match)
			await page.flushPromises()
			assert.equal(page.wrapper.find('.finish-slider').exists(), false)
			assert.deepEqual(dimmed(page), [])
			assert.equal(page.wins.length, 0)
			await new Promise((resolve) => setTimeout(resolve, 350))
		} finally {
			await page.cleanup()
		}
	}
})

test('a ranked match without a referee keeps the 30-second confirmation instead of the slider', async () => {
	const page = await mountPoolRecording(buildPool({ ...LAST_FRAME, match_mode: 'ranked' }), { endRound: undefined })
	try {
		await findButton(page, '普胜').trigger('click')
		await page.flushPromises()
		assert.equal(page.wrapper.find('.finish-slider').exists(), false)
		page.context.emitWs('match_finish_request', {
			server_revision: 6,
			snapshot: { id: 7, status: 1, server_revision: 6, viewer_role: 'player1', my_score: 4, opponent_score: 7, can_score: false, can_undo: false, finish_state: 'pending_confirmation', finish_requested_by: 1, finish_request_remaining_seconds: 30, can_withdraw_finish: true }
		})
		await page.flushPromises()
		assert.ok(findButton(page, '撤销结束'))
		assert.equal(page.wrapper.find('[data-nine-panel]').exists(), false)
	} finally {
		await page.cleanup()
	}
})

test('the pool referee records either player, and slides only for the frame that wins the race', async () => {
	const sent = []
	const page = await mountPlaying(buildPool({ ...LAST_FRAME, match_mode: 'ranked', viewer_role: 'referee', referee_bound: true, referee_name: '小李', last_action: { action_type: 'win', actor: 2, score_change: 1, description: '选手2赢下本局' } }), {}, {
		endRound: async (payload) => { sent.push(payload); return { success: true } }
	})
	try {
		assert.deepEqual(lastScores(page), ['', '普胜'])
		for (const actor of [1, 2]) {
			const column = page.wrapper.find(`[data-referee-actor="${actor}"]`)
			assert.match(column.text(), new RegExp(`选手${actor}`))
			assert.deepEqual(buttonNames(column), ['普胜', '接清', '炸清'])
		}
		assert.doesNotMatch(page.wrapper.text(), /我方|对手|犯规/)

		await page.wrapper.find('[data-referee-actor="2"] .is-normal').trigger('click')
		assert.match(page.wrapper.find('.finish-slider').text(), /滑动结束 4 : 7/)
		assert.equal(dimmed(page).length, 5)

		// 改记另一位选手：没到终点，直接记分。
		await page.wrapper.find('[data-referee-actor="1"] .is-continue_clear').trigger('click')
		await page.flushPromises()
		assert.deepEqual(sent.map((item) => [item.winner, item.win_type]), [[1, 'continue_clear']])
		assert.equal(page.wrapper.find('.finish-slider').exists(), false)
	} finally {
		await page.cleanup()
	}
})

test('with a screen reader on, the last frame is confirmed by a tap that says it cannot be undone', async () => {
	const page = await mountWithScreenReader(buildPool(LAST_FRAME), { confirm: true })
	const sent = []
	page.context.endRound = async (payload) => { sent.push(payload); return SETTLED }
	try {
		await findButton(page, '普胜').trigger('click')
		const thumb = page.wrapper.find('.finish-slider-thumb')
		assert.equal(thumb.attributes('aria-label'), '结束对局 4 : 7')
		await thumb.trigger('click')
		await page.flushPromises()
		assert.equal(page.asked[0].content, '结束后立即结算，不能撤销。')
		assert.deepEqual(sent.map((item) => item.win_type), ['normal'])
	} finally {
		await page.cleanup()
	}
})

test('before the first frame the creator changes the format on the board; the editor takes the place of the dial', async () => {
	const saved = []
	const start = { my_score: 0, opponent_score: 0, last_action: null, match_format: 'free', target_wins: 0 }
	const page = await mountPlaying(buildPool({ ...start, can_change_match_format: true }), {}, {
		updateMatchFormat: async (payload) => {
			saved.push(payload)
			return { success: true, snapshot: { id: 7, status: 1, server_revision: 6, my_score: 0, opponent_score: 0, match_format: 'race_to', target_wins: 9, can_change_match_format: true } }
		}
	})
	try {
		const pill = () => page.wrapper.find('[data-pool-format]')
		assert.equal(pill().text(), '自由局数')
		assert.doesNotMatch(page.wrapper.text(), /129/, 'the limit only shows while choosing')

		await pill().trigger('click')
		const editor = page.wrapper.find('[data-pool-format-editor]')
		assert.match(editor.text(), /不预设胜局，最多进行129局，允许平局/)
		assert.equal(page.wrapper.find('[data-nine-panel]').exists(), false)
		assert.equal(page.wrapper.find('.readonly-panel').exists(), false)
		assert.deepEqual(buttonNames(page.wrapper.find('.footer')), ['取消对局'])

		await findButton(page, '抢 N 局制').trigger('click')
		page.wrapper.find('picker-view').element.dispatchEvent(new CustomEvent('change', { detail: { value: [8] } }))
		await page.flushPromises()
		assert.match(editor.text(), /先达到9胜，最多可能进行17局/)
		await findButton(page, '保存赛制').trigger('click')
		await page.flushPromises()
		assert.deepEqual(saved, [{ match_id: 7, match_format: 'race_to', target_wins: 9, base_revision: 5 }])
		assert.equal(pill().text(), '抢 9')
		assert.ok(page.wrapper.find('[data-nine-panel]').exists())
		assert.deepEqual(page.recorder.callsOf('showToast'), [], 'the board already shows the new format')

		await pill().trigger('click')
		page.context.emitWs('score_update', { match_id: 7, server_revision: 7, player1_score: 0, player2_score: 1, current_round: 2, can_change_match_format: false })
		await page.flushPromises()
		assert.equal(page.wrapper.find('[data-pool-format-editor]').exists(), false, 'a frame from the other phone brings the dial back')
		assert.ok(page.wrapper.find('[data-nine-panel]').exists())
		assert.equal(pill().element.tagName, 'TEXT')
		await new Promise((resolve) => setTimeout(resolve, 350))
	} finally {
		await page.cleanup()
	}

	for (const [match, text] of [
		[{ ...start, viewer_role: 'player2', is_player1: false }, '自由局数'],
		[{ ...start, match_format: 'legacy' }, '']
	]) {
		const other = await mountPlaying(buildPool(match))
		try {
			const format = other.wrapper.find('[data-pool-format]')
			assert.equal(format.exists() ? format.text() : '', text)
			assert.equal(other.wrapper.find('.snooker-board button').exists(), false)
			assert.equal(other.wrapper.find('.footer').findAll('button').length, match.match_format === 'legacy' ? 1 : 0)
		} finally {
			await other.cleanup()
		}
	}
})

test('in a race to one, opening the format editor drops the frame that was waiting for the slide', async () => {
	const page = await mountPoolRecording(buildPool({ match_mode: 'practice', target_wins: 1, my_score: 0, opponent_score: 0, last_action: null, can_change_match_format: true }))
	try {
		await findButton(page, '普胜').trigger('click')
		assert.match(page.wrapper.find('.footer').text(), /滑动结束 0 : 1/)
		await page.wrapper.find('[data-pool-format]').trigger('click')
		assert.equal(page.wrapper.find('.finish-slider').exists(), false)
		assert.deepEqual(buttonNames(page.wrapper.find('.footer')), ['取消对局'])
		await page.wrapper.find('[data-pool-format]').trigger('click')
		assert.equal(page.wrapper.find('.finish-slider').exists(), false)
		assert.deepEqual(dimmed(page), [])
		assert.equal(page.wins.length, 0)
	} finally {
		await page.cleanup()
	}
})

test('a player gives up a race after a dialog that states the final score, from either phone', async () => {
	for (const isPlayer1 of [true, false]) {
		const sheets = []
		const modals = []
		const page = await mountPlaying(buildPool({ is_player1: isPlayer1, viewer_role: isPlayer1 ? 'player1' : 'player2' }), {
			showActionSheet: ({ itemList, success }) => { sheets.push(itemList); success({ tapIndex: 1 }) },
			showModal: (options) => { modals.push(options); options.success({ confirm: modals.length > 1 }) }
		}, { concedeResponse: { ...SETTLED, snapshot: { ...SETTLED.snapshot, my_score: 3 } } })
		try {
			await page.wrapper.find('[data-match-menu]').trigger('click')
			await page.flushPromises()
			assert.deepEqual(sheets, [['邀请裁判', '认输整场比赛']])
			assert.deepEqual([modals[0].title, modals[0].content], ['认输整场比赛', '最终比分记为 3 : 7，本场比赛将立即结束，按负场结算，不可撤销。'])
			assert.equal(page.context.concedes.length, 0, 'backing out changes nothing')

			await page.wrapper.find('[data-match-menu]').trigger('click')
			await page.flushPromises()
			const [sent] = page.context.concedes
			assert.deepEqual([sent.match_id, sent.actor, sent.base_revision], [7, isPlayer1 ? 1 : 2, 5])
			assert.ok(sent.client_action_id)
			assert.equal(page.recorder.callsOf('navigateTo').length, 1, 'straight to the result')
		} finally {
			await page.cleanup()
		}
	}
})

test('the referee can record a give-up for either player', async () => {
	for (const pick of [0, 1]) {
		const modals = []
		const page = await mountPlaying(buildPool({ viewer_role: 'referee', referee_bound: true, my_score: 0, opponent_score: 0, last_action: null }), {
			showActionSheet: ({ itemList, success }) => {
				assert.deepEqual(itemList, ['选手1认输整场比赛', '选手2认输整场比赛'])
				success({ tapIndex: pick })
			},
			showModal: (options) => { modals.push(options); options.success({ confirm: true }) }
		}, { concedeResponse: SETTLED })
		try {
			await page.wrapper.find('[data-match-menu]').trigger('click')
			await page.flushPromises()
			assert.equal(modals[0].content, `最终比分记为 ${pick ? '7 : 0' : '0 : 7'}，本场比赛将立即结束，选手${pick + 1}按负场结算，不可撤销。`)
			assert.deepEqual(page.context.concedes.map((item) => item.actor), [pick + 1])
		} finally {
			await page.cleanup()
		}
	}
})

test('giving up is not sent once the score has moved on, and a refusal says why', async () => {
	const moved = await mountPlaying(buildPool(), {
		showActionSheet: ({ success }) => success({ tapIndex: 1 }),
		showModal: (options) => {
			moved.context.emitWs('score_update', { match_id: 7, server_revision: 6, player1_score: 3, player2_score: 5, current_round: 9 })
			options.success({ confirm: true })
		}
	})
	try {
		await moved.wrapper.find('[data-match-menu]').trigger('click')
		await moved.flushPromises()
		assert.equal(moved.context.concedes.length, 0)
		assert.deepEqual(moved.recorder.callsOf('showToast').map((item) => item.options.title), ['比分已更新，请重试'])
		await new Promise((resolve) => setTimeout(resolve, 350))
	} finally {
		await moved.cleanup()
	}

	const refused = await mountPlaying(buildPool(), {
		showActionSheet: ({ success }) => success({ tapIndex: 1 }),
		showModal: (options) => options.success({ confirm: true })
	}, { concedeResponse: { success: false, message: '本场已由裁判接管记分' } })
	try {
		await refused.wrapper.find('[data-match-menu]').trigger('click')
		await refused.flushPromises()
		assert.deepEqual(refused.recorder.callsOf('showToast').map((item) => item.options.title), ['本场已由裁判接管记分'])
		assert.equal(refused.recorder.callsOf('navigateTo').length, 0)
		assert.ok(refused.wrapper.find('[data-nine-panel]').exists())
	} finally {
		await refused.cleanup()
	}
})

test('giving up is only offered where the race cannot be ended another way', async () => {
	for (const [match, menu] of [
		[{ match_format: 'free', target_wins: 0 }, ['邀请裁判']],
		[{ match_format: 'legacy', target_wins: 0 }, ['邀请裁判']],
		[{ referee_bound: true, can_score: false, can_undo: false }, null],
		[{ viewer_role: 'spectator', can_score: false, can_undo: false }, null],
		[{ viewer_role: 'referee', referee_bound: true, match_format: 'free', target_wins: 0 }, null]
	]) {
		const sheets = []
		const page = await mountPlaying(buildPool(match), { showActionSheet: ({ itemList, fail }) => { sheets.push(itemList); fail({}) } })
		try {
			const button = page.wrapper.find('[data-match-menu]')
			assert.equal(button.exists(), !!menu, JSON.stringify(match))
			if (menu) {
				await button.trigger('click')
				assert.deepEqual(sheets, [menu])
			}
		} finally {
			await page.cleanup()
		}
	}
})

test('only the creator of an unscored pool match can cancel it', async () => {
	const cancelled = []
	const start = { my_score: 0, opponent_score: 0, last_action: null }
	const page = await mountPlaying(buildPool({ ...start, game_type: 4 }), { showModal: ({ success }) => success({ confirm: true }) }, {
		cancelMatch: async (payload) => { cancelled.push(payload); return { success: true } }
	})
	try {
		assert.equal(page.wrapper.find('.snooker-dial__undo').classes('is-hidden'), true)
		await findButton(page, '取消对局').trigger('click')
		await page.flushPromises()
		assert.deepEqual(cancelled, [{ match_id: 7 }])
		await new Promise((resolve) => setTimeout(resolve, 350))
	} finally {
		await page.cleanup()
	}
	const joiner = await mountPlaying(buildPool({ ...start, viewer_role: 'player2', is_player1: false }))
	try {
		assert.equal(findButton(joiner, '取消对局'), undefined)
		assert.doesNotMatch(joiner.wrapper.text(), /尚未记分/)
	} finally {
		await joiner.cleanup()
	}
})
