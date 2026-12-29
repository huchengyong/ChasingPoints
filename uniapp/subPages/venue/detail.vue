<template>
	<view class="venue-detail-page" :class="{ 'dark-mode': isDarkMode }">
		<!-- 首次加载：暖色骨架屏 -->
		<view v-if="loading" class="detail-skeleton">
			<view class="skeleton-card skeleton-hero">
				<view class="skel-head-row">
					<view class="skel-block skel-emblem"></view>
					<view class="skel-head-lines">
						<view class="skel-block skel-title"></view>
						<view class="skel-block skel-subtitle"></view>
					</view>
				</view>
				<view class="skel-chips">
					<view class="skel-block skel-chip"></view>
					<view class="skel-block skel-chip-lg"></view>
				</view>
			</view>
			<view class="skeleton-card">
				<view class="skel-block skel-section-title"></view>
				<view class="skel-block skel-line-full"></view>
				<view class="skel-block skel-line-mid"></view>
			</view>
			<view class="skeleton-card">
				<view class="skel-block skel-section-title"></view>
				<view class="skel-avatars">
					<view class="skel-block skel-avatar"></view>
					<view class="skel-block skel-avatar"></view>
					<view class="skel-block skel-avatar"></view>
				</view>
			</view>
		</view>

		<!-- 已加载主体 -->
		<view v-else-if="venue" class="detail-content">
			<view v-if="venueDetailRefreshError" class="refresh-error-banner">
				<text>{{ venueDetailRefreshError.description }}</text>
				<text class="refresh-error-action" @tap="retryVenueDetail">重试</text>
			</view>

			<!-- 有图时展示画廊；无图时不渲染半屏占位块 -->
			<view v-if="venueImages.length > 0" class="gallery-wrap">
				<swiper class="gallery-swiper" circular autoplay @change="onSwiperChange">
					<swiper-item v-for="(img, idx) in venueImages" :key="idx">
						<image
							class="gallery-img"
							:src="img"
							mode="aspectFill"
							@tap="previewImage(idx)"
						></image>
					</swiper-item>
				</swiper>
				<view v-if="venueImages.length > 1" class="gallery-counter">
					<text>{{ currentImageIndex + 1 }}/{{ venueImages.length }}</text>
				</view>
			</view>

			<!-- 球馆名片卡 -->
			<view class="surface-card profile-card">
				<view class="profile-head">
					<view v-if="venueImages.length === 0" class="profile-emblem">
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
					<view class="profile-head-copy">
						<view class="profile-title-row">
							<text class="profile-title">{{ venue.name }}</text>
							<text v-if="distanceText" class="distance-pill">{{ distanceText }}</text>
						</view>
						<text v-if="regionText" class="profile-region">{{ regionText }}</text>
					</view>
				</view>

				<view v-if="highlights.length > 0" class="highlight-tags">
					<text v-for="tag in highlights" :key="tag.key" class="highlight-chip">{{ tag.label }}</text>
				</view>

				<view v-if="descriptionText" class="profile-desc-box">
					<text class="profile-desc" :class="{ clamped: !descExpanded && canToggleDesc }">{{ descriptionText }}</text>
					<text v-if="canToggleDesc" class="desc-toggle" @tap="descExpanded = !descExpanded">
						{{ descExpanded ? '收起简介' : '展开全部' }}
					</text>
				</view>
			</view>

			<!-- 位置与联系卡 -->
			<view class="surface-card">
				<view class="section-head">
					<text class="section-title">位置与联系</text>
					<view class="section-link" @tap="goCorrection">
						<text class="section-link-text">信息纠错</text>
						<uni-icons type="right" size="12" :color="mutedIconColor"></uni-icons>
					</view>
				</view>

				<view class="contact-row">
					<view class="contact-icon-wrap">
						<uni-icons type="location-filled" size="16" :color="brandStrongColor"></uni-icons>
					</view>
					<view class="contact-copy">
						<text class="contact-value">{{ fullAddressText || '暂无详细地址' }}</text>
					</view>
					<view v-if="fullAddressText" class="inline-action-pill" @tap="copyAddress">
						<text class="inline-action-text">复制</text>
					</view>
				</view>

				<view v-if="venue.phone" class="contact-row contact-row-phone">
					<view class="contact-icon-wrap subtle">
						<uni-icons type="phone-filled" size="15" :color="secondaryTextColor"></uni-icons>
					</view>
					<view class="contact-copy">
						<text class="contact-value">{{ venue.phone }}</text>
					</view>
					<view class="inline-action-pill subtle" @tap="copyPhone">
						<text class="inline-action-text subtle">复制</text>
					</view>
				</view>
			</view>

			<!-- 最近到访卡 -->
			<view class="surface-card">
				<view class="section-head">
					<text class="section-title">最近到访</text>
					<text v-if="checkinSummaryTip" class="section-tip">{{ checkinSummaryTip }}</text>
				</view>

				<view v-if="recentCheckins.length > 0" class="checkin-active-box">
					<view class="checkin-avatars">
						<view v-for="item in recentCheckins" :key="item.user_id" class="checkin-avatar-item">
							<member-avatar
								:avatar="item.avatar"
								:user-id="item.user_id"
								:vip-level="item.vip_level || 0"
								:size="68"
								:show-badge="false"
								fit-frame
							></member-avatar>
						</view>
					</view>
					<text v-if="latestCheckinText" class="checkin-latest-text">{{ latestCheckinText }}</text>
				</view>
				<text v-else-if="venue.checkin_count > 0" class="checkin-empty-text">
					最近没有球友签到
				</text>
				<text v-else class="checkin-empty-text">
					还没有球友签到
				</text>
			</view>

			<!-- 底部固定操作栏 -->
			<view class="action-bar">
				<view class="action-icon-btn" :class="{ disabled: !hasValidCoord }" :aria-disabled="!hasValidCoord" @tap="openNavigation">
					<uni-icons
						type="navigate"
						size="18"
						:color="hasValidCoord ? brandStrongColor : mutedIconColor"
					></uni-icons>
					<text class="action-icon-label" :class="{ muted: !hasValidCoord }">导航</text>
				</view>

				<view v-if="venue.phone" class="action-icon-btn" @tap="callPhone">
					<uni-icons type="phone" size="18" :color="secondaryTextColor"></uni-icons>
					<text class="action-icon-label">电话</text>
				</view>

				<!-- #ifdef MP-WEIXIN -->
				<button class="action-icon-btn action-share-btn" open-type="share">
					<uni-icons type="redo" size="18" :color="secondaryTextColor"></uni-icons>
					<text class="action-icon-label">分享</text>
				</button>
				<!-- #endif -->
				<!-- #ifndef MP-WEIXIN -->
				<view class="action-icon-btn" @tap="shareVenueSummary">
					<uni-icons type="redo" size="18" :color="secondaryTextColor"></uni-icons>
					<text class="action-icon-label">分享</text>
				</view>
				<!-- #endif -->

				<button
					class="checkin-primary-btn"
					:class="{ checked: hasCheckedIn }"
					:disabled="checkingIn"
					@tap="doCheckin"
				>
					<uni-icons
						v-if="hasCheckedIn"
						type="checkmarkempty"
						size="16"
						:color="successColor"
					></uni-icons>
					<text class="checkin-primary-text" :class="{ checked: hasCheckedIn }">
						{{ checkinButtonText }}
					</text>
				</button>
			</view>
		</view>

		<!-- 错误状态 -->
		<view v-else-if="venueDetailPageError" class="empty-state error-state">
			<uni-icons type="info" size="48" :color="mutedIconColor"></uni-icons>
			<text class="empty-title">{{ venueDetailPageError.title }}</text>
			<text class="error-text">{{ venueDetailPageError.description }}</text>
			<button class="retry-btn" @tap="handleVenueDetailErrorAction">{{ venueDetailPageError.actionText }}</button>
		</view>
	</view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad, onPullDownRefresh, onShareAppMessage, onShow } from '@dcloudio/uni-app'
import { getVenueDetail, checkinVenue } from '@/api/venue.js'
import memberAvatar from '@/components/memberAvatar.vue'
import { usePageTheme } from '@/utils/page-theme.js'
import { useUserStore } from '@/store/user.js'
import { formatRelativeTime } from '@/utils/format.js'
import { buildVenueShareCard } from '@/utils/share-card.js'
import {
	buildVenueDetailQuery,
	buildVenueFeedbackUrl,
	buildVenueHighlights,
	buildVenueShareSummary,
	formatVenueDistance,
	formatVenueFullAddress,
	formatVenueRegion,
	hasValidVenueCoordinate,
	parseVenueDetailOptions
} from '@/utils/venue-detail.js'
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
// #ifdef MP-WEIXIN
import { getCurrentLocation, showPermissionGuide } from '@/utils/permission-helper.js'
// #endif

const { isDarkMode } = usePageTheme()
const userStore = useUserStore()

const venue = ref(null)
const loading = ref(true)
const venueId = ref(0)
const callerCoords = ref({ latitude: 0, longitude: 0 })
const hasCheckedIn = ref(false)
const recentCheckins = ref([])
const checkingIn = ref(false)
const currentImageIndex = ref(0)
const descExpanded = ref(false)
const venueDetailState = ref(createAsyncPageState({
	authGeneration: userStore.authGeneration,
	data: null
}))

const brandStrongColor = computed(() => (isDarkMode.value ? '#F0C542' : '#C69200'))
const secondaryTextColor = computed(() => (isDarkMode.value ? '#D7C89B' : '#6E6242'))
const mutedIconColor = computed(() => (isDarkMode.value ? '#9F926E' : '#9A8C67'))
const successColor = computed(() => (isDarkMode.value ? '#22C55E' : '#18B05B'))

const venueImages = computed(() => (
	Array.isArray(venue.value?.images) ? venue.value.images.filter(Boolean) : []
))
const distanceText = computed(() => formatVenueDistance(venue.value?.distance))
const regionText = computed(() => formatVenueRegion(venue.value))
const fullAddressText = computed(() => formatVenueFullAddress(venue.value))
const highlights = computed(() => buildVenueHighlights(venue.value))
const hasValidCoord = computed(() => hasValidVenueCoordinate(venue.value))
const descriptionText = computed(() => String(venue.value?.description || '').trim())
const canToggleDesc = computed(() => descriptionText.value.length > 60)

const checkinSummaryTip = computed(() => {
	const count = Number(venue.value?.checkin_count) || 0
	return count > 0 ? `${count} 人次签到` : ''
})

const latestCheckinText = computed(() => {
	const first = recentCheckins.value[0]
	if (!first) return ''
	const name = String(first.nickname || '').trim() || '球友'
	const relative = formatRelativeTime(first.checked_in_at)
	return relative ? `${name} ${relative}签到` : `${name} 最近签到`
})

const checkinButtonText = computed(() => {
	if (checkingIn.value) return '签到中...'
	return hasCheckedIn.value ? '今日已签到' : '签到'
})

const venueDetailPageError = computed(() => (
	venueDetailState.value.status === ASYNC_PAGE_STATUS.ERROR
		? resolveAsyncPageErrorFeedback(venueDetailState.value.error, { resource: '球馆详情' })
		: null
))
const venueDetailRefreshError = computed(() => (
	venueDetailState.value.refreshError
		? resolveAsyncPageErrorFeedback(venueDetailState.value.refreshError, { resource: '球馆详情' })
		: null
))
const currentIdentityKey = () => `${userStore.userId}:${userStore.authGeneration}`

const fetchDetail = async () => {
	if (venueDetailState.value.status === ASYNC_PAGE_STATUS.LOADING || venueDetailState.value.status === ASYNC_PAGE_STATUS.REFRESHING) return
	const requestIdentityKey = currentIdentityKey()
	if (venueDetailState.value.authGeneration !== userStore.authGeneration) {
		venue.value = null
		recentCheckins.value = []
		hasCheckedIn.value = false
		venueDetailState.value = createAsyncPageState({ authGeneration: userStore.authGeneration, data: null })
	}
	const nextState = beginAsyncPageLoad(venueDetailState.value, {
		authGeneration: userStore.authGeneration,
		emptyData: null
	})
	const pageRequest = getAsyncPageRequest(nextState)
	venueDetailState.value = nextState
	loading.value = nextState.status === ASYNC_PAGE_STATUS.LOADING
	if (!venueId.value) {
		venueDetailState.value = rejectAsyncPageLoad(venueDetailState.value, pageRequest, createRequestError({
			message: '未找到球馆信息，请返回球馆列表后重试。',
			category: 'not-found'
		}))
		loading.value = false
		return
	}
	try {
		const res = await getVenueDetail(buildVenueDetailQuery(venueId.value, callerCoords.value))
		if (currentIdentityKey() !== requestIdentityKey || venueDetailState.value.requestId !== pageRequest.requestId || venueDetailState.value.authGeneration !== pageRequest.authGeneration) return
		if (!res?.success) throw createRequestError({ message: res?.message || '获取球馆详情失败', category: 'business' })
		if (!res.venue) throw createRequestError({ message: '球馆不存在或已下线', category: 'not-found' })
		venue.value = res.venue
		recentCheckins.value = Array.isArray(res.recent_checkins) ? res.recent_checkins : []
		hasCheckedIn.value = Boolean(res.has_checked_in)
		venueDetailState.value = resolveAsyncPageLoad(venueDetailState.value, pageRequest, {
			data: venue.value,
			isEmpty: () => false
		})
	} catch (e) {
		if (currentIdentityKey() !== requestIdentityKey || venueDetailState.value.requestId !== pageRequest.requestId || venueDetailState.value.authGeneration !== pageRequest.authGeneration) return
		venueDetailState.value = rejectAsyncPageLoad(venueDetailState.value, pageRequest, e)
	} finally {
		if (currentIdentityKey() !== requestIdentityKey || venueDetailState.value.requestId !== pageRequest.requestId || venueDetailState.value.authGeneration !== pageRequest.authGeneration) return
		loading.value = false
	}
}

const retryVenueDetail = () => fetchDetail()

const handleVenueDetailErrorAction = () => {
	if (venueDetailState.value.error?.category === 'permission' || venueDetailState.value.error?.category === 'not-found') {
		uni.navigateBack({ delta: 1 })
		return
	}
	retryVenueDetail()
}

const onSwiperChange = (event) => {
	currentImageIndex.value = Number(event?.detail?.current) || 0
}

const previewImage = (index = 0) => {
	if (venueImages.value.length === 0) return
	uni.previewImage({
		urls: venueImages.value,
		current: venueImages.value[index] || venueImages.value[0]
	})
}

const copyAddress = () => {
	if (!fullAddressText.value) return
	uni.setClipboardData({
		data: fullAddressText.value,
		success: () => {
			uni.showToast({ title: '地址已复制', icon: 'success' })
		}
	})
}

const copyPhone = () => {
	if (!venue.value?.phone) return
	uni.setClipboardData({
		data: venue.value.phone,
		success: () => {
			uni.showToast({ title: '电话已复制', icon: 'success' })
		}
	})
}

const goCorrection = () => {
	if (!venue.value) return
	uni.navigateTo({ url: buildVenueFeedbackUrl(venue.value) })
}

// #ifdef MP-WEIXIN
// 取不到位置时返回 null，并已向用户说明原因。
const locateForCheckin = async () => {
	const result = await getCurrentLocation({ uniApi: uni, action: '签到', highAccuracy: true })
	if (result.success) return result.location
	if (result.permission?.alreadyDenied) {
		await showPermissionGuide({ permissionLabel: '位置信息权限', action: '签到', uniApi: uni })
	} else if (result.permission?.reason !== 'denied') {
		uni.showToast({ title: '定位失败，请检查手机定位是否开启', icon: 'none' })
	}
	return null
}
// #endif

const doCheckin = async () => {
	if (checkingIn.value) return
	if (!userStore.isLoggedIn) {
		uni.navigateTo({ url: '/pages/login/login' })
		return
	}
	if (hasCheckedIn.value) {
		uni.showToast({ title: '今日已签到', icon: 'none' })
		return
	}
	checkingIn.value = true
	try {
		const params = { venue_id: venueId.value }
		// #ifdef MP-WEIXIN
		// 球馆未录入坐标时无法核对距离，不索取位置。
		if (hasValidCoord.value) {
			const location = await locateForCheckin()
			if (!location) return
			Object.assign(params, location)
		}
		// #endif
		const res = await checkinVenue(params)
		if (res?.success) {
			hasCheckedIn.value = true
			uni.showToast({ title: '签到成功！', icon: 'success' })
			await fetchDetail()
		} else {
			uni.showToast({ title: res?.message || '签到失败', icon: 'none' })
		}
	} catch (e) {
		if (!e?._isHandled) {
			uni.showToast({ title: e?.message || '签到失败', icon: 'none' })
		}
	} finally {
		checkingIn.value = false
	}
}

const openNavigation = () => {
	if (!venue.value) return
	if (!hasValidCoord.value) {
		uni.showToast({ title: '暂未录入精确坐标，可复制地址导航', icon: 'none' })
		return
	}
	uni.openLocation({
		latitude: venue.value.latitude,
		longitude: venue.value.longitude,
		name: venue.value.name,
		address: fullAddressText.value || venue.value.address,
		fail: () => {
			uni.showToast({ title: '打开导航失败', icon: 'none' })
		}
	})
}

const callPhone = () => {
	if (!venue.value || !venue.value.phone) return
	uni.makePhoneCall({ phoneNumber: venue.value.phone })
}

const shareVenueSummary = () => {
	uni.setClipboardData({
		data: buildVenueShareSummary(venue.value),
		success: () => {
			uni.showToast({ title: '已复制球馆信息，快去约球吧', icon: 'none' })
		}
	})
}

onLoad((options = {}) => {
	const parsed = parseVenueDetailOptions(options)
	venueId.value = parsed.venueId
	callerCoords.value = { latitude: parsed.latitude, longitude: parsed.longitude }
	currentImageIndex.value = 0
	descExpanded.value = false
	fetchDetail()
})

onShow(() => {
	if (venueId.value > 0 && venueDetailState.value.authGeneration !== userStore.authGeneration) {
		fetchDetail()
	}
})

onPullDownRefresh(async () => {
	try {
		await fetchDetail()
	} finally {
		uni.stopPullDownRefresh()
	}
})

onShareAppMessage(() => buildVenueShareCard(venue.value))
</script>

<style lang="scss" scoped>
@import './detail.scss';
</style>
