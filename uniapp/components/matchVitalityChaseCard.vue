<template>
	<view v-if="shouldRender" class="vc-card" :class="{ 'dark-mode': isDarkMode }">
		<view class="vc-card-head">
			<view class="vc-head-copy">
				<text class="vc-title">活力与追分值</text>
				<text class="vc-subtitle">排位资格与开台核验进度</text>
			</view>
			<text class="vc-rule-link" @tap="openRules">规则说明</text>
		</view>

		<view class="vc-summary-row">
			<view class="vc-pill">
				<text class="vc-pill-label">活力变化</text>
				<text class="vc-pill-value" :class="vitalityToneClass">{{ vitalityText }}</text>
			</view>
			<view v-if="grant" class="vc-pill">
				<text class="vc-pill-label">追分值状态</text>
				<text class="vc-pill-value" :class="grantToneClass">{{ grantSummaryText }}</text>
			</view>
		</view>

		<view v-if="grant" class="vc-grant-detail">
			<view v-if="grant.chase_line_before || grant.chase_line_after" class="vc-meta-row">
				<text class="vc-meta-label">追分线变化</text>
				<text class="vc-meta-val">{{ grant.chase_line_before || 0 }} → {{ grant.chase_line_after || 0 }}</text>
			</view>
			<view v-if="reasonLabel" class="vc-meta-row">
				<text class="vc-meta-label">未获得原因</text>
				<text class="vc-meta-val">{{ reasonLabel }}</text>
			</view>
			<view v-if="countdownText" class="vc-meta-row">
				<text class="vc-meta-label">核验倒计时</text>
				<text class="vc-meta-val is-warn">{{ countdownText }}</text>
			</view>
			<view v-if="grant.reject_reason" class="vc-reject-box">
				<text class="vc-reject-text">驳回原因：{{ grant.reject_reason }}</text>
			</view>

			<view v-if="canUploadVoucher" class="vc-upload-panel">
				<view v-if="!panelOpen" class="vc-action-bar">
					<button class="vc-btn vc-btn-primary" @tap="openVoucherPanel">
						{{ grant.status === 'rejected' ? '重新提交开台凭证' : '上传开台凭证激活追分值' }}
					</button>
				</view>
				<view v-else class="vc-form">
					<text class="vc-form-tip">上传球馆付费开台订单截图（1–3 张），审核通过后即可兑换会员天数</text>

					<view v-if="reusableLoading" class="vc-reuse-tip">
						<text>正在查找同场馆 6 小时内可复用凭证...</text>
					</view>
					<view v-else-if="reusableList.length > 0" class="vc-reuse-box">
						<text class="vc-reuse-title">同场馆 6 小时内可复用凭证（点击一键关联）</text>
						<view
							v-for="item in reusableList"
							:key="item.id"
							class="vc-reuse-item"
							:class="{ 'is-disabled': submitting }"
							@tap="handleReuseVoucher(item)"
						>
							<view class="vc-reuse-copy">
								<text class="vc-reuse-name">{{ item.venue_name || '球馆开台订单' }}</text>
								<text class="vc-reuse-sub">{{ item.order_no ? `订单号 ${item.order_no}` : `凭证 #${item.id}` }} · {{ item.status === 'approved' ? '已通过' : '待审核' }}</text>
							</view>
							<text class="vc-reuse-action">直接关联</text>
						</view>
					</view>

					<view class="vc-images-row">
						<view v-for="(img, idx) in localImages" :key="img" class="vc-thumb-wrap">
							<image class="vc-thumb" :src="img" mode="aspectFill" />
							<view class="vc-thumb-del" @tap="removeImage(idx)">
								<text>×</text>
							</view>
						</view>
						<view v-if="localImages.length < 3" class="vc-thumb-add" @tap="chooseImages">
							<uni-icons type="plusempty" size="22" :color="isDarkMode ? '#F0C542' : '#9B6C07'"></uni-icons>
							<text class="vc-thumb-add-text">选截图({{ localImages.length }}/3)</text>
						</view>
					</view>

					<input
						v-model="venueName"
						class="vc-input"
						placeholder="球馆名称（选填）"
						placeholder-class="vc-placeholder"
					/>
					<input
						v-model="orderNo"
						class="vc-input"
						placeholder="订单号（选填，便于加快核验）"
						placeholder-class="vc-placeholder"
					/>

					<view class="vc-form-btns">
						<button class="vc-btn vc-btn-secondary" @tap="panelOpen = false">收起</button>
						<button
							class="vc-btn vc-btn-primary"
							:class="{ 'is-disabled': submitting || localImages.length === 0 }"
							@tap="handleSubmitVoucher"
						>
							{{ submitting ? '提交中...' : '提交审核' }}
						</button>
					</view>
				</view>
			</view>
		</view>
	</view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { usePageTheme } from '@/utils/page-theme.js'
import { getReusableVouchers, submitChaseVoucher } from '@/api/chase-points.js'
import { uploadVoucherImages } from '@/utils/voucher-upload.js'
import {
	canUploadChaseVoucher,
	formatVoucherCountdown,
	getChaseReasonLabel,
	getChaseStatusLabel,
	getVitalityReasonLabel
} from '@/utils/vitality-chase.js'

const props = defineProps({
	matchId: { type: [Number, String], default: 0 },
	matchData: { type: Object, default: () => ({}) },
	spectating: { type: Boolean, default: false }
})

const emit = defineEmits(['submitted'])

const { isDarkMode } = usePageTheme()

const panelOpen = ref(false)
const reusableLoading = ref(false)
const reusableList = ref([])
const localImages = ref([])
const venueName = ref('')
const orderNo = ref('')
const submitting = ref(false)

const grant = computed(() => props.matchData?.chase_points || null)
const vitalityChange = computed(() => Number(props.matchData?.vitality_change) || 0)
const vitalityReason = computed(() => String(props.matchData?.vitality_reason || ''))

const shouldRender = computed(() => {
	if (!props.matchData) return false
	if (props.matchData.viewer_role === 'referee') return false
	return Boolean(grant.value || vitalityReason.value || vitalityChange.value !== 0)
})

const vitalityText = computed(() => getVitalityReasonLabel(vitalityReason.value, vitalityChange.value))
const vitalityToneClass = computed(() => {
	if (vitalityChange.value < 0) return 'is-warn'
	if (vitalityChange.value > 0) return 'is-good'
	return ''
})

const grantSummaryText = computed(() => {
	if (!grant.value) return ''
	const statusText = getChaseStatusLabel(grant.value.status)
	const pts = Number(grant.value.points) || 0
	return pts > 0 ? `+${pts} (${statusText})` : statusText
})

const grantToneClass = computed(() => {
	const status = grant.value?.status
	if (status === 'approved') return 'is-good'
	if (status === 'pending_voucher' || status === 'rejected') return 'is-warn'
	return ''
})

const reasonLabel = computed(() => {
	if (!grant.value) return ''
	const status = String(grant.value.status || '')
	if (Number(grant.value.points) > 0 || (status && status !== 'none')) return ''
	return getChaseReasonLabel(grant.value.reason_code)
})
const countdownText = computed(() => {
	if (!canUploadChaseVoucher(grant.value)) return ''
	return formatVoucherCountdown(grant.value?.upload_deadline_at)
})

const canUploadVoucher = computed(() => {
	if (props.spectating) return false
	return canUploadChaseVoucher(grant.value)
})

const openRules = () => {
	uni.navigateTo({ url: '/subPages/user/vitalityChaseRules' })
}

const openVoucherPanel = async () => {
	panelOpen.value = true
	const mid = Number(props.matchId) || 0
	if (!mid) return
	reusableLoading.value = true
	try {
		const res = await getReusableVouchers(mid, { venue_name: venueName.value.trim() })
		reusableList.value = Array.isArray(res?.list) ? res.list : []
	} catch {
		reusableList.value = []
	} finally {
		reusableLoading.value = false
	}
}

const chooseImages = () => {
	const remain = Math.max(0, 3 - localImages.value.length)
	if (remain <= 0) return
	uni.chooseImage({
		count: remain,
		sizeType: ['compressed'],
		sourceType: ['album', 'camera'],
		success: (res) => {
			const paths = Array.isArray(res?.tempFilePaths) ? res.tempFilePaths : []
			localImages.value = [...localImages.value, ...paths].slice(0, 3)
		}
	})
}

const removeImage = (idx) => {
	localImages.value = localImages.value.filter((_, index) => index !== idx)
}

const handleReuseVoucher = async (item) => {
	if (submitting.value) return
	const mid = Number(props.matchId) || 0
	if (!mid || !item?.id) return
	submitting.value = true
	try {
		const res = await submitChaseVoucher({
			match_id: mid,
			reuse_voucher_id: Number(item.id),
			venue_name: venueName.value.trim()
		})
		if (!res?.success) {
			uni.showToast({ title: res?.message || '复用凭证失败', icon: 'none' })
			return
		}
		uni.showToast({ title: '已关联，待审核', icon: 'success' })
		panelOpen.value = false
		emit('submitted')
	} catch (error) {
		uni.showToast({ title: error?.message || '复用凭证失败', icon: 'none' })
	} finally {
		submitting.value = false
	}
}

const handleSubmitVoucher = async () => {
	if (submitting.value || localImages.value.length === 0) return
	const mid = Number(props.matchId) || 0
	if (!mid) return
	submitting.value = true
	try {
		const urls = await uploadVoucherImages(localImages.value)
		const res = await submitChaseVoucher({
			match_id: mid,
			venue_name: venueName.value.trim(),
			order_no: orderNo.value.trim(),
			image_urls: urls
		})
		if (!res?.success) {
			uni.showToast({ title: res?.message || '提交失败', icon: 'none' })
			return
		}
		uni.showToast({ title: '已提交核验', icon: 'success' })
		panelOpen.value = false
		localImages.value = []
		emit('submitted')
	} catch (error) {
		uni.showToast({ title: error?.message || '上传失败，请重试', icon: 'none' })
	} finally {
		submitting.value = false
	}
}
</script>

<style lang="scss" scoped>
.vc-card {
	--vc-surface: #FFFFFF;
	--vc-surface-soft: #FAF8F2;
	--vc-border: #E9E2CF;
	--vc-text: #231C0B;
	--vc-text-sub: #6E6242;
	--vc-accent: #C69200;
	--vc-good: #18B05B;
	--vc-warn: #F97316;
	--vc-danger: #EF4444;
	margin: 20rpx 0;
	padding: 26rpx 24rpx;
	border: 1rpx solid var(--vc-border);
	border-radius: 24rpx;
	background: var(--vc-surface);
	box-sizing: border-box;

	&.dark-mode {
		--vc-surface: #1E180D;
		--vc-surface-soft: #241D10;
		--vc-border: #3A2E16;
		--vc-text: #FFF7E1;
		--vc-text-sub: #D7C89B;
		--vc-accent: #F0C542;
		--vc-good: #22C55E;
		--vc-warn: #F97316;
		--vc-danger: #EF4444;

		.vc-btn-primary.is-disabled {
			background: #3A2E16;
			color: #D7C89B;
			opacity: 0.72;
		}
	}
}

.vc-card-head {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 16rpx;
}

.vc-head-copy {
	display: flex;
	flex-direction: column;
	gap: 4rpx;
}

.vc-title {
	font-size: 30rpx;
	font-weight: 700;
	color: var(--vc-text);
}

.vc-subtitle {
	font-size: 22rpx;
	color: var(--vc-text-sub);
}

.vc-rule-link {
	font-size: 24rpx;
	font-weight: 600;
	color: var(--vc-accent);
}

.vc-summary-row {
	margin-top: 20rpx;
	display: grid;
	grid-template-columns: repeat(2, minmax(0, 1fr));
	gap: 14rpx;
}

.vc-pill {
	padding: 16rpx 18rpx;
	border-radius: 16rpx;
	background: var(--vc-surface-soft);
	border: 1rpx solid var(--vc-border);
	box-sizing: border-box;
}

.vc-pill-label {
	display: block;
	font-size: 22rpx;
	color: var(--vc-text-sub);
}

.vc-pill-value {
	display: block;
	margin-top: 6rpx;
	font-size: 26rpx;
	font-weight: 700;
	color: var(--vc-text);

	&.is-good {
		color: var(--vc-good);
	}

	&.is-warn {
		color: var(--vc-warn);
	}
}

.vc-grant-detail {
	margin-top: 16rpx;
	padding-top: 16rpx;
	border-top: 1rpx solid var(--vc-border);
}

.vc-meta-row {
	display: flex;
	align-items: center;
	justify-content: space-between;
	padding: 6rpx 0;
	font-size: 24rpx;
}

.vc-meta-label {
	color: var(--vc-text-sub);
}

.vc-meta-val {
	color: var(--vc-text);
	font-weight: 600;

	&.is-warn {
		color: var(--vc-warn);
	}
}

.vc-reject-box {
	margin-top: 10rpx;
	padding: 14rpx 16rpx;
	border-radius: 12rpx;
	background: rgba(239, 68, 68, 0.1);
}

.vc-reject-text {
	font-size: 24rpx;
	color: var(--vc-danger);
}

.vc-upload-panel {
	margin-top: 18rpx;
}

.vc-form {
	display: flex;
	flex-direction: column;
	gap: 14rpx;
}

.vc-form-tip {
	font-size: 22rpx;
	line-height: 1.5;
	color: var(--vc-text-sub);
}

.vc-reuse-box {
	padding: 14rpx;
	border-radius: 14rpx;
	background: var(--vc-surface-soft);
	border: 1rpx solid var(--vc-border);
}

.vc-reuse-title {
	display: block;
	font-size: 22rpx;
	font-weight: 600;
	color: var(--vc-text);
	margin-bottom: 10rpx;
}

.vc-reuse-item {
	display: flex;
	align-items: center;
	justify-content: space-between;
	padding: 12rpx 14rpx;
	border-radius: 12rpx;
	background: var(--vc-surface);
	border: 1rpx solid var(--vc-border);
	margin-top: 8rpx;

	&.is-disabled {
		opacity: 0.5;
	}
}

.vc-reuse-copy {
	display: flex;
	flex-direction: column;
	gap: 4rpx;
}

.vc-reuse-name {
	font-size: 24rpx;
	font-weight: 600;
	color: var(--vc-text);
}

.vc-reuse-sub {
	font-size: 20rpx;
	color: var(--vc-text-sub);
}

.vc-reuse-action {
	font-size: 24rpx;
	font-weight: 700;
	color: var(--vc-accent);
}

.vc-reuse-tip {
	font-size: 22rpx;
	color: var(--vc-text-sub);
}

.vc-images-row {
	display: flex;
	flex-wrap: wrap;
	gap: 14rpx;
}

.vc-thumb-wrap,
.vc-thumb-add {
	position: relative;
	width: 148rpx;
	height: 148rpx;
	border-radius: 16rpx;
	overflow: hidden;
	box-sizing: border-box;
}

.vc-thumb {
	width: 100%;
	height: 100%;
}

.vc-thumb-del {
	position: absolute;
	top: 6rpx;
	right: 6rpx;
	width: 36rpx;
	height: 36rpx;
	line-height: 36rpx;
	text-align: center;
	border-radius: 50%;
	background: rgba(0, 0, 0, 0.65);
	color: #FFFFFF;
	font-size: 24rpx;
}

.vc-thumb-add {
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	gap: 8rpx;
	border: 2rpx dashed var(--vc-accent);
	background: var(--vc-surface-soft);
}

.vc-thumb-add-text {
	font-size: 20rpx;
	color: var(--vc-text-sub);
}

.vc-input {
	height: 76rpx;
	padding: 0 20rpx;
	border-radius: 14rpx;
	border: 1rpx solid var(--vc-border);
	background: var(--vc-surface-soft);
	font-size: 26rpx;
	color: var(--vc-text);
	box-sizing: border-box;
}

.vc-form-btns {
	display: flex;
	gap: 16rpx;
}

.vc-btn {
	flex: 1;
	height: 76rpx;
	line-height: 76rpx;
	margin: 0;
	padding: 0 24rpx;
	border-radius: 18rpx;
	font-size: 26rpx;
	font-weight: 700;
	border: none;

	&::after {
		display: none;
	}

	&.is-disabled {
		opacity: 0.6;
	}
}

.vc-btn-primary {
	background: #E0AE12;
	color: var(--ui-brand-on-primary);

	&.is-disabled {
		background: #E9E2CF;
		color: #6E6242;
		opacity: 1;
	}
}

.vc-btn-secondary {
	background: var(--vc-surface-soft);
	color: var(--vc-text-sub);
	border: 1rpx solid var(--vc-border);
}
</style>
