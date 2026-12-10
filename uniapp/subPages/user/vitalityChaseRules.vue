<template>
	<view class="rules-page" :class="{ 'dark-mode': isDarkMode }">
		<scroll-view class="rules-scroll" scroll-y>
			<view class="intro-card">
				<text class="intro-title">三套独立指标，各有分工</text>
				<text class="intro-desc">排位分衡量竞技实力、活力值控制每日排位资格、追分值对应可兑换会员天数的商业激励，互不替代。</text>
			</view>

			<view v-for="section in sections" :key="section.key" class="rule-card">
				<text class="rule-title">{{ section.title }}</text>
				<text class="rule-summary">{{ section.summary }}</text>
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
	--r-border: #ECE4CC;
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

.intro-card {
	padding: 26rpx 24rpx;
	border-radius: 24rpx;
	background: linear-gradient(145deg, #2B2210 0%, #191308 100%);
	border: 1rpx solid rgba(224, 174, 18, 0.35);
	margin-bottom: 20rpx;
}

.intro-title {
	display: block;
	font-size: 32rpx;
	font-weight: 800;
	color: #F0C542;
}

.intro-desc {
	display: block;
	margin-top: 10rpx;
	font-size: 24rpx;
	line-height: 1.55;
	color: #FFF7E1;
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

.rule-summary {
	display: block;
	margin-top: 6rpx;
	font-size: 24rpx;
	font-weight: 600;
	color: var(--r-text);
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
