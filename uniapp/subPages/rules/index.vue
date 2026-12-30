<template>
	<view class="rules-page" :class="{ 'dark-mode': isDarkMode }">
		<!-- 搜索栏 -->
		<view class="search-bar">
			<uni-icons type="search" size="18" color="#9A8C67"></uni-icons>
			<input
				class="search-input"
				v-model="searchKeyword"
				placeholder-style="color: #9A8C67"
				placeholder="搜索规则、术语..."
				confirm-type="search"
				@confirm="handleSearch"
			/>
		</view>

		<!-- 搜索结果 -->
		<view v-if="showSearchResults" class="search-results">
			<view class="section-title">
				<text>搜索结果</text>
				<text class="clear-btn" @tap="clearSearch">清除</text>
			</view>
			<view v-if="searchLoading" class="loading-state">
				<uni-icons type="spinner-cycle" size="28" color="#E0AE12"></uni-icons>
			</view>
			<view v-else-if="searchPageError" class="error-state">
				<uni-icons type="info" size="44" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons>
				<text class="error-title">{{ searchPageError.title }}</text>
				<text class="error-text">{{ searchPageError.description }}</text>
				<button class="retry-btn" @tap="handleSearchErrorAction">{{ searchPageError.actionText }}</button>
			</view>
			<view v-else-if="searchResults.length > 0">
				<view
					v-for="(item, index) in searchResults"
					:key="item.id ?? index"
					class="result-item"
					@tap="toggleResult(item.id ?? index)"
				>
					<view class="result-header">
						<text class="result-title">{{ item.title }}</text>
						<uni-icons
							:type="expandedResultId === (item.id ?? index) ? 'up' : 'down'"
							size="14"
							:color="isDarkMode ? '#9f926e' : '#9A8C67'"
						></uni-icons>
					</view>
					<view v-if="expandedResultId === (item.id ?? index)" class="result-content">
						<text>{{ item.content }}</text>
					</view>
				</view>
			</view>
			<view v-else-if="searchState.status === ASYNC_PAGE_STATUS.EMPTY" class="empty-hint">
				<text>未找到相关内容</text>
			</view>
		</view>

		<!-- 球种卡片 -->
		<view v-else>
			<view class="section-title"><text>选择球种</text></view>
			<view class="game-cards">
				<view class="game-card chinese-eight" @tap="goToDetail('chinese_eight')">
					<uni-icons type="smallcircle" size="28" :color="isDarkMode ? '#F7F4EC' : '#231C0B'"></uni-icons>
					<view class="card-info">
						<text class="card-name">中式八球</text>
						<text class="card-desc">中国流行的花色球比赛</text>
					</view>
					<uni-icons type="right" size="18" color="#9A8C67"></uni-icons>
				</view>
				<view class="game-card nine-ball" @tap="goToDetail('nine_ball')">
					<uni-icons type="smallcircle" size="28" color="#E0AE12"></uni-icons>
					<view class="card-info">
						<text class="card-name">九球追分</text>
						<text class="card-desc">9球制，必须按顺序击球</text>
					</view>
					<uni-icons type="right" size="18" color="#9A8C67"></uni-icons>
				</view>
				<view class="game-card snooker" @tap="goToDetail('snooker')">
					<uni-icons type="smallcircle-filled" size="28" color="#EF4444"></uni-icons>
					<view class="card-info">
						<text class="card-name">斯诺克</text>
						<text class="card-desc">22球制台球，得分制比赛</text>
					</view>
					<uni-icons type="right" size="18" color="#9A8C67"></uni-icons>
				</view>
				<view class="game-card nine-ball" @tap="goToDetail('american_nine')">
					<uni-icons type="smallcircle" size="28" color="#F97316"></uni-icons>
					<view class="card-info">
						<text class="card-name">美式九球</text>
						<text class="card-desc">赛局制九球，支持普胜、小金和大金</text>
					</view>
					<uni-icons type="right" size="18" color="#9A8C67"></uni-icons>
				</view>
			</view>

			<!-- 术语词典入口 -->
			<view class="glossary-entry" @tap="goToGlossary">
				<view class="glossary-left">
					<uni-icons type="font" size="28" :color="isDarkMode ? '#F0C542' : '#C69200'"></uni-icons>
					<view class="glossary-info">
						<text class="glossary-name">术语词典</text>
					</view>
				</view>
				<uni-icons type="right" size="18" color="#9A8C67"></uni-icons>
			</view>
		</view>
	</view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onShareAppMessage } from '@dcloudio/uni-app'
import { searchRules } from '@/api/rules.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { buildPageShareCard } from '@/utils/share-card.js'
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

const searchKeyword = ref('')
const searchResults = ref([])
const searchLoading = ref(false)
const showSearchResults = ref(false)
const searchState = ref(createAsyncPageState({ data: [] }))
const searchPageError = computed(() => (
	searchState.value.status === ASYNC_PAGE_STATUS.ERROR
		? resolveAsyncPageErrorFeedback(searchState.value.error, { resource: '规则搜索' })
		: null
))

const expandedResultId = ref(null)

const toggleResult = (id) => {
	expandedResultId.value = expandedResultId.value === id ? null : id
}

const handleSearch = async () => {
	if (!searchKeyword.value.trim()) return
	expandedResultId.value = null
	showSearchResults.value = true
	const nextState = beginAsyncPageLoad(searchState.value, { emptyData: [] })
	const pageRequest = getAsyncPageRequest(nextState)
	searchState.value = nextState
	searchLoading.value = true
	try {
		const res = await searchRules({ keyword: searchKeyword.value.trim() })
		if (searchState.value.requestId !== pageRequest.requestId) return
		if (!res || res.success === false) throw createRequestError({ message: res?.message || '搜索规则失败', category: 'business' })
		searchResults.value = res.list || []
		searchState.value = resolveAsyncPageLoad(searchState.value, pageRequest, { data: searchResults.value })
	} catch (e) {
		if (searchState.value.requestId !== pageRequest.requestId) return
		searchState.value = rejectAsyncPageLoad(searchState.value, pageRequest, e)
	} finally {
		if (searchState.value.requestId !== pageRequest.requestId) return
		searchLoading.value = false
	}
}

const clearSearch = () => {
	expandedResultId.value = null
	searchKeyword.value = ''
	searchResults.value = []
	showSearchResults.value = false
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

const retrySearch = () => handleSearch()

const handleSearchErrorAction = () => {
	if (searchState.value.error?.category === 'permission' || searchState.value.error?.category === 'not-found') {
		uni.navigateBack({ delta: 1 })
		return
	}
	retrySearch()
}

const goToDetail = (category) => {
	uni.navigateTo({ url: '/subPages/rules/detail?category=' + category })
}

const goToGlossary = () => {
	uni.navigateTo({ url: '/subPages/rules/glossary' })
}

onShareAppMessage(() => buildPageShareCard('台球规则百科', '/subPages/rules/index'))
</script>

<style lang="scss" scoped>
.rules-page {
	min-height: 100vh;
	background: #F7F4EC;
	padding: 24rpx;
}

.search-bar {
	display: flex;
	align-items: center;
	background: #fff;
	border-radius: 16rpx;
	padding: 16rpx 24rpx;
	margin-bottom: 32rpx;
	gap: 12rpx;

	.search-input {
		flex: 1;
		font-size: 28rpx;
		color: #231C0B;
	}
}

.section-title {
	display: flex;
	justify-content: space-between;
	align-items: center;
	padding: 16rpx 8rpx;
	font-size: 28rpx;
	font-weight: 600;
	color: #6E6242;

	.clear-btn {
		font-size: 24rpx;
		color: var(--ui-brand-strong);
		font-weight: 400;
	}
}

.game-cards {
	.game-card {
		display: flex;
		align-items: center;
		background: #fff;
		border-radius: 16rpx;
		padding: 32rpx 28rpx;
		margin-bottom: 16rpx;
		gap: 20rpx;

		.card-info {
			flex: 1;
			.card-name {
				font-size: 30rpx;
				font-weight: 600;
				color: #231C0B;
				display: block;
				margin-bottom: 6rpx;
			}
			.card-desc {
				font-size: 24rpx;
				color: #9A8C67;
			}
		}
	}
}

.glossary-entry {
	display: flex;
	align-items: center;
	justify-content: space-between;
	background: #fff;
	border-radius: 16rpx;
	padding: 32rpx 28rpx;
	margin-top: 16rpx;

	.glossary-left {
		display: flex;
		align-items: center;
		gap: 20rpx;

		.glossary-info {
			.glossary-name {
				font-size: 30rpx;
				font-weight: 600;
				color: #231C0B;
				display: block;
			}
		}
	}
}

.search-results {
	.result-item {
		background: #fff;
		border-radius: 12rpx;
		padding: 24rpx 28rpx;
		margin-bottom: 12rpx;

		.result-header {
			display: flex;
			align-items: center;
			justify-content: space-between;
			gap: 16rpx;
		}

		.result-title {
			flex: 1;
			font-size: 28rpx;
			color: #231C0B;
			line-height: 1.5;
		}

		.result-content {
			margin-top: 16rpx;
			font-size: 26rpx;
			color: #6E6242;
			line-height: 1.8;
		}
	}
}

.loading-state {
	display: flex;
	justify-content: center;
	padding: 60rpx 0;
}

.empty-hint {
	text-align: center;
	padding: 60rpx 0;
	font-size: 28rpx;
	color: #9A8C67;
}

.error-state {
	display: flex;
	flex-direction: column;
	align-items: center;
	gap: 16rpx;
	padding: 60rpx 32rpx;
	text-align: center;
}

.error-title {
	font-size: 30rpx;
	font-weight: 600;
	color: #231C0B;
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
	border-radius: 38rpx;
	background: #E0AE12;
	color: var(--ui-brand-on-primary);
	font-size: 28rpx;
	font-weight: 600;
}

.retry-btn::after {
	display: none;
}

.rules-page.dark-mode {
	background: #141109;

	.search-bar,
	.game-cards .game-card,
	.glossary-entry,
	.search-results .result-item {
		background: #1e180d;
	}

	.search-input,
	.game-cards .game-card .card-info .card-name,
	.glossary-entry .glossary-info .glossary-name,
	.search-results .result-title {
		color: #fff7e1;
	}

	.section-title,
	.game-cards .game-card .card-info .card-desc,
	.empty-hint,
	.error-text {
		color: #9f926e;
	}

	.search-results .result-content {
		color: #d7c89b;
	}

	.error-title {
		color: #fff7e1;
	}
}
</style>
