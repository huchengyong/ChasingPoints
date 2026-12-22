<template>
	<view class="h2h-record-container" :class="{ 'dark-mode': isDarkMode }">
		<view class="h2h-summary-card" v-if="showSummaryCard">
			<view class="avatar-group">
				<view class="avatar-section">
					<image
						v-if="subjectAvatar"
						class="avatar"
						:src="subjectAvatar"
						mode="aspectFill"
					/>
					<view v-else class="avatar-placeholder">
						<text class="avatar-text">{{ getAvatarText(routeViewModel.subjectName) }}</text>
					</view>
					<text class="name">{{ routeViewModel.subjectName }}</text>
				</view>
				<view class="vs-section">
					<text class="vs-text">VS</text>
				</view>
				<view class="avatar-section">
					<image
						v-if="opponentData.avatar"
						class="avatar"
						:src="opponentData.avatar"
						mode="aspectFill"
					/>
					<view v-else class="avatar-placeholder">
						<text class="avatar-text">{{ getAvatarText(opponentData.name) }}</text>
					</view>
					<view class="name-row">
						<text class="name">{{ opponentData.name }}</text>
						<text v-if="routeViewModel.isOpponentMe" class="me-badge">我</text>
					</view>
				</view>
			</view>

			<view class="hero-copy">
				<text class="hero-title">{{ heroViewModel.title }}</text>
				<text v-if="heroViewModel.subtitle" class="hero-subtitle">{{ heroViewModel.subtitle }}</text>
			</view>

			<view class="total-score">
				<text class="score-text">{{ heroViewModel.scoreText }}</text>
			</view>

			<view class="badge-list">
				<view class="badge-chip" v-for="badge in heroViewModel.badges" :key="badge">
					<text class="badge-text">{{ badge }}</text>
				</view>
			</view>

			<view class="stats-grid">
				<view class="stat-item">
					<text class="stat-label">总场次</text>
					<text class="stat-value">{{ statsData.totalMatches }}</text>
				</view>
				<view class="stat-item">
					<text class="stat-label">平均分差</text>
					<text class="stat-value">{{ statsData.avgScoreDiff > 0 ? '+' : '' }}{{ statsData.avgScoreDiff.toFixed(1) }}</text>
				</view>
				<view class="stat-item">
					<text class="stat-label">最长连胜</text>
					<text class="stat-value">{{ statsData.maxWinStreak }}</text>
				</view>
			</view>
		</view>

		<view class="hidden-wrapper" v-if="h2hHidden">
			<uni-icons type="locked" size="52" :color="isDarkMode ? '#9F926E' : '#9A8C67'"></uni-icons>
			<text class="hidden-title">{{ hiddenEmptyState.title }}</text>
			<text v-if="hiddenEmptyState.description" class="hidden-desc">{{ hiddenEmptyState.description }}</text>
		</view>

		<view class="loading-wrapper" v-else-if="pageStatus === 'loading'">
			<uni-icons type="spinner-cycle" size="40" :color="isDarkMode ? '#9F926E' : '#9A8C67'"></uni-icons>
			<text class="loading-text">加载中...</text>
		</view>

		<view class="error-wrapper" v-else-if="pageStatus === 'error'">
			<uni-icons type="info-filled" size="52" :color="isDarkMode ? '#9F926E' : '#9A8C67'"></uni-icons>
			<text class="error-text">{{ h2hPageError?.title || '交锋数据加载失败' }}</text>
			<text class="error-desc">{{ h2hPageError?.description || loadErrorMessage }}</text>
			<button class="retry-btn" @click="handleH2HErrorAction">
				<text>{{ h2hPageError?.actionText || '重新加载' }}</text>
			</button>
		</view>

		<view class="history-section" v-else>
			<view class="history-section-header">
				<text class="history-section-title">比赛历史</text>
				<view class="history-month-row">
					<button class="history-month-button" aria-label="上个月" @click="shiftHistoryMonth(-1)">
						<uni-icons type="left" size="18" :color="isDarkMode ? '#D7C89B' : '#6E6242'"></uni-icons>
					</button>
					<text class="history-month-text">{{ calendarViewModel.title }}</text>
					<button class="history-month-button" aria-label="下个月" @click="shiftHistoryMonth(1)">
						<uni-icons type="right" size="18" :color="isDarkMode ? '#D7C89B' : '#6E6242'"></uni-icons>
					</button>
				</view>
				<view class="history-view-switch">
					<button
						class="history-view-button"
						:class="{ active: historyViewMode === 'calendar' }"
						:aria-pressed="historyViewMode === 'calendar'"
						@click="setHistoryViewMode('calendar')"
					>
						<text>月历</text>
					</button>
					<button
						class="history-view-button"
						:class="{ active: historyViewMode === 'list' }"
						:aria-pressed="historyViewMode === 'list'"
						@click="setHistoryViewMode('list')"
					>
						<text>列表</text>
					</button>
				</view>
			</view>
			<view class="error-banner" v-if="pageStatus === 'partial'">
				<text class="error-banner-text">{{ loadErrorMessage || '部分数据加载失败，先展示已获取内容' }}</text>
				<text class="error-banner-link" @click="fetchData">重新加载</text>
			</view>

			<view class="h2h-calendar-card" v-if="historyViewMode === 'calendar'">
				<view class="calendar-week-row">
					<text class="calendar-weekday" v-for="weekday in calendarViewModel.weekdays" :key="weekday">{{ weekday }}</text>
				</view>
				<view class="calendar-grid">
					<view
						v-for="cell in calendarViewModel.cells"
						:key="cell.dateKey"
						class="calendar-day"
						:class="{ outside: !cell.isCurrentMonth, active: cell.hasMatches }"
						:aria-label="getCalendarCellAriaLabel(cell)"
					>
						<text class="calendar-date">{{ cell.day }}</text>
						<view class="calendar-results" v-if="cell.isCurrentMonth && cell.hasMatches">
							<view class="calendar-result-line win" v-if="cell.winCount > 0">
								<view class="calendar-result-dot win"></view>
								<text class="calendar-result-count">胜{{ cell.winCount }}</text>
							</view>
							<view class="calendar-result-line lose" v-if="cell.lossCount > 0">
								<view class="calendar-result-dot lose"></view>
								<text class="calendar-result-count">负{{ cell.lossCount }}</text>
							</view>
							<view class="calendar-result-line draw" v-if="cell.drawCount > 0">
								<view class="calendar-result-dot draw"></view>
								<text class="calendar-result-count">平{{ cell.drawCount }}</text>
							</view>
						</view>
					</view>
				</view>
				<view class="calendar-legend">
					<view class="calendar-legend-item">
						<view class="calendar-result-dot win"></view>
						<text>胜</text>
					</view>
					<view class="calendar-legend-item">
						<view class="calendar-result-dot lose"></view>
						<text>负</text>
					</view>
					<view class="calendar-legend-item">
						<view class="calendar-result-dot draw"></view>
						<text>平</text>
					</view>
				</view>
			</view>

			<view class="history-list-panel" v-else>
				<view class="empty-wrapper compact" v-if="matchCards.length === 0">
					<text class="empty-text">本月暂无对局记录</text>
				</view>

				<view v-else>
					<view
						class="history-item"
						:class="getResultClass(item.result)"
						v-for="item in matchCards"
						:key="item.id"
						@click="goToMatchDetail(item.id)"
					>
						<view class="item-left">
							<text class="match-date">{{ formatMatchDate(item.dateText) }}</text>
							<text class="game-type">{{ item.gameTypeText }}</text>
							<view class="match-tags" v-if="item.tags.length > 0">
								<text class="match-tag" v-for="tag in item.tags" :key="tag">{{ tag }}</text>
							</view>
						</view>
						<view class="item-right">
							<text class="score">{{ item.scoreText }}</text>
							<view class="result-wrapper">
								<text class="result-text" :class="getResultClass(item.result)">{{ item.resultText }}</text>
								<text class="diff-text">{{ item.diffText }}</text>
							</view>
							<uni-icons type="right" size="20" :color="isDarkMode ? '#9F926E' : '#9A8C67'"></uni-icons>
						</view>
					</view>

					<view class="load-more" v-if="matchCards.length > 0">
						<text v-if="isLoadingMore" class="load-more-text">加载中...</text>
						<text v-else-if="!hasMore" class="load-more-text">没有更多了</text>
					</view>
				</view>
			</view>
		</view>

		<view class="action-bar" v-if="showSummaryCard && !routeViewModel.isTargetMode">
			<button class="primary-action-btn" @click="openPrimaryAction">
				<text>{{ heroViewModel.primaryActionText }}</text>
			</button>
		</view>
	</view>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { onLoad, onReachBottom, onShow } from '@dcloudio/uni-app'
import { usePageTheme } from '@/utils/page-theme.js'
import { useUserStore } from '@/store/user.js'
import { useUserDataInvalidationStore } from '@/store/userDataInvalidation.js'
import { getH2HHistory, getH2HOverview } from '@/api/match.js'
import { formatRelativeTime, parseDateTime } from '@/utils/format.js'
import {
	buildH2HCalendarViewModel,
	buildH2HHeroViewModel,
	buildH2HMatchCards,
	resolveH2HPageStatus,
	shouldShowH2HSummaryCard
} from '@/utils/h2h-view-model.js'
import {
	buildH2HHistoryParams,
	buildH2HCurrentMonthKey,
	buildH2HMonthDateRange,
	buildH2HLoadFailureAction,
	buildH2HViewModel,
	H2H_HIDDEN_EMPTY_STATE,
	isH2HHiddenResponse,
	normalizeH2HRecordOptions,
	shiftH2HMonthKey,
	shouldApplyH2HHistoryResponse
} from '@/utils/h2h-record.js'
import {
	ASYNC_PAGE_STATUS,
	beginAsyncPageLoad,
	createAsyncPageState,
	getAsyncPageRequest,
	rejectAsyncPageLoad,
	resolveAsyncPageErrorFeedback,
	resolveAsyncPageLoad
} from '@/utils/async-page-state.js'
import { createRequestError } from '@/utils/request-errors.js'

const { isDarkMode } = usePageTheme()
const userStore = useUserStore()
const userDataInvalidationStore = useUserDataInvalidationStore()

const isLoadingMore = ref(false)
const hasMore = ref(true)
const hasHandledTargetLoadFailure = ref(false)
const statsLoaded = ref(false)
const historyLoaded = ref(false)
const loadErrorMessage = ref('')
const isOverviewLoading = ref(false)
const h2hHidden = ref(false)
const hiddenEmptyState = H2H_HIDDEN_EMPTY_STATE
const h2hState = ref(createAsyncPageState({
	authGeneration: userStore.authGeneration,
	data: []
}))
const latestHistoryRequestId = ref(0)
const requestedIdentityKey = ref('')
const requestedH2HScopeVersion = ref(0)
const loadedIdentityKey = ref('')
const loadedH2HScopeVersion = ref(0)

const opponentId = ref(0)
const opponentName = ref('')
const myAvatar = ref('')
const targetUserId = ref(0)
const targetName = ref('')
const targetAvatar = ref('')
const historyViewMode = ref('calendar')
const selectedMonthKey = ref(buildH2HCurrentMonthKey())

const opponentData = reactive({
	id: 0,
	name: '',
	avatar: ''
})

const statsData = reactive({
	totalMatches: 0,
	myWins: 0,
	opponentWins: 0,
	winRate: 0,
	avgScoreDiff: 0,
	maxWinStreak: 0
})

const historyList = ref([])
const summaryHistory = ref([])
const calendarHistory = ref([])
const currentPage = ref(1)
const pageSize = 20
const total = ref(0)

const currentReadIdentity = () => ({
	userId: userStore.userId,
	authGeneration: userStore.authGeneration
})

const currentIdentityKey = () => {
	const identity = currentReadIdentity()
	return `${identity.userId}:${identity.authGeneration}`
}

const routeViewModel = computed(() => buildH2HViewModel({
	targetUserId: targetUserId.value,
	targetName: targetName.value,
	opponentId: opponentId.value || opponentData.id,
	currentUserId: userStore.userId,
	opponentName: opponentData.name || opponentName.value
}))

const subjectAvatar = computed(() => (
	targetUserId.value > 0 ? targetAvatar.value : myAvatar.value
))

const heroViewModel = computed(() => buildH2HHeroViewModel({
	stats: {
		total_matches: statsData.totalMatches,
		my_wins: statsData.myWins,
		opponent_wins: statsData.opponentWins,
		avg_score_diff: statsData.avgScoreDiff,
		max_win_streak: statsData.maxWinStreak
	},
	opponent: {
		name: opponentData.name || opponentName.value,
		avatar: opponentData.avatar || ''
	},
	history: summaryHistory.value,
	subjectName: routeViewModel.value.subjectName,
	subjectAvatar: subjectAvatar.value
}))

const calendarSourceHistory = computed(() => (
	calendarHistory.value.length > 0 ? calendarHistory.value : summaryHistory.value
))
const calendarViewModel = computed(() => buildH2HCalendarViewModel(calendarSourceHistory.value, {
	monthKey: selectedMonthKey.value
}))
const hasCalendarMatches = computed(() => calendarViewModel.value.cells.some((cell) => cell.hasMatches))
const matchCards = computed(() => buildH2HMatchCards(historyList.value))
const pageStatus = computed(() => resolveH2HPageStatus({
	statsLoaded: statsLoaded.value,
	historyLoaded: historyLoaded.value,
	totalMatches: statsData.totalMatches,
	historyLength: calendarHistory.value.length || historyList.value.length,
	hasError: h2hState.value.status === ASYNC_PAGE_STATUS.ERROR || Boolean(loadErrorMessage.value)
}))
const h2hPageError = computed(() => (
	h2hState.value.status === ASYNC_PAGE_STATUS.ERROR
		? resolveAsyncPageErrorFeedback(h2hState.value.error, { resource: '交锋数据' })
		: null
))
const showSummaryCard = computed(() => shouldShowH2HSummaryCard({
	pageStatus: pageStatus.value,
	statsLoaded: statsLoaded.value
}))
onLoad((options) => {
	const normalized = normalizeH2HRecordOptions(options)
	targetUserId.value = normalized.targetUserId
	targetName.value = normalized.targetName
	targetAvatar.value = normalized.targetAvatar
	opponentId.value = normalized.opponentId
	opponentName.value = normalized.opponentName

	uni.setNavigationBarTitle({
		title: buildH2HViewModel({
			targetUserId: normalized.targetUserId,
			targetName: normalized.targetName,
			opponentName: normalized.opponentName
		}).navigationTitle
	})
})

onMounted(() => {
	loadUserInfo()
	if (userStore.isLoggedIn && userStore.userId) fetchData()
})

onShow(() => {
	if (!userStore.isLoggedIn || !userStore.userId) return
	const identityKey = currentIdentityKey()
	const scopeVersion = userDataInvalidationStore.versionOf('h2h')
	if (requestedIdentityKey.value !== identityKey || requestedH2HScopeVersion.value !== scopeVersion || (!isOverviewLoading.value && (loadedIdentityKey.value !== identityKey || loadedH2HScopeVersion.value !== scopeVersion))) {
		fetchData()
	}
})

onReachBottom(() => {
	onLoadMore()
})

const loadUserInfo = () => {
	if (userStore.userInfo && userStore.userInfo.avatar) {
		myAvatar.value = userStore.userInfo.avatar
	}
}

const handleTargetLoadFailure = (error) => {
	if (hasHandledTargetLoadFailure.value) {
		return true
	}

	const action = buildH2HLoadFailureAction({
		targetUserId: targetUserId.value,
		error
	})

	if (!action) {
		return false
	}

	hasHandledTargetLoadFailure.value = true
	uni.showToast({
		title: action.toastMessage,
		icon: 'none'
	})

	if (action.shouldNavigateBack && getCurrentPages().length > 1) {
		setTimeout(() => {
			uni.navigateBack()
		}, 1200)
	}

	return true
}

const buildH2HParams = (page = 1) => {
	const range = buildH2HMonthDateRange(selectedMonthKey.value)
	return buildH2HHistoryParams({
		targetUserId: targetUserId.value,
		opponentId: opponentId.value,
		fallbackOpponentId: opponentData.id,
		opponentName: opponentData.name || opponentName.value,
		page,
		pageSize,
		result: 0,
		startAt: range?.startAt || '',
		endAt: range?.endAt || ''
	})
}

const applyOverviewStats = (stats = {}) => {
	statsData.totalMatches = stats.total_matches || 0
	statsData.myWins = stats.my_wins || 0
	statsData.opponentWins = stats.opponent_wins || 0
	statsData.winRate = stats.win_rate || 0
	statsData.avgScoreDiff = stats.avg_score_diff || 0
	statsData.maxWinStreak = stats.max_win_streak || 0
}

const fetchData = async () => {
	const requestId = latestHistoryRequestId.value + 1
	const requestIdentityKey = currentIdentityKey()
	const requestScopeVersion = userDataInvalidationStore.versionOf('h2h')
	const nextState = beginAsyncPageLoad(h2hState.value, {
		authGeneration: userStore.authGeneration,
		emptyData: []
	})
	const pageRequest = getAsyncPageRequest(nextState)
	latestHistoryRequestId.value = requestId
	requestedIdentityKey.value = requestIdentityKey
	requestedH2HScopeVersion.value = requestScopeVersion
	isOverviewLoading.value = true
	if (loadedIdentityKey.value && loadedIdentityKey.value !== requestIdentityKey) {
		applyOverviewStats()
		historyList.value = []
		summaryHistory.value = []
		calendarHistory.value = []
		total.value = 0
	}
	h2hState.value = nextState
	statsLoaded.value = false
	historyLoaded.value = false
	h2hHidden.value = false
	loadErrorMessage.value = ''
	currentPage.value = 1
	hasMore.value = true
	try {
		const res = await getH2HOverview(buildH2HParams(1))
		if (!shouldApplyH2HHistoryResponse({ requestId, latestRequestId: latestHistoryRequestId.value }) || currentIdentityKey() !== requestIdentityKey || h2hState.value.requestId !== pageRequest.requestId || h2hState.value.authGeneration !== pageRequest.authGeneration) return
		if (!res?.success) {
			throw createRequestError({ message: res?.message || '交锋数据加载失败', category: 'business' })
		}
		// 对方隐藏战绩是正常业务结果：不展示统计与列表，也不当作加载失败。
		if (isH2HHiddenResponse(res)) {
			h2hHidden.value = true
			applyOverviewStats()
			historyList.value = []
			summaryHistory.value = []
			calendarHistory.value = []
			total.value = 0
			hasMore.value = false
			loadedIdentityKey.value = requestIdentityKey
			loadedH2HScopeVersion.value = requestScopeVersion
			h2hState.value = resolveAsyncPageLoad(h2hState.value, pageRequest, { data: [] })
			return
		}
		if (res.opponent) {
			opponentData.id = res.opponent.id || 0
			opponentData.name = res.opponent.name || opponentName.value
			opponentData.avatar = res.opponent.avatar || ''
		} else {
			opponentData.name = opponentName.value
		}
		if (res.availability?.stats !== false) {
			applyOverviewStats(res.stats)
			statsLoaded.value = true
		}
		if (res.availability?.history !== false) {
			const list = res.list || []
			total.value = res.total || 0
			historyList.value = list
			summaryHistory.value = list
			calendarHistory.value = list
			hasMore.value = Boolean(res.has_more) || historyList.value.length < total.value
			historyLoaded.value = true
		}
		if (!statsLoaded.value || !historyLoaded.value) {
			loadErrorMessage.value = '部分交锋数据加载失败'
		}
		loadedIdentityKey.value = requestIdentityKey
		loadedH2HScopeVersion.value = requestScopeVersion
		h2hState.value = resolveAsyncPageLoad(h2hState.value, pageRequest, {
			data: historyList.value,
			isEmpty: () => false
		})
	} catch (error) {
		if (!shouldApplyH2HHistoryResponse({ requestId, latestRequestId: latestHistoryRequestId.value }) || currentIdentityKey() !== requestIdentityKey) return
		const previousState = h2hState.value
		h2hState.value = rejectAsyncPageLoad(h2hState.value, pageRequest, error)
		if (h2hState.value === previousState) return
		opponentData.name = opponentName.value
		loadErrorMessage.value = error?.message || '交锋数据加载失败'
		handleTargetLoadFailure(error)
	} finally {
		if (shouldApplyH2HHistoryResponse({ requestId, latestRequestId: latestHistoryRequestId.value }) && currentIdentityKey() === requestIdentityKey) {
			isOverviewLoading.value = false
		}
	}
}

const fetchNextHistory = async () => {
	if (isLoadingMore.value || !hasMore.value || h2hHidden.value) return
	const requestId = latestHistoryRequestId.value + 1
	const requestIdentityKey = currentIdentityKey()
	const nextState = beginAsyncPageLoad(h2hState.value, {
		authGeneration: userStore.authGeneration,
		emptyData: []
	})
	const pageRequest = getAsyncPageRequest(nextState)
	latestHistoryRequestId.value = requestId
	h2hState.value = nextState
	const nextPage = currentPage.value + 1
	isLoadingMore.value = true
	try {
		const res = await getH2HHistory(buildH2HParams(nextPage))
		if (!shouldApplyH2HHistoryResponse({ requestId, latestRequestId: latestHistoryRequestId.value }) || currentIdentityKey() !== requestIdentityKey || h2hState.value.requestId !== pageRequest.requestId || h2hState.value.authGeneration !== pageRequest.authGeneration) return
		if (!res?.success) throw createRequestError({ message: res?.message || '加载更多交锋历史失败', category: 'business' })
		const list = res.list || []
		currentPage.value = nextPage
		total.value = res.total || total.value
		historyList.value = [...historyList.value, ...list]
		summaryHistory.value = historyList.value
		calendarHistory.value = historyList.value
		hasMore.value = historyList.value.length < total.value
		historyLoaded.value = true
		h2hState.value = resolveAsyncPageLoad(h2hState.value, pageRequest, {
			data: historyList.value,
			isEmpty: () => false
		})
	} catch (error) {
		if (!shouldApplyH2HHistoryResponse({ requestId, latestRequestId: latestHistoryRequestId.value }) || currentIdentityKey() !== requestIdentityKey) return
		const previousState = h2hState.value
		h2hState.value = rejectAsyncPageLoad(h2hState.value, pageRequest, error)
		if (h2hState.value === previousState) return
		loadErrorMessage.value = error?.message || '交锋历史加载失败'
	} finally {
		if (shouldApplyH2HHistoryResponse({ requestId, latestRequestId: latestHistoryRequestId.value }) && currentIdentityKey() === requestIdentityKey) {
			isLoadingMore.value = false
		}
	}
}

const handleH2HErrorAction = () => {
	if (h2hState.value.error?.category === 'permission' || h2hState.value.error?.category === 'not-found') {
		uni.navigateBack({ delta: 1 })
		return
	}
	fetchData()
}

const setHistoryViewMode = (mode) => {
	historyViewMode.value = mode
}

const shiftHistoryMonth = (offset) => {
	selectedMonthKey.value = shiftH2HMonthKey(selectedMonthKey.value, offset)
	fetchData()
}

const onLoadMore = () => {
	if (historyViewMode.value !== 'list') return
	fetchNextHistory()
}

const goToMatchDetail = (matchId) => {
	if (!matchId) return
	const subjectUserId = Number(targetUserId.value || userStore.userId || 0)
	uni.navigateTo({
		url: `/subPages/match/matchDetail?match_id=${matchId}&source=history&perspective_user_id=${subjectUserId}`
	})
}

const openPrimaryAction = () => {
	uni.navigateTo({
		url: '/subPages/social/challenges'
	})
}

const getAvatarText = (name) => {
	if (!name) return '?'
	return name.substring(0, 1).toUpperCase()
}

const getCalendarCellAriaLabel = (cell) => {
	if (!cell?.isCurrentMonth || !cell?.hasMatches) {
		return `${cell?.day || ''}日，无对局`
	}
	const drawPart = (cell.drawCount || 0) > 0 ? `${cell.drawCount}平` : ''
	return `${cell.day}日，${cell.winCount || 0}胜${cell.lossCount || 0}负${drawPart}`
}

const formatMatchDate = (dateStr) => {
	if (!dateStr) return ''
	const date = parseDateTime(dateStr)
	if (Number.isNaN(date.getTime())) return ''
	return `${date.getMonth() + 1}月${date.getDate()}日 · ${formatRelativeTime(dateStr)}`
}

const getResultClass = (result) => {
	switch (result) {
		case 1:
			return 'win'
		case 2:
			return 'lose'
		case 3:
			return 'draw'
		default:
			return ''
	}
}
</script>

<style lang="scss" scoped>
@import './h2hRecord.scss';
</style>
