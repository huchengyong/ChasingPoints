<template>
	<view class="add-friend-page" :class="{ 'dark-mode': isDarkMode }">
		<!-- 搜索框 -->
		<view class="search-bar">
			<view class="search-input-wrap">
				<uni-icons type="search" size="18" color="#9A8C67"></uni-icons>
				<input
					class="search-input"
					v-model="keyword"
					placeholder-style="color: #9A8C67"
					placeholder="搜索昵称或手机号"
					aria-label="搜索昵称或手机号"
					confirm-type="search"
					@confirm="doSearch"
				/>
				<view v-if="keyword" class="clear-btn" aria-label="清空搜索" @tap="clearSearch">
					<uni-icons type="clear" size="18" color="#9A8C67"></uni-icons>
				</view>
			</view>
			<button class="search-btn" :disabled="searching" @tap="doSearch">
				<text>搜索</text>
			</button>
		</view>

		<!-- 加载中 -->
		<view v-if="searching" class="loading-state">
			<uni-icons type="spinner-cycle" size="36" color="#E0AE12"></uni-icons>
			<text class="loading-text">搜索中...</text>
		</view>

		<view v-else-if="searchPageError" class="error-state">
			<uni-icons type="info" size="48" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons>
			<text class="error-title">{{ searchPageError.title }}</text>
			<text class="error-text">{{ searchPageError.description }}</text>
			<button class="retry-btn" @tap="handleSearchErrorAction">{{ searchPageError.actionText }}</button>
		</view>

		<!-- 搜索结果 -->
		<view v-else-if="hasSearched" class="result-list">
			<view v-if="searchState.status === ASYNC_PAGE_STATUS.EMPTY" class="empty-result">
				<text class="empty-text">未找到相关用户</text>
			</view>
			<view
				v-for="item in resultList"
				:key="item.user_id"
				class="user-item"
			>
				<image
					class="user-avatar"
					:src="resolveAvatarUrl(item.avatar, item.user_id)"
					mode="aspectFill"
				/>
				<view class="user-info">
					<text class="user-name">{{ item.nickname || '球友' }}</text>
					<text class="user-id">ID: {{ item.user_id }}</text>
				</view>
				<button
					v-if="item.status === 'friend'"
					class="status-btn friend"
					disabled
				>
					<text>已是好友</text>
				</button>
				<button
					v-else-if="item.status === 'pending'"
					class="status-btn pending"
					disabled
				>
					<text>已发送</text>
				</button>
				<button
					v-else
					class="status-btn add"
					:disabled="isAdding(item)"
					@tap="handleAdd(item)"
				>
					<text>{{ isAdding(item) ? '发送中…' : '添加' }}</text>
				</button>
			</view>
		</view>

		<!-- 初始引导 -->
		<view v-else class="guide-state">
			<view class="guide-icon" aria-hidden="true"><uni-icons type="search" size="48" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons></view>
		</view>
	</view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { searchUser, sendFriendRequest } from '@/api/friend.js'
import { normalizeSearchResultItem } from '@/utils/friend-entry.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { useUserStore } from '@/store/user.js'
import { resolveAvatarUrl } from '@/utils/user-profile.js'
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

const keyword = ref('')
const searching = ref(false)
const hasSearched = ref(false)
const resultList = ref([])
const addingUserIds = ref({})
const searchState = ref(createAsyncPageState({
	authGeneration: userStore.authGeneration,
	data: []
}))
const searchPageError = computed(() => (
	searchState.value.status === ASYNC_PAGE_STATUS.ERROR
		? resolveAsyncPageErrorFeedback(searchState.value.error, { resource: '搜索结果' })
		: null
))

const currentIdentityKey = () => `${userStore.userId}:${userStore.authGeneration}`

const doSearch = async () => {
	if (searching.value) return
	const kw = keyword.value.trim()
	if (!kw) {
		uni.showToast({ title: '请输入搜索内容', icon: 'none' })
		return
	}
	hasSearched.value = true
	const requestIdentityKey = currentIdentityKey()
	if (searchState.value.authGeneration !== userStore.authGeneration) {
		resultList.value = []
		searchState.value = createAsyncPageState({ authGeneration: userStore.authGeneration, data: [] })
	}
	const nextState = beginAsyncPageLoad(searchState.value, {
		authGeneration: userStore.authGeneration,
		emptyData: []
	})
	const pageRequest = getAsyncPageRequest(nextState)
	searchState.value = nextState
	searching.value = true
	try {
		const res = await searchUser({ keyword: kw, page: 1, page_size: 20 })
		if (currentIdentityKey() !== requestIdentityKey || searchState.value.requestId !== pageRequest.requestId || searchState.value.authGeneration !== pageRequest.authGeneration) return
		if (!res || res.success === false) throw createRequestError({ message: res?.message || '搜索用户失败', category: 'business' })
		resultList.value = (res.list || []).map(normalizeSearchResultItem)
		searchState.value = resolveAsyncPageLoad(searchState.value, pageRequest, { data: resultList.value })
	} catch (e) {
		if (currentIdentityKey() !== requestIdentityKey || searchState.value.requestId !== pageRequest.requestId || searchState.value.authGeneration !== pageRequest.authGeneration) return
		searchState.value = rejectAsyncPageLoad(searchState.value, pageRequest, e)
	} finally {
		if (currentIdentityKey() !== requestIdentityKey || searchState.value.requestId !== pageRequest.requestId || searchState.value.authGeneration !== pageRequest.authGeneration) return
		searching.value = false
	}
}

const clearSearch = () => {
	keyword.value = ''
	searching.value = false
	hasSearched.value = false
	resultList.value = []
	searchState.value = {
		...searchState.value,
		status: ASYNC_PAGE_STATUS.IDLE,
		requestId: searchState.value.requestId + 1,
		data: [],
		hasData: false,
		error: null,
		refreshError: null
	}
}

const retrySearch = () => doSearch()

const handleSearchErrorAction = () => {
	if (searchState.value.error?.category === 'permission' || searchState.value.error?.category === 'not-found') {
		uni.navigateBack({ delta: 1 })
		return
	}
	retrySearch()
}

const isAdding = (item) => Boolean(addingUserIds.value[item?.user_id])

const setAdding = (userId, adding) => {
	const next = { ...addingUserIds.value }
	if (adding) {
		next[userId] = true
	} else {
		delete next[userId]
	}
	addingUserIds.value = next
}

const handleAdd = async (item) => {
	if (isAdding(item)) return
	const requestIdentityKey = currentIdentityKey()
	setAdding(item.user_id, true)
	try {
		const res = await sendFriendRequest({ to_user_id: item.user_id, message: '' })
		if (currentIdentityKey() !== requestIdentityKey) return
		if (res.success) {
			item.status = 'pending'
			uni.showToast({ title: '请求已发送', icon: 'success' })
		} else {
			uni.showToast({ title: res.message || '发送失败', icon: 'none' })
		}
	} catch (e) {
		if (currentIdentityKey() !== requestIdentityKey) return
		uni.showToast({ title: e?.message || '发送失败', icon: 'none' })
	} finally {
		setAdding(item.user_id, false)
	}
}
</script>

<style lang="scss" scoped>
.add-friend-page {
	min-height: 100vh;
	padding-bottom: env(safe-area-inset-bottom);
	box-sizing: border-box;
	background: #F7F4EC;
}

.search-bar {
	display: flex;
	align-items: center;
	padding: 20rpx 24rpx;
	background: #fff;
	gap: 16rpx;

	.search-input-wrap {
		flex: 1;
		display: flex;
		align-items: center;
		background: #FAF8F2;
		border: 1rpx solid #E9E2CF;
		border-radius: 36rpx;
		padding: 14rpx 20rpx;
		gap: 12rpx;

		.search-input {
			flex: 1;
			font-size: 28rpx;
			color: #231C0B;
		}
		.clear-btn {
			padding: 12rpx;
			margin: -8rpx -8rpx -8rpx 0;
			display: flex;
			align-items: center;
			justify-content: center;
		}
	}

	.search-btn {
		margin: 0;
		padding: 0 28rpx;
		height: 68rpx;
		line-height: 68rpx;
		background: #E0AE12;
		color: var(--ui-brand-on-primary);
		border-radius: 999rpx;
		border: none;
		font-size: 28rpx;
		font-weight: 600;

		&::after {
			display: none;
		}

		&[disabled] {
			background: #E0AE12;
			color: var(--ui-brand-on-primary);
			opacity: 0.6;
		}

		text {
			font-size: 28rpx;
			color: var(--ui-brand-on-primary);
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

.result-list {
	padding: 20rpx 24rpx calc(20rpx + env(safe-area-inset-bottom));

	.empty-result {
		display: flex;
		justify-content: center;
		padding-top: 120rpx;
		.empty-text {
			font-size: 32rpx;
			font-weight: 600;
			color: #231C0B;
		}
	}

	.user-item {
		display: flex;
		align-items: center;
		background: #fff;
		border: 1rpx solid #E9E2CF;
		border-radius: 16rpx;
		padding: 24rpx;
		margin-bottom: 16rpx;

		.user-avatar {
			width: 88rpx;
			height: 88rpx;
			border-radius: 50%;
			margin-right: 20rpx;
			flex-shrink: 0;
		}

	.user-info {
		flex: 1;
		display: flex;
		flex-direction: column;
		.user-name {
			font-size: 30rpx;
			font-weight: 500;
			color: #231C0B;
		}
		.user-id {
			font-size: 24rpx;
			color: #9A8C67;
			margin-top: 4rpx;
		}
	}

		.status-btn {
			padding: 0 28rpx;
			height: 60rpx;
			line-height: 60rpx;
			border-radius: 999rpx;
			font-size: 24rpx;
			border: none;
			margin: 0;

			&::after {
				display: none;
			}

			&.add {
				background: #E0AE12;
				color: var(--ui-brand-on-primary);

				&[disabled] {
					background: #E0AE12;
					color: var(--ui-brand-on-primary);
					opacity: 0.6;
				}
			}
			&.pending,
			&.pending[disabled] {
				background: #E9E2CF;
				color: #9A8C67;
				opacity: 1;
			}
			&.friend,
			&.friend[disabled] {
				background: rgba(24, 176, 91, 0.12);
				color: #18B05B;
				opacity: 1;
			}
		}
	}
}

.guide-state {
	display: flex;
	flex-direction: column;
	align-items: center;
	padding-top: 240rpx;

	.guide-icon {
		margin-bottom: 24rpx;
	}
}

.error-state {
	display: flex;
	flex-direction: column;
	align-items: center;
	padding: 180rpx 48rpx 0;
	gap: 16rpx;
	box-sizing: border-box;
	text-align: center;
}

.error-title {
	font-size: 32rpx;
	font-weight: 600;
	color: #231C0B;
}

.error-text {
	font-size: 26rpx;
	line-height: 1.7;
	color: #6E6242;
}

.retry-btn {
	min-width: 200rpx;
	height: 76rpx;
	line-height: 76rpx;
	margin: 16rpx 0 0;
	padding: 0 32rpx;
	border-radius: 999rpx;
	border: none;
	background: #E0AE12;
	color: var(--ui-brand-on-primary);
	font-size: 28rpx;
	font-weight: 600;
}

.retry-btn::after {
	display: none;
}

.add-friend-page.dark-mode {
	background: #141109;

	.search-bar,
	.result-list .user-item {
		background: #1e180d;
		border-color: #3A2E16;
	}

	.search-bar .search-input-wrap {
		background: #241D10;
		border-color: #3A2E16;

		.search-input {
			color: #fff7e1;
		}
	}

	.result-list .user-item {
		.user-name {
			color: #fff7e1;
		}

		.status-btn.pending,
		.status-btn.pending[disabled] {
			background: #241D10;
			color: #9f926e;
			opacity: 1;
		}

		.status-btn.friend,
		.status-btn.friend[disabled] {
			background: rgba(34, 197, 94, 0.16);
			color: #22C55E;
			opacity: 1;
		}
	}

	.loading-text,
	.user-id,
	.error-text {
		color: #9f926e;
	}

	.empty-text,
	.error-title {
		color: #fff7e1;
	}
}
</style>
