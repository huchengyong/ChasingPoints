<template>
	<view v-if="shouldShow" class="welcome-container" :class="{ 'dark-mode': isDarkMode }">
		<view class="content">
			<view class="brand-row" :style="{ marginTop: `${headerLayout.top}px`, minHeight: `${headerLayout.minHeight}px` }">
				<image class="brand-logo" src="/static/logo.png" mode="aspectFit"></image>
				<view class="brand-copy">
					<text class="brand-name">追分竞技</text>
					<text class="brand-en">ZHUIFEN</text>
				</view>
			</view>

			<view class="hero-section">
				<text class="eyebrow">台球竞技记录</text>
				<text class="main-title">每一杆，</text>
				<text class="main-title">都值得被记录</text>
				<view class="sub-title">
					<text>记录战绩、生成战报，</text>
					<text>找到真正旗鼓相当的对手。</text>
				</view>
			</view>

			<view class="preview-section">
				<view class="preview-card" aria-hidden="true">
					<text class="preview-badge">示例数据</text>
					<view
						v-for="(item, index) in previewStats"
						:key="item.title"
						class="preview-row"
						:class="{ 'with-divider': index > 0 }"
					>
						<view class="preview-icon">
							<uni-icons :type="item.icon" size="20" :color="isDarkMode ? '#F0C542' : '#C69200'"></uni-icons>
						</view>
						<view class="preview-copy">
							<text class="preview-title">{{ item.title }}</text>
							<text class="preview-detail">{{ item.detail }}</text>
						</view>
						<text class="preview-value">{{ item.value }}</text>
					</view>
				</view>
			</view>

			<view class="button-section">
				<button class="btn-primary" :disabled="authGate.isAuthenticating" @click="handlePrimaryEntry">
					{{ welcomeActions.primaryText }}
				</button>

				<button
					v-if="welcomeActions.showHuaweiLogin"
					class="btn-secondary"
					:class="{ authenticating: authGate.isAuthenticating }"
					:disabled="authGate.isAuthenticating"
					@click="handleHuaweiLogin"
				>
					<image class="button-icon" src="/static/images/huawei.svg" mode="aspectFit"></image>
					<text>{{ isHuaweiLogging ? (isSlowLogging ? '网络稍慢，正在继续…' : '正在安全登录…') : welcomeActions.secondaryText }}</text>
				</button>

				<view
					v-if="authFeedback.visible && isHuaweiLogging"
					class="auth-feedback-card"
					:class="`is-${authFeedback.phase}`"
				>
					<view class="auth-feedback-progress"></view>
					<view class="auth-feedback-dot"></view>
					<text class="auth-feedback-message">{{ authFeedback.message }}</text>
				</view>

				<button class="btn-tertiary" :disabled="authGate.isAuthenticating" @click="handleBrowse">
					{{ welcomeActions.tertiaryText }}
				</button>
			</view>

			<view class="agreement">
				<view class="agreement-row" :class="{ disabled: authGate.isAuthenticating }" @click="toggleAgreement">
					<view class="checkbox" :class="{ checked: isAgreed }">
						<uni-icons v-if="isAgreed" type="checkmarkempty" size="14" color="#231c0b"></uni-icons>
					</view>
					<text class="agreement-text">我已阅读并同意</text>
				</view>
				<view class="agreement-links" :class="{ disabled: authGate.isAuthenticating }">
					<text class="link" @click.stop="openUserAgreement">《用户协议》</text>
					<text class="separator">和</text>
					<text class="link" @click.stop="openPrivacyPolicy">《隐私政策》</text>
				</view>
			</view>
		</view>

		<bindPhone
			:show="showBindPhoneModal"
			:closable="true"
			:is-dark-mode="isDarkMode"
			:use-sms-binding="true"
			:require-agreement="false"
			@close="handleBindPhoneClose"
			@success="handleBindPhoneSuccess"
		/>

		<agreementConsentSheet
			:show="showAgreementSheet"
			:is-dark-mode="isDarkMode"
			show-summary
			@close="closeAgreementSheet"
			@agree="handleAgreementAccepted"
			@open-user="openUserAgreement"
			@open-privacy="openPrivacyPolicy"
		/>
	</view>
</template>

<script setup>
import { computed, onUnmounted, ref } from 'vue'
import { onShow, onUnload } from '@dcloudio/uni-app'
import { useUserStore } from '@/store/user.js'
import { loginByOauth } from '@/api/auth.js'
import agreementConsentSheet from '@/components/agreementConsentSheet.vue'
import bindPhone from '@/components/bindPhone.vue'
import { usePageTheme } from '@/utils/page-theme.js'
import {
	AUTH_SLOW_FEEDBACK_DELAY,
	resolveAuthErrorMessage,
	resolveAuthenticationFeedback,
	resolveAuthenticationGate,
	resolveWechatPostLoginState,
	resolveWelcomeActions,
	resolveWelcomeHeaderLayout
} from '@/utils/entry-funnel.js'
import {
	buildHuaweiOAuthLoginPayload,
	requestHuaweiOAuthCredentials
} from '@/utils/oauth-login.js'

// 示例数据沿用官网 Hero 预览卡片，仅作产品展示，不读取当前用户战绩。
const previewStats = [
	{ icon: 'medal', title: '今日战绩', value: '12 胜 5 负', detail: '最近 7 天稳定输出' },
	{ icon: 'fire', title: '精彩战报', value: '3 份', detail: '刚结束的强强对局' },
	{ icon: 'staff', title: '常约对手', value: '8 位', detail: '常一起较量的球友' }
]

const WELCOME_PAGE_VIEWED_KEY = 'welcome_page_viewed'

let isHarmonyPlatform = false
// #ifdef APP-HARMONY
isHarmonyPlatform = true
// #endif

const headerLayout = resolveWelcomeHeaderLayout({
	statusBarHeight: uni.getSystemInfoSync().statusBarHeight
})

const { isDarkMode } = usePageTheme()
const userStore = useUserStore()
const shouldShow = ref(false)
const hasAcceptedLaunchConsent = ref(false)
const isAgreed = ref(false)
const isHuaweiLogging = ref(false)
const isSlowLogging = ref(false)
const isPageActive = ref(true)
const showBindPhoneModal = ref(false)
const showAgreementSheet = ref(false)
const pendingAgreementAction = ref('')
const welcomeActions = resolveWelcomeActions({ isHarmony: isHarmonyPlatform })
const authGate = computed(() => resolveAuthenticationGate({
	isHuaweiLogging: isHuaweiLogging.value,
	isPageActive: isPageActive.value
}))
const authFeedback = computed(() => resolveAuthenticationFeedback({
	isAuthenticating: authGate.value.isAuthenticating,
	isSlow: isSlowLogging.value
}))
let hasPromptedOnOpen = false
let authSlowFeedbackTimer = null

const startAuthFeedback = () => {
	isSlowLogging.value = false
	if (authSlowFeedbackTimer) clearTimeout(authSlowFeedbackTimer)
	authSlowFeedbackTimer = setTimeout(() => {
		if (authGate.value.isAuthenticating) isSlowLogging.value = true
	}, AUTH_SLOW_FEEDBACK_DELAY)
}

const clearAuthFeedback = () => {
	if (authSlowFeedbackTimer) {
		clearTimeout(authSlowFeedbackTimer)
		authSlowFeedbackTimer = null
	}
	isSlowLogging.value = false
}

onShow(() => {
	isPageActive.value = true
	const hasViewed = uni.getStorageSync(WELCOME_PAGE_VIEWED_KEY)
	if (hasViewed && !showBindPhoneModal.value && !authGate.value.isAuthenticating) {
		navigateToHome()
		return
	}

	shouldShow.value = true

	// 首次打开即弹协议确认（国内应用商店要求首次运行时弹窗提示）；同一次打开只自动弹一次。
	if (!hasAcceptedLaunchConsent.value && !isAgreed.value && !hasPromptedOnOpen) {
		hasPromptedOnOpen = true
		showAgreementSheet.value = true
	}
})

onUnload(() => {
	isPageActive.value = false
	clearAuthFeedback()
})

onUnmounted(() => {
	clearAuthFeedback()
})

const toggleAgreement = () => {
	if (authGate.value.isAuthenticating) return
	isAgreed.value = !isAgreed.value
}

const requestAgreementFor = (action) => {
	pendingAgreementAction.value = action
	showAgreementSheet.value = true
}

const closeAgreementSheet = () => {
	showAgreementSheet.value = false
	pendingAgreementAction.value = ''
}

const navigateToHome = () => {
	uni.reLaunch({
		url: '/pages/index/index'
	})
}

const markAsViewedAndNavigate = () => {
	uni.setStorageSync(WELCOME_PAGE_VIEWED_KEY, true)
	navigateToHome()
}

const handleBrowse = () => {
	if (!authGate.value.canStart) return
	if (!hasAcceptedLaunchConsent.value && !isAgreed.value) {
		requestAgreementFor('browse')
		return
	}
	markAsViewedAndNavigate()
}

const navigateToLogin = () => {
	uni.setStorageSync(WELCOME_PAGE_VIEWED_KEY, true)
	uni.navigateTo({
		url: '/pages/login/login?method=phone'
	})
}

const handlePrimaryEntry = () => {
	if (!authGate.value.canStart) return
	if (!isAgreed.value) {
		requestAgreementFor('primary')
		return
	}
	navigateToLogin()
}

const handleHuaweiLogin = async () => {
	if (!authGate.value.canStart) return
	if (!isAgreed.value) {
		requestAgreementFor('huawei')
		return
	}

	// #ifdef APP-HARMONY
	isHuaweiLogging.value = true
	startAuthFeedback()

	try {
		const credentials = await requestHuaweiOAuthCredentials(uni, () => authGate.value.shouldHandleResult)
		if (!credentials) return

		const loginResult = await loginByOauth(buildHuaweiOAuthLoginPayload(credentials))
		if (!authGate.value.shouldHandleResult) return

		userStore.login(loginResult)
		uni.setStorageSync(WELCOME_PAGE_VIEWED_KEY, true)

		if (loginResult.need_bind_phone) {
			showBindPhoneModal.value = true
			return
		}

		navigateToHome()
		uni.showToast({
			title: '登录成功',
			icon: 'success'
		})
	} catch (error) {
		if (!authGate.value.shouldHandleResult) return
		uni.showToast({
			title: resolveAuthErrorMessage(error, '华为登录失败，请稍后重试'),
			icon: 'none'
		})
	} finally {
		isHuaweiLogging.value = false
		clearAuthFeedback()
	}
	// #endif
}

const handleBindPhoneSuccess = (payload) => {
	showBindPhoneModal.value = false

	if (payload?.action === 'relogin') {
		userStore.logout()
		uni.showToast({
			title: payload.message || '账号已合并，请使用手机号登录',
			icon: 'none'
		})
		navigateToLogin()
		return
	}

	navigateToHome()
	uni.showToast({
		title: payload?.message || '绑定成功',
		icon: 'none'
	})
}

const handleBindPhoneClose = () => {
	showBindPhoneModal.value = false
	const postLoginState = resolveWechatPostLoginState({
		needBindPhone: userStore.needBindPhone,
		bindingSkipped: true
	})
	userStore.setNeedBindPhone(postLoginState.needBindPhone)
	navigateToHome()
	uni.showToast({
		title: '可稍后绑定手机号',
		icon: 'none'
	})
}

const handleAgreementAccepted = () => {
	hasAcceptedLaunchConsent.value = true
	const action = pendingAgreementAction.value
	closeAgreementSheet()

	if (action === 'huawei') {
		isAgreed.value = true
		handleHuaweiLogin()
		return
	}
	if (action === 'browse') {
		handleBrowse()
		return
	}
	// 打开时自动弹出的那次只记录首次启动同意，不预勾选欢迎页底部的登录协议复选框。
	if (action === 'primary') {
		isAgreed.value = true
		handlePrimaryEntry()
	}
}

const openUserAgreement = () => {
	if (authGate.value.isAuthenticating) return
	uni.navigateTo({
		url: '/subPages/agreement/userAgreement'
	})
}

const openPrivacyPolicy = () => {
	if (authGate.value.isAuthenticating) return
	uni.navigateTo({
		url: '/subPages/agreement/privacyPolicy'
	})
}
</script>

<style lang="scss" scoped>
@import './index.scss';
</style>
