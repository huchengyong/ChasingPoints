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
				<button class="btn-primary" @click="handlePrimaryEntry">
					{{ welcomeActions.primaryText }}
				</button>

				<button
					v-if="welcomeActions.showHuaweiLogin"
					class="btn-secondary"
					@click="handleHuaweiLogin"
				>
					<image class="button-icon" src="/static/images/huawei.svg" mode="aspectFit"></image>
					<text>{{ welcomeActions.secondaryText }}</text>
				</button>

				<button class="btn-tertiary" @click="handleBrowse">
					{{ welcomeActions.tertiaryText }}
				</button>
			</view>

			<view class="agreement">
				<view class="agreement-row" @click="toggleAgreement">
					<view class="checkbox" :class="{ checked: isAgreed }">
						<uni-icons v-if="isAgreed" type="checkmarkempty" size="14" color="#231c0b"></uni-icons>
					</view>
					<text class="agreement-text">我已阅读并同意</text>
				</view>
				<view class="agreement-links">
					<text class="link" @click.stop="openUserAgreement">《用户协议》</text>
					<text class="separator">和</text>
					<text class="link" @click.stop="openPrivacyPolicy">《隐私政策》</text>
				</view>
			</view>
		</view>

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
import { ref } from 'vue'
import { onShow, onUnload } from '@dcloudio/uni-app'
import agreementConsentSheet from '@/components/agreementConsentSheet.vue'
import { usePageTheme } from '@/utils/page-theme.js'
import {
	resolveEntryFunnelAgreementState,
	resolveWelcomeActions,
	resolveWelcomeHeaderLayout,
	shouldClearEntryFunnelAgreementSession
} from '@/utils/entry-funnel.js'

// 示例数据沿用官网 Hero 预览卡片，仅作产品展示，不读取当前用户战绩。
const previewStats = [
	{ icon: 'medal', title: '今日战绩', value: '12 胜 5 负', detail: '最近 7 天稳定输出' },
	{ icon: 'fire', title: '精彩战报', value: '3 份', detail: '刚结束的强强对局' },
	{ icon: 'staff', title: '常约对手', value: '8 位', detail: '常一起较量的球友' }
]

const WELCOME_PAGE_VIEWED_KEY = 'welcome_page_viewed'
const ENTRY_FUNNEL_AGREEMENT_KEY = 'entry_funnel_agreement_accepted'
const ENTRY_FUNNEL_SESSION_KEY = 'entry_funnel_session_active'

let isHarmonyPlatform = false
// #ifdef APP-HARMONY
isHarmonyPlatform = true
// #endif

const headerLayout = resolveWelcomeHeaderLayout({
	statusBarHeight: uni.getSystemInfoSync().statusBarHeight
})

const { isDarkMode } = usePageTheme()
const shouldShow = ref(false)
const isAgreed = ref(false)
const showAgreementSheet = ref(false)
const pendingAgreementAction = ref('')
const welcomeActions = resolveWelcomeActions({ isHarmony: isHarmonyPlatform })
let hasPromptedOnOpen = false

onShow(() => {
	const sessionActive = Boolean(uni.getStorageSync(ENTRY_FUNNEL_SESSION_KEY))
	isAgreed.value = resolveEntryFunnelAgreementState({
		storedAgreement: uni.getStorageSync(ENTRY_FUNNEL_AGREEMENT_KEY),
		sessionActive
	})
	uni.setStorageSync(ENTRY_FUNNEL_SESSION_KEY, true)

	if (!sessionActive) {
		uni.removeStorageSync(ENTRY_FUNNEL_AGREEMENT_KEY)
	}

	const hasViewed = uni.getStorageSync(WELCOME_PAGE_VIEWED_KEY)
	if (hasViewed) {
		navigateToHome()
		return
	}

	shouldShow.value = true

	// 首次打开即弹协议确认（国内应用商店要求首次运行时弹窗提示）；同一次打开只自动弹一次。
	if (!isAgreed.value && !hasPromptedOnOpen) {
		hasPromptedOnOpen = true
		showAgreementSheet.value = true
	}
})

onUnload(() => {
	const visibleRoutes = getCurrentPages().map((page) => page.route)
	if (shouldClearEntryFunnelAgreementSession({
		currentRoute: 'pages/welcome/index',
		visibleRoutes
	})) {
		uni.removeStorageSync(ENTRY_FUNNEL_AGREEMENT_KEY)
		uni.removeStorageSync(ENTRY_FUNNEL_SESSION_KEY)
	}
})

const persistAgreementState = (value) => {
	uni.setStorageSync(ENTRY_FUNNEL_AGREEMENT_KEY, Boolean(value))
}

const toggleAgreement = () => {
	isAgreed.value = !isAgreed.value
	persistAgreementState(isAgreed.value)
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
	if (!isAgreed.value) {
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
	if (!isAgreed.value) {
		requestAgreementFor('primary')
		return
	}
	navigateToLogin()
}

const handleHuaweiLogin = () => {
	if (!isAgreed.value) {
		requestAgreementFor('huawei')
		return
	}
	navigateToLogin()
}

const handleAgreementAccepted = () => {
	isAgreed.value = true
	persistAgreementState(true)
	const action = pendingAgreementAction.value
	closeAgreementSheet()

	if (action === 'huawei') {
		handleHuaweiLogin()
		return
	}
	if (action === 'browse') {
		handleBrowse()
		return
	}
	// 打开时自动弹出的那次没有后续动作，只记录同意，停在欢迎页。
	if (action === 'primary') {
		handlePrimaryEntry()
	}
}

const openUserAgreement = () => {
	uni.navigateTo({
		url: '/subPages/agreement/userAgreement'
	})
}

const openPrivacyPolicy = () => {
	uni.navigateTo({
		url: '/subPages/agreement/privacyPolicy'
	})
}
</script>

<style lang="scss" scoped>
@import './index.scss';
</style>
