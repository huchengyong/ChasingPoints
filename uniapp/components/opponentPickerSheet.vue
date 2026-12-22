<template>
	<view v-if="visible" class="opponent-sheet-root" :class="{ 'dark-mode': isDarkMode }">
		<view class="opponent-sheet-mask" @tap="handleClose" @touchmove.stop.prevent="noop"></view>
		<view class="opponent-sheet" role="dialog" aria-modal="true" aria-label="选择球友">
			<view class="sheet-handle"></view>
			<view class="sheet-head">
				<text class="sheet-title">选择球友</text>
				<view class="sheet-close" role="button" aria-label="关闭" @tap="handleClose">
					<text>关闭</text>
				</view>
			</view>

			<scroll-view scroll-y class="sheet-body">
				<view v-if="loading" class="sheet-state">
					<uni-icons type="spinner-cycle" size="34" color="#E0AE12"></uni-icons>
					<text class="sheet-state-text">加载球友中…</text>
				</view>

				<view v-else-if="loadFailed && opponents.length === 0" class="sheet-state">
					<text class="sheet-state-title">加载球友失败</text>
					<text class="sheet-state-text">{{ errorMessage }}</text>
					<button class="sheet-action-btn" @tap="retryLoad">重试</button>
				</view>

				<view v-else-if="loaded && opponents.length === 0" class="sheet-state">
					<text class="sheet-state-title">暂无可邀请的球友</text>
					<text class="sheet-state-text">先添加好友或完成一场对局后再试</text>
					<button class="sheet-action-btn" @tap="handleAddFriend">去添加好友</button>
				</view>

				<view v-else class="opponent-list">
					<view
						v-for="item in opponents"
						:key="item.user_id"
						class="opponent-item"
						:class="{ active: selectedId > 0 && item.user_id === selectedId }"
						:aria-selected="selectedId > 0 && item.user_id === selectedId ? 'true' : 'false'"
						@tap="handleSelect(item)"
					>
						<image class="opponent-avatar" :src="resolveAvatarUrl(item.avatar, item.user_id)" mode="aspectFill"></image>
						<view class="opponent-info">
							<text class="opponent-name">{{ item.nickname || '球友' }}</text>
							<text class="opponent-source">{{ item.source === 'friend' ? '好友' : '最近对手' }}</text>
						</view>
						<uni-icons
							v-if="selectedId > 0 && item.user_id === selectedId"
							type="checkmarkempty"
							size="20"
							:color="isDarkMode ? '#F0C542' : '#C69200'"
						></uni-icons>
					</view>
				</view>
			</scroll-view>
		</view>
	</view>
</template>

<script setup>
import { onUnmounted, ref, watch } from 'vue'
import { getOpponentCandidates } from '@/api/opponent.js'
import { useUserStore } from '@/store/user.js'
import { resolveAvatarUrl } from '@/utils/user-profile.js'

const props = defineProps({
	visible: {
		type: Boolean,
		default: false
	},
	isDarkMode: {
		type: Boolean,
		default: false
	},
	selectedId: {
		type: Number,
		default: 0
	}
})

const emit = defineEmits(['close', 'select', 'add-friend'])

const userStore = useUserStore()
const loading = ref(false)
const loaded = ref(false)
const loadFailed = ref(false)
const errorMessage = ref('')
const opponents = ref([])

// 候选列表按 userId + authGeneration 与请求序号隔离，退出、切号或关闭后的旧响应不得回写。
let requestSeq = 0
let loadedIdentity = null
let inFlightIdentity = null
let disposed = false

const noop = () => {}
const readIdentity = () => ({ userId: userStore.userId, authGeneration: userStore.authGeneration })
const isSameIdentity = (a, b) => Boolean(a && b) && a.userId === b.userId && a.authGeneration === b.authGeneration

const resetState = () => {
	requestSeq += 1
	loading.value = false
	loaded.value = false
	loadFailed.value = false
	errorMessage.value = ''
	opponents.value = []
	loadedIdentity = null
	inFlightIdentity = null
}

const loadOpponents = async ({ force = false } = {}) => {
	const identity = readIdentity()
	if (!identity.userId) {
		resetState()
		return
	}
	if (!force && loaded.value && isSameIdentity(loadedIdentity, identity)) return
	if (!force && loading.value && isSameIdentity(inFlightIdentity, identity)) return

	const requestId = ++requestSeq
	inFlightIdentity = identity
	loading.value = true
	loadFailed.value = false
	errorMessage.value = ''

	try {
		const response = await getOpponentCandidates({ limit: 30 })
		if (disposed || requestId !== requestSeq || !isSameIdentity(readIdentity(), identity)) return
		if (!response?.success) {
			opponents.value = []
			loaded.value = false
			loadedIdentity = null
			loadFailed.value = true
			errorMessage.value = response?.message || '请检查网络后重试'
			return
		}
		opponents.value = (response.list || []).map((item) => ({
			...item,
			nickname: item.name || item.nickname || ''
		}))
		loaded.value = true
		loadedIdentity = identity
	} catch (error) {
		if (disposed || requestId !== requestSeq || !isSameIdentity(readIdentity(), identity)) return
		opponents.value = []
		loaded.value = false
		loadedIdentity = null
		loadFailed.value = true
		errorMessage.value = error?.message || '请检查网络后重试'
	} finally {
		if (!disposed && requestId === requestSeq && isSameIdentity(readIdentity(), identity)) {
			loading.value = false
			inFlightIdentity = null
		}
	}
}

const retryLoad = () => {
	loadOpponents({ force: true })
}

const handleClose = () => {
	emit('close')
}

const handleSelect = (item) => {
	if (!item?.user_id) return
	emit('select', {
		id: Number(item.user_id) || 0,
		nickname: item.nickname || '',
		avatar: item.avatar || ''
	})
}

const handleAddFriend = () => {
	// 跳去添加好友后失效缓存，返回再次打开时重新拉取最新候选。
	loaded.value = false
	loadedIdentity = null
	emit('add-friend')
}

watch(
	() => `${userStore.userId ?? ''}:${userStore.authGeneration ?? 0}`,
	(next, prev) => {
		if (next === prev) return
		resetState()
		if (!props.visible) return
		if (userStore.userId) {
			loadOpponents({ force: true })
		} else {
			emit('close')
		}
	}
)

watch(
	() => props.visible,
	(visible) => {
		if (visible) {
			if (!isSameIdentity(loadedIdentity, readIdentity())) {
				resetState()
			}
			loadOpponents()
		} else if (loading.value) {
			requestSeq += 1
			loading.value = false
			inFlightIdentity = null
		}
	},
	{ immediate: true }
)

onUnmounted(() => {
	disposed = true
	requestSeq += 1
})
</script>

<style lang="scss" scoped>
.opponent-sheet-mask {
	position: fixed;
	left: 0;
	right: 0;
	top: 0;
	bottom: 0;
	z-index: 900;
	background: rgba(0, 0, 0, 0.5);
}

.opponent-sheet {
	position: fixed;
	left: 0;
	right: 0;
	bottom: 0;
	z-index: 910;
	max-height: 76vh;
	display: flex;
	flex-direction: column;
	padding: 18rpx 28rpx calc(24rpx + env(safe-area-inset-bottom));
	border-radius: 32rpx 32rpx 0 0;
	background: #FFFFFF;
	box-shadow: 0 -12rpx 44rpx rgba(31, 26, 16, 0.14);
	box-sizing: border-box;
}

.sheet-handle {
	width: 72rpx;
	height: 8rpx;
	margin: 0 auto 20rpx;
	border-radius: 999rpx;
	background: #E9E2CF;
	flex-shrink: 0;
}

.sheet-head {
	display: flex;
	align-items: center;
	justify-content: space-between;
	margin-bottom: 16rpx;
	flex-shrink: 0;
}

.sheet-title {
	font-size: 32rpx;
	font-weight: 700;
	color: #231C0B;
}

.sheet-close {
	min-width: 88rpx;
	min-height: 64rpx;
	display: flex;
	align-items: center;
	justify-content: flex-end;
	padding: 12rpx 8rpx 12rpx 24rpx;
	box-sizing: border-box;
	font-size: 26rpx;
	color: #6E6242;
}

.sheet-body {
	flex: 1;
	min-height: 0;
	max-height: 56vh;
}

.sheet-state {
	min-height: 360rpx;
	padding: 24rpx 16rpx;
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	gap: 14rpx;
	text-align: center;
	box-sizing: border-box;
}

.sheet-state-title {
	font-size: 32rpx;
	font-weight: 700;
	color: #231C0B;
}

.sheet-state-text {
	font-size: 26rpx;
	line-height: 1.5;
	color: #6E6242;
}

.sheet-action-btn {
	height: 76rpx;
	line-height: 76rpx;
	margin: 12rpx 0 0;
	padding: 0 44rpx;
	border-radius: 999rpx;
	background: #E0AE12;
	color: var(--ui-brand-on-primary);
	font-size: 28rpx;
	font-weight: 600;

	&::after {
		display: none;
	}

	&:active {
		opacity: 0.88;
	}
}

.opponent-list {
	display: flex;
	flex-direction: column;
	gap: 16rpx;
	padding-bottom: 8rpx;
}

.opponent-item {
	display: flex;
	align-items: center;
	gap: 20rpx;
	padding: 20rpx 22rpx;
	border-radius: 20rpx;
	background: #FAF8F2;
	border: 1rpx solid #E9E2CF;

	&.active {
		background: rgba(224, 174, 18, 0.12);
		border-color: #E0AE12;
	}

	&:active {
		opacity: 0.85;
	}
}

.opponent-avatar {
	width: 80rpx;
	height: 80rpx;
	border-radius: 50%;
	background: #E9E2CF;
	flex-shrink: 0;
}

.opponent-info {
	flex: 1;
	min-width: 0;
	display: flex;
	flex-direction: column;
	gap: 6rpx;
}

.opponent-name {
	font-size: 30rpx;
	font-weight: 600;
	color: #231C0B;
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.opponent-source {
	font-size: 24rpx;
	color: #9A8C67;
}

.dark-mode {
	.opponent-sheet {
		background: #1E180D;
		box-shadow: 0 -12rpx 44rpx rgba(0, 0, 0, 0.36);
	}

	.sheet-handle {
		background: #3A2E16;
	}

	.sheet-title,
	.sheet-state-title,
	.opponent-name {
		color: #FFF7E1;
	}

	.sheet-close,
	.sheet-state-text {
		color: #D7C89B;
	}

	.opponent-item {
		background: #241D10;
		border-color: #3A2E16;

		&.active {
			background: rgba(224, 174, 18, 0.16);
			border-color: #E0AE12;
		}
	}

	.opponent-avatar {
		background: #3A2E16;
	}

	.opponent-source {
		color: #9F926E;
	}
}
</style>
