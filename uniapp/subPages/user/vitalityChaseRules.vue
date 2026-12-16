<template>
	<view class="rules-page" :class="{ 'dark-mode': isDarkMode }">
		<scroll-view class="rules-scroll" scroll-y>
			<view v-for="section in sections" :key="section.key" class="rule-card">
				<text class="rule-title">{{ section.title }}</text>
				<view class="rule-items">
					<view v-for="(item, idx) in section.items" :key="idx" class="rule-item">
						<text class="rule-dot">•</text>
						<text class="rule-text">{{ item }}</text>
					</view>
				</view>
			</view>
		</scroll-view>
	</view>
</template>

<script setup>
import { usePageTheme } from '@/utils/page-theme.js'
import { VITALITY_CHASE_RULE_SECTIONS } from '@/utils/vitality-chase.js'

const { isDarkMode } = usePageTheme()
const sections = VITALITY_CHASE_RULE_SECTIONS
</script>

<style lang="scss" scoped>
.rules-page {
	--r-bg: #F7F4EC;
	--r-surface: #FFFFFF;
	--r-border: #E9E2CF;
	--r-text: #231C0B;
	--r-sub: #6E6242;
	--r-accent: #C69200;
	min-height: 100vh;
	background: var(--r-bg);

	&.dark-mode {
		--r-bg: #141109;
		--r-surface: #1E180D;
		--r-border: #3A2E16;
		--r-text: #FFF7E1;
		--r-sub: #D7C89B;
		--r-accent: #F0C542;
	}
}

.rules-scroll {
	height: 100vh;
	padding: 24rpx 24rpx calc(48rpx + env(safe-area-inset-bottom));
	box-sizing: border-box;
}

.rule-card {
	padding: 24rpx;
	border-radius: 22rpx;
	background: var(--r-surface);
	border: 1rpx solid var(--r-border);
	margin-bottom: 18rpx;
}

.rule-title {
	display: block;
	font-size: 28rpx;
	font-weight: 700;
	color: var(--r-accent);
}

.rule-items {
	margin-top: 14rpx;
	display: flex;
	flex-direction: column;
	gap: 8rpx;
}

.rule-item {
	display: flex;
	align-items: flex-start;
	gap: 10rpx;
}

.rule-dot {
	color: var(--r-accent);
	font-weight: 800;
}

.rule-text {
	flex: 1;
	font-size: 24rpx;
	line-height: 1.5;
	color: var(--r-sub);
}
</style>
