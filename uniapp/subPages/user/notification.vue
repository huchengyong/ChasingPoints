<template>
	<view class="notification-container" :class="{ 'dark-mode': isDarkMode }">
		<view v-if="notificationSettingsState.status === ASYNC_PAGE_STATUS.IDLE || notificationSettingsState.status === ASYNC_PAGE_STATUS.LOADING" class="loading-state">
			<uni-icons type="spinner-cycle" size="38" color="#E0AE12"></uni-icons>
			<text>正在加载通知偏好…</text>
		</view>

		<view v-else-if="notificationSettingsPageError" class="error-state">
			<uni-icons type="info" size="48" :color="isDarkMode ? '#d7c89b' : '#9A8C67'"></uni-icons>
			<text class="error-title">{{ notificationSettingsPageError.title }}</text>
			<text class="error-text">{{ notificationSettingsPageError.description }}</text>
			<button class="retry-btn" @tap="handleNotificationSettingsErrorAction">{{ notificationSettingsPageError.actionText }}</button>
		</view>

		<view v-else>
			<view v-if="notificationSettingsRefreshError" class="refresh-error-banner">
				<text>{{ notificationSettingsRefreshError.description }}</text>
				<text class="refresh-error-action" @tap="retryNotificationSettings">重试</text>
			</view>
			<view class="settings-list">
			<view
				class="settings-item"
				:class="{ 'is-disabled': isSaving || notificationSettingsState.status !== ASYNC_PAGE_STATUS.READY }"
				@tap="togglePreferenceRow('match_result_enabled')"
			>
				<view class="item-left">
					<view class="icon-wrapper">
						<uni-icons type="flag" size="24" :color="brandStrongColor"></uni-icons>
					</view>
					<text class="item-text">对局结果提醒</text>
				</view>
				<switch
					aria-label="对局结果提醒"
					:checked="preferences.match_result_enabled"
					:disabled="isSaving || notificationSettingsState.status !== ASYNC_PAGE_STATUS.READY"
					@tap.stop
					@change="(e) => togglePreference('match_result_enabled', e)"
					color="#E0AE12"
				/>
			</view>

			<view
				class="settings-item"
				:class="{ 'is-disabled': isSaving || notificationSettingsState.status !== ASYNC_PAGE_STATUS.READY }"
				@tap="togglePreferenceRow('friend_request_enabled')"
			>
				<view class="item-left">
					<view class="icon-wrapper">
						<uni-icons type="staff-filled" size="24" :color="brandStrongColor"></uni-icons>
					</view>
					<text class="item-text">好友申请提醒</text>
				</view>
				<switch
					aria-label="好友申请提醒"
					:checked="preferences.friend_request_enabled"
					:disabled="isSaving || notificationSettingsState.status !== ASYNC_PAGE_STATUS.READY"
					@tap.stop
					@change="(e) => togglePreference('friend_request_enabled', e)"
					color="#E0AE12"
				/>
			</view>

			<view
				class="settings-item"
				:class="{ 'is-disabled': isSaving || notificationSettingsState.status !== ASYNC_PAGE_STATUS.READY }"
				@tap="togglePreferenceRow('challenge_enabled')"
			>
				<view class="item-left">
					<view class="icon-wrapper">
						<uni-icons type="calendar" size="24" :color="brandStrongColor"></uni-icons>
					</view>
					<text class="item-text">约球提醒</text>
				</view>
				<switch
					aria-label="约球提醒"
					:checked="preferences.challenge_enabled"
					:disabled="isSaving || notificationSettingsState.status !== ASYNC_PAGE_STATUS.READY"
					@tap.stop
					@change="(e) => togglePreference('challenge_enabled', e)"
					color="#E0AE12"
				/>
			</view>

			<view
				class="settings-item"
				:class="{ 'is-disabled': isSaving || notificationSettingsState.status !== ASYNC_PAGE_STATUS.READY }"
				@tap="togglePreferenceRow('tournament_enabled')"
			>
				<view class="item-left">
					<view class="icon-wrapper">
						<uni-icons type="medal-filled" size="24" :color="brandStrongColor"></uni-icons>
					</view>
					<text class="item-text">赛事报名提醒</text>
				</view>
				<switch
					aria-label="赛事报名提醒"
					:checked="preferences.tournament_enabled"
					:disabled="isSaving || notificationSettingsState.status !== ASYNC_PAGE_STATUS.READY"
					@tap.stop
					@change="(e) => togglePreference('tournament_enabled', e)"
					color="#E0AE12"
				/>
			</view>

			<view
				v-if="showFollowPreference"
				class="settings-item"
				:class="{ 'is-disabled': isSaving || notificationSettingsState.status !== ASYNC_PAGE_STATUS.READY }"
				@tap="togglePreferenceRow('follow_enabled')"
			>
				<view class="item-left">
					<view class="icon-wrapper">
						<uni-icons type="star-filled" size="24" :color="brandStrongColor"></uni-icons>
					</view>
					<text class="item-text">新关注提醒</text>
				</view>
				<switch
					aria-label="新关注提醒"
					:checked="preferences.follow_enabled"
					:disabled="isSaving || notificationSettingsState.status !== ASYNC_PAGE_STATUS.READY"
					@tap.stop
					@change="(e) => togglePreference('follow_enabled', e)"
					color="#E0AE12"
				/>
			</view>
			</view>

			<text class="description-text">
				同时作用于消息中心与推送；关闭后仅影响新消息，历史消息保留
			</text>
		</view>
	</view>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { getNotificationPreferences, saveNotificationPreferences } from '@/api/notification.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { useUserStore } from '@/store/user.js'
import { canShowSocialPublishing } from '@/utils/compliance-mode.js'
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
const brandStrongColor = computed(() => (isDarkMode.value ? '#F0C542' : '#C69200'))
const userStore = useUserStore()
// 合规模式下产品没有关注入口，隐藏该项但仍按原值保存，避免改写服务端偏好。
const showFollowPreference = canShowSocialPublishing()
const isSaving = ref(false)
const preferences = reactive({
	match_result_enabled: true,
	friend_request_enabled: true,
	challenge_enabled: true,
	tournament_enabled: true,
	follow_enabled: true
})
const notificationSettingsState = ref(createAsyncPageState({
	authGeneration: userStore.authGeneration,
	data: null
}))
const notificationSettingsPageError = computed(() => (
	notificationSettingsState.value.status === ASYNC_PAGE_STATUS.ERROR
		? resolveAsyncPageErrorFeedback(notificationSettingsState.value.error, { resource: '通知偏好' })
		: null
))
const notificationSettingsRefreshError = computed(() => (
	notificationSettingsState.value.refreshError
		? resolveAsyncPageErrorFeedback(notificationSettingsState.value.refreshError, { resource: '通知偏好' })
		: null
))

const currentIdentityKey = () => `${userStore.userId}:${userStore.authGeneration}`

onMounted(() => {
	loadNotificationSettings()
})

onShow(() => {
	if (notificationSettingsState.value.authGeneration !== userStore.authGeneration) {
		loadNotificationSettings()
	}
})

const PREFERENCE_KEYS = [
	'match_result_enabled',
	'friend_request_enabled',
	'challenge_enabled',
	'tournament_enabled',
	'follow_enabled'
]

const hasValidPreferences = (payload) => Boolean(
	payload &&
	typeof payload === 'object' &&
	PREFERENCE_KEYS.every((key) => typeof payload[key] === 'boolean')
)

const resetPreferences = () => {
	for (const key of PREFERENCE_KEYS) {
		preferences[key] = false
	}
}

const applyPreferences = (payload) => {
	for (const key of PREFERENCE_KEYS) {
		preferences[key] = payload[key]
	}
}

const buildPreferencesPayload = () => {
	return {
		match_result_enabled: preferences.match_result_enabled,
		friend_request_enabled: preferences.friend_request_enabled,
		challenge_enabled: preferences.challenge_enabled,
		tournament_enabled: preferences.tournament_enabled,
		follow_enabled: preferences.follow_enabled
	}
}

const loadNotificationSettings = async () => {
	const requestIdentityKey = currentIdentityKey()
	if (notificationSettingsState.value.authGeneration !== userStore.authGeneration) {
		resetPreferences()
		notificationSettingsState.value = createAsyncPageState({ authGeneration: userStore.authGeneration, data: null })
	}
	const nextState = beginAsyncPageLoad(notificationSettingsState.value, {
		authGeneration: userStore.authGeneration,
		emptyData: null
	})
	const pageRequest = getAsyncPageRequest(nextState)
	notificationSettingsState.value = nextState
	try {
		const res = await getNotificationPreferences()
		if (currentIdentityKey() !== requestIdentityKey || notificationSettingsState.value.requestId !== pageRequest.requestId || notificationSettingsState.value.authGeneration !== pageRequest.authGeneration) return
		if (!res || res.success === false) throw createRequestError({ message: res?.message || '加载通知偏好失败', category: 'business' })
		if (!hasValidPreferences(res)) throw createRequestError({ message: '通知偏好数据格式异常', category: 'business' })
		applyPreferences(res)
		notificationSettingsState.value = resolveAsyncPageLoad(notificationSettingsState.value, pageRequest, {
			data: res,
			isEmpty: () => false
		})
	} catch (error) {
		if (currentIdentityKey() !== requestIdentityKey || notificationSettingsState.value.requestId !== pageRequest.requestId || notificationSettingsState.value.authGeneration !== pageRequest.authGeneration) return
		notificationSettingsState.value = rejectAsyncPageLoad(notificationSettingsState.value, pageRequest, error)
	}
}

const retryNotificationSettings = () => loadNotificationSettings()

const handleNotificationSettingsErrorAction = () => {
	if (notificationSettingsState.value.error?.category === 'permission' || notificationSettingsState.value.error?.category === 'not-found') {
		uni.navigateBack({ delta: 1 })
		return
	}
	retryNotificationSettings()
}

const savePreferenceValue = async (key, nextValue) => {
	if (isSaving.value || notificationSettingsState.value.status !== ASYNC_PAGE_STATUS.READY) return

	const previousValue = preferences[key]
	preferences[key] = nextValue
	isSaving.value = true

	try {
		const res = await saveNotificationPreferences(buildPreferencesPayload())
		if (!res || res.success === false) throw createRequestError({ message: res?.message || '保存失败，请重试', category: 'business' })
		if (!hasValidPreferences(res)) throw createRequestError({ message: '通知偏好数据格式异常', category: 'business' })
		applyPreferences(res)
	} catch (error) {
		preferences[key] = previousValue
		console.error('保存通知偏好失败:', error)
		uni.showToast({
			title: '保存失败，请重试',
			icon: 'none'
		})
	} finally {
		isSaving.value = false
	}
}

const togglePreferenceRow = (key) => savePreferenceValue(key, !preferences[key])

const togglePreference = (key, event) => savePreferenceValue(key, Boolean(event?.detail?.value))
</script>

<style lang="scss" scoped>
@import './notification.scss';
</style>
