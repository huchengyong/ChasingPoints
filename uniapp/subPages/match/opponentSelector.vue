<template>
	<view class="opponent-selector" :class="{ 'dark-mode': isDarkMode }">
		<view class="selector-intro">
			<text class="selector-title">选择一位球友</text>
			<text class="selector-copy">好友优先展示，最近对手按最近对局排序。点头像直接进入约球发起页。</text>
		</view>

		<view v-if="loading" class="selector-state">
			<uni-icons type="spinner-cycle" size="38" color="#E0AE12"></uni-icons>
			<text>加载球友中...</text>
		</view>

		<view v-else-if="loadFailed" class="selector-state">
			<text class="selector-empty-title">加载球友失败</text>
			<text>{{ errorMessage }}</text>
			<button class="selector-action-btn" @tap="loadOpponents">重新加载</button>
		</view>

		<view v-else-if="opponents.length === 0" class="selector-state">
			<text class="selector-empty-title">暂无可邀请的球友</text>
			<text>先添加好友或完成一场平台注册对局后再试。</text>
			<button class="selector-action-btn" @tap="goAddFriend">去添加好友</button>
		</view>

		<view v-else class="opponent-list">
			<view
				v-for="item in opponents"
				:key="item.user_id"
				class="opponent-card"
				@tap="chooseOpponent(item)"
			>
				<image class="opponent-avatar" :src="resolveAvatarUrl(item.avatar, item.user_id)" mode="aspectFill" />
				<view class="opponent-copy">
					<text class="opponent-name">{{ item.nickname }}</text>
					<text class="opponent-source">{{ item.source === 'friend' ? '好友' : '最近对手' }}</text>
				</view>
				<uni-icons type="right" size="20" color="#9A8C67"></uni-icons>
			</view>
		</view>
	</view>
</template>

<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { getOpponentCandidates } from '@/api/opponent.js'
import { useUserStore } from '@/store/user.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { resolveAvatarUrl } from '@/utils/user-profile.js'

const { isDarkMode } = usePageTheme()
const userStore = useUserStore()
const loading = ref(true)
const loadFailed = ref(false)
const errorMessage = ref('')
const opponents = ref([])
const fromContext = ref('')
const gameTypePrefill = ref(0)
// 发起页「更换」进入时带回的表单状态；其他入口为空数组。
const formPrefill = ref([])
let requestSeq = 0
let disposed = false
let shouldReloadOnShow = false

const readIdentity = () => ({ userId: userStore.userId, authGeneration: userStore.authGeneration })
const isSameIdentity = (identity) => userStore.userId === identity.userId && userStore.authGeneration === identity.authGeneration

const loadOpponents = async () => {
	const requestId = ++requestSeq
	const identity = readIdentity()
	loading.value = true
	loadFailed.value = false
	errorMessage.value = ''
	try {
		const response = await getOpponentCandidates({ limit: 30 })
		if (disposed || requestId !== requestSeq || !isSameIdentity(identity)) return
		if (!response?.success) {
			opponents.value = []
			loadFailed.value = true
			errorMessage.value = response?.message || '请检查网络后重试'
			return
		}
		opponents.value = (response.list || []).map((item) => ({
			...item,
			nickname: item.name || item.nickname || ''
		}))
	} catch (error) {
		if (disposed || requestId !== requestSeq || !isSameIdentity(identity)) return
		console.error('加载PK对手失败', error)
		opponents.value = []
		loadFailed.value = true
		errorMessage.value = error?.message || '请检查网络后重试'
	} finally {
		if (!disposed && requestId === requestSeq && isSameIdentity(identity)) {
			loading.value = false
		}
	}
}

const goAddFriend = () => {
	shouldReloadOnShow = true
	uni.navigateTo({ url: '/subPages/social/addFriend' })
}

const chooseOpponent = (item) => {
	if (!item?.user_id) return
	const query = [
		`opponent_id=${item.user_id}`,
		`opponent_name=${encodeURIComponent(item.nickname || '')}`,
		`opponent_avatar=${encodeURIComponent(item.avatar || '')}`
	]
	if (gameTypePrefill.value > 0) query.push(`game_type=${gameTypePrefill.value}`)
	query.push(...formPrefill.value)
	uni.redirectTo({ url: `/subPages/match/challengeCompose?${query.join('&')}` })
}

onLoad((query = {}) => {
	if (query.from) fromContext.value = String(query.from)
	if (Number(query.game_type) > 0) gameTypePrefill.value = Number(query.game_type)
	if (query.from === 'challenge') {
		formPrefill.value = [`match_mode=${query.match_mode || 'ranked'}`]
		if (query.scheduled_start_at) formPrefill.value.push(`scheduled_start_at=${encodeURIComponent(String(query.scheduled_start_at))}`)
		if (query.scheduled_end_at) formPrefill.value.push(`scheduled_end_at=${encodeURIComponent(String(query.scheduled_end_at))}`)
		if (query.message) formPrefill.value.push(`message=${encodeURIComponent(String(query.message))}`)
	}
})

onShow(() => {
	if (!shouldReloadOnShow) return
	shouldReloadOnShow = false
	loadOpponents()
})

onMounted(loadOpponents)
onUnmounted(() => {
	disposed = true
	requestSeq += 1
})
</script>

<style lang="scss" scoped>
@import './opponentSelector.scss';
</style>
