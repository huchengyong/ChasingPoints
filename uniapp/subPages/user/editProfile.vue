<template>
	<view class="edit-profile-page" :class="{ 'dark-mode': isDarkMode }">
		<view class="profile-header">
			<!-- #ifdef MP-WEIXIN -->
			<button
				class="avatar-picker avatar-picker-wechat"
				open-type="chooseAvatar"
				:disabled="isUploadingAvatar"
				aria-label="更换头像"
				@chooseavatar="handleChooseAvatar"
			>
				<image class="profile-avatar" :src="userAvatar" mode="aspectFill"></image>
				<view class="camera-badge">
					<uni-icons type="camera-filled" size="18" color="#ffffff"></uni-icons>
				</view>
			</button>
			<!-- #endif -->

			<!-- #ifndef MP-WEIXIN -->
			<view class="avatar-picker" aria-label="更换头像" @click="chooseAvatarSource">
				<image class="profile-avatar" :src="userAvatar" mode="aspectFill"></image>
				<view class="camera-badge">
					<uni-icons type="camera-filled" size="18" color="#ffffff"></uni-icons>
				</view>
			</view>
			<!-- #endif -->

			<text v-if="isUploadingAvatar" class="avatar-hint">上传中...</text>
		</view>

		<view class="profile-card">
			<view class="profile-row" @click="openEditNicknameModal">
				<text class="row-label">昵称</text>
				<view class="row-value-wrap">
					<text class="row-value">{{ userNickname }}</text>
					<uni-icons type="right" size="20" :color="isDarkMode ? '#8d836c' : '#b8ae9a'"></uni-icons>
				</view>
			</view>
			<view class="profile-row" :class="{ actionable: canBindPhone }" @click="handlePhoneRow">
				<text class="row-label">手机号</text>
				<view class="row-value-wrap">
					<text class="row-value" :class="{ placeholder: !userPhone }">{{ displayPhoneText }}</text>
					<uni-icons v-if="canBindPhone" type="right" size="20" :color="isDarkMode ? '#8d836c' : '#b8ae9a'"></uni-icons>
				</view>
			</view>
		</view>

		<view v-if="showEditNicknameModal" class="modal-overlay" @click="closeEditNicknameModal">
			<view class="modal-card" @click.stop>
				<text class="modal-title">编辑昵称</text>
				<input
					class="modal-input"
					:type="nicknameInputType"
					v-model="newNickname"
					placeholder-style="color: #9A8C67"
					placeholder="请输入昵称"
					maxlength="12"
					@blur="syncNicknameInput"
					@nicknamereview="handleNicknameReview"
				/>
				<view class="modal-actions">
					<button class="modal-button modal-button-secondary" @click="closeEditNicknameModal">取消</button>
					<button class="modal-button modal-button-primary" :disabled="isSaving" @click="handleSaveNickname">
						{{ isSaving ? '保存中...' : '保存' }}
					</button>
				</view>
			</view>
		</view>

		<bindPhone
			:show="showBindPhoneModal"
			:closable="true"
			:is-dark-mode="isDarkMode"
			@close="handleBindPhoneClose"
			@success="handleBindPhoneSuccess"
		/>
	</view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { usePageTheme } from '@/utils/page-theme.js'
import { useUserStore } from '@/store/user.js'
import { getQiniuUploadToken, updateUserProfile } from '@/api/user.js'
import bindPhone from '@/components/bindPhone.vue'
import { withWechatLoginCode } from '@/utils/content-check.js'
import {
	prepareAvatarForUpload,
	buildQiniuAvatarObjectKey,
	formatSettingsPhone,
	getFileExtensionFromPath,
	normalizeQiniuUploadResult,
	normalizeQiniuUploadTokenResponse,
	uploadAvatarToQiniu
} from '@/utils/settings-profile.js'
import { resolveAvatarUrl } from '@/utils/user-profile.js'

const { isDarkMode } = usePageTheme()
const userStore = useUserStore()
const userNickname = computed(() => userStore.userInfo?.nickname || '用户')
const userPhone = computed(() => userStore.userInfo?.phone || '')
const userAvatar = computed(() => resolveAvatarUrl(userStore.userInfo?.avatar, userStore.userInfo?.id))
const displayPhoneText = computed(() => formatSettingsPhone(userPhone.value) || '未绑定')
const canBindPhone = computed(() => Boolean(userStore.needBindPhone || !userPhone.value))
const showEditNicknameModal = ref(false)
const showBindPhoneModal = ref(false)
const newNickname = ref('')
const isSaving = ref(false)
const isUploadingAvatar = ref(false)
// 微信小程序的 nickname 键盘才会在键盘上方展示微信昵称
let nicknameInputType = 'text'
// #ifdef MP-WEIXIN
nicknameInputType = 'nickname'
// #endif

const chooseAvatarSource = () => {
	if (isUploadingAvatar.value) return
	uni.showActionSheet({
		itemList: ['拍照', '从手机相册选择'],
		success: ({ tapIndex }) => {
			if (tapIndex === 0) pickAvatarImage(['camera'])
			if (tapIndex === 1) pickAvatarImage(['album'])
		}
	})
}

const pickAvatarImage = (sourceType) => {
	uni.chooseImage({
		count: 1,
		sizeType: ['compressed'],
		sourceType,
		success: async ({ tempFilePaths }) => {
			if (tempFilePaths?.[0]) await uploadAvatar(tempFilePaths[0])
		}
	})
}

const handleChooseAvatar = (event) => {
	const avatarUrl = event?.detail?.avatarUrl
	if (avatarUrl) uploadAvatar(avatarUrl)
}

const uploadAvatar = async (filePath) => {
	if (isUploadingAvatar.value) return
	isUploadingAvatar.value = true
	try {
		const preparedFilePath = await prepareAvatarForUpload(filePath)
		const fileExt = getFileExtensionFromPath(preparedFilePath)
		const uploadTokenRes = await getQiniuUploadToken(fileExt)
		const uploadTokenPayload = normalizeQiniuUploadTokenResponse(uploadTokenRes)
		const uploadKey = uploadTokenPayload.key || buildQiniuAvatarObjectKey({
			userId: userStore.userInfo?.id,
			filePath: preparedFilePath
		})
		const uploadResult = await uploadAvatarToQiniu({
			filePath: preparedFilePath,
			uploadUrl: uploadTokenPayload.uploadUrl,
			uploadToken: uploadTokenPayload.uploadToken,
			key: uploadKey
		})
		const avatarUrl = normalizeQiniuUploadResult({
			domain: uploadTokenPayload.domain,
			key: uploadResult.key || uploadKey
		})
		if (!avatarUrl) throw new Error('头像地址生成失败')

		const res = await updateUserProfile(await withWechatLoginCode({
			nickname: userStore.userInfo?.nickname || '',
			avatar: avatarUrl
		}, uni))
		if (res?.success && res.user_info) {
			userStore.updateUserInfo(res.user_info)
		} else {
			userStore.updateUserInfo({ avatar: avatarUrl })
		}
		uni.showToast({ title: '头像更新成功', icon: 'success' })
	} catch (error) {
		uni.showToast({ title: error.message || '头像上传失败', icon: 'none' })
	} finally {
		isUploadingAvatar.value = false
	}
}

const openEditNicknameModal = () => {
	newNickname.value = userStore.userInfo?.nickname || ''
	showEditNicknameModal.value = true
}

// 选用微信昵称时不一定触发 input 事件，失焦时以输入框的值为准
const syncNicknameInput = (event) => {
	const value = event?.detail?.value
	if (typeof value === 'string') newNickname.value = value
}

// 微信昵称安全检测未通过时会清空输入框，这里同步清空，避免提交未通过的昵称
const handleNicknameReview = (event) => {
	if (event?.detail?.pass !== false) return
	newNickname.value = ''
	uni.showToast({ title: '昵称未通过安全检测，请重新输入', icon: 'none' })
}

const closeEditNicknameModal = () => {
	if (isSaving.value) return
	showEditNicknameModal.value = false
	newNickname.value = ''
}

const handleSaveNickname = async () => {
	const nickname = newNickname.value.trim()
	if (!nickname) {
		uni.showToast({ title: '请输入昵称', icon: 'none' })
		return
	}
	if (nickname.length < 2 || nickname.length > 12) {
		uni.showToast({ title: '昵称长度需要在2-12个字符之间', icon: 'none' })
		return
	}
	if (nickname === (userStore.userInfo?.nickname || '')) {
		closeEditNicknameModal()
		return
	}

	isSaving.value = true
	try {
		const res = await updateUserProfile(await withWechatLoginCode({
			nickname,
			avatar: userStore.userInfo?.avatar || ''
		}, uni))
		if (res?.user_info) {
			userStore.updateUserInfo(res.user_info)
		} else {
			userStore.updateNickname(nickname)
		}
		uni.showToast({ title: '更新成功', icon: 'success' })
		showEditNicknameModal.value = false
		newNickname.value = ''
	} catch (error) {
		uni.showToast({ title: error.message || '更新失败', icon: 'none' })
	} finally {
		isSaving.value = false
	}
}

const handlePhoneRow = () => {
	if (canBindPhone.value) showBindPhoneModal.value = true
}

const handleBindPhoneClose = () => {
	showBindPhoneModal.value = false
}

const handleBindPhoneSuccess = (payload) => {
	showBindPhoneModal.value = false
	if (payload?.action === 'relogin') {
		userStore.logout()
		uni.showToast({ title: payload.message || '账号已合并，请重新登录', icon: 'none' })
		uni.reLaunch({ url: '/pages/login/login' })
		return
	}
	if (!payload?.sessionReplaced) {
		userStore.bindPhoneSuccess(payload?.maskedPhone || payload?.phone || '')
	}
	uni.showToast({ title: payload?.message || '绑定成功', icon: 'success' })
}
</script>

<style lang="scss" scoped>
@import './editProfile.scss';
</style>
