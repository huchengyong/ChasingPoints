<template>
	<view class="cp-page" :class="{ 'dark-mode': isDarkMode }">
		<scroll-view
			class="cp-scroll"
			scroll-y
			:refresher-enabled="true"
			:refresher-triggered="refreshing"
			@refresherrefresh="handleRefresh"
			@scrolltolower="handleLoadMore"
		>
			<template v-if="account">
				<!-- 追分值账户英雄卡 -->
				<view class="hero-card">
					<view class="hero-top">
						<view>
							<text class="hero-kicker">可用追分值</text>
							<text class="hero-score">{{ account.available_points }}</text>
						</view>
						<text class="rule-pill" @tap="openRules">规则说明</text>
					</view>

					<view class="hero-sub-row">
						<view class="hero-sub-item">
							<text class="sub-label">待核验冻结</text>
							<text class="sub-val">{{ account.pending_points }}</text>
						</view>
						<view v-if="account.current_season_name" class="hero-sub-item">
							<text class="sub-label">当前赛季</text>
							<text class="sub-val">{{ account.current_season_name }}</text>
						</view>
					</view>

					<view v-if="account.frozen" class="frozen-banner">
						<text class="frozen-text">账户追分值已冻结{{ account.frozen_reason ? `：${account.frozen_reason}` : '' }}</text>
					</view>
				</view>

				<!-- 本赛季各球种追分线 -->
				<view class="section-card">
					<view class="section-head">
						<text class="section-title">本赛季追分线</text>
						<text class="section-sub">突破新高并核验开台后计入</text>
					</view>

					<view v-if="!account.watermarks || account.watermarks.length === 0" class="empty-box">
						<text class="empty-text">完成任意球种 10 场定级赛后，将建立对应追分线</text>
					</view>

					<view v-for="wm in account.watermarks" :key="wm.game_type" class="wm-row">
						<view class="wm-copy">
							<text class="wm-name">{{ wm.game_type_name }}</text>
							<text class="wm-meta">基线 {{ wm.baseline_score }} · 当前 {{ wm.current_score }}</text>
						</view>
						<view class="wm-right">
							<text class="wm-line">追分线 {{ wm.watermark_score }}</text>
							<text class="wm-gap" :class="wm.gap > 0 ? 'is-warn' : 'is-good'">
								{{ wm.gap > 0 ? `还差 ${wm.gap} 分突破` : '已位于新高线' }}
							</text>
						</view>
					</view>
				</view>

				<!-- 兑换会员 -->
				<view class="section-card">
					<view class="section-head">
						<text class="section-title">追分值兑换会员</text>
					</view>

					<view v-if="tiersLoadFailed && tiers.length === 0" class="empty-box retry-box" @tap="loadTiers">
						<text class="empty-text error-text">兑换档位读取失败，点击重试</text>
					</view>
					<view v-else-if="tiersLoading && !tiersLoaded" class="empty-box">
						<text class="empty-text">正在加载兑换档位...</text>
					</view>
					<view v-else-if="tiersLoaded && tiers.length === 0" class="empty-box">
						<text class="empty-text">暂无开放兑换档位</text>
					</view>
					<view v-else class="tier-grid">
						<view v-for="tier in tiers" :key="tier.code" class="tier-item">
							<text class="tier-name">{{ tier.name }}</text>
							<text class="tier-days">+{{ tier.member_days }} 天 VIP</text>
							<text class="tier-cost">{{ tier.points_cost }} 追分值</text>
							<button
								class="redeem-btn"
								:class="{ 'is-disabled': !canRedeem(tier) || redeeming }"
								@tap="confirmRedeem(tier)"
							>
								立即兑换
							</button>
						</view>
					</view>
				</view>

				<!-- 流水 / 兑换记录 -->
				<view class="section-card">
					<view class="tab-row">
						<view
							class="tab-item"
							:class="{ 'is-active': activeTab === 'logs' }"
							@tap="switchTab('logs')"
						>
							<text>追分明细</text>
						</view>
						<view
							class="tab-item"
							:class="{ 'is-active': activeTab === 'redemptions' }"
							@tap="switchTab('redemptions')"
						>
							<text>兑换记录</text>
						</view>
					</view>

					<template v-if="activeTab === 'logs'">
						<view v-if="logs.length === 0" class="empty-box">
							<text class="empty-text">暂无追分值变动记录</text>
						</view>
						<view v-for="item in logs" :key="item.id" class="log-row">
							<view class="log-copy">
								<text class="log-title">{{ getChaseBizTypeLabel(item.biz_type) }}</text>
								<text v-if="item.remark" class="log-remark">{{ item.remark }}</text>
								<text class="log-time">{{ formatShortTime(item.created_at) }} · 可用 {{ item.available_after }}</text>
							</view>
							<view class="log-nums">
								<text v-if="item.available_change !== 0" class="log-delta" :class="item.available_change > 0 ? 'is-pos' : 'is-neg'">
									{{ item.available_change > 0 ? `+${item.available_change}` : item.available_change }} 可用
								</text>
								<text v-if="item.pending_change !== 0" class="log-pending">
									{{ item.pending_change > 0 ? `+${item.pending_change}` : item.pending_change }} 待核验
								</text>
							</view>
						</view>
					</template>

					<template v-else>
						<view v-if="redemptions.length === 0" class="empty-box">
							<text class="empty-text">暂无兑换记录</text>
						</view>
						<view v-for="item in redemptions" :key="item.id" class="log-row">
							<view class="log-copy">
								<text class="log-title">{{ item.tier_name }}（+{{ item.member_days }}天）</text>
								<text class="log-time">有效期至 {{ formatShortTime(item.member_expires_after) }}</text>
								<text class="log-time">{{ formatShortTime(item.created_at) }}</text>
							</view>
							<text class="log-delta is-neg">-{{ item.points_cost }}</text>
						</view>
					</template>

					<view v-if="activeListLength > 0 && hasMoreCurrent" class="load-more" @tap="handleLoadMore">
						<text>{{ listLoading ? '加载中…' : '加载更多' }}</text>
					</view>
					<view v-else-if="activeListLength > 0" class="load-more">
						<text>没有更多记录了</text>
					</view>
				</view>
			</template>

			<view v-else-if="accountLoadFailed" class="state-card">
				<uni-icons type="info" size="42" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons>
				<text class="state-title">追分值加载失败</text>
				<text class="state-desc">{{ accountErrorMessage || '请稍后重试' }}</text>
				<button class="retry-btn" @tap="handleRetryAccount">重新加载</button>
			</view>

			<view v-else class="state-card">
				<uni-icons type="spinner-cycle" size="38" color="#E0AE12"></uni-icons>
				<text class="state-desc">加载中…</text>
			</view>

			<view class="compliance-tip">
				<text>追分值仅来自真实排位新高与赛季奖励核验发放，仅限兑换本平台会员天数，不可购买、提现、转赠或用于对局押注。</text>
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
	getChasePointsLogs,
	getChaseRedeemTiers,
	getChaseRedemptions,
	redeemChasePoints
} from '@/api/chase-points.js'
import {
	buildRedeemRequestNo,
	getChaseBizTypeLabel
} from '@/utils/vitality-chase.js'
import { formatShortDateTime } from '@/utils/format.js'

const { isDarkMode } = usePageTheme()
const userStore = useUserStore()
const userOverviewStore = useUserOverviewStore()
const vcStore = useVitalityChaseStore()

const refreshing = ref(false)
const redeeming = ref(false)
const accountLoading = ref(false)
const accountLoadFailed = ref(false)
const accountErrorMessage = ref('')
const activeTab = ref('logs')
const tiers = ref([])
const tiersLoaded = ref(false)
const tiersLoading = ref(false)
const tiersLoadFailed = ref(false)
const logs = ref([])
const logsPage = ref(1)
const logsTotal = ref(0)
const redemptions = ref([])
const redemptionsPage = ref(1)
const redemptionsTotal = ref(0)
const listLoading = ref(false)
let lastIdentityKey = ''

const getIdentity = () => ({
	userId: userStore.userId,
	authGeneration: userStore.authGeneration
})

const getIdentityKey = (identity = getIdentity()) => `${identity.userId}:${identity.authGeneration}`

const account = computed(() => vcStore.chaseAccount)

const activeListLength = computed(() => (
	activeTab.value === 'logs' ? logs.value.length : redemptions.value.length
))

const hasMoreCurrent = computed(() => (
	activeTab.value === 'logs'
		? logs.value.length < logsTotal.value
		: redemptions.value.length < redemptionsTotal.value
))

const formatShortTime = (value) => {
	if (!value) return '--'
	return formatShortDateTime(value) || '--'
}

const canRedeem = (tier) => (
	Boolean(account.value) &&
	Boolean(tier?.enabled) &&
	!account.value.frozen &&
	Number(account.value.available_points) >= Number(tier.points_cost)
)

const loadAccount = async () => {
	const identity = getIdentity()
	if (!identity.userId) return
	accountLoading.value = true
	accountLoadFailed.value = false
	accountErrorMessage.value = ''
	try {
		await vcStore.fetchChaseAccount(identity, { silent: true })
	} catch (error) {
		if (identity.userId !== userStore.userId || identity.authGeneration !== userStore.authGeneration) return
		accountErrorMessage.value = error?.message || ''
	} finally {
		if (identity.userId === userStore.userId && identity.authGeneration === userStore.authGeneration) {
			accountLoading.value = false
			accountLoadFailed.value = !vcStore.chaseAccount
		}
	}
}

const loadTiers = async () => {
	const identity = getIdentity()
	if (!identity.userId || tiersLoading.value) return
	tiersLoading.value = true
	tiersLoadFailed.value = false
	try {
		const res = await getChaseRedeemTiers()
		if (identity.userId !== userStore.userId || identity.authGeneration !== userStore.authGeneration) return
		if (res?.success) {
			tiers.value = Array.isArray(res.tiers) ? res.tiers : []
			tiersLoaded.value = true
			tiersLoadFailed.value = false
		} else {
			tiersLoadFailed.value = tiers.value.length === 0
		}
	} catch {
		if (identity.userId !== userStore.userId || identity.authGeneration !== userStore.authGeneration) return
		tiersLoadFailed.value = tiers.value.length === 0
	} finally {
		if (identity.userId === userStore.userId && identity.authGeneration === userStore.authGeneration) {
			tiersLoading.value = false
		}
	}
}

const loadAccountAndTiers = () => Promise.allSettled([loadAccount(), loadTiers()])

const loadLogs = async ({ append = false } = {}) => {
	const identity = getIdentity()
	if (!identity.userId) return
	const targetPage = append ? logsPage.value + 1 : 1
	listLoading.value = true
	try {
		const res = await getChasePointsLogs({ page: targetPage, page_size: 20 })
		if (identity.userId !== userStore.userId || identity.authGeneration !== userStore.authGeneration) return
		if (res?.success) {
			const list = Array.isArray(res.list) ? res.list : []
			logs.value = append ? [...logs.value, ...list] : list
			logsTotal.value = Number(res.total) || 0
			logsPage.value = targetPage
		}
	} finally {
		listLoading.value = false
	}
}

const loadRedemptions = async ({ append = false } = {}) => {
	const identity = getIdentity()
	if (!identity.userId) return
	const targetPage = append ? redemptionsPage.value + 1 : 1
	listLoading.value = true
	try {
		const res = await getChaseRedemptions({ page: targetPage, page_size: 20 })
		if (identity.userId !== userStore.userId || identity.authGeneration !== userStore.authGeneration) return
		if (res?.success) {
			const list = Array.isArray(res.list) ? res.list : []
			redemptions.value = append ? [...redemptions.value, ...list] : list
			redemptionsTotal.value = Number(res.total) || 0
			redemptionsPage.value = targetPage
		}
	} finally {
		listLoading.value = false
	}
}

const resetPageState = () => {
	accountLoading.value = false
	accountLoadFailed.value = false
	accountErrorMessage.value = ''
	tiers.value = []
	tiersLoaded.value = false
	tiersLoading.value = false
	tiersLoadFailed.value = false
	logs.value = []
	logsPage.value = 1
	logsTotal.value = 0
	redemptions.value = []
	redemptionsPage.value = 1
	redemptionsTotal.value = 0
}

onShow(async () => {
	if (!userStore.isLoggedIn) {
		lastIdentityKey = ''
		vcStore.clear()
		resetPageState()
		return
	}
	const identityKey = getIdentityKey()
	if (lastIdentityKey && lastIdentityKey !== identityKey) {
		resetPageState()
	}
	lastIdentityKey = identityKey
	await Promise.allSettled([
		loadAccountAndTiers(),
		loadLogs({ append: false }),
		loadRedemptions({ append: false })
	])
})

const handleRetryAccount = async () => {
	if (accountLoading.value) return
	await Promise.allSettled([
		loadAccountAndTiers(),
		loadLogs({ append: false }),
		loadRedemptions({ append: false })
	])
}

const handleRefresh = async () => {
	refreshing.value = true
	await Promise.allSettled([
		loadAccountAndTiers(),
		loadLogs({ append: false }),
		loadRedemptions({ append: false })
	])
	refreshing.value = false
}

const handleLoadMore = () => {
	if (listLoading.value || !hasMoreCurrent.value) return
	if (activeTab.value === 'logs') {
		loadLogs({ append: true })
	} else {
		loadRedemptions({ append: true })
	}
}

const switchTab = (tab) => {
	activeTab.value = tab
}

const confirmRedeem = (tier) => {
	if (redeeming.value || !account.value) return
	if (!canRedeem(tier)) {
		uni.showToast({
			title: account.value.frozen ? '追分值账户已冻结' : '可用追分值不足',
			icon: 'none'
		})
		return
	}
	uni.showModal({
		title: '确认兑换',
		content: `消耗 ${tier.points_cost} 追分值兑换「${tier.name}」（+${tier.member_days} 天会员），确认后不可撤销。`,
		confirmText: '确认兑换',
		success: async ({ confirm }) => {
			if (!confirm) return
			redeeming.value = true
			try {
				const res = await redeemChasePoints({
					tier_code: tier.code,
					request_no: buildRedeemRequestNo(tier.code)
				})
				if (res?.success) {
					uni.showToast({ title: '兑换成功', icon: 'success' })
					userOverviewStore.markDirty()
					await Promise.allSettled([
						loadAccountAndTiers(),
						loadLogs({ append: false }),
						loadRedemptions({ append: false })
					])
				} else {
					uni.showToast({ title: res?.message || '兑换失败', icon: 'none' })
				}
			} finally {
				redeeming.value = false
			}
		}
	})
}

const openRules = () => {
	uni.navigateTo({ url: '/subPages/user/vitalityChaseRules' })
}
</script>

<style lang="scss" scoped>
.cp-page {
	--c-bg: #F7F4EC;
	--c-surface: #FFFFFF;
	--c-soft: #FAF8F2;
	--c-border: #E9E2CF;
	--c-text: #231C0B;
	--c-sub: #6E6242;
	--c-accent: #C69200;
	--c-good: #18B05B;
	--c-warn: #F97316;
	min-height: 100vh;
	background: var(--c-bg);

	&.dark-mode {
		--c-bg: #141109;
		--c-surface: #1E180D;
		--c-soft: #241D10;
		--c-border: #3A2E16;
		--c-text: #FFF7E1;
		--c-sub: #D7C89B;
		--c-accent: #F0C542;
		--c-good: #22C55E;
		--c-warn: #F97316;

		.redeem-btn.is-disabled {
			background: #3A2E16;
			color: #D7C89B;
			opacity: 0.72;
		}
	}
}

.cp-scroll {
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

.hero-top {
	display: flex;
	align-items: flex-start;
	justify-content: space-between;
}

.hero-kicker {
	display: block;
	font-size: 24rpx;
	color: #D7C89B;
}

.hero-score {
	display: block;
	margin-top: 8rpx;
	font-size: 64rpx;
	font-weight: 800;
	color: #F0C542;
	line-height: 1;
}

.rule-pill {
	padding: 8rpx 18rpx;
	border-radius: 999rpx;
	background: rgba(240, 197, 66, 0.16);
	border: 1rpx solid rgba(240, 197, 66, 0.38);
	font-size: 22rpx;
	color: #F0C542;
}

.hero-sub-row {
	margin-top: 22rpx;
	padding-top: 18rpx;
	border-top: 1rpx solid rgba(255, 255, 255, 0.12);
	display: flex;
	gap: 32rpx;
}

.hero-sub-item {
	display: flex;
	flex-direction: column;
	gap: 4rpx;
}

.sub-label {
	font-size: 22rpx;
	color: #D7C89B;
}

.sub-val {
	font-size: 28rpx;
	font-weight: 700;
	color: #FFF7E1;
}

.frozen-banner {
	margin-top: 16rpx;
	padding: 12rpx 16rpx;
	border-radius: 12rpx;
	background: rgba(239, 68, 68, 0.18);
}

.frozen-text {
	font-size: 22rpx;
	color: #FCA5A5;
}

.section-card {
	padding: 24rpx;
	border-radius: 24rpx;
	background: var(--c-surface);
	border: 1rpx solid var(--c-border);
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
	color: var(--c-text);
}

.section-sub {
	font-size: 22rpx;
	color: var(--c-sub);
}

.wm-row {
	display: flex;
	align-items: center;
	justify-content: space-between;
	padding: 16rpx 18rpx;
	border-radius: 16rpx;
	background: var(--c-soft);
	border: 1rpx solid var(--c-border);
	margin-top: 12rpx;
}

.wm-copy,
.wm-right {
	display: flex;
	flex-direction: column;
	gap: 4rpx;
}

.wm-right {
	align-items: flex-end;
}

.wm-name,
.wm-line {
	font-size: 26rpx;
	font-weight: 700;
	color: var(--c-text);
}

.wm-meta {
	font-size: 22rpx;
	color: var(--c-sub);
}

.wm-gap {
	font-size: 22rpx;
	font-weight: 600;

	&.is-good {
		color: var(--c-good);
	}

	&.is-warn {
		color: var(--c-warn);
	}
}

.tier-grid {
	display: grid;
	grid-template-columns: repeat(2, minmax(0, 1fr));
	gap: 14rpx;
}

.tier-item {
	padding: 20rpx 18rpx;
	border-radius: 18rpx;
	background: var(--c-soft);
	border: 1rpx solid var(--c-border);
	display: flex;
	flex-direction: column;
	gap: 8rpx;
	box-sizing: border-box;
}

.tier-name {
	font-size: 26rpx;
	font-weight: 700;
	color: var(--c-text);
}

.tier-days {
	font-size: 24rpx;
	font-weight: 700;
	color: var(--c-accent);
}

.tier-cost {
	font-size: 22rpx;
	color: var(--c-sub);
}

.redeem-btn {
	margin: 8rpx 0 0;
	height: 60rpx;
	line-height: 60rpx;
	border-radius: 999rpx;
	background: #E0AE12;
	color: var(--ui-brand-on-primary);
	font-size: 24rpx;
	font-weight: 700;
	border: none;

	&::after {
		display: none;
	}

	&.is-disabled {
		background: #E9E2CF;
		color: #6E6242;
		opacity: 1;
	}
}

.tab-row {
	display: flex;
	gap: 12rpx;
	margin-bottom: 14rpx;
}

.tab-item {
	flex: 1;
	height: 64rpx;
	line-height: 64rpx;
	text-align: center;
	border-radius: 14rpx;
	background: var(--c-soft);
	font-size: 26rpx;
	font-weight: 600;
	color: var(--c-sub);

	&.is-active {
		background: #E0AE12;
		color: var(--ui-brand-on-primary);
	}
}

.empty-box {
	padding: 28rpx 16rpx;
	text-align: center;
}

.empty-text {
	font-size: 24rpx;
	color: var(--c-sub);
	line-height: 1.5;
}

.log-row {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 16rpx;
	padding: 18rpx 0;
	border-top: 1rpx solid var(--c-border);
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
	color: var(--c-text);
}

.log-remark,
.log-time {
	font-size: 22rpx;
	color: var(--c-sub);
}

.log-nums {
	display: flex;
	flex-direction: column;
	align-items: flex-end;
	gap: 4rpx;
}

.log-delta {
	font-size: 26rpx;
	font-weight: 800;

	&.is-pos {
		color: var(--c-good);
	}

	&.is-neg {
		color: var(--c-warn);
	}
}

.log-pending {
	font-size: 22rpx;
	color: var(--c-accent);
}

.load-more {
	padding: 18rpx 0 4rpx;
	text-align: center;
	font-size: 22rpx;
	color: var(--c-sub);
}

.retry-box {
	border-radius: 14rpx;
	background: var(--c-soft);
}

.error-text {
	color: var(--ui-danger);
	font-weight: 600;
}

.state-card {
	margin-top: 80rpx;
	padding: 48rpx 32rpx;
	border-radius: 24rpx;
	background: var(--c-surface);
	border: 1rpx solid var(--c-border);
	display: flex;
	flex-direction: column;
	align-items: center;
	gap: 16rpx;
	text-align: center;
}

.state-title {
	font-size: 30rpx;
	font-weight: 700;
	color: var(--c-text);
}

.state-desc {
	font-size: 24rpx;
	color: var(--c-sub);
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
}

.compliance-tip {
	padding: 12rpx 8rpx 24rpx;
	font-size: 22rpx;
	line-height: 1.55;
	color: var(--c-sub);
	text-align: center;
}
</style>
