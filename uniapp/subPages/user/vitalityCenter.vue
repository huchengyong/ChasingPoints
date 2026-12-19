<template>
	<view class="vc-page" :class="{ 'dark-mode': isDarkMode }">
		<scroll-view
			class="vc-scroll"
			scroll-y
			:refresher-enabled="userStore.isLoggedIn"
			:refresher-triggered="refreshing"
			@refresherrefresh="handleRefresh"
			@scrolltolower="handleLoadMore"
		>
			<view v-if="!userStore.isLoggedIn" class="state-card">
				<uni-icons type="locked" size="42" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons>
				<text class="state-title">登录后查看活力中心</text>
				<button class="retry-btn" @tap="goToLogin">去登录</button>
			</view>

			<template v-else-if="status">
				<!-- 活力概览英雄卡 -->
				<view class="hero-card">
					<view class="hero-head">
						<view>
							<text class="hero-kicker">今日排位活力</text>
							<view class="hero-num-row">
								<text class="hero-num">{{ status.current_vitality }}</text>
								<text class="hero-max">/ {{ status.max_vitality }}</text>
							</view>
						</view>
						<view class="hero-right">
							<button class="rule-pill" @tap="openRules">规则说明</button>
						</view>
					</view>

					<view class="vitality-bar">
						<view
							v-for="idx in maxDots"
							:key="idx"
							class="vitality-seg"
							:class="{ 'is-active': idx <= status.current_vitality }"
						></view>
					</view>

					<view class="hero-meta">
						<text class="hero-tip">
							{{ status.gate_enabled ? '排位输球扣 1 活力；定级赛前 10 场不扣，练习赛不限。' : '当前未开启活力限制。' }}
						</text>
						<text v-if="status.next_refill_at" class="hero-refill">
							下次自动补满：{{ formatShortTime(status.next_refill_at) }}
						</text>
					</view>
				</view>

				<!-- 复活卡获取入口 -->
				<view class="section-card">
					<view class="section-head">
						<text class="section-title">恢复活力途径</text>
						<text v-if="cardSummarySub" class="section-sub">{{ cardSummarySub }}</text>
					</view>

					<view class="benefit-row">
						<view class="benefit-copy">
							<text class="benefit-title">会员每日领复活卡</text>
							<text class="benefit-desc">
								{{ status.is_member ? '当日有效，使用立即回满活力' : '开通 VIP 每日可领 1 张限时复活卡' }}
							</text>
						</view>
						<button
							v-if="status.is_member"
							class="action-btn"
							:disabled="!status.member_daily_card_enabled || status.member_daily_card_claimed || acting"
							@tap="handleClaimMemberCard"
						>
							{{ status.member_daily_card_claimed ? '今日已领' : (status.member_daily_card_enabled ? '立即领取' : '未开启') }}
						</button>
						<button v-else class="action-btn is-outline" @tap="openMemberCenter">去开通</button>
					</view>

					<view class="benefit-row">
						<view class="benefit-copy">
							<text class="benefit-title">
								连续签到 {{ status.checkin_streak_days }}/{{ status.checkin_target_days }} 天
							</text>
							<text class="benefit-desc">
								满 {{ status.checkin_target_days }} 天赠 1 张复活卡（{{ status.checkin_card_valid_days }} 天有效）
							</text>
						</view>
						<button
							class="action-btn"
							:disabled="status.checkin_today_done || acting"
							@tap="handleDailyCheckin"
						>
							{{ status.checkin_today_done ? '今日已签' : '立即签到' }}
						</button>
					</view>
				</view>

				<!-- 我的复活卡 -->
				<view class="section-card">
					<view class="section-head">
						<text class="section-title">我的复活卡</text>
						<text class="section-sub">{{ availableCards.length }} 张可用</text>
					</view>

					<view v-if="availableCards.length === 0" class="empty-box">
						<text class="empty-text">暂无可用复活卡</text>
					</view>

					<view v-for="card in availableCards" :key="card.id" class="card-row">
						<view class="card-copy">
							<text class="card-name">{{ getReviveCardTypeLabel(card.card_type) }}</text>
							<text class="card-exp">过期时间：{{ formatShortTime(card.expires_at) }}</text>
						</view>
						<button
							class="action-btn"
							:disabled="status.current_vitality > 0 || acting"
							@tap="handleUseCard(card)"
						>
							{{ status.current_vitality >= status.max_vitality ? '已满' : (status.current_vitality > 0 ? '未耗尽' : '立即使用') }}
						</button>
					</view>
				</view>

				<!-- 活力明细 -->
				<view class="section-card">
					<view class="section-head">
						<text class="section-title">活力明细</text>
						<text class="section-sub" v-if="logsTotal > 0">共 {{ logsTotal }} 条</text>
					</view>

					<view v-if="logsLoading && logs.length === 0" class="empty-box">
						<text class="empty-text">正在加载明细...</text>
					</view>
					<view v-else-if="logsLoadFailed && logs.length === 0" class="empty-box">
						<text class="empty-text">{{ logsErrorMessage || '明细加载失败' }}</text>
						<button class="retry-btn retry-btn--compact" @tap="loadLogs({ append: false })">重新加载</button>
					</view>
					<view v-else-if="logs.length === 0" class="empty-box">
						<text class="empty-text">暂无活力变化记录</text>
					</view>
					<view v-for="item in logs" :key="item.id" class="log-row">
						<view class="log-copy">
							<text class="log-title">{{ getVitalityBizTypeLabel(item.biz_type) }}</text>
							<text v-if="item.remark" class="log-remark">{{ item.remark }}</text>
							<text class="log-time">{{ formatShortTime(item.created_at) }} · 结余 {{ item.balance_after }}</text>
						</view>
						<text
							class="log-delta"
							:class="item.change_amount > 0 ? 'is-pos' : (item.change_amount < 0 ? 'is-neg' : 'is-zero')"
						>
							{{ item.change_amount > 0 ? `+${item.change_amount}` : item.change_amount }}
						</text>
					</view>
					<view v-if="logs.length > 0 && hasMoreLogs" class="load-more" @tap="handleLoadMore">
						<text>{{ logsLoading ? '加载中…' : '加载更多' }}</text>
					</view>
					<view v-else-if="logs.length > 0" class="load-more">
						<text>没有更多记录了</text>
					</view>
				</view>
			</template>

			<view v-else-if="statusLoadFailed" class="state-card">
				<uni-icons type="info" size="42" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons>
				<text class="state-title">活力信息加载失败</text>
				<text class="state-desc">{{ statusErrorMessage || '请稍后重试' }}</text>
				<button class="retry-btn" @tap="handleRetryStatus">重新加载</button>
			</view>

			<view v-else class="state-card">
				<uni-icons type="spinner-cycle" size="38" color="#E0AE12"></uni-icons>
				<text class="state-desc">加载中…</text>
			</view>
		</scroll-view>
	</view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { usePageTheme } from '@/utils/page-theme.js'
import { useUserStore } from '@/store/user.js'
import { useUserOverviewStore } from '@/store/userOverview.js'
import { useVitalityChaseStore } from '@/store/vitalityChase.js'
import {
	claimMemberReviveCard,
	dailyCheckin,
	getVitalityLogs,
	useReviveCard
} from '@/api/vitality.js'
import {
	getReviveCardTypeLabel,
	getVitalityBizTypeLabel
} from '@/utils/vitality-chase.js'
import { formatShortDateTime } from '@/utils/format.js'

const { isDarkMode } = usePageTheme()
const userStore = useUserStore()
const userOverviewStore = useUserOverviewStore()
const vcStore = useVitalityChaseStore()

const refreshing = ref(false)
const acting = ref(false)
const statusLoading = ref(false)
const statusLoadFailed = ref(false)
const statusErrorMessage = ref('')
const logs = ref([])
const logsTotal = ref(0)
const logsPage = ref(1)
const logsLoading = ref(false)
const logsLoadFailed = ref(false)
const logsErrorMessage = ref('')
const hasMoreLogs = ref(false)

const getIdentity = () => ({
	userId: userStore.userId,
	authGeneration: userStore.authGeneration
})

const status = computed(() => vcStore.vitalityStatus)

const maxDots = computed(() => {
	if (!status.value) return []
	const m = Number(status.value.max_vitality) || 3
	return Array.from({ length: Math.max(1, m) }, (_, i) => i + 1)
})

const availableCards = computed(() => (
	Array.isArray(status.value?.cards)
		? status.value.cards.filter((item) => item.status === 'available')
		: []
))

const cardSummarySub = computed(() => {
	if (!status.value) return ''
	if (status.value.is_member && status.value.member_daily_card_enabled && !status.value.member_daily_card_claimed) {
		return '今日可领 1 张'
	}
	return ''
})

const formatShortTime = (value) => {
	if (!value) return '--'
	return formatShortDateTime(value) || '--'
}

const loadStatus = async () => {
	const identity = getIdentity()
	if (!identity.userId) return
	statusLoading.value = true
	statusLoadFailed.value = false
	statusErrorMessage.value = ''
	try {
		await vcStore.fetchVitality(identity, { silent: true })
	} catch (error) {
		if (identity.userId !== userStore.userId || identity.authGeneration !== userStore.authGeneration) return
		statusErrorMessage.value = error?.message || ''
	} finally {
		if (identity.userId === userStore.userId && identity.authGeneration === userStore.authGeneration) {
			statusLoading.value = false
			statusLoadFailed.value = !vcStore.vitalityStatus
		}
	}
}

const loadLogs = async ({ append = false } = {}) => {
	if (logsLoading.value) return
	const identity = getIdentity()
	if (!identity.userId) return
	const targetPage = append ? logsPage.value + 1 : 1
	logsLoading.value = true
	logsLoadFailed.value = false
	logsErrorMessage.value = ''
	try {
		const res = await getVitalityLogs({ page: targetPage, page_size: 20 })
		if (identity.userId !== userStore.userId || identity.authGeneration !== userStore.authGeneration) return
		if (res?.success) {
			const list = Array.isArray(res.list) ? res.list : []
			logs.value = append ? [...logs.value, ...list] : list
			logsTotal.value = Number(res.total) || 0
			logsPage.value = targetPage
			hasMoreLogs.value = logs.value.length < logsTotal.value
			logsLoadFailed.value = false
		} else if (!append && logs.value.length === 0) {
			logsLoadFailed.value = true
			logsErrorMessage.value = res?.message || '明细加载失败'
		} else if (append) {
			uni.showToast({ title: res?.message || '加载更多失败', icon: 'none' })
		}
	} catch (error) {
		if (identity.userId !== userStore.userId || identity.authGeneration !== userStore.authGeneration) return
		if (!append && logs.value.length === 0) {
			logsLoadFailed.value = true
			logsErrorMessage.value = error?.message || '明细加载失败，请重试'
		} else if (append) {
			uni.showToast({ title: error?.message || '加载更多失败', icon: 'none' })
		}
	} finally {
		logsLoading.value = false
	}
}

onShow(async () => {
	if (!userStore.isLoggedIn) {
		vcStore.clear()
		logs.value = []
		logsLoadFailed.value = false
		logsErrorMessage.value = ''
		statusLoading.value = false
		statusLoadFailed.value = false
		statusErrorMessage.value = ''
		return
	}
	await Promise.allSettled([loadStatus(), loadLogs({ append: false })])
})

const handleRetryStatus = async () => {
	if (statusLoading.value) return
	await Promise.allSettled([loadStatus(), loadLogs({ append: false })])
}

const handleRefresh = async () => {
	refreshing.value = true
	await Promise.allSettled([loadStatus(), loadLogs({ append: false })])
	refreshing.value = false
}

const handleLoadMore = () => {
	if (!hasMoreLogs.value || logsLoading.value) return
	loadLogs({ append: true })
}

const handleClaimMemberCard = async () => {
	if (acting.value || !status.value || !status.value.member_daily_card_enabled || status.value.member_daily_card_claimed) return
	acting.value = true
	try {
		const res = await claimMemberReviveCard()
		if (res?.success) {
			uni.showToast({ title: res?.already_claimed ? '今日已领取' : '已领取', icon: 'success' })
			userOverviewStore.markDirty()
			await loadStatus()
		} else {
			uni.showToast({ title: res?.message || '领取失败', icon: 'none' })
		}
	} finally {
		acting.value = false
	}
}

const handleDailyCheckin = async () => {
	if (acting.value || !status.value || status.value.checkin_today_done) return
	acting.value = true
	try {
		const res = await dailyCheckin()
		if (res?.success) {
			uni.showToast({
				title: res?.already_checked_in ? '今日已签到' : (res?.reward_granted ? '签到送复活卡' : '签到成功'),
				icon: 'success'
			})
			userOverviewStore.markDirty()
			await loadStatus()
		} else {
			uni.showToast({ title: res?.message || '签到失败', icon: 'none' })
		}
	} finally {
		acting.value = false
	}
}

const executeUseCard = async (card) => {
	if (acting.value || !status.value || status.value.current_vitality > 0) return
	acting.value = true
	try {
		const res = await useReviveCard({ card_id: Number(card?.id) || 0 })
		if (res?.success) {
			uni.showToast({ title: '活力已回满', icon: 'success' })
			userOverviewStore.markDirty()
			await Promise.allSettled([loadStatus(), loadLogs({ append: false })])
		} else {
			uni.showToast({ title: res?.message || '使用失败', icon: 'none' })
		}
	} finally {
		acting.value = false
	}
}

const handleUseCard = (card) => {
	if (acting.value || !status.value || status.value.current_vitality > 0) return
	const cardName = getReviveCardTypeLabel(card?.card_type)
	uni.showModal({
		title: '确认使用复活卡',
		content: `确定使用「${cardName}」吗？使用后回满当前活力，不可撤销。`,
		confirmText: '确认使用',
		cancelText: '取消',
		success: async ({ confirm }) => {
			if (!confirm) return
			await executeUseCard(card)
		}
	})
}

const goToLogin = () => {
	uni.navigateTo({ url: '/pages/login/login' })
}

const openMemberCenter = () => {
	uni.navigateTo({ url: '/subPages/user/memberCenter' })
}

const openRules = () => {
	uni.navigateTo({ url: '/subPages/user/vitalityChaseRules' })
}
</script>

<style lang="scss" scoped>
.vc-page {
	--p-bg: #F7F4EC;
	--p-surface: #FFFFFF;
	--p-soft: #FAF8F2;
	--p-border: #E9E2CF;
	--p-text: #231C0B;
	--p-sub: #6E6242;
	--p-accent: #C69200;
	--p-good: #18B05B;
	--p-warn: #F97316;
	min-height: 100vh;
	background: var(--p-bg);

	&.dark-mode {
		--p-bg: #141109;
		--p-surface: #1E180D;
		--p-soft: #241D10;
		--p-border: #3A2E16;
		--p-text: #FFF7E1;
		--p-sub: #D7C89B;
		--p-accent: #F0C542;
		--p-good: #22C55E;
		--p-warn: #F97316;

		.action-btn[disabled] {
			background: #3A2E16;
			color: #D7C89B;
			opacity: 0.72;
		}
	}
}

.vc-scroll {
	height: 100vh;
	padding: 24rpx 24rpx calc(48rpx + env(safe-area-inset-bottom));
	box-sizing: border-box;
}

.hero-card {
	padding: 28rpx 26rpx;
	border-radius: 26rpx;
	background: linear-gradient(145deg, #2B2210 0%, #191308 100%);
	border: 1rpx solid rgba(224, 174, 18, 0.35);
	color: #FFF7E1;
	margin-bottom: 20rpx;
}

.hero-head {
	display: flex;
	align-items: flex-start;
	justify-content: space-between;
}

.hero-kicker {
	font-size: 24rpx;
	color: #D7C89B;
}

.hero-num-row {
	margin-top: 8rpx;
	display: flex;
	align-items: baseline;
	gap: 8rpx;
}

.hero-num {
	font-size: 64rpx;
	font-weight: 800;
	color: #F0C542;
	line-height: 1;
}

.hero-max {
	font-size: 28rpx;
	color: #D7C89B;
}

.rule-pill {
	margin: 0;
	padding: 8rpx 18rpx;
	line-height: 1.4;
	box-sizing: border-box;
	border-radius: 999rpx;
	background: rgba(240, 197, 66, 0.16);
	border: 1rpx solid rgba(240, 197, 66, 0.38);
	font-size: 22rpx;
	color: #F0C542;

	&::after {
		display: none;
	}
}

.vitality-bar {
	margin-top: 22rpx;
	display: flex;
	gap: 12rpx;
}

.vitality-seg {
	flex: 1;
	height: 14rpx;
	border-radius: 999rpx;
	background: rgba(255, 255, 255, 0.14);

	&.is-active {
		background: linear-gradient(90deg, #F0C542 0%, #E0AE12 100%);
	}
}

.hero-meta {
	margin-top: 18rpx;
	display: flex;
	flex-direction: column;
	gap: 6rpx;
}

.hero-tip,
.hero-refill {
	font-size: 22rpx;
	color: #D7C89B;
	line-height: 1.5;
}

.section-card {
	padding: 24rpx;
	border-radius: 24rpx;
	background: var(--p-surface);
	border: 1rpx solid var(--p-border);
	margin-bottom: 20rpx;
	box-sizing: border-box;
}

.section-head {
	display: flex;
	align-items: center;
	justify-content: space-between;
	margin-bottom: 16rpx;
}

.section-title {
	font-size: 30rpx;
	font-weight: 700;
	color: var(--p-text);
}

.section-sub {
	font-size: 24rpx;
	color: var(--p-sub);
}

.benefit-row,
.card-row {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 18rpx;
	padding: 18rpx 16rpx;
	border-radius: 18rpx;
	background: var(--p-soft);
	border: 1rpx solid var(--p-border);
	margin-top: 12rpx;
}

.benefit-copy,
.card-copy {
	flex: 1;
	min-width: 0;
	display: flex;
	flex-direction: column;
	gap: 6rpx;
}

.benefit-title,
.card-name {
	font-size: 26rpx;
	font-weight: 700;
	color: var(--p-text);
}

.benefit-desc,
.card-exp {
	font-size: 22rpx;
	color: var(--p-sub);
	line-height: 1.45;
}

.action-btn {
	box-sizing: border-box;
	flex-shrink: 0;
	min-width: 144rpx;
	height: 64rpx;
	line-height: 64rpx;
	margin: 0;
	padding: 0 22rpx;
	border-radius: 999rpx;
	background: #E0AE12;
	color: var(--ui-brand-on-primary);
	font-size: 24rpx;
	font-weight: 700;
	border: none;

	&::after {
		display: none;
	}

	&.is-outline {
		background: transparent;
		border: 1rpx solid var(--p-border);
		color: var(--p-accent);
	}

	&[disabled] {
		background: #E9E2CF;
		color: #6E6242;
		opacity: 1;
	}

	&.is-outline[disabled] {
		background: transparent;
		border-color: var(--p-border);
		color: var(--p-sub);
		opacity: 0.65;
	}
}

.empty-box {
	padding: 28rpx 16rpx;
	text-align: center;
}

.empty-text {
	font-size: 24rpx;
	color: var(--p-sub);
	line-height: 1.5;
}

.log-row {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 16rpx;
	padding: 18rpx 0;
	border-top: 1rpx solid var(--p-border);
}

.log-copy {
	flex: 1;
	min-width: 0;
	display: flex;
	flex-direction: column;
	gap: 4rpx;
}

.log-title {
	font-size: 26rpx;
	font-weight: 600;
	color: var(--p-text);
}

.log-remark,
.log-time {
	font-size: 22rpx;
	color: var(--p-sub);
}

.log-delta {
	font-size: 30rpx;
	font-weight: 800;

	&.is-pos {
		color: var(--p-good);
	}

	&.is-neg {
		color: var(--p-warn);
	}

	&.is-zero {
		color: var(--p-sub);
	}
}

.state-card {
	margin-top: 80rpx;
	padding: 48rpx 32rpx;
	border-radius: 24rpx;
	background: var(--p-surface);
	border: 1rpx solid var(--p-border);
	display: flex;
	flex-direction: column;
	align-items: center;
	gap: 16rpx;
	text-align: center;
}

.state-title {
	font-size: 30rpx;
	font-weight: 700;
	color: var(--p-text);
}

.state-desc {
	font-size: 24rpx;
	color: var(--p-sub);
	line-height: 1.5;
}

.retry-btn {
	min-width: 200rpx;
	height: 72rpx;
	line-height: 72rpx;
	margin: 8rpx 0 0;
	padding: 0 32rpx;
	border-radius: 999rpx;
	background: #E0AE12;
	color: var(--ui-brand-on-primary);
	font-size: 26rpx;
	font-weight: 700;
	border: none;

	&::after {
		display: none;
	}

	&--compact {
		margin-top: 16rpx;
		height: 60rpx;
		line-height: 60rpx;
		font-size: 24rpx;
	}
}

.load-more {
	padding: 18rpx 0 4rpx;
	text-align: center;
	font-size: 22rpx;
	color: var(--p-sub);
}
</style>
