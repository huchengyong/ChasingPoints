<template>
	<view class="venue-page" :class="{ 'dark-mode': isDarkMode }">
		<!-- 顶部无白色拼接块：位置行 + 等宽分段直接落在页面底色上 -->
		<view class="venue-top-area">
			<view class="location-row">
				<view class="location-left">
					<view class="location-pin-badge" :class="{ muted: isLocationMissing }">
						<uni-icons
							type="location-filled"
							size="14"
							:color="isLocationMissing ? mutedIconColor : brandStrongColor"
						></uni-icons>
					</view>
					<view class="location-text-col">
						<text class="location-title" :class="{ muted: isLocationMissing }">{{ locationTitle }}</text>
						<text v-if="locationDetail" class="location-detail">{{ locationDetail }}</text>
					</view>
					<view class="refresh-hit" aria-label="重新定位" @tap="refreshLocation">
						<view class="refresh-circle">
							<uni-icons type="refreshempty" size="15" :color="brandStrongColor"></uni-icons>
						</view>
					</view>
				</view>
				<view class="add-tint-pill" @tap="goSubmit">
					<uni-icons type="plusempty" size="13" :color="brandStrongColor"></uni-icons>
					<text class="add-tint-text">添加球馆</text>
				</view>
			</view>

			<view class="venue-tab-bar">
				<view class="venue-tab-item" :class="{ active: mode === 'nearby' }" @tap="switchMode('nearby')">
					<text class="venue-tab-label">附近</text>
				</view>
				<view class="venue-tab-item" :class="{ active: mode === 'list' }" @tap="switchMode('list')">
					<text class="venue-tab-label">全部</text>
				</view>
			</view>
		</view>

		<view v-if="locationBanner" class="location-banner">
			<view class="location-banner-left">
				<uni-icons type="info" size="16" :color="brandStrongColor"></uni-icons>
				<text class="location-banner-text">{{ locationBanner.text }}</text>
			</view>
			<text class="location-banner-action" @tap="handleBannerAction">{{ locationBanner.actionTitle }}</text>
		</view>

		<!-- 加载态骨架屏 -->
		<scroll-view v-if="loading && page === 1" scroll-y class="venue-scroll">
			<view class="venue-list">
				<view v-for="n in 3" :key="n" class="skeleton-card">
					<view class="skel-block skel-thumb"></view>
					<view class="skel-lines">
						<view class="skel-block skel-line-title"></view>
						<view class="skel-block skel-line-addr"></view>
						<view class="skel-tag-row">
							<view class="skel-block skel-tag-sm"></view>
							<view class="skel-block skel-tag-lg"></view>
						</view>
					</view>
				</view>
			</view>
		</scroll-view>

		<!-- 球馆列表 / 错误 / 空状态 -->
		<scroll-view
			v-else
			scroll-y
			class="venue-scroll"
			@scrolltolower="loadMore"
			refresher-enabled
			:refresher-triggered="refreshing"
			@refresherrefresh="onRefresh"
		>
			<view v-if="list.length > 0" class="venue-list">
				<view v-if="venueRefreshError" class="refresh-error-banner">
					<text>{{ venueRefreshError.description }}</text>
					<text class="refresh-error-action" @tap="retryVenueList">重试</text>
				</view>

				<view
					v-for="item in list"
					:key="item.id"
					class="venue-card"
					@tap="goDetail(item.id)"
				>
					<view class="venue-thumb-wrap">
						<image
							v-if="item.images && item.images.length > 0"
							class="venue-img"
							:src="item.images[0]"
							mode="aspectFill"
						></image>
						<view v-else class="venue-img-placeholder">
							<view class="table-glyph">
								<view class="table-glyph-inner"></view>
								<view class="table-pocket p-tl"></view>
								<view class="table-pocket p-tm"></view>
								<view class="table-pocket p-tr"></view>
								<view class="table-pocket p-bl"></view>
								<view class="table-pocket p-bm"></view>
								<view class="table-pocket p-br"></view>
								<view class="table-ball b-cue"></view>
								<view class="table-ball b-obj"></view>
							</view>
						</view>
					</view>

					<view class="card-right">
						<view class="venue-head-row">
							<text class="venue-name">{{ item.name }}</text>
							<text v-if="item.distance" class="venue-distance">{{ formatDistance(item.distance) }}</text>
						</view>

						<view class="venue-address-row">
							<uni-icons type="location" size="12" :color="mutedIconColor"></uni-icons>
							<text class="venue-address">{{ item.address }}</text>
						</view>

						<view v-if="item.table_count || item.price_range" class="venue-meta">
							<text v-if="item.table_count" class="meta-item">{{ item.table_count }} 台</text>
							<text v-if="item.price_range" class="meta-item">{{ item.price_range }}</text>
						</view>

						<view v-if="item.checkin_count" class="venue-bottom">
							<uni-icons type="person" size="12" :color="mutedIconColor"></uni-icons>
							<text class="venue-checkins">{{ item.checkin_count }} 人次签到</text>
						</view>
					</view>
				</view>

				<view v-if="mode === 'nearby'" class="nearby-guide-card" @tap="goSubmit">
					<text class="nearby-guide-q">没找到常玩的球馆？</text>
					<text class="nearby-guide-cta">添加球馆 ›</text>
				</view>

				<view v-if="mode === 'list' && !hasMore" class="no-more">
					<text>没有更多了</text>
				</view>
			</view>

			<view v-else-if="venuePageError" class="empty-state error-state">
				<uni-icons type="info" size="48" :color="secondaryTextColor"></uni-icons>
				<text class="empty-title">{{ venuePageError.title }}</text>
				<text class="error-text">{{ venuePageError.description }}</text>
				<button class="retry-btn" @tap="handleVenueErrorAction">{{ venuePageError.actionText }}</button>
			</view>

			<!-- 空状态：C 贡献引导 -->
			<view v-else-if="venueState.status === ASYNC_PAGE_STATUS.EMPTY" class="empty-state">
				<view class="radar-visual">
					<view class="radar-ring-outer"></view>
					<view class="radar-ring-mid"></view>
					<view class="radar-badge">
						<uni-icons type="location-filled" size="18" :color="brandStrongColor"></uni-icons>
					</view>
				</view>

				<text class="empty-title">{{ emptyTitle }}</text>
				<text v-if="emptyDetail" class="empty-detail">{{ emptyDetail }}</text>

				<view v-if="mode === 'nearby'" class="ugc-card">
					<button class="ugc-primary-btn" @tap="goSubmit">添加球馆</button>
				</view>

				<text v-if="mode === 'nearby'" class="empty-text-link" @tap="goViewAll">查看全部球馆</text>

				<button v-else class="empty-pill-btn" @tap="goSubmit">添加球馆</button>
			</view>
		</scroll-view>
	</view>
</template>

<script setup>
import { computed, ref, onMounted } from 'vue'
import { onShareAppMessage } from '@dcloudio/uni-app'
import { getVenueList, getNearbyVenues } from '@/api/venue.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { buildPageShareCard } from '@/utils/share-card.js'
import { getCurrentLocation, isLocationAuthorized, wouldPromptForLocationOnLoad } from '@/utils/permission-helper.js'
import { buildVenueDetailUrl } from '@/utils/venue-detail.js'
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

const mode = ref('nearby')
const list = ref([])
const loading = ref(true)
const refreshing = ref(false)
const page = ref(1)
const hasMore = ref(true)
const locationStatus = ref('idle')
const latitude = ref(0)
const longitude = ref(0)
const venueState = ref(createAsyncPageState({ data: [] }))

const brandStrongColor = computed(() => (isDarkMode.value ? '#F0C542' : '#C69200'))
const mutedIconColor = computed(() => (isDarkMode.value ? '#9F926E' : '#9A8C67'))
const secondaryTextColor = computed(() => (isDarkMode.value ? '#D7C89B' : '#6E6242'))
const isLocationMissing = computed(() => (
	['not-requested', 'denied', 'unavailable'].includes(locationStatus.value)
))

const locationTitle = computed(() => {
	switch (locationStatus.value) {
		case 'idle':
			return '定位中…'
		case 'not-requested':
		case 'denied':
			return '定位未开启'
		case 'unavailable':
			return '定位失败'
		case 'located':
			return '当前位置'
		default:
			return '当前位置'
	}
})

const locationDetail = computed(() => {
	if (locationStatus.value !== 'located') return ''
	if (mode.value === 'nearby') {
		if (venueState.value.status === ASYNC_PAGE_STATUS.READY && list.value.length > 0) {
			return `10 公里内 · ${list.value.length} 家`
		}
		return '10 公里内'
	}
	return '按距离排序'
})

const locationBanner = computed(() => {
	if (mode.value !== 'list') return null
	if (locationStatus.value === 'not-requested') {
		return { text: '开启定位后可查看附近球馆', actionTitle: '开启定位' }
	}
	if (locationStatus.value === 'denied') {
		return { text: '开启定位后可查看附近球馆', actionTitle: '去开启' }
	}
	if (locationStatus.value === 'unavailable') {
		return { text: '重新定位后可查看附近球馆', actionTitle: '重试' }
	}
	return null
})

const emptyTitle = computed(() => (
	mode.value === 'nearby' ? '10 公里内暂无球馆' : '暂无球馆数据'
))

const emptyDetail = computed(() => (
	mode.value === 'nearby'
		? ''
		: '审核通过后会展示给附近球友'
))

const venuePageError = computed(() => (
	venueState.value.status === ASYNC_PAGE_STATUS.ERROR
		? resolveAsyncPageErrorFeedback(venueState.value.error, { resource: '球馆列表' })
		: null
))
const venueRefreshError = computed(() => (
	venueState.value.refreshError
		? resolveAsyncPageErrorFeedback(venueState.value.refreshError, { resource: '球馆列表' })
		: null
))

const formatDistance = (meters) => {
	if (meters < 1000) return Math.round(meters) + 'm'
	return (meters / 1000).toFixed(1) + 'km'
}

const getLocation = async () => {
	const result = await getCurrentLocation({
		uniApi: uni,
		action: '查看附近球馆'
	})

	if (!result.success) {
		locationStatus.value = result.permission?.reason === 'denied' ? 'denied' : 'unavailable'
		if (mode.value === 'nearby') {
			mode.value = 'list'
		}
		return false
	}

	latitude.value = result.location.latitude
	longitude.value = result.location.longitude
	locationStatus.value = 'located'
	return true
}

const fetchList = async (isRefresh = false) => {
	if (venueState.value.status === ASYNC_PAGE_STATUS.LOADING || venueState.value.status === ASYNC_PAGE_STATUS.REFRESHING) return
	const requestedPage = page.value
	const nextState = beginAsyncPageLoad(venueState.value, { emptyData: [] })
	const pageRequest = getAsyncPageRequest(nextState)
	venueState.value = nextState
	loading.value = nextState.status === ASYNC_PAGE_STATUS.LOADING
	try {
		if (mode.value === 'nearby' && (!latitude.value || !longitude.value)) {
			await getLocation()
		}

		let res
		if (mode.value === 'nearby' && latitude.value && longitude.value) {
			res = await getNearbyVenues({
				latitude: latitude.value,
				longitude: longitude.value,
				radius: 10000,
				limit: 20
			})
		} else {
			const params = { page: page.value, page_size: 10 }
			if (latitude.value && longitude.value) {
				params.latitude = latitude.value
				params.longitude = longitude.value
			}
			res = await getVenueList(params)
		}
		if (venueState.value.requestId !== pageRequest.requestId) return
		if (!res?.success) throw createRequestError({ message: res?.message || '获取球馆列表失败', category: 'business' })
		const newList = res.list || []
		if (isRefresh) {
			list.value = newList
		} else {
			list.value = [...list.value, ...newList]
		}
		if (mode.value === 'nearby') {
			hasMore.value = false
		} else {
			hasMore.value = list.value.length < (res.total || 0)
		}
		venueState.value = resolveAsyncPageLoad(venueState.value, pageRequest, { data: list.value })
	} catch (e) {
		if (venueState.value.requestId !== pageRequest.requestId) return
		if (!isRefresh && requestedPage > 1) page.value = requestedPage - 1
		venueState.value = rejectAsyncPageLoad(venueState.value, pageRequest, e)
	} finally {
		if (venueState.value.requestId !== pageRequest.requestId) return
		loading.value = false
		refreshing.value = false
	}
}

const onRefresh = () => {
	if (venueState.value.status === ASYNC_PAGE_STATUS.LOADING || venueState.value.status === ASYNC_PAGE_STATUS.REFRESHING) return
	refreshing.value = true
	page.value = 1
	fetchList(true)
}

const loadMore = () => {
	if (!hasMore.value || venueState.value.status === ASYNC_PAGE_STATUS.LOADING || venueState.value.status === ASYNC_PAGE_STATUS.REFRESHING) return
	page.value++
	fetchList()
}

const switchMode = (newMode) => {
	if (mode.value === newMode) return
	mode.value = newMode
	page.value = 1
	list.value = []
	hasMore.value = false
	resetVenueList()
	fetchList(true)
}

const refreshLocation = async () => {
	const wasLocated = locationStatus.value === 'located'
	const ok = await getLocation()
	if (!wasLocated && ok && mode.value === 'list') {
		switchMode('nearby')
	}
}

const retryLocation = () => switchMode('nearby')

const openLocationSetting = () => {
	if (typeof uni.openSetting !== 'function') {
		uni.showToast({ title: '请在系统设置中开启定位', icon: 'none' })
		return
	}
	uni.openSetting({
		success: ({ authSetting = {} } = {}) => {
			if (isLocationAuthorized(authSetting)) {
				switchMode('nearby')
			}
		}
	})
}

const handleBannerAction = () => {
	if (locationBanner.value?.actionTitle === '去开启') {
		openLocationSetting()
	} else {
		retryLocation()
	}
}

const goViewAll = () => switchMode('list')

const resetVenueList = () => {
	venueState.value = {
		...venueState.value,
		status: ASYNC_PAGE_STATUS.IDLE,
		requestId: venueState.value.requestId + 1,
		data: [],
		hasData: false,
		error: null,
		refreshError: null
	}
}

const retryVenueList = () => fetchList(true)

const handleVenueErrorAction = () => {
	if (venueState.value.error?.category === 'permission' || venueState.value.error?.category === 'not-found') {
		uni.navigateBack({ delta: 1 })
		return
	}
	retryVenueList()
}

const goDetail = (id) => {
	uni.navigateTo({
		url: buildVenueDetailUrl(id, {
			latitude: latitude.value,
			longitude: longitude.value
		})
	})
}

const goSubmit = () => {
	uni.navigateTo({ url: '/subPages/venue/submit' })
}

onMounted(async () => {
	// 从未授权过时先展示全部球馆，用户点「开启定位」「附近」或重新定位才申请
	const wouldPrompt = await wouldPromptForLocationOnLoad({ uniApi: uni })
	if (wouldPrompt && locationStatus.value === 'idle') {
		locationStatus.value = 'not-requested'
		mode.value = 'list'
	}
	fetchList(true)
})

onShareAppMessage(() => buildPageShareCard('台球馆', '/subPages/venue/index'))
</script>

<style lang="scss" scoped>
.venue-page {
	height: 100vh;
	display: flex;
	flex-direction: column;
	box-sizing: border-box;
	background: #F7F4EC;
}

.venue-top-area {
	padding: 12rpx 28rpx 20rpx;
	display: flex;
	flex-direction: column;
	gap: 20rpx;
	flex-shrink: 0;
}

.location-row {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 16rpx;
	min-height: 88rpx;
}

.location-left {
	flex: 1;
	min-width: 0;
	display: flex;
	align-items: center;
	gap: 12rpx;
}

.location-pin-badge {
	width: 48rpx;
	height: 48rpx;
	border-radius: 999rpx;
	background: rgba(224, 174, 18, 0.14);
	display: flex;
	align-items: center;
	justify-content: center;
	flex-shrink: 0;

	&.muted {
		background: #FAF8F2;
	}
}

.location-text-col {
	display: flex;
	flex-direction: column;
	min-width: 0;
}

.location-title {
	font-size: 28rpx;
	font-weight: 600;
	color: #231C0B;
	line-height: 1.25;
	white-space: nowrap;
	overflow: hidden;
	text-overflow: ellipsis;

	&.muted {
		color: #9A8C67;
		font-weight: 500;
	}
}

.location-detail {
	font-size: 22rpx;
	color: #9A8C67;
	line-height: 1.3;
	white-space: nowrap;
	overflow: hidden;
	text-overflow: ellipsis;
}

.refresh-hit {
	width: 88rpx;
	height: 88rpx;
	margin: -12rpx 0 -12rpx -8rpx;
	display: flex;
	align-items: center;
	justify-content: center;
	flex-shrink: 0;
}

.refresh-circle {
	width: 64rpx;
	height: 64rpx;
	border-radius: 999rpx;
	background: rgba(224, 174, 18, 0.12);
	border: 1rpx solid rgba(224, 174, 18, 0.24);
	display: flex;
	align-items: center;
	justify-content: center;
}

.add-tint-pill {
	height: 64rpx;
	padding: 0 24rpx;
	border-radius: 999rpx;
	background: rgba(224, 174, 18, 0.12);
	border: 1rpx solid rgba(224, 174, 18, 0.24);
	display: flex;
	align-items: center;
	gap: 8rpx;
	flex-shrink: 0;
}

.add-tint-text {
	font-size: 26rpx;
	font-weight: 600;
	color: var(--ui-brand-strong);
}

.venue-tab-bar {
	display: flex;
	gap: 8rpx;
	background: #EFEAE0;
	border-radius: 22rpx;
	padding: 8rpx;
	box-sizing: border-box;

	.venue-tab-item {
		flex: 1;
		height: 64rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		border-radius: 16rpx;
		box-sizing: border-box;

		.venue-tab-label {
			font-size: 26rpx;
			font-weight: 500;
			color: #6E6242;
		}

		&.active {
			background: #FFFFFF;
			box-shadow: 0 4rpx 14rpx rgba(35, 28, 11, 0.07);

			.venue-tab-label {
				color: var(--ui-brand-strong);
				font-weight: 600;
			}
		}
	}
}

.location-banner {
	margin: 0 28rpx 16rpx;
	padding: 20rpx 24rpx;
	border-radius: 24rpx;
	background: rgba(224, 174, 18, 0.12);
	border: 1rpx solid rgba(224, 174, 18, 0.24);
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 16rpx;
	flex-shrink: 0;
}

.location-banner-left {
	flex: 1;
	min-width: 0;
	display: flex;
	align-items: center;
	gap: 12rpx;
}

.location-banner-text {
	font-size: 24rpx;
	line-height: 1.45;
	color: #6E6242;
}

.location-banner-action {
	flex-shrink: 0;
	font-size: 25rpx;
	font-weight: 600;
	color: var(--ui-brand-strong);
}

.venue-scroll {
	flex: 1;
	height: 0;
}

.venue-list {
	padding: 4rpx 28rpx 40rpx;
	display: flex;
	flex-direction: column;
	gap: 20rpx;
}

/* 骨架屏 */
.skeleton-card {
	background: #FFFFFF;
	border: 1rpx solid #ECE5D5;
	border-radius: 28rpx;
	padding: 24rpx;
	display: flex;
	gap: 24rpx;
}

.skel-block {
	background: linear-gradient(90deg, #F4EFE2 25%, #FAF7EE 50%, #F4EFE2 75%);
	background-size: 200% 100%;
	animation: venueShimmer 1.4s ease-in-out infinite;
}

@keyframes venueShimmer {
	0% { background-position: 200% 0; }
	100% { background-position: -200% 0; }
}

.skel-thumb {
	width: 152rpx;
	height: 152rpx;
	border-radius: 20rpx;
	flex-shrink: 0;
}

.skel-lines {
	flex: 1;
	display: flex;
	flex-direction: column;
	justify-content: space-between;
	padding: 4rpx 0;
}

.skel-line-title {
	width: 58%;
	height: 28rpx;
	border-radius: 12rpx;
}

.skel-line-addr {
	width: 82%;
	height: 22rpx;
	border-radius: 10rpx;
}

.skel-tag-row {
	display: flex;
	gap: 12rpx;
}

.skel-tag-sm {
	width: 84rpx;
	height: 34rpx;
	border-radius: 12rpx;
}

.skel-tag-lg {
	width: 136rpx;
	height: 34rpx;
	border-radius: 12rpx;
}

/* 球馆卡片 */
.venue-card {
	display: flex;
	align-items: flex-start;
	gap: 24rpx;
	background: #FFFFFF;
	border: 1rpx solid #ECE5D5;
	border-radius: 28rpx;
	padding: 24rpx;
	box-sizing: border-box;
}

.venue-thumb-wrap {
	width: 152rpx;
	height: 152rpx;
	border-radius: 20rpx;
	border: 1rpx solid #ECE5D5;
	overflow: hidden;
	flex-shrink: 0;
}

.venue-img {
	width: 100%;
	height: 100%;
}

.venue-img-placeholder {
	width: 100%;
	height: 100%;
	background: linear-gradient(135deg, #EFE5C8, #E4D6B0);
	display: flex;
	align-items: center;
	justify-content: center;
}

.table-glyph {
	position: relative;
	width: 80rpx;
	height: 56rpx;
	border: 3rpx solid #C69200;
	border-radius: 12rpx;
	box-sizing: border-box;
}

.table-glyph-inner {
	position: absolute;
	top: 6rpx;
	right: 6rpx;
	bottom: 6rpx;
	left: 6rpx;
	border: 2rpx solid rgba(198, 146, 0, 0.55);
	border-radius: 6rpx;
	box-sizing: border-box;
}

.table-pocket {
	position: absolute;
	width: 10rpx;
	height: 10rpx;
	border-radius: 999rpx;
	background: #C69200;

	&.p-tl { top: 3rpx; left: 3rpx; }
	&.p-tm { top: 2rpx; left: 32rpx; }
	&.p-tr { top: 3rpx; right: 3rpx; }
	&.p-bl { bottom: 3rpx; left: 3rpx; }
	&.p-bm { bottom: 2rpx; left: 32rpx; }
	&.p-br { bottom: 3rpx; right: 3rpx; }
}

.table-ball {
	position: absolute;
	width: 10rpx;
	height: 10rpx;
	border-radius: 999rpx;
	border: 2rpx solid #C69200;
	box-sizing: border-box;

	&.b-cue {
		top: 20rpx;
		left: 20rpx;
	}

	&.b-obj {
		top: 16rpx;
		right: 20rpx;
		background: rgba(198, 146, 0, 0.3);
	}
}

.card-right {
	flex: 1;
	min-width: 0;
	display: flex;
	flex-direction: column;
	gap: 8rpx;
}

.venue-head-row {
	display: flex;
	align-items: baseline;
	justify-content: space-between;
	gap: 12rpx;
}

.venue-name {
	flex: 1;
	min-width: 0;
	font-size: 32rpx;
	font-weight: 600;
	color: #231C0B;
	line-height: 1.3;
	white-space: nowrap;
	overflow: hidden;
	text-overflow: ellipsis;
}

.venue-distance {
	flex-shrink: 0;
	font-size: 25rpx;
	font-weight: 600;
	color: var(--ui-brand-strong);
}

.venue-address-row {
	display: flex;
	align-items: center;
	gap: 6rpx;
	min-width: 0;
}

.venue-address {
	flex: 1;
	min-width: 0;
	font-size: 24rpx;
	color: #9A8C67;
	white-space: nowrap;
	overflow: hidden;
	text-overflow: ellipsis;
}

.venue-meta {
	display: flex;
	flex-wrap: wrap;
	gap: 12rpx;
}

.meta-item {
	font-size: 22rpx;
	font-weight: 500;
	color: #6E6242;
	padding: 4rpx 14rpx;
	background: #FAF8F2;
	border: 1rpx solid #ECE5D5;
	border-radius: 12rpx;
}

.venue-bottom {
	display: flex;
	align-items: center;
	gap: 8rpx;
}

.venue-checkins {
	font-size: 23rpx;
	color: #9A8C67;
}

.nearby-guide-card {
	padding: 26rpx 28rpx;
	border-radius: 28rpx;
	border: 2rpx dashed rgba(224, 174, 18, 0.30);
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 16rpx;
}

.nearby-guide-q {
	font-size: 26rpx;
	color: #6E6242;
}

.nearby-guide-cta {
	font-size: 26rpx;
	font-weight: 600;
	color: var(--ui-brand-strong);
	flex-shrink: 0;
}

.no-more {
	text-align: center;
	padding: 24rpx 0 12rpx;
	font-size: 24rpx;
	color: #9A8C67;
}

/* 空状态：C 贡献引导 */
.empty-state {
	display: flex;
	flex-direction: column;
	align-items: center;
	text-align: center;
	padding: 64rpx 40rpx 48rpx;
	box-sizing: border-box;
}

.radar-visual {
	position: relative;
	width: 176rpx;
	height: 176rpx;
	display: flex;
	align-items: center;
	justify-content: center;
	margin-bottom: 32rpx;
}

.radar-ring-outer {
	position: absolute;
	top: 0;
	right: 0;
	bottom: 0;
	left: 0;
	border-radius: 999rpx;
	background: rgba(224, 174, 18, 0.065);
	border: 1rpx solid rgba(224, 174, 18, 0.24);
}

.radar-ring-mid {
	position: absolute;
	top: 26rpx;
	right: 26rpx;
	bottom: 26rpx;
	left: 26rpx;
	border-radius: 999rpx;
	background: rgba(224, 174, 18, 0.115);
	border: 1rpx solid rgba(224, 174, 18, 0.24);
}

.radar-badge {
	position: relative;
	width: 76rpx;
	height: 76rpx;
	border-radius: 999rpx;
	background: rgba(224, 174, 18, 0.18);
	border: 1rpx solid rgba(224, 174, 18, 0.24);
	display: flex;
	align-items: center;
	justify-content: center;
}

.empty-title {
	font-size: 32rpx;
	font-weight: 600;
	color: #231C0B;
}

.empty-detail {
	margin-top: 12rpx;
	max-width: 480rpx;
	font-size: 25rpx;
	line-height: 1.55;
	color: #9A8C67;
}

.ugc-card {
	width: 100%;
	margin-top: 36rpx;
	padding: 32rpx;
	border-radius: 32rpx;
	background: #FFFFFF;
	border: 1rpx solid #ECE5D5;
	box-sizing: border-box;
	display: flex;
	flex-direction: column;
	align-items: center;
	gap: 24rpx;
}

.ugc-headline {
	font-size: 27rpx;
	font-weight: 600;
	color: #231C0B;
}

.ugc-primary-btn {
	width: 100%;
	height: 84rpx;
	line-height: 84rpx;
	margin: 0;
	padding: 0 32rpx;
	border-radius: 24rpx;
	border: none;
	background: #E0AE12;
	color: var(--ui-brand-on-primary);
	font-size: 28rpx;
	font-weight: 600;

	&::after {
		display: none;
	}
}

.empty-text-link {
	margin-top: 24rpx;
	padding: 12rpx 24rpx;
	font-size: 26rpx;
	font-weight: 600;
	color: var(--ui-brand-strong);
}

.empty-pill-btn {
	height: 72rpx;
	line-height: 72rpx;
	margin: 40rpx 0 0;
	padding: 0 40rpx;
	border-radius: 999rpx;
	border: none;
	background: #E0AE12;
	color: var(--ui-brand-on-primary);
	font-size: 28rpx;
	font-weight: 600;

	&::after {
		display: none;
	}
}

.refresh-error-banner {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 20rpx;
	padding: 18rpx 22rpx;
	border-radius: 18rpx;
	background: rgba(239, 68, 68, 0.1);
	color: var(--ui-danger);
	font-size: 24rpx;
}

.refresh-error-action {
	flex-shrink: 0;
	color: var(--ui-danger);
	font-weight: 600;
}

.error-state {
	gap: 16rpx;
	padding-left: 32rpx;
	padding-right: 32rpx;
}

.error-text {
	font-size: 24rpx;
	line-height: 1.7;
	color: #6E6242;
}

.retry-btn {
	min-width: 200rpx;
	height: 76rpx;
	line-height: 76rpx;
	margin: 12rpx 0 0;
	padding: 0 32rpx;
	border-radius: 999rpx;
	border: none;
	background: #E0AE12;
	color: var(--ui-brand-on-primary);
	font-size: 28rpx;
	font-weight: 600;

	&::after {
		display: none;
	}
}

.venue-page.dark-mode {
	background: #141109;

	.location-pin-badge {
		background: rgba(224, 174, 18, 0.16);

		&.muted {
			background: #241D10;
		}
	}

	.location-title {
		color: #FFF7E1;

		&.muted {
			color: #9F926E;
		}
	}

	.location-detail {
		color: #9F926E;
	}

	.refresh-circle,
	.add-tint-pill {
		background: rgba(224, 174, 18, 0.16);
		border-color: rgba(240, 197, 66, 0.22);
	}

	.add-tint-text {
		color: #F0C542;
	}

	.venue-tab-bar {
		background: #1E180D;
		border: 1rpx solid rgba(255, 247, 225, 0.06);

		.venue-tab-item {
			.venue-tab-label {
				color: #D7C89B;
			}

			&.active {
				background: #2B2314;
				border: 1rpx solid rgba(240, 197, 66, 0.22);
				box-shadow: 0 4rpx 18rpx rgba(0, 0, 0, 0.32);

				.venue-tab-label {
					color: #F0C542;
				}
			}
		}
	}

	.location-banner {
		background: rgba(224, 174, 18, 0.16);
		border-color: rgba(240, 197, 66, 0.22);
	}

	.location-banner-text {
		color: #D7C89B;
	}

	.location-banner-action {
		color: #F0C542;
	}

	.refresh-error-banner {
		background: rgba(239, 68, 68, 0.16);
		color: var(--ui-danger);
	}

	.refresh-error-action {
		color: var(--ui-danger);
	}

	.skeleton-card,
	.venue-card,
	.ugc-card {
		background: #1E180D;
		border-color: rgba(240, 197, 66, 0.10);
	}

	.skel-block {
		background: linear-gradient(90deg, #241D10 25%, #2F2615 50%, #241D10 75%);
		background-size: 200% 100%;
	}

	.venue-thumb-wrap {
		border-color: rgba(240, 197, 66, 0.10);
	}

	.venue-img-placeholder {
		background: linear-gradient(135deg, #2C2414, #221B0E);
	}

	.table-glyph {
		border-color: #F0C542;
	}

	.table-glyph-inner {
		border-color: rgba(240, 197, 66, 0.55);
	}

	.table-pocket {
		background: #F0C542;
	}

	.table-ball {
		border-color: #F0C542;

		&.b-obj {
			background: rgba(240, 197, 66, 0.32);
		}
	}

	.venue-name,
	.empty-title,
	.ugc-headline {
		color: #FFF7E1;
	}

	.venue-distance,
	.nearby-guide-cta,
	.empty-text-link {
		color: #F0C542;
	}

	.venue-address,
	.venue-checkins,
	.empty-detail,
	.no-more {
		color: #9F926E;
	}

	.meta-item {
		background: #241D10;
		border-color: rgba(240, 197, 66, 0.10);
		color: #D7C89B;
	}

	.nearby-guide-q,
	.error-text {
		color: #D7C89B;
	}

	.radar-ring-outer {
		background: rgba(240, 197, 66, 0.05);
		border-color: rgba(240, 197, 66, 0.20);
	}

	.radar-ring-mid {
		background: rgba(240, 197, 66, 0.095);
		border-color: rgba(240, 197, 66, 0.20);
	}

	.radar-badge {
		background: rgba(240, 197, 66, 0.15);
		border-color: rgba(240, 197, 66, 0.20);
	}
}
</style>
