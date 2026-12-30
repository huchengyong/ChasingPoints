<template>
	<view class="friend-list-page" :class="{ 'dark-mode': isDarkMode }">
		<view v-if="mode === 'pk-report'" class="page-banner">
			<uni-icons type="bars" size="18" color="#E0AE12"></uni-icons>
			<text>选择好友生成 PK 报表</text>
		</view>

		<!-- 顶部搜索 + 操作 -->
		<view class="header-bar">
			<view class="search-box" @tap="goToAddFriend">
				<uni-icons type="search" size="18" color="#9A8C67"></uni-icons>
				<text class="search-placeholder">搜索/添加好友</text>
			</view>
			<view class="header-actions">
				<view
					class="action-btn"
					:aria-label="pendingCount > 0 ? `好友申请，${pendingCount} 条待处理` : '好友申请'"
					@tap="goToRequests"
				>
					<uni-icons type="person-filled" size="22" color="#E0AE12"></uni-icons>
					<view v-if="pendingCount > 0" class="action-badge">
						<text class="badge-num">{{ pendingCount > 99 ? '99+' : pendingCount }}</text>
					</view>
				</view>
			</view>
		</view>

		<!-- 加载中 -->
		<view v-if="loading" class="loading-state">
			<uni-icons type="spinner-cycle" size="36" color="#E0AE12"></uni-icons>
			<text class="loading-text">加载中...</text>
		</view>

		<!-- 好友列表 -->
		<view v-else-if="friendList.length > 0" class="friend-list">
			<view v-if="friendRefreshError" class="refresh-error-banner">
				<text>{{ friendRefreshError.description }}</text>
				<text class="refresh-error-action" @tap="retryFriendList">重试</text>
			</view>
			<view
				v-for="item in friendList"
				:key="item.friend_user_id || item.id"
				class="friend-swipe-item"
			>
				<view
					class="swipe-actions"
					:class="{ 'is-active': isSwipeItemActive(item) }"
					:aria-hidden="!isSwipeItemActive(item)"
				>
					<view class="swipe-action-btn blacklist" @tap.stop="showBlacklistConfirm(item)">
						<text>拉黑</text>
					</view>
					<view class="swipe-action-btn delete" @tap.stop="showDeleteConfirm(item)">
						<text>删除</text>
					</view>
				</view>
				<view
					class="friend-item"
					:style="getFriendItemStyle(item)"
					@tap="handleFriendTap(item)"
					@touchstart="handleItemTouchStart(item, $event)"
					@touchmove="handleItemTouchMove(item, $event)"
					@touchend="handleItemTouchEnd(item)"
					@touchcancel="handleItemTouchEnd(item)"
					@longpress="openFriendActionSheet(item)"
				>
					<memberAvatar
						class="friend-avatar"
						:avatar="item.avatar"
						:user-id="item.friend_user_id || item.user_id || item.id"
						:vip-level="item.vip_level"
						:rank-level="item.rank_level"
						:size="80"
						reserve-frame
					/>
					<view class="friend-info">
						<view class="friend-primary">
							<text class="friend-name">{{ item.nickname || '球友' }}</text>
							<text v-if="item.rank_name" class="friend-rank">{{ item.rank_name }}</text>
						</view>
						<text class="friend-sub">ID: {{ item.friend_user_id }}</text>
					</view>
					<uni-icons type="right" size="16" color="#9A8C67"></uni-icons>
				</view>
			</view>

			<!-- 加载更多 -->
			<view v-if="hasMore" class="load-more" @tap="loadMore">
				<text class="load-more-text">加载更多</text>
			</view>
		</view>

		<view v-else-if="friendPageError" class="empty-state error-state">
			<uni-icons type="info" size="48" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons>
			<text class="empty-title">{{ friendPageError.title }}</text>
			<text class="empty-sub">{{ friendPageError.description }}</text>
			<button class="add-btn" @tap="handleFriendErrorAction">{{ friendPageError.actionText }}</button>
		</view>

		<!-- 空状态 -->
		<view v-else-if="friendState.status === ASYNC_PAGE_STATUS.EMPTY" class="empty-state">
			<view class="empty-icon" aria-hidden="true"><uni-icons type="staff" size="48" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons></view>
			<text class="empty-title">还没有好友</text>
			<button class="add-btn" @tap="goToAddFriend">
				<text>添加好友</text>
			</button>
		</view>
	</view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad, onPullDownRefresh } from '@dcloudio/uni-app'
import { getFriendList, getFriendRequests, deleteFriend, blacklistFriend } from '@/api/friend.js'
import { useFriendRequestStore } from '@/store/friendRequest.js'
import { useUserStore } from '@/store/user.js'
import {
	buildBlacklistFriendPayload,
	buildDeleteFriendPayload,
	buildFriendHomepageUrl,
	buildFriendPkReportUrl,
	normalizeFriendListItem,
	resolveFriendUserId
} from '@/utils/friend-entry.js'
import { clampFriendSwipeOffset, resolveFriendSwipeEndOffset } from '@/utils/friend-swipe.js'
import { usePageTheme } from '@/utils/page-theme.js'
import memberAvatar from '@/components/memberAvatar.vue'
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

const FRIEND_ACTION_WIDTH_RPX = 280

const createEmptyTouchState = () => ({
	friendUserId: 0,
	startX: 0,
	startY: 0,
	startOffset: 0,
	direction: ''
})

const loading = ref(true)
const friendList = ref([])
const page = ref(1)
const pageSize = 20
const total = ref(0)
const hasMore = ref(false)
const pendingCount = ref(0)
const mode = ref('default')
const actionWidth = ref(140)
const openFriendUserId = ref(0)
const swipeOffsets = ref({})
const touchState = ref(createEmptyTouchState())
const friendRequestStore = useFriendRequestStore()
const userStore = useUserStore()
const friendState = ref(createAsyncPageState({
	authGeneration: userStore.authGeneration,
	data: []
}))
const friendPageError = computed(() => (
	friendState.value.status === ASYNC_PAGE_STATUS.ERROR
		? resolveAsyncPageErrorFeedback(friendState.value.error, { resource: '好友列表' })
		: null
))
const friendRefreshError = computed(() => (
	friendState.value.refreshError
		? resolveAsyncPageErrorFeedback(friendState.value.refreshError, { resource: '好友列表' })
		: null
))

const loadData = async (isRefresh = false) => {
	if (friendState.value.status === ASYNC_PAGE_STATUS.LOADING || friendState.value.status === ASYNC_PAGE_STATUS.REFRESHING) return
	const nextState = beginAsyncPageLoad(friendState.value, {
		authGeneration: userStore.authGeneration,
		emptyData: []
	})
	const pageRequest = getAsyncPageRequest(nextState)
	if (friendState.value.authGeneration !== userStore.authGeneration) {
		friendList.value = []
		page.value = 1
		total.value = 0
		hasMore.value = false
	}
	friendState.value = nextState
	if (isRefresh) {
		page.value = 1
		resetSwipeState()
	}
	loading.value = nextState.status === ASYNC_PAGE_STATUS.LOADING
	try {
		const [friendRes, requestRes] = await Promise.all([
			getFriendList({ page: page.value, page_size: pageSize }),
			getFriendRequests({ page: 1, page_size: 1 }).catch(() => null)
		])
		if (friendState.value.requestId !== pageRequest.requestId || friendState.value.authGeneration !== pageRequest.authGeneration) return
		if (!friendRes?.success) throw createRequestError({ message: friendRes?.message || '加载好友列表失败', category: 'business' })
		const list = (friendRes.list || friendRes || []).map(normalizeFriendListItem)
		if (isRefresh) {
			friendList.value = list
		} else {
			friendList.value = [...friendList.value, ...list]
		}
		total.value = friendRes.total || list.length
		hasMore.value = friendList.value.length < total.value
		if (requestRes) {
			pendingCount.value = requestRes.total || 0
			friendRequestStore.pendingCount = pendingCount.value
		}
		friendState.value = resolveAsyncPageLoad(friendState.value, pageRequest, { data: friendList.value })
	} catch (e) {
		friendState.value = rejectAsyncPageLoad(friendState.value, pageRequest, e)
	} finally {
		loading.value = false
		uni.stopPullDownRefresh()
	}
}

const loadMore = () => {
	if (!hasMore.value) return
	page.value++
	loadData(false)
}

const retryFriendList = () => loadData(true)

const handleFriendErrorAction = () => {
	if (friendState.value.error?.category === 'permission' || friendState.value.error?.category === 'not-found') {
		uni.navigateBack({ delta: 1 })
		return
	}
	retryFriendList()
}

const goToAddFriend = () => {
	uni.navigateTo({ url: '/subPages/social/addFriend' })
}

const goToRequests = () => {
	uni.navigateTo({ url: '/subPages/social/friendRequests' })
}

const navigateToFriendDetail = (item) => {
	if (mode.value === 'pk-report') {
		uni.navigateTo({ url: buildFriendPkReportUrl(item) })
		return
	}
	uni.navigateTo({ url: buildFriendHomepageUrl(item) })
}

const resetSwipeState = () => {
	swipeOffsets.value = {}
	openFriendUserId.value = 0
	touchState.value = createEmptyTouchState()
}

const getTouchClient = (event) => {
	const touch = event?.touches?.[0] || event?.changedTouches?.[0]
	return {
		x: touch?.clientX ?? touch?.pageX ?? touch?.x ?? 0,
		y: touch?.clientY ?? touch?.pageY ?? touch?.y ?? 0
	}
}

const getFriendUserId = (item) => resolveFriendUserId(item)

const getFriendOffset = (friendUserId) => swipeOffsets.value[friendUserId] || 0

const isSwipeItemActive = (item) => getFriendOffset(getFriendUserId(item)) < 0

const setFriendOffset = (friendUserId, offset) => {
	swipeOffsets.value = {
		...swipeOffsets.value,
		[friendUserId]: offset
	}
}

const closeSwipeItem = (friendUserId) => {
	if (!friendUserId) return
	setFriendOffset(friendUserId, 0)
	if (openFriendUserId.value === friendUserId) {
		openFriendUserId.value = 0
	}
}

const closeOtherSwipeItems = (activeFriendUserId = 0) => {
	const nextOffsets = {}
	Object.keys(swipeOffsets.value).forEach((key) => {
		const currentId = Number(key)
		nextOffsets[currentId] = currentId === activeFriendUserId ? swipeOffsets.value[currentId] || 0 : 0
	})
	swipeOffsets.value = nextOffsets
	if (openFriendUserId.value && openFriendUserId.value !== activeFriendUserId) {
		openFriendUserId.value = 0
	}
}

const getFriendItemStyle = (item) => {
	const friendUserId = getFriendUserId(item)
	return {
		transform: `translate3d(${getFriendOffset(friendUserId)}px, 0, 0)`
	}
}

const handleFriendTap = (item) => {
	const friendUserId = getFriendUserId(item)
	if (!friendUserId) {
		uni.showToast({ title: '好友信息异常', icon: 'none' })
		return
	}

	if (openFriendUserId.value && openFriendUserId.value !== friendUserId) {
		closeSwipeItem(openFriendUserId.value)
		return
	}

	if (getFriendOffset(friendUserId) < 0) {
		closeSwipeItem(friendUserId)
		return
	}

	navigateToFriendDetail(item)
}

const handleItemTouchStart = (item, event) => {
	const friendUserId = getFriendUserId(item)
	if (!friendUserId) return

	closeOtherSwipeItems(friendUserId)
	const point = getTouchClient(event)
	touchState.value = {
		friendUserId,
		startX: point.x,
		startY: point.y,
		startOffset: getFriendOffset(friendUserId),
		direction: ''
	}
}

const handleItemTouchMove = (item, event) => {
	const friendUserId = getFriendUserId(item)
	const currentTouchState = touchState.value
	if (!friendUserId || currentTouchState.friendUserId !== friendUserId) return

	const point = getTouchClient(event)
	const deltaX = point.x - currentTouchState.startX
	const deltaY = point.y - currentTouchState.startY
	const absDeltaX = Math.abs(deltaX)
	const absDeltaY = Math.abs(deltaY)

	if (!currentTouchState.direction) {
		if (absDeltaY > absDeltaX && absDeltaY > 8) {
			touchState.value = {
				...currentTouchState,
				direction: 'vertical'
			}
			return
		}
		if (absDeltaX > 8) {
			touchState.value = {
				...currentTouchState,
				direction: 'horizontal'
			}
		}
	}

	if (touchState.value.direction !== 'horizontal') return

	const nextOffset = clampFriendSwipeOffset(currentTouchState.startOffset + deltaX, actionWidth.value)
	setFriendOffset(friendUserId, nextOffset)
}

const handleItemTouchEnd = (item) => {
	const friendUserId = getFriendUserId(item)
	const currentTouchState = touchState.value
	if (!friendUserId || currentTouchState.friendUserId !== friendUserId) return

	if (currentTouchState.direction === 'horizontal') {
		const nextOffset = resolveFriendSwipeEndOffset(getFriendOffset(friendUserId), actionWidth.value)
		setFriendOffset(friendUserId, nextOffset)
		openFriendUserId.value = nextOffset < 0 ? friendUserId : 0
	}

	touchState.value = createEmptyTouchState()
}

const removeFriendFromList = (friendUserId) => {
	friendList.value = friendList.value.filter(item => getFriendUserId(item) !== friendUserId)
	total.value = Math.max(0, total.value - 1)
	hasMore.value = friendList.value.length < total.value
	closeSwipeItem(friendUserId)
	if (!friendList.value.length) {
		friendState.value = resolveAsyncPageLoad(friendState.value, getAsyncPageRequest(friendState.value), { data: [] })
	}
}

const openFriendActionSheet = (item) => {
	const friendUserId = getFriendUserId(item)
	if (!friendUserId) {
		uni.showToast({ title: '好友信息异常', icon: 'none' })
		return
	}
	closeSwipeItem(friendUserId)
	uni.showActionSheet({
		itemList: ['拉黑', '删除'],
		success: ({ tapIndex }) => {
			if (tapIndex === 0) showBlacklistConfirm(item)
			if (tapIndex === 1) showDeleteConfirm(item)
		}
	})
}

const showDeleteConfirm = (item) => {
	const friendUserId = getFriendUserId(item)
	if (!friendUserId) {
		uni.showToast({ title: '好友信息异常', icon: 'none' })
		return
	}

	closeSwipeItem(friendUserId)
	uni.showModal({
		title: '删除好友',
		content: `确定删除好友「${item.nickname || '球友'}」吗？删除后将解除好友关系，需重新申请才能添加。`,
		confirmText: '删除',
		confirmColor: '#DC2626',
		success: async (res) => {
			if (res.confirm) {
				try {
					await deleteFriend(buildDeleteFriendPayload(item))
					removeFriendFromList(friendUserId)
					uni.showToast({ title: '已删除', icon: 'success' })
				} catch (e) {
					uni.showToast({ title: '删除失败', icon: 'none' })
				}
			}
		}
	})
}

const showBlacklistConfirm = (item) => {
	const friendUserId = getFriendUserId(item)
	if (!friendUserId) {
		uni.showToast({ title: '好友信息异常', icon: 'none' })
		return
	}

	closeSwipeItem(friendUserId)
	uni.showModal({
		title: '加入黑名单',
		content: `确定将「${item.nickname || '球友'}」加入黑名单吗？加入后会自动删除好友，并阻止彼此再次搜索和添加。可在 设置 - 黑名单 中移出。`,
		confirmText: '确认拉黑',
		confirmColor: '#DC2626',
		success: async (res) => {
			if (res.confirm) {
				try {
					await blacklistFriend(buildBlacklistFriendPayload(item))
					removeFriendFromList(friendUserId)
					uni.showToast({ title: '已加入黑名单', icon: 'success' })
				} catch (e) {
					uni.showToast({ title: '操作失败', icon: 'none' })
				}
			}
		}
	})
}

onLoad((options) => {
	mode.value = options.mode || 'default'
	const resolvedWidth = typeof uni.upx2px === 'function' ? uni.upx2px(FRIEND_ACTION_WIDTH_RPX) : 140
	actionWidth.value = resolvedWidth > 0 ? resolvedWidth : 140
	loadData(true)
})

onPullDownRefresh(() => {
	loadData(true)
})
</script>

<style lang="scss" scoped>
/* flex 容器不发生外边距塌陷，PK 报表模式顶部横幅的 margin 不会露出导航栏下的窗口底色。 */
.friend-list-page {
	display: flex;
	flex-direction: column;
	min-height: 100vh;
	padding-bottom: env(safe-area-inset-bottom);
	box-sizing: border-box;
	background: #F7F4EC;
}

.page-banner {
	display: flex;
	align-items: flex-start;
	gap: 12rpx;
	margin: 20rpx 24rpx 0;
	padding: 18rpx 20rpx;
	border-radius: 18rpx;
	background: rgba(224, 174, 18, 0.14);

	text {
		font-size: 24rpx;
		line-height: 1.6;
		color: var(--ui-brand-strong);
	}
}

.header-bar {
	display: flex;
	align-items: center;
	padding: 20rpx 24rpx;
	background: #fff;
	gap: 20rpx;

	.search-box {
		flex: 1;
		display: flex;
		align-items: center;
		background: #FAF8F2;
		border: 1rpx solid #E9E2CF;
		border-radius: 36rpx;
		padding: 16rpx 24rpx;
		gap: 12rpx;

		.search-placeholder {
			font-size: 28rpx;
			color: #9A8C67;
		}
	}

	.header-actions {
		.action-btn {
			position: relative;
			min-width: 72rpx;
			min-height: 72rpx;
			padding: 14rpx;
			display: flex;
			align-items: center;
			justify-content: center;
			box-sizing: border-box;

			.action-badge {
				position: absolute;
				top: 4rpx;
				right: 0;
				background: #ef4444;
				border-radius: 20rpx;
				min-width: 32rpx;
				height: 32rpx;
				display: flex;
				align-items: center;
				justify-content: center;
				padding: 0 8rpx;

				.badge-num {
					font-size: 20rpx;
					color: #fff;
					font-weight: 600;
				}
			}
		}
	}
}

.loading-state {
	display: flex;
	flex-direction: column;
	align-items: center;
	padding-top: 200rpx;
	.loading-text {
		margin-top: 16rpx;
		font-size: 28rpx;
		color: #9A8C67;
	}
}

.friend-list {
	padding: 20rpx 24rpx calc(20rpx + env(safe-area-inset-bottom));

	.friend-swipe-item {
		position: relative;
		margin-bottom: 16rpx;
		border-radius: 16rpx;
		overflow: hidden;
	}

	.swipe-actions {
		position: absolute;
		top: 0;
		right: 0;
		bottom: 0;
		width: 280rpx;
		display: flex;
		/* 未展开时完全隐藏，避免操作区从卡片圆角/边缘透出。 */
		opacity: 0;
		pointer-events: none;
		transition: opacity 0.18s ease;

		&.is-active {
			opacity: 1;
			pointer-events: auto;
		}

		.swipe-action-btn {
			flex: 1;
			display: flex;
			align-items: center;
			justify-content: center;

			text {
				font-size: 26rpx;
				font-weight: 600;
				color: #ffffff;
			}

			&.blacklist {
				background: #6E6242;
			}

			&.delete {
				background: var(--ui-danger-solid);
			}
		}
	}

	.friend-item {
		position: relative;
		z-index: 1;
		display: flex;
		align-items: center;
		background: #fff;
		border-radius: 16rpx;
		padding: 24rpx;
		transition: transform 0.18s ease;

		.friend-avatar {
			margin-right: 16rpx;
			flex-shrink: 0;
		}

		.friend-info {
			flex: 1;
			overflow: hidden;

			.friend-primary {
				display: flex;
				align-items: center;
				gap: 12rpx;

				.friend-name {
					font-size: 30rpx;
					font-weight: 500;
					color: #231C0B;
				}
				.friend-rank {
					font-size: 22rpx;
					color: var(--ui-brand-strong);
					background: rgba(224, 174, 18, 0.14);
					padding: 4rpx 14rpx;
					border-radius: 999rpx;
				}
			}

			.friend-sub {
				font-size: 24rpx;
				color: #9A8C67;
				margin-top: 6rpx;
			}
		}
	}

	.load-more {
		display: flex;
		justify-content: center;
		padding: 24rpx;
		.load-more-text {
			font-size: 26rpx;
			color: #6E6242;
		}
	}
}

.empty-state {
	display: flex;
	flex-direction: column;
	align-items: center;
	padding-top: 200rpx;

	.empty-icon {
		margin-bottom: 24rpx;
	}
	.empty-title {
		font-size: 32rpx;
		font-weight: 500;
		color: #231C0B;
		margin-bottom: 12rpx;
	}
	.empty-sub {
		font-size: 26rpx;
		color: #9A8C67;
		margin-bottom: 40rpx;
	}

	.add-btn {
		margin: 24rpx 0 0;
		background: #E0AE12;
		color: var(--ui-brand-on-primary);
		border-radius: 999rpx;
		padding: 0 60rpx;
		height: 80rpx;
		line-height: 80rpx;
		font-size: 28rpx;
		border: none;

		&::after {
			display: none;
		}
	}
}

.refresh-error-banner {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 20rpx;
	margin-bottom: 20rpx;
	padding: 18rpx 22rpx;
	border-radius: 14rpx;
	background: rgba(239, 68, 68, 0.1);
	color: var(--ui-danger);
	font-size: 24rpx;
}

.refresh-error-action {
	flex-shrink: 0;
	color: var(--ui-danger);
	font-weight: 600;
}

.friend-list-page.dark-mode {
	background: #141109;

	.page-banner {
		background: rgba(224, 174, 18, 0.20);

		text {
			color: #F0C542;
		}
	}

	.header-bar,
	.friend-list .friend-item {
		background: #1e180d;
	}

	.header-bar .search-box {
		background: #241D10;
		border-color: #3A2E16;
	}

	.friend-list .friend-item .friend-info .friend-primary {
		.friend-name {
			color: #fff7e1;
		}

		.friend-rank {
			background: rgba(224, 174, 18, 0.20);
			color: #F0C542;
		}
	}

	.loading-text,
	.search-placeholder,
	.friend-sub,
	.load-more-text,
	.empty-sub {
		color: #9f926e;
	}

	.empty-title {
		color: #fff7e1;
	}
}
</style>
