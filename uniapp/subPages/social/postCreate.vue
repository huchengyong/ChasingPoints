<template>
	<view class="post-create-page" :class="{ 'dark-mode': isDarkMode }">
		<!-- 文本输入 -->
		<view class="input-section">
			<textarea
				class="content-input"
				v-model="content"
				placeholder-style="color: #9A8C67"
				placeholder="分享你的台球时刻..."
				:maxlength="2000"
				auto-height
			/>
			<text class="char-count">{{ content.length }}/2000</text>
		</view>

		<!-- 图片上传 -->
		<view class="image-section">
			<view class="image-grid">
				<view
					v-for="(img, idx) in imageList"
					:key="idx"
					class="image-item"
				>
					<image :src="img" mode="aspectFill" class="preview-img" />
					<view class="remove-btn" @tap="removeImage(idx)">
						<uni-icons type="clear" size="20" color="#fff"></uni-icons>
					</view>
				</view>
				<view v-if="imageList.length < 9" class="image-add" @tap="chooseImage">
					<uni-icons type="plusempty" size="36" color="#9A8C67"></uni-icons>
					<text class="add-text">{{ imageList.length }}/9</text>
				</view>
			</view>
		</view>

		<!-- 动态类型 -->
		<view class="type-section">
			<text class="section-label">类型</text>
			<view class="type-tags">
				<view
					class="type-tag"
					:class="{ active: postType === 3 }"
					@tap="postType = 3"
				>
					<text>日常</text>
				</view>
				<view
					class="type-tag"
					:class="{ active: postType === 1 }"
					@tap="postType = 1"
				>
					<text>🏆 战绩</text>
				</view>
				<view
					class="type-tag"
					:class="{ active: postType === 2 }"
					@tap="postType = 2"
				>
					<text>📍 打卡</text>
				</view>
			</view>
		</view>

		<!-- 发布按钮 -->
		<view class="publish-section">
			<button
				class="publish-btn"
				:disabled="!canPublish || publishing"
				@tap="handlePublish"
			>
				<text>{{ publishing ? '发布中...' : '发布动态' }}</text>
			</button>
		</view>
	</view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { createPost } from '@/api/social.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { buildPostReviewSuccessCopy } from '@/utils/social-review.js'
import { canShowSocialPublishing } from '@/utils/compliance-mode.js'
import { SOCIAL_COMPLIANCE_TITLE } from '@/utils/social-entry.js'

const content = ref('')
const imageList = ref([])
const postType = ref(3)
const publishing = ref(false)
const { isDarkMode } = usePageTheme()
// 合规模式下入口已隐藏，直达链接进入时提示并退出。
const socialEnabled = canShowSocialPublishing()
let socialBlocked = false

const leaveSocialPage = () => {
	if (getCurrentPages().length > 1) {
		uni.navigateBack({ delta: 1 })
		return
	}
	uni.switchTab({ url: '/pages/index/index' })
}

const blockByCompliance = () => {
	if (socialBlocked) return
	socialBlocked = true
	uni.showToast({ title: SOCIAL_COMPLIANCE_TITLE, icon: 'none' })
	leaveSocialPage()
}


const canPublish = computed(() => {
	return content.value.trim().length > 0
})

onLoad((options) => {
	if (!socialEnabled) {
		blockByCompliance()
		return
	}
	if (options.content) {
		content.value = decodeURIComponent(options.content)
	}
	if (options.post_type) {
		postType.value = Number(options.post_type) || 3
	}
})

onShow(() => {
	if (!socialEnabled) blockByCompliance()
})

const chooseImage = () => {
	const remaining = 9 - imageList.value.length
	uni.chooseImage({
		count: remaining,
		sizeType: ['compressed'],
		sourceType: ['album', 'camera'],
		success: (res) => {
			imageList.value = [...imageList.value, ...res.tempFilePaths].slice(0, 9)
		}
	})
}

const removeImage = (idx) => {
	imageList.value.splice(idx, 1)
}

const handlePublish = async () => {
	if (!canPublish.value || publishing.value) return

	publishing.value = true
	try {
		const data = {
			content: content.value.trim(),
			post_type: postType.value,
			images: imageList.value
		}

		const res = await createPost(data)
		if (res.success) {
			const successCopy = buildPostReviewSuccessCopy()
			uni.showToast({ title: successCopy.toast, icon: 'success' })
			setTimeout(() => {
				uni.redirectTo({ url: `/subPages/social/myPosts?hint=${encodeURIComponent(successCopy.hint)}` })
			}, 700)
		} else {
			uni.showToast({ title: res.message || '发布失败', icon: 'none' })
		}
	} catch (e) {
		console.error('发布动态失败:', e)
		uni.showToast({ title: e?.message || '发布失败', icon: 'none' })
	} finally {
		publishing.value = false
	}
}
</script>

<style lang="scss" scoped>
.post-create-page {
	min-height: 100vh;
	background: #F7F4EC;
	padding: 20rpx 24rpx;

	&.dark-mode {
		background: #141109;

		.input-section,
		.image-section,
		.type-section {
			background: #1e180d;
		}

		.content-input {
			color: #fff7e1;
		}

		.char-count,
		.section-label,
		.add-text,
		.type-tag {
			color: #d7c89b;
		}

		.image-add,
		.type-tag {
			background: #2b2316;
			border-color: #3a2e16;
		}
	}
}

.input-section {
	background: #fff;
	border-radius: 20rpx;
	padding: 24rpx;
	margin-bottom: 20rpx;

	.content-input {
		width: 100%;
		min-height: 200rpx;
		font-size: 30rpx;
		color: #231C0B;
		line-height: 1.6;
	}

	.char-count {
		text-align: right;
		font-size: 22rpx;
		color: #9A8C67;
		margin-top: 12rpx;
	}
}

.image-section {
	background: #fff;
	border-radius: 20rpx;
	padding: 24rpx;
	margin-bottom: 20rpx;

	.image-grid {
		display: flex;
		flex-wrap: wrap;
		gap: 12rpx;

		.image-item {
			position: relative;
			width: calc(33.33% - 8rpx);
			aspect-ratio: 1;

			.preview-img {
				width: 100%;
				height: 100%;
				border-radius: 12rpx;
			}

			.remove-btn {
				position: absolute;
				top: -10rpx;
				right: -10rpx;
				width: 40rpx;
				height: 40rpx;
				background: rgba(0, 0, 0, 0.5);
				border-radius: 50%;
				display: flex;
				align-items: center;
				justify-content: center;
			}
		}

		.image-add {
			width: calc(33.33% - 8rpx);
			aspect-ratio: 1;
			background: #FAF8F2;
			border: 2rpx dashed #E9E2CF;
			border-radius: 12rpx;
			display: flex;
			flex-direction: column;
			align-items: center;
			justify-content: center;
			gap: 8rpx;

			.add-text {
				font-size: 22rpx;
				color: #9A8C67;
			}
		}
	}
}

.type-section {
	background: #fff;
	border-radius: 20rpx;
	padding: 24rpx;
	margin-bottom: 40rpx;

	.section-label {
		font-size: 26rpx;
		color: #6E6242;
		margin-bottom: 16rpx;
	}

	.type-tags {
		display: flex;
		gap: 16rpx;

		.type-tag {
			padding: 12rpx 28rpx;
			border-radius: 32rpx;
			background: #FAF8F2;
			font-size: 26rpx;
			color: #6E6242;

			&.active {
				background: #E0AE12;
				color: var(--ui-brand-on-primary);
			}
		}
	}
}

.publish-section {
	.publish-btn {
		margin: 0;
		width: 100%;
		background: #E0AE12;
		color: var(--ui-brand-on-primary);
		border-radius: 18rpx;
		height: 88rpx;
		line-height: 88rpx;
		font-size: 32rpx;
		font-weight: 500;
		border: none;

		&[disabled] {
			background: var(--ui-border-default);
			color: var(--ui-text-secondary);
		}

		&::after {
			display: none;
		}
	}
}
</style>
