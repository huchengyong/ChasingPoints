<template>
	<view class="settings-container" :class="{ 'dark-mode': isDarkMode }">
		<view class="main-content">
			<!-- 偏好 -->
			<view class="menu-group">
				<view class="menu-item theme-menu-item">
					<view class="menu-left">
						<view class="icon-wrapper gold">
							<uni-icons type="starhalf" size="24" :color="brandStrongColor"></uni-icons>
						</view>
						<text class="menu-text">主题模式</text>
					</view>
					<view class="theme-options" role="radiogroup" aria-label="主题模式">
						<view
							v-for="option in themeOptions"
							:key="option.value"
							class="theme-option"
							:class="{ active: themeMode === option.value }"
							role="radio"
							:aria-checked="themeMode === option.value"
							@click="setThemeMode(option.value)"
						>
							<text>{{ option.label }}</text>
						</view>
					</view>
				</view>
				<view v-if="isLoggedIn" class="menu-item preference-menu-item">
					<view class="menu-left">
						<view class="icon-wrapper gold">
							<uni-icons type="medal-filled" size="24" :color="brandStrongColor"></uni-icons>
						</view>
						<view class="menu-copy">
							<text class="menu-text">常用球种</text>
							<text class="menu-description">「我的」段位卡优先展示，发起对局时自动预选</text>
						</view>
					</view>
					<view class="preference-options">
						<button
							v-for="option in defaultGameTypeOptions"
							:key="option.value"
							class="preference-option"
							:class="{ active: defaultGameType === option.value }"
							:aria-pressed="defaultGameType === option.value"
							@click="setDefaultGameType(option.value)"
						>
							{{ option.label }}
						</button>
					</view>
				</view>
				<view v-if="isLoggedIn" class="menu-item" @click="handleNotifications">
					<view class="menu-left">
						<view class="icon-wrapper green">
							<uni-icons type="notification-filled" size="24" :color="brandStrongColor"></uni-icons>
						</view>
						<text class="menu-text">通知管理</text>
					</view>
					<view class="menu-right">
						<uni-icons type="right" size="20" :color="mutedArrowColor"></uni-icons>
					</view>
				</view>
			</view>

			<!-- 隐私 -->
			<view v-if="isLoggedIn" class="menu-group">
				<view class="menu-item" @click="toggleHideMatch">
					<view class="menu-left">
						<view class="icon-wrapper amber">
							<uni-icons type="locked-filled" size="24" :color="brandStrongColor"></uni-icons>
						</view>
						<view class="menu-copy">
							<text class="menu-text">隐藏战绩</text>
							<text class="menu-description">开启后，他人在公开场景看不到你的战绩</text>
						</view>
					</view>
					<view
						v-if="privacyReady"
						class="privacy-switch"
						:class="{ active: isHideMatch, 'is-disabled': hideMatchLoading }"
						role="switch"
						:aria-checked="isHideMatch"
						:aria-disabled="hideMatchLoading"
						aria-label="隐藏战绩"
					>
						<view class="privacy-switch-thumb" :class="{ active: isHideMatch }"></view>
					</view>
					<text v-else class="privacy-status" :class="{ 'is-error': !privacyLoading }">{{ privacyLoading ? '读取中…' : '读取失败，点击重试' }}</text>
				</view>
				<view class="menu-item" @click="toggleFriendsOnlyChallenges">
					<view class="menu-left">
						<view class="icon-wrapper amber">
							<uni-icons type="person-filled" size="24" :color="brandStrongColor"></uni-icons>
						</view>
						<view class="menu-copy">
							<text class="menu-text">仅允许好友约球</text>
						</view>
					</view>
					<view
						v-if="privacyReady"
						class="privacy-switch"
						:class="{ active: isFriendsOnlyChallenges, 'is-disabled': friendsOnlyLoading }"
						role="switch"
						:aria-checked="isFriendsOnlyChallenges"
						:aria-disabled="friendsOnlyLoading"
						aria-label="仅允许好友约球"
					>
						<view class="privacy-switch-thumb" :class="{ active: isFriendsOnlyChallenges }"></view>
					</view>
					<text v-else class="privacy-status" :class="{ 'is-error': !privacyLoading }">{{ privacyLoading ? '读取中…' : '读取失败，点击重试' }}</text>
				</view>
				<view class="menu-item" @click="handleBlacklist">
					<view class="menu-left">
						<view class="icon-wrapper rose">
							<uni-icons type="clear" size="24" :color="brandStrongColor"></uni-icons>
						</view>
						<text class="menu-text">黑名单</text>
					</view>
					<view class="menu-right">
						<uni-icons type="right" size="20" :color="mutedArrowColor"></uni-icons>
					</view>
				</view>
			</view>

			<!-- 关于 -->
			<view class="menu-group">
				<view class="menu-item" @click="handlePrivacy">
					<view class="menu-left">
						<view class="icon-wrapper rose">
							<uni-icons type="auth-filled" size="24" :color="brandStrongColor"></uni-icons>
						</view>
						<text class="menu-text">隐私政策</text>
					</view>
					<view class="menu-right">
						<uni-icons type="right" size="20" :color="mutedArrowColor"></uni-icons>
					</view>
				</view>
				<view class="menu-item" @click="handleAgreement">
					<view class="menu-left">
						<view class="icon-wrapper gold-soft">
							<uni-icons type="flag-filled" size="24" :color="brandStrongColor"></uni-icons>
						</view>
						<text class="menu-text">用户协议</text>
					</view>
					<view class="menu-right">
						<uni-icons type="right" size="20" :color="mutedArrowColor"></uni-icons>
					</view>
				</view>
				<view class="menu-item" @click="handleHelp">
					<view class="menu-left">
						<view class="icon-wrapper blue">
							<uni-icons type="chat" size="24" :color="brandStrongColor"></uni-icons>
						</view>
						<text class="menu-text">帮助、投诉与举报</text>
					</view>
					<view class="menu-right">
						<uni-icons type="right" size="20" :color="mutedArrowColor"></uni-icons>
					</view>
				</view>
			</view>

			<!-- 账号 -->
			<view v-if="isLoggedIn" class="menu-group">
				<view class="menu-item danger-menu-item" @click="openDeleteAccountDialog">
					<view class="menu-left">
						<view class="icon-wrapper danger">
							<uni-icons type="trash" size="24" color="#EF4444"></uni-icons>
						</view>
						<view class="menu-copy">
							<text class="menu-text danger-text">注销账号</text>
							<text class="menu-description">删除个人资料与关系，此操作不可恢复</text>
						</view>
					</view>
					<view class="menu-right">
						<uni-icons type="right" size="20" color="#EF4444"></uni-icons>
					</view>
				</view>
			</view>
			<view v-if="isLoggedIn" class="page-actions">
				<button class="logout-btn" @click="handleLogout">
					<text>退出登录</text>
				</button>
			</view>
		</view>

		<view v-if="showDeleteAccountDialog" class="deletion-mask" @click="closeDeleteAccountDialog">
			<view class="deletion-dialog" @click.stop>
				<text class="deletion-title">{{ deleteAccountStep === 'warning' ? '注销账号' : '身份复核' }}</text>
				<template v-if="deleteAccountStep === 'warning'">
					<text class="deletion-copy">注销后，账号资料、认证关联和社交数据会被删除；必要的历史比赛会匿名保留。此操作不可恢复。</text>
					<view class="deletion-actions">
						<button class="dialog-secondary-btn" @click="closeDeleteAccountDialog">取消</button>
						<button class="dialog-danger-btn" @click="continueDeleteAccount">我已知晓，继续</button>
					</view>
				</template>
				<template v-else>
					<text class="deletion-copy">{{ hasBoundPhone ? '请输入已绑定的完整手机号并完成注销验证码验证。' : '将重新发起第三方授权，仅用于确认你的注销请求。' }}</text>
					<view v-if="hasBoundPhone" class="deletion-sms-fields">
						<view class="deletion-field">
							<text class="deletion-field-label">手机号</text>
							<input v-model.trim="deletePhone" class="deletion-input" type="number" maxlength="11" placeholder-style="color: #9A8C67" placeholder="已绑定的完整手机号" />
						</view>
						<view class="deletion-field">
							<text class="deletion-field-label">验证码</text>
							<view class="deletion-code-row">
								<input v-model.trim="deleteSmsCode" class="deletion-input deletion-code-input" type="number" maxlength="6" placeholder-style="color: #9A8C67" placeholder="注销验证码" />
								<button class="deletion-send-code-btn" :disabled="deleteSmsSending" @click="sendDeleteAccountSms">{{ deleteSmsSending ? '发送中…' : '获取验证码' }}</button>
							</view>
						</view>
					</view>
					<view class="deletion-actions">
						<button class="dialog-secondary-btn" :disabled="deleteAccountSubmitting" @click="closeDeleteAccountDialog">取消</button>
						<button class="dialog-danger-btn" :disabled="deleteAccountSubmitting" @click="submitDeleteAccount">{{ deleteAccountSubmitting ? '处理中…' : '确认注销' }}</button>
					</view>
				</template>
			</view>
		</view>

	</view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { usePageTheme } from '@/utils/page-theme.js'
import { useUserStore } from '@/store/user.js'
import { deleteAccount, getUserPrivacy, updateUserPrivacy } from '@/api/user.js'
import { sendSms } from '@/api/auth.js'
import { buildHuaweiOAuthReauthPayload } from '@/utils/oauth-login.js'
import {
	DEFAULT_GAME_TYPE_OPTIONS,
	readDefaultGameType,
	saveDefaultGameType
} from '@/utils/game-type-preference.js'

// ========== 状态管理 ==========
const { isDarkMode, themeMode, setThemeMode } = usePageTheme()
const userStore = useUserStore()
const themeOptions = [
	{ value: 'system', label: '跟随系统' },
	{ value: 'light', label: '浅色' },
	{ value: 'dark', label: '深色' }
]
const defaultGameTypeOptions = DEFAULT_GAME_TYPE_OPTIONS

// ========== 响应式数据 ==========
const isLoggedIn = computed(() => userStore.isLoggedIn)
const brandStrongColor = computed(() => (isDarkMode.value ? '#F0C542' : '#C69200'))
const mutedArrowColor = computed(() => (isDarkMode.value ? '#c6b78c' : '#9A8C67'))
const hasBoundPhone = computed(() => Boolean(userStore.userInfo?.phone))
const defaultGameType = ref(0)
const isHideMatch = ref(false)
const isFriendsOnlyChallenges = ref(false)
const privacyReady = ref(false)
const privacyLoading = ref(false)
const privacyOwnerId = ref(0)
const privacyOwnerGeneration = ref(-1)
let privacyRequestId = 0
const hideMatchLoading = ref(false)
const friendsOnlyLoading = ref(false)
const privacyLoadedAt = ref(0)
const privacyDirty = ref(true)
const PRIVACY_CACHE_TTL = 5 * 60 * 1000
const showDeleteAccountDialog = ref(false)
const deleteAccountStep = ref('warning')
const deletePhone = ref('')
const deleteSmsCode = ref('')
const deleteSmsSending = ref(false)
const deleteAccountSubmitting = ref(false)

// ========== 生命周期 ==========
onShow(() => {
	defaultGameType.value = readDefaultGameType(uni, userStore.userId)
	if (!userStore.isLoggedIn) {
		privacyRequestId++
		privacyLoading.value = false
		privacyReady.value = false
		privacyDirty.value = true
		isHideMatch.value = false
		isFriendsOnlyChallenges.value = false
		privacyOwnerId.value = 0
		privacyOwnerGeneration.value = userStore.authGeneration
		return
	}
	if (privacyOwnerId.value !== userStore.userId || privacyOwnerGeneration.value !== userStore.authGeneration) {
		privacyRequestId++
		privacyLoading.value = false
		privacyReady.value = false
		privacyDirty.value = true
		privacyOwnerId.value = userStore.userId
		privacyOwnerGeneration.value = userStore.authGeneration
	}
	loadUserPrivacy()
})

const loadUserPrivacy = async ({ force = false } = {}) => {
	if (!userStore.isLoggedIn) return
	if (privacyLoading.value || (!force && !privacyDirty.value && Date.now() - privacyLoadedAt.value < PRIVACY_CACHE_TTL)) return
	const userId = userStore.userId
	const generation = userStore.authGeneration
	const requestId = ++privacyRequestId
	privacyLoading.value = true
	try {
		const res = await getUserPrivacy()
		if (userStore.userId !== userId || userStore.authGeneration !== generation) return
		if (!res?.success) throw new Error('读取隐私设置失败')
		isHideMatch.value = Boolean(res.hide_match_record)
		isFriendsOnlyChallenges.value = Boolean(res.friends_only_challenges)
		privacyReady.value = true
		privacyLoadedAt.value = Date.now()
		privacyDirty.value = false
	} catch (error) {
		if (userStore.userId !== userId || userStore.authGeneration !== generation) return
		privacyReady.value = false
		privacyDirty.value = true
		console.error('获取用户隐私设置失败:', error)
	} finally {
		if (privacyRequestId === requestId) privacyLoading.value = false
	}
}

// ========== 方法 ==========

/**
 * 通知管理
 */
const handleNotifications = () => {
	uni.navigateTo({
		url: '/subPages/user/notification'
	})
}

const handleBlacklist = () => {
	if (!userStore.isLoggedIn) {
		uni.navigateTo({ url: '/pages/login/login' })
		return
	}
	uni.navigateTo({ url: '/subPages/social/blacklist' })
}

const toggleFriendsOnlyChallenges = async () => {
	if (!userStore.isLoggedIn || friendsOnlyLoading.value) return
	if (!privacyReady.value) return loadUserPrivacy({ force: true })
	const nextValue = !isFriendsOnlyChallenges.value
	const userId = userStore.userId
	const generation = userStore.authGeneration
	friendsOnlyLoading.value = true
	try {
		const res = await updateUserPrivacy({ friends_only_challenges: nextValue })
		if (userStore.userId !== userId || userStore.authGeneration !== generation) return
		if (!res?.success) throw new Error(res?.message || '更新失败')
		isFriendsOnlyChallenges.value = Boolean(res.friends_only_challenges)
		uni.showToast({
			title: res.friends_only_challenges ? '已开启仅好友约球' : '已允许非好友约球',
			icon: 'none'
		})
	} catch (error) {
		if (userStore.userId !== userId || userStore.authGeneration !== generation) return
		// 保存失败恢复原值并允许重试。
		uni.showToast({ title: '保存失败，请重试', icon: 'none' })
	} finally {
		friendsOnlyLoading.value = false
	}
}

const setDefaultGameType = (gameType) => {
	defaultGameType.value = saveDefaultGameType(uni, userStore.userId, gameType)
	uni.showToast({
		title: defaultGameType.value > 0 ? '常用球种已更新' : '已改为每次询问',
		icon: 'none'
	})
}

const toggleHideMatch = async () => {
	if (!userStore.isLoggedIn || hideMatchLoading.value) return
	if (!privacyReady.value) return loadUserPrivacy({ force: true })

	const userId = userStore.userId
	const generation = userStore.authGeneration
	const previousValue = isHideMatch.value
	const nextValue = !previousValue
	isHideMatch.value = nextValue
	hideMatchLoading.value = true

	try {
		const res = await updateUserPrivacy({ hide_match_record: nextValue })
		if (userStore.userId !== userId || userStore.authGeneration !== generation) return
		if (!res.success) {
			throw new Error(res.message || '更新隐私设置失败')
		}

		isHideMatch.value = Boolean(res.hide_match_record)
		privacyLoadedAt.value = Date.now()
		privacyDirty.value = false
		uni.showToast({
			title: res.hide_match_record ? '已隐藏战绩' : '已公开战绩',
			icon: 'none'
		})
	} catch (error) {
		if (userStore.userId !== userId || userStore.authGeneration !== generation) return
		console.error('更新隐藏战绩失败:', error)
		isHideMatch.value = previousValue
		uni.showToast({
			title: error.message || '更新失败',
			icon: 'none'
		})
	} finally {
		hideMatchLoading.value = false
	}
}

/**
 * 隐私政策
 */
const handlePrivacy = () => {
	uni.navigateTo({
		url: '/subPages/agreement/privacyPolicy'
	})
}

/**
 * 用户协议
 */
const handleAgreement = () => {
	uni.navigateTo({
		url: '/subPages/agreement/userAgreement'
	})
}

const handleHelp = () => {
	uni.navigateTo({ url: '/subPages/help/feedback' })
}

const openDeleteAccountDialog = () => {
	if (deleteAccountSubmitting.value) return
	deleteAccountStep.value = 'warning'
	deletePhone.value = ''
	deleteSmsCode.value = ''
	showDeleteAccountDialog.value = true
}

const closeDeleteAccountDialog = ({ force = false } = {}) => {
	if (deleteAccountSubmitting.value && !force) return
	showDeleteAccountDialog.value = false
	deleteAccountStep.value = 'warning'
}

const continueDeleteAccount = () => {
	deleteAccountStep.value = 'verify'
}

const sendDeleteAccountSms = async () => {
	if (deleteSmsSending.value) return
	if (!/^1[3-9]\d{9}$/.test(deletePhone.value)) {
		uni.showToast({ title: '请输入已绑定的完整手机号', icon: 'none' })
		return
	}
	deleteSmsSending.value = true
	try {
		const response = await sendSms(deletePhone.value, 'delete_account')
		if (!response?.success) throw new Error(response?.message || '验证码发送失败')
		uni.showToast({ title: '注销验证码已发送', icon: 'none' })
	} catch (error) {
		uni.showToast({ title: error.message || '验证码发送失败', icon: 'none' })
	} finally {
		deleteSmsSending.value = false
	}
}

const requestHuaweiDeletionCredential = async () => {
	if (typeof uni.login !== 'function') {
		throw new Error('当前设备暂不支持第三方身份验证')
	}
	const loginResult = await new Promise((resolve, reject) => {
		uni.login({ provider: 'huawei', success: resolve, fail: reject })
	})
	const platform = uni.getSystemInfoSync?.()?.uniPlatform || 'app-plus'
	return buildHuaweiOAuthReauthPayload({ loginResult, platform })
}

const requestOAuthDeletionCredential = async () => {
	const platform = uni.getSystemInfoSync?.()?.uniPlatform || ''
	if (platform === 'mp-weixin') {
		if (typeof uni.login !== 'function') throw new Error('当前设备暂不支持第三方身份验证')
		const loginResult = await new Promise((resolve, reject) => {
			uni.login({ success: resolve, fail: reject })
		})
		const credential = String(loginResult?.code || '').trim()
		if (!credential) throw new Error('微信授权凭据缺失，请重试')
		return {
			provider: 'weixin_mini_program',
			credential,
			credential_type: 'login_code',
			platform: 'mp-weixin'
		}
	}
	return requestHuaweiDeletionCredential()
}

const submitDeleteAccount = async () => {
	if (deleteAccountSubmitting.value) return
	let verification
	if (hasBoundPhone.value) {
		if (!/^1[3-9]\d{9}$/.test(deletePhone.value) || !/^\d{6}$/.test(deleteSmsCode.value)) {
			uni.showToast({ title: '请填写完整手机号和注销验证码', icon: 'none' })
			return
		}
		verification = { verify_type: 'sms', sms_code: deleteSmsCode.value }
	} else {
		try {
			verification = { verify_type: 'oauth', ...(await requestOAuthDeletionCredential()) }
		} catch (error) {
			uni.showToast({ title: error.message || '第三方身份验证失败', icon: 'none' })
			return
		}
	}

	deleteAccountSubmitting.value = true
	try {
		const response = await deleteAccount({ confirm_text: '注销账号', ...verification })
		if (!response?.success) throw new Error(response?.message || '注销失败')
		closeDeleteAccountDialog({ force: true })
		userStore.logout()
		uni.showToast({ title: '账号已注销', icon: 'success' })
		uni.reLaunch({ url: '/pages/login/login' })
	} catch (error) {
		uni.showToast({ title: error.message || '注销失败，请重试', icon: 'none' })
	} finally {
		deleteAccountSubmitting.value = false
	}
}

const handleLogout = () => {
	uni.showModal({
		title: '确认退出登录？',
		content: '退出后需重新登录，主题偏好会保留',
		success: ({ confirm }) => {
			if (!confirm) return
			userStore.logout()
			uni.switchTab({ url: '/pages/user/index' })
			uni.showToast({
				title: '已退出登录',
				icon: 'success'
			})
		}
	})
}
</script>

<style lang="scss" scoped>
@import './settings.scss';
</style>
