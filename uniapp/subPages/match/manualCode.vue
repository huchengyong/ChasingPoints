<template>
	<view class="manual-code-page" :class="{ 'dark-mode': isDarkMode }">
		<view class="manual-card">
			<text class="manual-title">输入对手匹配码</text>
			<text class="manual-desc">无法扫码时，输入对方「出示我的二维码」中的 12 位匹配码或二维码内容即可匹配开局。</text>

			<view class="input-box" :class="{ 'has-error': Boolean(errorMessage) }">
				<input
					v-model="rawCode"
					class="code-input"
					type="text"
					placeholder="请输入12位匹配码或二维码内容"
					placeholder-class="code-input-placeholder"
					confirm-type="done"
					:maxlength="512"
					:disabled="submitting"
					aria-label="输入匹配码或二维码内容"
					@input="handleInput"
					@confirm="handleSubmit"
				/>
				<button v-if="rawCode" class="clear-btn" :disabled="submitting" @tap="clearInput">清空</button>
			</view>

			<view class="helper-row">
				<text class="helper-tip">支持 12 位匹配码、入口链接或裁判码</text>
				<button class="paste-btn" :disabled="submitting" @tap="handlePaste">从剪贴板粘贴</button>
			</view>

			<text v-if="errorMessage" class="inline-error">{{ errorMessage }}</text>

			<button class="primary-btn" :disabled="!trimmedCode || submitting" @tap="handleSubmit">
				{{ submitting ? '匹配中...' : '确认匹配' }}
			</button>
			<button class="ghost-btn" :disabled="submitting" @tap="handleUseCamera">改用相机扫码</button>
		</view>
	</view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { useUserStore } from '@/store/user.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { startQuickScan, submitQuickScanCode, takeManualMatchRematch } from '@/utils/quick-scan-entry.js'

const { isDarkMode } = usePageTheme()
const userStore = useUserStore()

const rawCode = ref('')
const submitting = ref(false)
const errorMessage = ref('')

let rematch = null

const trimmedCode = computed(() => String(rawCode.value || '').trim())

onLoad(() => {
	const identity = userStore.isLoggedIn
		? { userId: userStore.userId, authGeneration: userStore.authGeneration }
		: null
	rematch = takeManualMatchRematch(identity)
})

const handleInput = () => {
	if (errorMessage.value) errorMessage.value = ''
}

const clearInput = () => {
	rawCode.value = ''
	errorMessage.value = ''
}

const handlePaste = () => {
	if (submitting.value) return
	uni.getClipboardData({
		success: ({ data = '' } = {}) => {
			const text = String(data || '').trim()
			if (!text) {
				uni.showToast({ title: '剪贴板为空', icon: 'none' })
				return
			}
			rawCode.value = text
			errorMessage.value = ''
		},
		fail: () => {
			uni.showToast({ title: '读取剪贴板失败', icon: 'none' })
		}
	})
}

const handleSubmit = async () => {
	if (!trimmedCode.value || submitting.value) return
	submitting.value = true
	errorMessage.value = ''
	try {
		const result = await submitQuickScanCode(trimmedCode.value, {
			rematch,
			replace: true,
			silentError: true
		})
		if (result?.type === 'error' || result?.type === 'mismatch') {
			errorMessage.value = result.message || '无效的二维码'
		}
	} finally {
		submitting.value = false
	}
}

const handleUseCamera = () => {
	if (submitting.value) return
	startQuickScan({ rematch, replace: true })
}
</script>

<style lang="scss" scoped>
@import './manualCode.scss';
</style>
