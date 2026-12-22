<template>
	<view class="compose-page" :class="{ 'dark-mode': isDarkMode }">
		<view class="opponent-card" v-if="opponent.id">
			<image class="opponent-avatar" :src="resolveAvatarUrl(opponent.avatar, opponent.id)" mode="aspectFill"></image>
			<view class="opponent-info">
				<text class="opponent-name">{{ opponent.nickname || '球友' }}</text>
			</view>
			<view class="opponent-change" @tap="chooseOpponent">
				<text>更换</text>
			</view>
		</view>
		<view class="opponent-card empty" v-else @tap="chooseOpponent">
			<view class="opponent-avatar is-empty">
				<uni-icons type="personadd" size="22" :color="isDarkMode ? '#F0C542' : '#C69200'"></uni-icons>
			</view>
			<view class="opponent-info">
				<!-- 候选范围由弹窗内每人的「好友 / 最近对手」标签表达，这里不再复述 -->
				<text class="opponent-name">选择球友</text>
			</view>
			<uni-icons class="opponent-arrow" type="right" size="16" :color="isDarkMode ? '#9F926E' : '#9A8C67'"></uni-icons>
		</view>

		<view class="form-card">
			<text class="form-label">打什么</text>
			<view class="chip-row">
				<view
					v-for="item in gameTypes"
					:key="item.value"
					class="chip"
					:class="{ active: gameType === item.value }"
					:aria-selected="gameType === item.value ? 'true' : 'false'"
					@tap="gameType = item.value"
				>
					<text>{{ item.label }}</text>
				</view>
			</view>

			<text class="form-label">比赛类型</text>
			<view class="chip-row">
				<view class="chip" :class="{ active: matchMode === 'ranked' }" :aria-selected="matchMode === 'ranked' ? 'true' : 'false'" @tap="matchMode = 'ranked'">
					<text>排位</text>
				</view>
				<view class="chip" :class="{ active: matchMode === 'practice' }" :aria-selected="matchMode === 'practice' ? 'true' : 'false'" @tap="matchMode = 'practice'">
					<text>练习</text>
				</view>
			</view>
			<text class="form-hint">{{ matchModeHint }}</text>

			<text class="form-label">预计什么时候</text>
			<view class="chip-row">
				<view
					v-for="item in dayOptions"
					:key="item.value"
					class="chip"
					:class="{ active: activeDayOffset === item.value }"
					:aria-selected="activeDayOffset === item.value ? 'true' : 'false'"
					@tap="chooseDay(item.value)"
				>
					<text>{{ item.label }}</text>
				</view>
			</view>
			<view class="hour-row">
				<picker class="hour-picker" mode="selector" :range="startHourLabels" aria-label="开始时间" @change="onStartHourChange">
					<view class="hour-value"><text>{{ hourLabel(startHour) }}</text></view>
				</picker>
				<text class="hour-sep">到</text>
				<picker class="hour-picker" mode="selector" :range="endLabels" aria-label="结束时间" @change="onEndHourChange">
					<view class="hour-value"><text>{{ endDisplayLabel }}</text></view>
				</picker>
			</view>
			<text class="form-hint">预计时间按本机时区显示，到期 12 小时后自动失效</text>

			<text class="form-label">附言（选填）</text>
			<input class="message-input" v-model="message" aria-label="附言（选填）" :placeholder-style="isDarkMode ? 'color: #9F926E' : 'color: #9A8C67'" placeholder="给对方捎句话" maxlength="200" />
			<text class="message-count">{{ message.length }}/200</text>
		</view>

		<button class="submit-btn" :disabled="submitting || !opponent.id" @tap="submit">
			<text>{{ submitting ? '发送中…' : '发送约球' }}</text>
		</button>

		<opponentPickerSheet
			:visible="opponentPickerVisible"
			:is-dark-mode="isDarkMode"
			:selected-id="opponent.id"
			@close="opponentPickerVisible = false"
			@select="handleSelectOpponent"
			@add-friend="handleAddFriend"
		/>
	</view>
</template>

<script setup>
import { onLoad, onShow, onHide, onUnload } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { sendChallenge, getChallengeSummary } from '@/api/challenge.js'
import opponentPickerSheet from '@/components/opponentPickerSheet.vue'
import { useActivityStore } from '@/store/activity.js'
import { useUserStore } from '@/store/user.js'
import { withWechatLoginCode } from '@/utils/content-check.js'
import { GAME_TYPE_OPTIONS } from '@/utils/game-types.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { resolveAvatarUrl } from '@/utils/user-profile.js'
import { resolveVitalityGatePrompt } from '@/utils/vitality-chase.js'
import { formatDate, formatShortDateTime, formatTime, getServerNow, parseDateTime, syncServerTime, toLocalRFC3339 } from '@/utils/format.js'
import {
	availableStartHours,
	buildChallengeWindowFromSlot,
	challengeDayOptions,
	computeScheduledDate,
	dayOffsetOfDateTime,
	defaultChallengeSlot,
	endDurationOptions,
	hourLabel
} from '@/utils/challenge-time.js'

const { isDarkMode } = usePageTheme()
const userStore = useUserStore()
const gameTypes = GAME_TYPE_OPTIONS

const opponent = ref({ id: 0, nickname: '', avatar: '' })
const opponentPickerVisible = ref(false)
const gameType = ref(3)
const matchMode = ref('ranked')
const message = ref('')
const submitting = ref(false)
const serverTime = ref('')
const vitalityGateEnabled = ref(false)
// 发送结果与时间基准按发起身份/页面生命周期隔离：切号或离开后旧回调不得弹窗、标脏或导航。
let pageActive = false
// 页面世代：onHide/onUnload 递增，防止隐藏后再次 onShow 让旧提交链路重新获得执行资格。
let pageGeneration = 0
const readIdentity = () => ({ userId: userStore.userId, authGeneration: userStore.authGeneration })
const isSameIdentity = (identity) => userStore.userId === identity.userId && userStore.authGeneration === identity.authGeneration
// 绝对起止时刻是唯一预约状态：相对日高亮与提交都由它派生；更换对手后原样带回。
const scheduledStartAt = ref('')
const scheduledEndAt = ref('')
// 更换对手回来时保留已选时段；空则按服务端时间取默认下一可用整点。
const preservedWindow = ref(null)

const computeDurationHours = (startAt, endAt) => {
	const s = parseDateTime(startAt)
	const e = parseDateTime(endAt)
	if (!(s instanceof Date) || Number.isNaN(s.getTime()) || !(e instanceof Date) || Number.isNaN(e.getTime())) return 1
	return Math.min(Math.max(Math.round((e.getTime() - s.getTime()) / 3600000) || 1, 1), 24)
}

const dayOptions = computed(() => challengeDayOptions(serverTime.value))

const activeDayOffset = computed(() => dayOffsetOfDateTime(serverTime.value, scheduledStartAt.value))
const startHour = computed(() => {
	const d = parseDateTime(scheduledStartAt.value)
	return d instanceof Date && !Number.isNaN(d.getTime()) ? d.getHours() : 16
})
const startHourChoices = computed(() => availableStartHours(serverTime.value, activeDayOffset.value ?? 0))
const startHourLabels = computed(() => startHourChoices.value.map(hourLabel))
const endChoices = computed(() => endDurationOptions(scheduledStartAt.value))
const endLabels = computed(() => endChoices.value.map((item) => item.label))
const endDisplayLabel = computed(() => {
	const endMs = parseDateTime(scheduledEndAt.value).getTime()
	const matched = endChoices.value.find((item) => parseDateTime(item.endAt).getTime() === endMs)
	if (matched) return matched.label
	return formatTime(scheduledEndAt.value) || '17:00'
})
const matchModeHint = computed(() => {
	if (matchMode.value === 'ranked') {
		return vitalityGateEnabled.value
			? '排位赛公开展示并计入段位，负场扣 1 点活力（定级赛前 10 场不扣），双方进入后单方滑动即可结束'
			: '排位赛公开展示并计入段位，双方进入后单方滑动即可结束'
	}
	return '练习赛不计段位，仅记录战绩，双方进入后即可开局'
})

const applyDefaultSlot = () => {
	if (preservedWindow.value?.scheduledStartAt && preservedWindow.value?.scheduledEndAt) {
		if (!scheduledStartAt.value) scheduledStartAt.value = preservedWindow.value.scheduledStartAt
		if (!scheduledEndAt.value) scheduledEndAt.value = preservedWindow.value.scheduledEndAt
		return
	}
	const slot = defaultChallengeSlot(serverTime.value)
	if (!scheduledStartAt.value) scheduledStartAt.value = slot.scheduledStartAt
	if (!scheduledEndAt.value) scheduledEndAt.value = slot.scheduledEndAt
}

let serverTimeRequestSeq = 0
const fetchServerTime = async () => {
	// 只允许最新一次读取更新时间基准：乱序返回的旧响应不得回退日期。
	const requestId = ++serverTimeRequestSeq
	const identity = readIdentity()
	let updated = false
	try {
		const res = await getChallengeSummary()
		if (requestId === serverTimeRequestSeq && isSameIdentity(identity) && res?.success) {
			if (res.server_time) {
				serverTime.value = res.server_time
				syncServerTime(res.server_time)
				updated = true
			}
			vitalityGateEnabled.value = Boolean(res.vitality_gate_enabled)
		}
	} catch (error) {
		// 保留旧基准；提交时由服务端校验兜底。
	}
	// 被替换的旧响应或身份已变更时不得做任何事（包括默认时段初始化）。
	if (requestId !== serverTimeRequestSeq || !isSameIdentity(identity)) return false
	if (!updated && !serverTime.value) {
		serverTime.value = toLocalRFC3339(getServerNow())
	}
	return true
}

let slotInitialized = false
const loadServerTime = async () => {
	const current = await fetchServerTime()
	// 默认时段只在首次进入落一次，且必须基于最新有效的时间基准。
	if (current && !slotInitialized) {
		slotInitialized = true
		applyDefaultSlot()
	}
}

onLoad((query = {}) => {
	if (query.opponent_id) {
		opponent.value = {
			id: Number(query.opponent_id) || 0,
			nickname: decodeURIComponent(query.opponent_name || ''),
			avatar: decodeURIComponent(query.opponent_avatar || '')
		}
	}
	if (query.game_type && Number(query.game_type) > 0) {
		gameType.value = Number(query.game_type)
	}
	if (query.match_mode === 'practice' || query.match_mode === 'ranked') {
		matchMode.value = query.match_mode
	}
	if (query.message) {
		message.value = String(query.message)
	}
	if (query.scheduled_start_at && query.scheduled_end_at) {
		const decodedStart = decodeURIComponent(String(query.scheduled_start_at))
		const decodedEnd = decodeURIComponent(String(query.scheduled_end_at))
		scheduledStartAt.value = decodedStart
		scheduledEndAt.value = decodedEnd
		preservedWindow.value = {
			scheduledStartAt: decodedStart,
			scheduledEndAt: decodedEnd
		}
	}
})

onShow(() => {
	pageActive = true
	if (!userStore.isLoggedIn) {
		vitalityGateEnabled.value = false
	}
	// 回到前台刷新服务端时间：保留实际预约起止时刻与用户输入，只重算相对展示与有效性。
	loadServerTime()
})
onHide(() => {
	pageActive = false
	pageGeneration += 1
	opponentPickerVisible.value = false
})
onUnload(() => {
	pageActive = false
	pageGeneration += 1
	opponentPickerVisible.value = false
})

const chooseOpponent = () => {
	// 通过底部抽屉页内选人，直接保留已填表单、附言与导航栈。
	opponentPickerVisible.value = true
}

const handleSelectOpponent = (picked) => {
	if (!picked?.id) return
	opponent.value = {
		id: Number(picked.id) || 0,
		nickname: picked.nickname || '',
		avatar: picked.avatar || ''
	}
	opponentPickerVisible.value = false
}

const handleAddFriend = () => {
	opponentPickerVisible.value = false
	uni.navigateTo({ url: '/subPages/social/addFriend' })
}

const chooseDay = (value) => {
	// 直接更新绝对预约起止时刻：跨午夜不滚日，高亮与提交使用同一份状态。
	const date = computeScheduledDate(serverTime.value, value)
	const hours = availableStartHours(serverTime.value, value)
	const hour = hours[0] ?? 0
	const duration = computeDurationHours(scheduledStartAt.value, scheduledEndAt.value)
	const window = buildChallengeWindowFromSlot(date, hour, duration)
	if (window.scheduledStartAt && window.scheduledEndAt) {
		scheduledStartAt.value = window.scheduledStartAt
		scheduledEndAt.value = window.scheduledEndAt
	}
}

const onStartHourChange = ({ detail }) => {
	const hour = startHourChoices.value[Number(detail.value)] ?? startHour.value
	const baseDate = formatDate(parseDateTime(scheduledStartAt.value), 'YYYY-MM-DD') || computeScheduledDate(serverTime.value, 0)
	const duration = computeDurationHours(scheduledStartAt.value, scheduledEndAt.value)
	const window = buildChallengeWindowFromSlot(baseDate, hour, duration)
	if (window.scheduledStartAt && window.scheduledEndAt) {
		scheduledStartAt.value = window.scheduledStartAt
		scheduledEndAt.value = window.scheduledEndAt
	}
}

const onEndHourChange = ({ detail }) => {
	const chosen = endChoices.value[Number(detail.value)]
	if (chosen?.endAt) {
		scheduledEndAt.value = chosen.endAt
	}
}

const submit = async () => {
	if (submitting.value) return
	if (!opponent.value.id) {
		uni.showToast({ title: '请先选择球友', icon: 'none' })
		return
	}
	if (!scheduledStartAt.value || !scheduledEndAt.value) {
		uni.showToast({ title: '时间选择无效，请重试', icon: 'none' })
		return
	}
	// 身份与页面世代必须在首个 await 前捕获。
	submitting.value = true
	const identity = readIdentity()
	const generation = pageGeneration
	try {
		// 赛制与公开范围由服务端按球种和比赛类型生成，这里只提交选择本身。
		let payload = {
			to_user_id: opponent.value.id,
			game_type: gameType.value,
			match_mode: matchMode.value,
			message: message.value,
			scheduled_start_at: scheduledStartAt.value,
			scheduled_end_at: scheduledEndAt.value
		}
		if (message.value.trim()) {
			payload = await withWechatLoginCode(payload, uni)
			if (!isSameIdentity(identity) || generation !== pageGeneration) return
		}
		const res = await sendChallenge(payload)
		// 发送结果按发起时的身份与页面世代隔离：切号或离开后旧响应不弹窗、不标脏、不导航。
		if (!isSameIdentity(identity) || generation !== pageGeneration) return
		if (!res?.success) {
			if (res?.pending_challenge_id > 0) {
				if (!pageActive) return
				uni.showModal({
					title: '约球未发送',
					content: res.message || '你发出的约球还在等待回应，请先处理',
					confirmText: '去查看',
					cancelText: '稍后再说',
					success: ({ confirm }) => {
						if (confirm && pageActive && isSameIdentity(identity)) {
							// 直接打开该约球详情：列表 Tab 过滤可能隐藏本人发出的邀请。
							uni.navigateTo({ url: `/subPages/match/challengeWaiting?challenge_id=${res.pending_challenge_id}` })
						}
					}
				})
			} else {
				if (!pageActive) return
				const gatePrompt = resolveVitalityGatePrompt(res)
				if (gatePrompt?.type === 'self_empty') {
					uni.showModal({
						title: gatePrompt.title,
						content: gatePrompt.message,
						confirmText: gatePrompt.confirmText,
						cancelText: gatePrompt.cancelText,
						success: ({ confirm }) => {
							if (!pageActive || !isSameIdentity(identity)) return
							if (confirm) {
								uni.navigateTo({ url: '/subPages/user/vitalityCenter' })
							} else {
								matchMode.value = 'practice'
							}
						}
					})
				} else {
					const banTip = res?.ban_until ? `（${formatShortDateTime(res.ban_until)} 解禁）` : ''
					const fallbackMsg = `${gatePrompt?.message || res?.message || '发送失败'}${banTip}`
					uni.showToast({ title: fallbackMsg, icon: 'none' })
				}
			}
			return
		}
		if (pageActive) uni.showToast({ title: '约球已发送', icon: 'success' })
		// 主 Tab 活动卡可能已挂载，标脏让 onShow 回源。
		useActivityStore().markDirty()
		setTimeout(() => {
			if (!pageActive || !isSameIdentity(identity)) return
			uni.switchTab({ url: '/pages/index/index' })
		}, 600)
	} catch (error) {
		if (pageActive && isSameIdentity(identity) && generation === pageGeneration) uni.showToast({ title: error?.message || '发送失败', icon: 'none' })
	} finally {
		submitting.value = false
	}
}
</script>

<style lang="scss" scoped>
@import './challengeCompose.scss';
</style>
