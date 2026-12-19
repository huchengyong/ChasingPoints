<template>
	<view class="challenges-page" :class="{ 'dark-mode': isDarkMode }">
		<view v-if="tab !== 'history'" class="page-tip">
			<uni-icons type="info" size="16" :color="accentIconColor"></uni-icons>
			<text>双方各点一次「进入对局」即正式开局，未达成的约球不产生比赛。</text>
		</view>

		<view class="tab-bar" role="tablist">
			<view
				class="tab-item"
				:class="{ active: tab === 'received' }"
				role="tab"
				:aria-selected="tab === 'received' ? 'true' : 'false'"
				:aria-label="receivedCount > 0 ? `收到，${receivedBadgeText}条待回应` : '收到'"
				@tap="switchTab('received')"
			>
				<text class="tab-label">收到</text>
				<view v-if="receivedCount > 0" class="tab-badge" aria-hidden="true"><text>{{ receivedBadgeText }}</text></view>
			</view>
			<view
				class="tab-item"
				:class="{ active: tab === 'sent' }"
				role="tab"
				:aria-selected="tab === 'sent' ? 'true' : 'false'"
				@tap="switchTab('sent')"
			>
				<text class="tab-label">进行中</text>
			</view>
			<view
				class="tab-item"
				:class="{ active: tab === 'history' }"
				role="tab"
				:aria-selected="tab === 'history' ? 'true' : 'false'"
				@tap="switchTab('history')"
			>
				<text class="tab-label">约球记录</text>
			</view>
		</view>

		<view v-if="loading" class="loading-state">
			<uni-icons type="spinner-cycle" size="36" color="#E0AE12"></uni-icons>
			<text class="loading-text">加载中…</text>
		</view>

		<view v-else-if="pageError" class="empty-state error-state">
			<uni-icons type="info" size="48" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons>
			<text class="empty-title">{{ pageError.title }}</text>
			<text class="empty-desc">{{ pageError.description }}</text>
			<button class="retry-btn" @tap="refresh">重试</button>
		</view>

		<view v-else-if="list.length > 0" class="challenge-list">
			<view v-if="tab === 'history' && historyRefreshError" class="history-refresh-error" @tap="refresh">
				<text>约球记录刷新失败，点击重试</text>
			</view>
			<view v-for="item in list" :key="item.id" class="challenge-card">
				<view
					class="card-top"
					:role="canOpenDetail(item) ? 'button' : undefined"
					@tap="canOpenDetail(item) && openDetail(item)"
				>
					<memberAvatar class="challenge-avatar" :avatar="opponentOf(item).avatar" :user-id="opponentOf(item).id" :vip-level="opponentOf(item).vipLevel" :size="88" />
					<view class="challenge-info">
						<text class="challenge-name">{{ opponentOf(item).nickname || '球友' }}</text>
						<text class="challenge-game">{{ gameTypeLabel(item) }} · {{ matchModeLabel(item) }}</text>
						<text class="challenge-time">{{ scheduleLabel(item) }}</text>
					</view>
					<view class="challenge-status" :class="statusClass(item)">
						<text>{{ statusLabel(item) }}</text>
					</view>
				</view>
				<view v-if="item.message" class="challenge-message"><text>"{{ item.message }}"</text></view>

				<!-- 收到待回应 -->
				<view v-if="tab === 'received' && item.status === 0" class="card-actions">
					<button class="action-btn ghost-btn" :disabled="acting" :aria-disabled="acting ? 'true' : 'false'" @tap.stop="handleReject(item)"><text>这次不了</text></button>
					<button class="action-btn accept-btn" :disabled="acting" :aria-disabled="acting ? 'true' : 'false'" @tap.stop="handleAccept(item)"><text>接受约球</text></button>
				</view>
				<!-- 本人发出待回应 -->
				<view v-else-if="isMineSentPending(item)" class="card-actions">
					<button class="action-btn ghost-btn" :disabled="acting" :aria-disabled="acting ? 'true' : 'false'" @tap.stop="handleCancel(item)"><text>取消约球</text></button>
				</view>
				<!-- 已接受未开局 -->
				<view v-else-if="item.status === 1" class="card-actions">
					<button v-if="isOpponentWaiting(item)" class="action-btn ghost-btn" :disabled="acting" :aria-disabled="acting ? 'true' : 'false'" @tap.stop="handleAbandon(item)"><text>放弃约球</text></button>
					<button v-else class="action-btn ghost-btn" :disabled="acting" :aria-disabled="acting ? 'true' : 'false'" @tap.stop="handleCancel(item)"><text>取消约球</text></button>
					<button class="action-btn accept-btn" :disabled="acting" :aria-disabled="acting ? 'true' : 'false'" @tap.stop="openWaiting(item)"><text>进入对局</text></button>
				</view>
				<!-- 已开局 -->
				<view v-else-if="item.status === 6 && item.match_id" class="card-actions">
					<button class="action-btn accept-btn" :disabled="acting" :aria-disabled="acting ? 'true' : 'false'" @tap.stop="openMatch(item)"><text>查看对局</text></button>
				</view>
				<!-- 终态 -->
				<view v-else-if="isTerminal(item)" class="card-actions">
					<button class="action-btn ghost-btn" :disabled="acting" :aria-disabled="acting ? 'true' : 'false'" @tap.stop="rematch(item)"><text>再约一场</text></button>
				</view>
			</view>
			<view v-if="tab === 'history' && loadingMoreHistory" class="load-more">
				<text>加载中…</text>
			</view>
			<view v-else-if="tab === 'history' && historyLoadMoreError" class="load-more load-more-error" @tap="loadMoreHistory">
				<text>{{ historyLoadMoreError.title }}，点击重试</text>
			</view>
			<view v-else-if="tab === 'history' && nextBeforeId > 0" class="load-more" @tap="loadMoreHistory">
				<text>加载更多</text>
			</view>
		</view>

		<view v-else class="empty-state">
			<view class="empty-vs-row" aria-hidden="true">
				<view class="vs-slot is-me"><text>我</text></view>
				<text class="vs-badge">VS</text>
				<view class="vs-slot is-pending"><text>?</text></view>
			</view>
			<text class="empty-text">{{ emptyText }}</text>
			<button v-if="tab !== 'history'" class="empty-cta-btn" @tap="openCompose">发起约球</button>
		</view>
	</view>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { onShow, onHide, onUnload } from '@dcloudio/uni-app'
import {
	abandonChallenge,
	acceptChallenge,
	cancelChallenge,
	getChallengeDetail,
	getChallengeHistory,
	getPendingChallenges,
	rejectChallenge
} from '@/api/challenge.js'
import { getChallengeSummary } from '@/api/challenge.js'
import { GAME_TYPE_LABEL_MAP } from '@/utils/game-types.js'
import { useUserStore } from '@/store/user.js'
import { useActivityStore } from '@/store/activity.js'
import { usePageTheme } from '@/utils/page-theme.js'
import memberAvatar from '@/components/memberAvatar.vue'
import { formatChallengeExpiry, formatChallengeSchedule } from '@/utils/challenge-view.js'
import { formatShortDateTime, syncServerTime } from '@/utils/format.js'
import { resolveVitalityGatePrompt } from '@/utils/vitality-chase.js'
import {
	ASYNC_PAGE_STATUS,
	beginAsyncPageLoad,
	createAsyncPageState,
	getAsyncPageRequest,
	rejectAsyncPageLoad,
	resolveAsyncPageErrorFeedback,
	resolveAsyncPageLoad,
	shouldIgnoreAsyncPageError
} from '@/utils/async-page-state.js'
import { createRequestError } from '@/utils/request-errors.js'

const { isDarkMode } = usePageTheme()
const accentIconColor = computed(() => (isDarkMode.value ? '#F0C542' : '#C69200'))
const userStore = useUserStore()
const activityStore = useActivityStore()

const tab = ref('received')
const activeItems = ref([])
const historyItems = ref([])
const nextBeforeId = ref(0)
const loadingMoreHistory = ref(false)
const historyLoadMoreError = ref(null)
const historyLoadMoreSeq = ref(0)
const loading = ref(true)
const acting = ref(false)
const serverTime = ref('')
const focusId = ref(0)
const focused = ref(null)
const challengesDirty = ref(true)
// 历史缓存独立失效：其他 Tab 的写操作（取消/拒绝/接受）会改变历史内容。
const historyDirty = ref(true)
// 写入序号：历史响应只能消费自己读取之前发生的写入，读取期间的新写入不算被覆盖。
const historyDirtySeq = ref(0)
const markHistoryDirty = () => {
	historyDirty.value = true
	historyDirtySeq.value += 1
}
// 页面生命周期：离开后旧写响应不得再弹窗或导航。
let pageActive = true
const challengeState = ref(createAsyncPageState({
	authGeneration: userStore.authGeneration,
	data: []
}))
// 历史与活动列表分别维护状态：一方的失败不能把另一方伪装成空数据。
const historyState = ref(createAsyncPageState({
	authGeneration: userStore.authGeneration,
	data: []
}))
const challengePageError = computed(() => (
	challengeState.value.status === ASYNC_PAGE_STATUS.ERROR
		? resolveAsyncPageErrorFeedback(challengeState.value.error, { resource: '约球' })
		: null
))
const historyPageError = computed(() => (
	historyState.value.status === ASYNC_PAGE_STATUS.ERROR
		? resolveAsyncPageErrorFeedback(historyState.value.error, { resource: '约球记录' })
		: null
))
const historyRefreshError = computed(() => (
	historyState.value.refreshError
		? resolveAsyncPageErrorFeedback(historyState.value.refreshError, { resource: '约球记录' })
		: null
))
// 当前 Tab 的错误只由对应资源决定：活动失败不能遮住已成功加载的历史。
const pageError = computed(() => (
	tab.value === 'history' ? historyPageError.value : challengePageError.value
))

const receivedCount = computed(() => activeItems.value.filter((item) => isMineReceivedPending(item)).length)
const receivedBadgeText = computed(() => (receivedCount.value > 99 ? '99+' : String(receivedCount.value)))
const list = computed(() => {
	if (tab.value === 'received') return activeItems.value.filter((item) => isMineReceivedPending(item))
	if (tab.value === 'sent') {
		return activeItems.value.filter((item) => isMineSentPending(item) || item.status === 1 || item.status === 6)
	}
	return historyItems.value
})
const emptyText = computed(() => {
	if (tab.value === 'received') return '还没有人约你'
	if (tab.value === 'sent') return '暂无进行中的约球'
	return '暂无约球记录'
})

const myUserId = computed(() => Number(userStore.userId) || 0)
const isMineReceivedPending = (item) => item.to_user_id === myUserId.value && item.status === 0
const isMineSentPending = (item) => item.from_user_id === myUserId.value && item.status === 0
const isOpponentWaiting = (item) => Number(item.status) === 1 && Number(item.waiting_user_id) > 0 && Number(item.waiting_user_id) !== myUserId.value
const canOpenDetail = (item) => Number(item.status) === 1 || Number(item.status) === 6
const isTerminal = (item) => [2, 3, 4, 5, 7, 8].includes(Number(item.status))

const opponentOf = (item) => ({
	id: item.from_user_id === myUserId.value ? item.to_user_id : item.from_user_id,
	nickname: item.from_user_id === myUserId.value ? item.to_nickname : item.from_nickname,
	avatar: item.from_user_id === myUserId.value ? item.to_avatar : item.from_avatar,
	vipLevel: item.from_user_id === myUserId.value ? item.to_vip_level : item.from_vip_level
})
const gameTypeLabel = (item) => GAME_TYPE_LABEL_MAP[item.game_type] || '台球'
const matchModeLabel = (item) => (item.match_mode === 'practice' ? '练习' : '排位')
const scheduleLabel = (item) => formatChallengeSchedule(item, serverTime.value)
const expiryLabel = (item) => formatChallengeExpiry(item, serverTime.value)
const statusClass = (item) => `status-${item.status}`
const statusLabel = (item) => {
	const status = Number(item.status)
	if (status === 0) return item.from_user_id === myUserId.value ? '等待回应' : '待你回应'
	if (status === 1) {
		if (item.waiting_user_id === myUserId.value) return '等待对方进入'
		if (item.waiting_user_id > 0) return '对方已进入'
		return '已接受'
	}
	if (status === 6) return '对局进行中'
	const map = { 2: '已拒绝', 3: '已失效', 4: '已取消', 5: '已放弃', 7: '已完成', 8: '对局已取消' }
	const label = map[status]
	if (status >= 2 && item.close_reason && expiryLabel(item) && status === 3) {
		return `${label}`
	}
	return label || ''
}

const switchTab = (value) => {
	tab.value = value
	// 账号切换后不得继续展示旧账号缓存的历史。
	if (historyState.value.authGeneration !== userStore.authGeneration) {
		historyItems.value = []
		nextBeforeId.value = 0
		historyLoadMoreError.value = null
		loadingMoreHistory.value = false
		historyLoadMoreSeq.value += 1
	}
	syncLoading()
	if (value === 'history' && (historyState.value.status === ASYNC_PAGE_STATUS.IDLE || historyState.value.authGeneration !== userStore.authGeneration || historyDirty.value)) {
		fetchHistory({ force: true })
	}
}

const fetchActive = async () => {
	const res = await getPendingChallenges()
	if (!res?.success) throw createRequestError({ message: res?.message || '加载约球失败', category: 'business' })
	const summary = await getChallengeSummary()
	return { items: res.list || [], serverTime: summary?.success ? summary.server_time : '' }
}

const loadHistory = async () => {
	const res = await getChallengeHistory({ page_size: 20 })
	if (!res?.success) throw new Error(res?.message || '加载约球记录失败')
	return res
}

const loadMoreHistory = async () => {
	if (loadingMoreHistory.value) return
	const cursor = nextBeforeId.value
	if (cursor <= 0) return
	const userId = userStore.userId
	const generation = userStore.authGeneration
	const seq = historyLoadMoreSeq.value + 1
	historyLoadMoreSeq.value = seq
	loadingMoreHistory.value = true
	historyLoadMoreError.value = null
	try {
		const res = await getChallengeHistory({ page_size: 20, before_id: cursor })
		if (userStore.userId !== userId || userStore.authGeneration !== generation || tab.value !== 'history' || nextBeforeId.value !== cursor || historyLoadMoreSeq.value !== seq) return
		if (!res?.success) {
			throw createRequestError({ message: res?.message || '加载约球记录失败', category: 'business' })
		}
		historyItems.value = historyItems.value.concat(res.list || [])
		nextBeforeId.value = res.next_before_id || 0
	} catch (e) {
		if (userStore.userId !== userId || userStore.authGeneration !== generation || tab.value !== 'history' || nextBeforeId.value !== cursor || historyLoadMoreSeq.value !== seq) return
		if (shouldIgnoreAsyncPageError(e)) return
		historyLoadMoreError.value = resolveAsyncPageErrorFeedback(e, { resource: '约球记录' })
	} finally {
		if (historyLoadMoreSeq.value === seq) {
			loadingMoreHistory.value = false
		}
	}
}

const syncLoading = () => {
	// 当前 Tab 的加载只由对应资源决定：历史读取不被活动请求阻塞或遮蔽。
	loading.value = tab.value === 'history'
		? historyState.value.status === ASYNC_PAGE_STATUS.LOADING
		: challengeState.value.status === ASYNC_PAGE_STATUS.LOADING
}

const fetchActiveList = async ({ force = false } = {}) => {
	if (!force && !challengesDirty.value) return
	const nextState = beginAsyncPageLoad(challengeState.value, {
		authGeneration: userStore.authGeneration,
		emptyData: []
	})
	const pageRequest = getAsyncPageRequest(nextState)
	const userId = userStore.userId
	const isCurrent = () => userStore.userId === userId && userStore.authGeneration === pageRequest.authGeneration &&
		challengeState.value.requestId === pageRequest.requestId && challengeState.value.authGeneration === pageRequest.authGeneration
	if (challengeState.value.authGeneration !== userStore.authGeneration) {
		activeItems.value = []
		historyItems.value = []
		nextBeforeId.value = 0
		historyLoadMoreError.value = null
		loadingMoreHistory.value = false
		historyLoadMoreSeq.value += 1
	}
	challengeState.value = nextState
	syncLoading()
	try {
		const active = await fetchActive()
		if (!isCurrent()) return
		activeItems.value = active.items
		if (active.serverTime) {
			serverTime.value = active.serverTime
			syncServerTime(active.serverTime)
		}
		challengesDirty.value = false
		challengeState.value = resolveAsyncPageLoad(challengeState.value, pageRequest, { data: activeItems.value })
	} catch (e) {
		if (isCurrent()) challengeState.value = rejectAsyncPageLoad(challengeState.value, pageRequest, e)
	} finally {
		if (isCurrent()) syncLoading()
	}
}

// 历史与活动列表分别维护状态：一方的失败不能把另一方伪装成空数据。
const fetchHistory = async ({ force = false } = {}) => {
	const nextState = beginAsyncPageLoad(historyState.value, {
		authGeneration: userStore.authGeneration,
		emptyData: []
	})
	const pageRequest = getAsyncPageRequest(nextState)
	const userId = userStore.userId
	const isCurrent = () => userStore.userId === userId && userStore.authGeneration === pageRequest.authGeneration &&
		historyState.value.requestId === pageRequest.requestId && historyState.value.authGeneration === pageRequest.authGeneration
	if (historyState.value.authGeneration !== userStore.authGeneration) {
		historyItems.value = []
		nextBeforeId.value = 0
		historyLoadMoreError.value = null
		loadingMoreHistory.value = false
		historyLoadMoreSeq.value += 1
	}
	historyState.value = nextState
	syncLoading()
	const startDirtySeq = historyDirtySeq.value
	try {
		const res = await loadHistory()
		if (!isCurrent()) return
		if (res?.success) {
			historyItems.value = res.list || []
			nextBeforeId.value = res.next_before_id || 0
			historyLoadMoreError.value = null
			// 读取期间发生的新写入不得被这份响应覆盖。
			historyDirty.value = historyDirtySeq.value > startDirtySeq
		} else {
			throw createRequestError({ message: res?.message || '加载约球记录失败', category: 'business' })
		}
		historyState.value = resolveAsyncPageLoad(historyState.value, pageRequest, { data: historyItems.value })
	} catch (e) {
		if (isCurrent()) historyState.value = rejectAsyncPageLoad(historyState.value, pageRequest, e)
	} finally {
		if (isCurrent()) syncLoading()
		// 读取期间发生过新写入（如另一设备/对方取消）时，当前 Tab 仍是历史则去重补读一次，
		// 不能让用户不切 Tab 就一直看到旧缓存；读取失败保留 dirty 交给重试入口，不自我重试。
		if (isCurrent() && historyDirty.value && historyDirtySeq.value > startDirtySeq && tab.value === 'history') {
			fetchHistory({ force: true })
		}
	}
}

const fetchList = async ({ force = false } = {}) => {
	const jobs = [fetchActiveList({ force })]
	if (tab.value === 'history') jobs.push(fetchHistory({ force }))
	await Promise.all(jobs)
}

const refresh = () => fetchList({ force: true })

// 约球写操作后同步标脏主 Tab 活动卡与历史缓存。
const markActivityDirty = () => {
	activityStore.markDirty()
	markHistoryDirty()
}

// 写请求与确认回调按发起时的身份隔离：切号后旧响应不得影响新账号或触发导航。
const readIdentity = () => ({ userId: userStore.userId, authGeneration: userStore.authGeneration })
const isSameIdentity = (identity) => userStore.userId === identity.userId && userStore.authGeneration === identity.authGeneration

const applyFocus = async () => {
	if (!focusId.value || focused.value) return
	const userId = userStore.userId
	const generation = userStore.authGeneration
	focused.value = true
	try {
		const res = await getChallengeDetail({ id: focusId.value })
		if (userStore.userId !== userId || userStore.authGeneration !== generation) return
		if (res?.success && res.challenge) {
			activeItems.value = activeItems.value.filter((item) => item.id !== res.challenge.id)
			activeItems.value.unshift(res.challenge)
		}
	} catch (error) {
		// 聚焦失败不阻塞列表。
	}
}

onMounted(() => {
	const pages = getCurrentPages()
	const current = pages[pages.length - 1]
	const options = current?.$page?.options || current?.options || {}
	if (['received', 'sent', 'history'].includes(options.tab)) tab.value = options.tab
	if (options.focus) focusId.value = Number(options.focus) || 0
	fetchList({ force: true }).then(applyFocus)
})

onShow(() => {
	pageActive = true
	// 切号后必须立即为新账号重新读取；首次加载由 onMounted 负责。
	if (challengeState.value.authGeneration !== userStore.authGeneration ||
		historyState.value.authGeneration !== userStore.authGeneration) {
		fetchList({ force: true })
		return
	}
	// 包括空列表在内都要恢复权威状态；历史可能已被另一设备/对方改变，标脏待切回时重读。
	markHistoryDirty()
	if (!loading.value) fetchList({ force: true })
})
onHide(() => {
	pageActive = false
})
onUnload(() => {
	pageActive = false
})

const requireConfirm = (title, content, confirmText, action) => {
	uni.showModal({
		title,
		content,
		confirmText,
		confirmColor: '#DC2626',
		cancelText: '暂不',
		success: ({ confirm }) => { if (confirm && pageActive) action() }
	})
}

const showAcceptFailureFeedback = (res, identity, fallback = '接受失败') => {
	const gatePrompt = resolveVitalityGatePrompt(res)
	if (gatePrompt?.type === 'self_empty') {
		uni.showModal({
			title: gatePrompt.title,
			content: gatePrompt.message,
			confirmText: gatePrompt.confirmText,
			cancelText: '知道了',
			success: ({ confirm }) => {
				if (confirm && pageActive && isSameIdentity(identity)) uni.navigateTo({ url: '/subPages/user/vitalityCenter' })
			}
		})
	} else {
		const banTip = res?.ban_until ? `（${formatShortDateTime(res.ban_until)} 解禁）` : ''
		uni.showToast({ title: `${gatePrompt?.message || res?.message || fallback}${banTip}`, icon: 'none' })
	}
}

const handleAccept = (item) => {
	if (acting.value) return
	acting.value = true
	const identity = readIdentity()
	acceptChallenge({ challenge_id: item.id }).then((res) => {
		if (!isSameIdentity(identity)) return
		if (res?.success) {
			markActivityDirty()
			if (!pageActive) return
			uni.showToast({ title: '已接受，双方进入后正式开局', icon: 'none' })
			uni.navigateTo({ url: `/subPages/match/challengeWaiting?challenge_id=${res.challenge_id || item.id}` })
			fetchList({ force: true })
			return
		}
		if (res?.need_confirm_close_own && res.pending_challenge_id > 0) {
			if (!pageActive) return
			uni.showModal({
				title: '接受这个约球？',
				content: '接受后会自动关闭你已发出的邀请。',
				confirmText: '确认接受',
				cancelText: '暂不接受',
				success: ({ confirm }) => {
					if (!confirm || !pageActive || acting.value || !isSameIdentity(identity)) return
					acting.value = true
					acceptChallenge({ challenge_id: item.id, confirm_close_own_pending: true }).then((retry) => {
						if (!isSameIdentity(identity)) return
						if (retry?.success) {
							markActivityDirty()
							if (!pageActive) return
							uni.showToast({ title: '已接受', icon: 'success' })
							uni.navigateTo({ url: `/subPages/match/challengeWaiting?challenge_id=${retry.challenge_id || item.id}` })
							fetchList({ force: true })
						} else {
							if (!pageActive) return
							showAcceptFailureFeedback(retry, identity)
						}
					}).catch(() => {
						if (pageActive && isSameIdentity(identity)) uni.showToast({ title: '操作失败', icon: 'none' })
					}).finally(() => {
						acting.value = false
					})
				}
			})
			return
		}
		if (res?.type_conflict) {
			if (!pageActive) return
			uni.showModal({
				title: '约球类型不同',
				content: res.message || '你们发起的约球类型不同，可先取消已发出的邀请再接受。',
				confirmText: '查看邀请',
				cancelText: '知道了',
				success: ({ confirm }) => {
					if (confirm && pageActive && isSameIdentity(identity)) {
						tab.value = 'sent'
					}
				}
			})
			return
		}
		if (res?.match_id > 0) {
			if (!pageActive) return
			uni.navigateTo({ url: `/subPages/match/playing?match_id=${res.match_id}` })
			return
		}
		if (!pageActive) return
		showAcceptFailureFeedback(res, identity)
	}).catch(() => {
		if (pageActive && isSameIdentity(identity)) uni.showToast({ title: '操作失败', icon: 'none' })
	}).finally(() => {
		acting.value = false
	})
}

const handleReject = (item) => {
	if (acting.value) return
	acting.value = true
	const identity = readIdentity()
	rejectChallenge({ challenge_id: item.id }).then((res) => {
		if (!isSameIdentity(identity)) return
		if (res?.success) {
			markActivityDirty()
			if (!pageActive) return
			uni.showToast({ title: '已拒绝', icon: 'none' })
			fetchList({ force: true })
		} else {
			if (!pageActive) return
			uni.showToast({ title: res?.message || '操作失败', icon: 'none' })
		}
	}).catch(() => {
		if (pageActive && isSameIdentity(identity)) uni.showToast({ title: '操作失败', icon: 'none' })
	}).finally(() => {
		acting.value = false
	})
}

const handleCancel = (item) => {
	if (acting.value) return
	const identity = readIdentity()
	requireConfirm('取消本次约球？', '取消后需要重新邀约才能再打。', '取消约球', () => {
		if (acting.value || !isSameIdentity(identity)) return
		acting.value = true
		cancelChallenge({ challenge_id: item.id }).then((res) => {
			if (!isSameIdentity(identity)) return
			if (res?.success) {
				markActivityDirty()
				if (!pageActive) return
				uni.showToast({ title: '约球已取消', icon: 'none' })
				fetchList({ force: true })
			} else if (res?.match_id > 0) {
				if (!pageActive) return
				uni.navigateTo({ url: `/subPages/match/playing?match_id=${res.match_id}` })
			} else {
				if (!pageActive) return
				uni.showToast({ title: res?.message || '操作失败', icon: 'none' })
			}
		}).catch(() => {
			if (pageActive && isSameIdentity(identity)) uni.showToast({ title: '操作失败', icon: 'none' })
		}).finally(() => {
			acting.value = false
		})
	})
}

const handleAbandon = (item) => {
	if (acting.value) return
	const identity = readIdentity()
	requireConfirm('放弃本次约球？', '对方将退出等待，约球结束。不会产生比赛和战绩。', '确认放弃', () => {
		if (acting.value || !isSameIdentity(identity)) return
		acting.value = true
		abandonChallenge({ challenge_id: item.id }).then((res) => {
			if (!isSameIdentity(identity)) return
			if (res?.success) {
				markActivityDirty()
				if (!pageActive) return
				uni.showToast({ title: '本次约球已结束', icon: 'none' })
				fetchList({ force: true })
			} else if (res?.match_id > 0) {
				markActivityDirty()
				if (!pageActive) return
				uni.navigateTo({ url: `/subPages/match/playing?match_id=${res.match_id}` })
			} else {
				if (!pageActive) return
				uni.showToast({ title: res?.message || '操作失败', icon: 'none' })
				fetchList({ force: true })
			}
		}).catch(() => {
			if (pageActive && isSameIdentity(identity)) uni.showToast({ title: '操作失败', icon: 'none' })
		}).finally(() => {
			acting.value = false
		})
	})
}

const openWaiting = (item) => {
	uni.navigateTo({ url: `/subPages/match/challengeWaiting?challenge_id=${item.id}` })
}

const openMatch = (item) => {
	if (!item.match_id) return
	uni.navigateTo({ url: `/subPages/match/playing?match_id=${item.match_id}` })
}

const openDetail = (item) => {
	if (item.status === 1 || item.status === 6) {
		openWaiting(item)
	}
}

const rematch = (item) => {
	const opponent = opponentOf(item)
	const query = [
		`opponent_id=${opponent.id}`,
		`opponent_name=${encodeURIComponent(opponent.nickname || '')}`,
		`opponent_avatar=${encodeURIComponent(opponent.avatar || '')}`,
		`game_type=${item.game_type || 0}`,
		`match_mode=${item.match_mode === 'practice' ? 'practice' : 'ranked'}`
	]
	uni.navigateTo({ url: `/subPages/match/challengeCompose?${query.join('&')}` })
}

const openCompose = () => {
	uni.navigateTo({ url: '/subPages/match/challengeCompose' })
}
</script>

<style lang="scss" scoped>
/* 顶部用 padding 而非首个子元素的 margin，避免外边距塌陷露出导航栏下的窗口底色。 */
.challenges-page {
	min-height: 100vh;
	box-sizing: border-box;
	background: #F7F4EC;
	padding-top: 20rpx;
	padding-bottom: calc(32rpx + env(safe-area-inset-bottom));
}
.page-tip {
	margin: 0 24rpx;
	padding: 18rpx 22rpx;
	border-radius: 22rpx;
	border: 1rpx solid rgba(224, 174, 18, 0.24);
	background: #FCF8EA;
	display: flex;
	align-items: flex-start;
	gap: 12rpx;
	box-sizing: border-box;

	text {
		font-size: 24rpx;
		line-height: 1.6;
		color: #6E6242;
	}
}
.tab-bar {
	display: flex;
	gap: 8rpx;
	margin: 22rpx 24rpx 0;
	background: #EFEAE0;
	border-radius: 22rpx;
	padding: 8rpx;
	box-sizing: border-box;

	.tab-item {
		flex: 1;
		height: 64rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		gap: 8rpx;
		border-radius: 16rpx;
		box-sizing: border-box;

		.tab-label {
			font-size: 26rpx;
			font-weight: 500;
			color: #6E6242;
		}

		&.active {
			background: #FFFFFF;
			box-shadow: 0 4rpx 14rpx rgba(35, 28, 11, 0.07);

			.tab-label {
				color: #231C0B;
				font-weight: 600;
			}
		}

		.tab-badge {
			display: flex;
			align-items: center;
			justify-content: center;
			min-width: 32rpx;
			height: 32rpx;
			padding: 0 10rpx;
			border-radius: 999rpx;
			box-sizing: border-box;
			background: #EF4444;

			text {
				color: #ffffff;
				font-size: 20rpx;
				font-weight: 700;
				line-height: 1;
			}
		}
	}
}
.loading-state {
	display: flex;
	flex-direction: column;
	align-items: center;
	gap: 16rpx;
	padding: 120rpx 0;
}
.loading-text {
	font-size: 26rpx;
	color: #9A8C67;
}
.challenge-list {
	margin: 20rpx 24rpx 0;
	display: flex;
	flex-direction: column;
	gap: 20rpx;
}
.history-refresh-error {
	padding: 16rpx 20rpx;
	border-radius: 16rpx;
	background: rgba(239, 68, 68, 0.10);

	text {
		font-size: 24rpx;
		color: var(--ui-danger);
	}
}
.challenge-card {
	background: #ffffff;
	border: 1rpx solid #E9E2CF;
	border-radius: 24rpx;
	padding: 26rpx;
	box-sizing: border-box;
}
.card-top {
	display: flex;
	align-items: center;
	gap: 20rpx;
}
.challenge-avatar {
	flex-shrink: 0;
}
.challenge-info {
	flex: 1;
	min-width: 0;
	display: flex;
	flex-direction: column;
	gap: 6rpx;

	.challenge-name {
		font-size: 30rpx;
		font-weight: 500;
		color: #231C0B;
		overflow: hidden;
		text-overflow: ellipsis;
		white-space: nowrap;
	}
	.challenge-game {
		font-size: 24rpx;
		color: #9A8C67;
	}
	.challenge-time {
		font-size: 24rpx;
		color: #9A8C67;
	}
}
.challenge-status {
	flex-shrink: 0;
	padding: 8rpx 20rpx;
	border-radius: 999rpx;
	background: #FAF8F2;

	text {
		font-size: 22rpx;
		color: #9A8C67;
	}

	&.status-0 {
		background: rgba(249, 115, 22, 0.12);

		text {
			color: #F97316;
		}
	}
	&.status-1 {
		background: rgba(59, 130, 246, 0.12);

		text {
			color: #3B82F6;
		}
	}
	&.status-6 {
		background: rgba(24, 176, 91, 0.12);

		text {
			color: #18B05B;
		}
	}
}
.challenge-message {
	margin-top: 18rpx;
	padding: 16rpx 20rpx;
	border-radius: 14rpx;
	background: #FAF8F2;

	text {
		font-size: 24rpx;
		color: #6E6242;
	}
}
.card-actions {
	margin-top: 20rpx;
	display: flex;
	gap: 16rpx;

	.action-btn {
		flex: 1;
		height: 76rpx;
		line-height: 76rpx;
		border-radius: 18rpx;
		text-align: center;
		margin: 0;
		padding: 0;
		box-sizing: border-box;

		&::after {
			display: none;
		}

		text {
			font-size: 26rpx;
		}

		&[disabled] {
			opacity: 0.5;
		}
	}
	.accept-btn {
		background: #E0AE12;
		color: var(--ui-brand-on-primary);

		text {
			color: var(--ui-brand-on-primary);
			font-weight: 600;
		}

		&[disabled] {
			background: #E0AE12;
			color: var(--ui-brand-on-primary);
		}
	}
	.ghost-btn {
		background: #FAF8F2;
		border: 1rpx solid #E9E2CF;
		color: #6E6242;

		text {
			color: #6E6242;
		}

		&[disabled] {
			background: #FAF8F2;
			border-color: #E9E2CF;
			color: #6E6242;
		}
	}
}
.load-more {
	padding: 20rpx 0;
	text-align: center;

	text {
		font-size: 26rpx;
		color: #9A8C67;
	}

	&.load-more-error text {
		color: var(--ui-danger);
	}
}
.empty-state {
	display: flex;
	flex-direction: column;
	align-items: center;
	padding: 96rpx 48rpx 48rpx;
	box-sizing: border-box;
	text-align: center;

	.empty-vs-row {
		display: flex;
		align-items: center;
		justify-content: center;
		gap: 24rpx;
		margin-bottom: 36rpx;
	}

	.vs-slot {
		display: flex;
		align-items: center;
		justify-content: center;
		width: 104rpx;
		height: 104rpx;
		border-radius: 50%;
		box-sizing: border-box;

		&.is-me {
			background: rgba(224, 174, 18, 0.12);
			border: 1rpx solid rgba(224, 174, 18, 0.24);

			text {
				font-size: 30rpx;
				font-weight: 700;
				color: var(--ui-brand-strong);
			}
		}

		&.is-pending {
			border: 3rpx dashed #9A8C67;
			opacity: 0.7;

			text {
				font-size: 36rpx;
				font-weight: 600;
				color: #9A8C67;
			}
		}
	}

	.vs-badge {
		font-size: 26rpx;
		font-weight: 800;
		letter-spacing: 2rpx;
		color: var(--ui-brand-strong);
	}

	.empty-text,
	.empty-title {
		font-size: 32rpx;
		font-weight: 600;
		color: #231C0B;
	}

	.empty-desc {
		margin-top: 12rpx;
		font-size: 26rpx;
		line-height: 1.5;
		color: #6E6242;
	}

	.empty-cta-btn {
		height: 72rpx;
		line-height: 72rpx;
		margin: 40rpx 0 0;
		padding: 0 40rpx;
		border-radius: 999rpx;
		background: #E0AE12;
		color: var(--ui-brand-on-primary);
		font-size: 26rpx;
		font-weight: 600;

		&::after {
			display: none;
		}
	}

	.retry-btn {
		margin: 16rpx 0 0;
		height: 76rpx;
		line-height: 76rpx;
		padding: 0 60rpx;
		border-radius: 999rpx;
		background: #E0AE12;
		color: var(--ui-brand-on-primary);
		font-size: 26rpx;
		font-weight: 600;

		&::after {
			display: none;
		}
	}
}
.challenges-page.dark-mode {
	background: #141109;

	.page-tip {
		background: rgba(224, 174, 18, 0.08);
		border-color: rgba(240, 197, 66, 0.16);

		text {
			color: #D7C89B;
		}
	}
	.tab-bar {
		background: #1A150B;
		border: 1rpx solid rgba(255, 247, 225, 0.06);
	}
	.challenge-card {
		background: #1E180D;
		border-color: rgba(240, 197, 66, 0.10);
	}
	.tab-bar .tab-item {
		.tab-label {
			color: #9F926E;
		}

		&.active {
			background: #2B2314;
			border: 1rpx solid rgba(240, 197, 66, 0.22);
			box-shadow: 0 4rpx 18rpx rgba(0, 0, 0, 0.32);

			.tab-label {
				color: #F0C542;
			}
		}
	}
	.challenge-message {
		background: #241D10;

		text {
			color: #D7C89B;
		}
	}
	.challenge-info {
		.challenge-name {
			color: #FFF7E1;
		}
		.challenge-game,
		.challenge-time {
			color: #9F926E;
		}
	}
	.history-refresh-error {
		background: rgba(239, 68, 68, 0.16);

		text {
			color: var(--ui-danger);
		}
	}
	.challenge-status {
		background: #241D10;

		text {
			color: #9F926E;
		}

		&.status-0 {
			background: rgba(249, 115, 22, 0.18);

			text {
				color: #F97316;
			}
		}
		&.status-1 {
			background: rgba(96, 165, 250, 0.16);

			text {
				color: #60A5FA;
			}
		}
		&.status-6 {
			background: rgba(34, 197, 94, 0.16);

			text {
				color: #22C55E;
			}
		}
	}
	.card-actions .ghost-btn {
		background: #241D10;
		border-color: #3A2E16;
		color: #D7C89B;

		text {
			color: #D7C89B;
		}

		&[disabled] {
			background: #241D10;
			border-color: #3A2E16;
			color: #D7C89B;
		}
	}
	.empty-state {
		.vs-slot.is-me {
			background: rgba(224, 174, 18, 0.16);
			border-color: rgba(240, 197, 66, 0.22);

			text {
				color: #F0C542;
			}
		}

		.vs-slot.is-pending {
			border-color: #9F926E;

			text {
				color: #9F926E;
			}
		}

		.vs-badge {
			color: #F0C542;
		}

		.empty-text,
		.empty-title {
			color: #FFF7E1;
		}

		.empty-desc {
			color: #D7C89B;
		}
	}
	.loading-text,
	.load-more text {
		color: #9F926E;
	}
	.load-more.load-more-error text {
		color: var(--ui-danger);
	}
}
</style>
