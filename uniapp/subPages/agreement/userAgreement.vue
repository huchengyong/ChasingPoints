<template>
	<view class="agreement-container" :class="{ 'dark-mode': isDarkMode }">
		<!-- 内容区域 -->
		<scroll-view class="content" scroll-y>
			<view class="article">
				<text class="article-title">{{ userAgreement.title }}</text>
				<text class="update-time">更新日期：{{ userAgreement.updatedAt }}</text>

				<view v-for="section in userAgreement.sections" :key="section.title" class="section">
					<text class="section-title">{{ section.title }}</text>
					<text v-for="paragraph in section.paragraphs" :key="paragraph" class="section-content">{{ paragraph }}</text>
				</view>
			</view>
		</scroll-view>
	</view>
</template>

<script setup>
import { usePageTheme } from '@/utils/page-theme.js'
import { userAgreement } from './legal-content.js'

// ========== 状态管理 ==========
const { isDarkMode } = usePageTheme()

</script>

<style lang="scss">
/* 浅色模式（默认） */
.agreement-container {
	min-height: 100vh;
	background-color: #F7F4EC;
	display: flex;
	flex-direction: column;

	/* 深色模式 */
	&.dark-mode {
		background-color: #141109;

		.nav-bar {
			background-color: #1E180D;
		}

		.nav-back-icon {
			color: #FFF7E1;
		}

		.nav-title {
			color: #FFF7E1;
		}

		.article-title {
			color: #FFF7E1;
		}

		.update-time {
			color: #9F926E;
		}

		.section-title {
			color: #FFF7E1;
		}

		.section-content {
			color: rgba(255, 247, 225, 0.8);
		}
	}
}

/* 导航栏 */
.nav-bar {
	display: flex;
	align-items: center;
	justify-content: space-between;
	height: 88rpx;
	padding: 0 32rpx;
	padding-top: var(--status-bar-height);
	background-color: #ffffff;
}

.nav-back {
	width: 60rpx;
	height: 60rpx;
	display: flex;
	align-items: center;
	justify-content: center;
}

.nav-back-icon {
	color: #333333;
	font-size: 40rpx;
}

.nav-title {
	color: #333333;
	font-size: 36rpx;
	font-weight: bold;
}

.nav-placeholder {
	width: 60rpx;
}

/* 内容区域 */
.content {
	flex: 1;
	width: 100%;
	padding: 32rpx;
	box-sizing: border-box;
}

.article {
	padding-bottom: 64rpx;
}

.article-title {
	display: block;
	color: #231C0B;
	font-size: 44rpx;
	font-weight: bold;
	text-align: center;
	margin-bottom: 16rpx;
}

.update-time {
	display: block;
	color: #9A8C67;
	font-size: 26rpx;
	text-align: center;
	margin-bottom: 48rpx;
}

.section {
	margin-bottom: 40rpx;
}

.section-title {
	display: block;
	color: #231C0B;
	font-size: 32rpx;
	font-weight: bold;
	margin-bottom: 16rpx;
}

.section-content {
	display: block;
	color: rgba(35, 28, 11, 0.75);
	font-size: 28rpx;
	line-height: 1.8;

	& + & {
		margin-top: 16rpx;
	}
}
</style>
