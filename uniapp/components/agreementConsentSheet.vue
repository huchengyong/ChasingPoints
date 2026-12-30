<template>
	<view v-if="show" class="agreement-sheet-overlay" @click="handleClose">
		<view class="agreement-sheet" :class="{ 'dark-mode': isDarkMode }" @click.stop>
			<view class="sheet-handle"></view>
			<text class="sheet-title">请阅读并同意以下条款</text>
			<text class="sheet-subtitle">
				继续使用前，请先阅读并同意《用户协议》和《隐私政策》。
			</text>
			<view v-if="showSummary" class="sheet-summary">
				<view v-for="group in consentSummary" :key="group.title" class="summary-group">
					<text class="summary-title">{{ group.title }}</text>
					<text v-for="line in group.lines" :key="line" class="summary-line">{{ line }}</text>
				</view>
			</view>
			<view class="sheet-links">
				<text class="sheet-link" @click="$emit('open-user')">用户协议</text>
				<text class="sheet-separator">和</text>
				<text class="sheet-link" @click="$emit('open-privacy')">隐私政策</text>
			</view>
			<button
				class="sheet-confirm-btn"
				:open-type="phoneAuthorize ? 'getPhoneNumber' : ''"
				@click="$emit('agree')"
				@getphonenumber="$emit('phone-number', $event)"
			>
				{{ phoneAuthorize ? '同意并登录' : '同意并继续' }}
			</button>
			<view v-if="showSummary" class="sheet-decline" @click="handleClose">暂不同意</view>
		</view>
	</view>
</template>

<script setup>
defineProps({
	show: {
		type: Boolean,
		default: false
	},
	isDarkMode: {
		type: Boolean,
		default: false
	},
	// 微信小程序一键登录：确认按钮同时拉起手机号授权，授权结果通过 phone-number 事件交给页面。
	phoneAuthorize: {
		type: Boolean,
		default: false
	},
	// 欢迎页首次提示用：显示收集摘要和「暂不同意」。
	showSummary: {
		type: Boolean,
		default: false
	}
})

// 须与应用内隐私政策（subPages/agreement/legal-content.js）第一节一致，改政策时一起改。
const consentSummary = [
	{
		title: '收集的信息',
		lines: [
			'手机号或华为账号标识、昵称、头像：登录和展示账号',
			'比分、对手、好友、约球和装备记录：记分和战绩',
			'你提交的球馆信息、凭证图片和反馈',
			'IP 地址、系统类型、网络状态：连接服务和账号安全'
		]
	},
	{
		title: '权限（用到时才申请，可拒绝）',
		lines: [
			'相机：扫描匹配码和裁判码、拍摄上传图片',
			'位置：查找附近球馆、到店签到核对与添加球馆时定位',
			'相册：只读取你选中的图片，保存海报时写入'
		]
	}
]

const emit = defineEmits(['close', 'agree', 'phone-number', 'open-user', 'open-privacy'])

const handleClose = () => {
	emit('close')
}
</script>

<style lang="scss" scoped>
.agreement-sheet-overlay {
	position: fixed;
	inset: 0;
	z-index: 999;
	display: flex;
	align-items: flex-end;
	justify-content: center;
	background: rgba(9, 7, 4, 0.42);
}

.agreement-sheet {
	width: 100%;
	padding: 24rpx 32rpx calc(32rpx + env(safe-area-inset-bottom));
	border-radius: 32rpx 32rpx 0 0;
	background: rgba(255, 255, 255, 0.96);
	box-shadow: 0 -12rpx 48rpx rgba(35, 28, 11, 0.14);

	&.dark-mode {
		background: rgba(30, 24, 13, 0.98);
		box-shadow: 0 -12rpx 48rpx rgba(0, 0, 0, 0.26);
	}
}

.sheet-handle {
	width: 88rpx;
	height: 8rpx;
	margin: 0 auto 28rpx;
	border-radius: 999rpx;
	background: rgba(154, 140, 103, 0.35);
}

.sheet-title {
	display: block;
	color: #231c0b;
	font-size: 34rpx;
	font-weight: 700;
	text-align: center;
}

.dark-mode .sheet-title {
	color: #fff7e1;
}

.sheet-subtitle {
	display: block;
	margin-top: 16rpx;
	color: #6e6242;
	font-size: 27rpx;
	line-height: 1.6;
	text-align: center;
}

.dark-mode .sheet-subtitle {
	color: #d7c89b;
}

.sheet-summary {
	max-height: 40vh;
	overflow-y: auto;
	margin-top: 24rpx;
	padding: 24rpx;
	border-radius: 18rpx;
	background: rgba(154, 140, 103, 0.1);
}

.summary-group + .summary-group {
	margin-top: 20rpx;
}

.summary-title {
	display: block;
	color: #231c0b;
	font-size: 26rpx;
	font-weight: 700;
}

.summary-line {
	display: block;
	margin-top: 8rpx;
	color: #6e6242;
	font-size: 25rpx;
	line-height: 1.5;
}

.dark-mode .summary-title {
	color: #fff7e1;
}

.dark-mode .summary-line {
	color: #d7c89b;
}

.sheet-decline {
	margin-top: 12rpx;
	padding: 20rpx 0;
	color: #9a8c67;
	font-size: 26rpx;
	text-align: center;
}

.sheet-links {
	display: flex;
	align-items: center;
	justify-content: center;
	flex-wrap: wrap;
	margin-top: 24rpx;
	font-size: 26rpx;
}

.sheet-link {
	color: #8a6510;
	text-decoration: underline;
}

.dark-mode .sheet-link {
	color: #f7e7a8;
}

.sheet-separator {
	margin: 0 10rpx;
	color: #9a8c67;
}

.sheet-confirm-btn {
	width: 100%;
	height: 96rpx;
	line-height: 96rpx;
	margin: 32rpx 0 0;
	border-radius: 18rpx;
	background: linear-gradient(135deg, var(--ui-brand-gradient-start, #D9A617) 0%, var(--ui-brand-gradient-end, #BB8400) 100%);
	color: var(--ui-brand-on-primary);
	font-size: 32rpx;
	font-weight: 700;
	box-shadow: 0 16rpx 32rpx rgba(224, 174, 18, 0.22);

	&::after {
		display: none;
	}
}
</style>
