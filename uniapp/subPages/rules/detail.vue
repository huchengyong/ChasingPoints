<template>
	<view class="detail-page" :class="{ 'dark-mode': isDarkMode }">
		<view v-if="showAmericanNineNotice" class="category-notice">
			<text>美式九球暂无单独规则，以下内容与九球追分相同</text>
		</view>

		<!-- 内容类型 Tab -->
		<view class="content-tabs">
			<view
				v-for="tab in contentTabs"
				:key="tab.key"
				class="tab-item"
				:class="{ active: currentType === tab.key }"
				@tap="switchType(tab.key)"
			>
				<text>{{ tab.label }}</text>
			</view>
		</view>

		<!-- 加载中 -->
		<view v-if="loading" class="loading-state">
			<uni-icons type="spinner-cycle" size="36" color="#E0AE12"></uni-icons>
		</view>

		<!-- 内容列表 -->
		<view v-else-if="contentList.length > 0" class="content-list">
			<view
				v-for="(item, index) in contentList"
				:key="item.id || index"
				class="content-item"
			>
				<view class="item-header" @tap="toggleItem(index)">
					<text class="item-index">{{ index + 1 }}</text>
					<text class="item-title">{{ item.title }}</text>
					<uni-icons
						:type="expandedIndex === index ? 'up' : 'down'"
						size="16"
						color="#9A8C67"
					></uni-icons>
				</view>
				<view v-if="expandedIndex === index" class="item-content">
					<text>{{ item.content }}</text>
				</view>
			</view>
		</view>

		<view v-else-if="contentPageError" class="empty-state error-state">
			<uni-icons type="info" size="48" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons>
			<text class="empty-text">{{ contentPageError.title }}</text>
			<text class="error-text">{{ contentPageError.description }}</text>
			<button class="retry-btn" @tap="handleContentErrorAction">{{ contentPageError.actionText }}</button>
		</view>

		<!-- 空状态 -->
		<view v-else-if="contentState.status === ASYNC_PAGE_STATUS.EMPTY" class="empty-state">
			<text class="empty-text">暂无内容</text>
		</view>
	</view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad, onShareAppMessage } from '@dcloudio/uni-app'
import { getRuleContent } from '@/api/rules.js'
import { usePublicReadStore } from '@/store/publicRead.js'
import { getRuleCategoryLabel } from '@/utils/game-types.js'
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
const publicReadStore = usePublicReadStore()

const category = ref('snooker')
const currentType = ref('rule')
const contentList = ref([])
const loading = ref(true)
const expandedIndex = ref(-1)
const contentState = ref(createAsyncPageState({ data: [] }))
const contentPageError = computed(() => (
	contentState.value.status === ASYNC_PAGE_STATUS.ERROR
		? resolveAsyncPageErrorFeedback(contentState.value.error, { resource: '规则内容' })
		: null
))

const contentTabs = [
	{ key: 'rule', label: '规则' },
	{ key: 'foul', label: '犯规' },
	{ key: 'glossary', label: '术语' }
]

const resolveRuleCategory = (value) => {
	return value === 'american_nine' ? 'nine_ball' : value
}

const showAmericanNineNotice = computed(() => category.value === 'american_nine')

const getCategoryLabel = () => {
	return getRuleCategoryLabel(category.value, '规则')
}

const switchType = (type) => {
	if (currentType.value === type) return
	currentType.value = type
	expandedIndex.value = -1
	contentList.value = []
	contentState.value = {
		...contentState.value,
		status: ASYNC_PAGE_STATUS.IDLE,
		requestId: contentState.value.requestId + 1,
		data: [],
		hasData: false,
		error: null,
		refreshError: null
	}
	loadContent()
}

const toggleItem = (index) => {
	expandedIndex.value = expandedIndex.value === index ? -1 : index
}

const loadContent = async () => {
	const nextState = beginAsyncPageLoad(contentState.value, { emptyData: [] })
	const pageRequest = getAsyncPageRequest(nextState)
	contentState.value = nextState
	loading.value = nextState.status === ASYNC_PAGE_STATUS.LOADING
	try {
		const resolvedCategory = resolveRuleCategory(category.value)
		const res = await publicReadStore.loadStatic(
			`rules:content:${resolvedCategory}:${currentType.value}`,
			() => getRuleContent({ category: resolvedCategory, content_type: currentType.value })
		)
		if (contentState.value.requestId !== pageRequest.requestId) return
		if (!res || res.success === false) throw createRequestError({ message: res?.message || '加载规则内容失败', category: 'business' })
		contentList.value = res.list || []
		contentState.value = resolveAsyncPageLoad(contentState.value, pageRequest, { data: contentList.value })
	} catch (e) {
		if (contentState.value.requestId !== pageRequest.requestId) return
		contentState.value = rejectAsyncPageLoad(contentState.value, pageRequest, e)
	} finally {
		if (contentState.value.requestId !== pageRequest.requestId) return
		loading.value = false
	}
}

const retryContent = () => loadContent()

const handleContentErrorAction = () => {
	if (contentState.value.error?.category === 'permission' || contentState.value.error?.category === 'not-found') {
		uni.navigateBack({ delta: 1 })
		return
	}
	retryContent()
}

onLoad((options) => {
	if (options.category) {
		category.value = options.category
	}
	// 动态设置导航栏标题
	uni.setNavigationBarTitle({ title: getCategoryLabel() })
	loadContent()
})

onShareAppMessage(() => buildPageShareCard(
	getCategoryLabel(),
	`/subPages/rules/detail?category=${category.value}`
))
</script>

<style lang="scss" scoped>
.detail-page {
	min-height: 100vh;
	background: #F7F4EC;
}

.category-notice {
	padding: 20rpx 24rpx 0;
	font-size: 24rpx;
	line-height: 1.5;
	color: #6E6242;
}

.content-tabs {
	display: flex;
	padding: 24rpx;
	gap: 16rpx;

	.tab-item {
		flex: 1;
		text-align: center;
		padding: 16rpx 0;
		border-radius: 12rpx;
		background: #fff;
		font-size: 28rpx;
		color: #6E6242;

		&.active {
			background: #E0AE12;
			color: var(--ui-brand-on-primary);
		}
	}
}

.loading-state {
	display: flex;
	justify-content: center;
	padding-top: 120rpx;
}

.content-list {
	padding: 0 24rpx;

	.content-item {
		background: #fff;
		border-radius: 16rpx;
		margin-bottom: 16rpx;
		overflow: hidden;

		.item-header {
			display: flex;
			align-items: center;
			padding: 28rpx 28rpx;
			gap: 16rpx;

			.item-index {
				width: 48rpx;
				height: 48rpx;
				border-radius: 50%;
				background: rgba(224, 174, 18, 0.12);
				color: var(--ui-brand-strong);
				font-size: 24rpx;
				font-weight: 600;
				display: flex;
				align-items: center;
				justify-content: center;
				flex-shrink: 0;
			}

			.item-title {
				flex: 1;
				font-size: 28rpx;
				font-weight: 500;
				color: #231C0B;
			}
		}

		.item-content {
			padding: 0 28rpx 28rpx 92rpx;
			font-size: 26rpx;
			color: #6E6242;
			line-height: 1.8;
		}
	}
}

.empty-state {
	text-align: center;
	padding-top: 120rpx;
	.empty-text {
		font-size: 28rpx;
		color: #9A8C67;
	}
}

.error-state {
	display: flex;
	flex-direction: column;
	align-items: center;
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
	background: #E0AE12;
	color: var(--ui-brand-on-primary);
	font-size: 28rpx;
	font-weight: 600;
}

.retry-btn::after {
	display: none;
}

.detail-page.dark-mode {
	background: #141109;

	.content-list .content-item .item-header .item-title {
		color: #fff7e1;
	}

	.content-tabs .tab-item,
	.content-list .content-item {
		background: #1e180d;
	}

	.content-tabs .tab-item {
		color: #d7c89b;

		&.active {
			background: #E0AE12;
			color: var(--ui-brand-on-primary);
		}
	}

	.category-notice {
		color: #d7c89b;
	}

	.content-list .content-item .item-content,
	.empty-text,
	.error-text {
		color: #9f926e;
	}
}
</style>
