<template>
	<view class="result-container" :class="{ 'dark-mode': isDarkMode }">
		<view class="header" :style="{ paddingTop: statusBarHeight + 'px' }">
			<view class="header-side">
				<button class="header-icon-btn" aria-label="返回" @click="handleBack">
					<uni-icons type="left" size="22" :color="headerIconColor"></uni-icons>
				</button>
			</view>
			<view class="header-center">
				<text class="header-title">{{ refereeViewConfig.pageTitle }}</text>
			</view>
			<view class="header-side header-side-right">
				<!-- 小程序右上角是系统胶囊，不放关闭按钮；返回按钮去向相同 -->
				<!-- #ifndef MP-WEIXIN -->
				<button v-if="!fromHistory" class="header-icon-btn" aria-label="关闭" @click="handleClose">
					<uni-icons type="closeempty" size="22" :color="headerIconColor"></uni-icons>
				</button>
				<!-- #endif -->
			</view>
		</view>

		<view v-if="loading" class="loading-state">
			<uni-icons type="spinner-cycle" size="28" :color="isDarkMode ? '#F0C542' : '#C69200'"></uni-icons>
			<text class="loading-text">正在生成本场战报...</text>
		</view>

		<view v-else-if="loadError" class="error-state">
			<uni-icons type="info" size="36" :color="isDarkMode ? '#9F926E' : '#9A8C67'"></uni-icons>
			<text class="error-title">加载失败</text>
			<text class="error-desc">{{ loadError }}</text>
			<button class="retry-btn" @tap="loadMatchData">重试</button>
		</view>

		<scroll-view v-else class="content-scroll" scroll-y>
			<view class="main-content">
				<view class="hero-card">
					<view :class="['hero-banner', isReferee || isDraw ? 'is-neutral' : (isWin ? 'is-win' : 'is-lose')]">
						<view class="hero-topbar">
							<view class="hero-tag">
								<uni-icons :type="isReferee ? 'person-filled' : (isDraw ? 'info' : (isWin ? 'medal' : 'flag'))" size="14" color="#ffffff"></uni-icons>
								<text>{{ resultTagText }}</text>
							</view>
							<text class="hero-time">{{ matchTimeRelativeText }}</text>
						</view>

						<view class="hero-copy">
							<text class="hero-title">{{ resultTitle }}</text>
							<text class="hero-subtitle">{{ resultSubtitle }}</text>
						</view>

						<view class="versus-board">
							<view class="player-panel">
								<view :class="['avatar-shell', isReferee ? 'is-neutral' : (isWin ? 'is-winner' : 'is-neutral')]">
									<memberAvatar :avatar="matchData.my_avatar" :user-id="avatarUserIds.left" :vip-level="matchData.my_vip_level" :rank-level="matchData.my_rank_level" :size="92" />
								</view>
								<text class="player-name">{{ matchData.my_name || '我' }}</text>
								<text v-if="!isReferee" class="player-extra">{{ formatWinRate(matchData.my_win_rate) + ' 胜率' }}</text>
							</view>

							<view class="score-panel">
								<view class="score-line">
									<text class="score-text">{{ matchData.my_score }}</text>
									<text class="score-divider">:</text>
									<text class="score-text">{{ matchData.opponent_score }}</text>
								</view>
								<text class="score-caption">{{ scoreSummaryText }}</text>
							</view>

							<view class="player-panel">
								<view :class="['avatar-shell', isReferee || isDraw ? 'is-neutral' : (!isWin ? 'is-winner' : 'is-neutral')]">
									<memberAvatar :avatar="matchData.opponent_avatar" :user-id="avatarUserIds.right" :vip-level="matchData.opponent_vip_level" :rank-level="matchData.opponent_rank_level" :size="92" />
								</view>
								<text class="player-name">{{ matchData.opponent_name || '对手' }}</text>
								<text v-if="!isReferee" class="player-extra">{{ formatWinRate(matchData.opponent_win_rate) + ' 胜率' }}</text>
							</view>
						</view>

						<view class="meta-strip">
							<view v-for="item in heroMetaItems" :key="item.label" class="meta-pill">
								<text class="meta-label">{{ item.label }}</text>
								<text class="meta-value">{{ item.value }}</text>
							</view>
						</view>
						<text v-if="finishMethodText" class="finish-method-note">结束方式：{{ finishMethodText }}</text>
					</view>

					<view class="rank-section" v-if="showRankChange">
						<view class="section-head compact">
							<view>
								<text class="section-title">排位变化</text>
							</view>
						</view>
						<view class="rank-grid">
							<view class="rank-card mine">
								<text class="rank-card-label">我的排位分</text>
								<text :class="['rank-card-value', myRankScoreClass]">{{ formatRankScore(matchData.my_rank_change) }}</text>
								<view v-if="rankDetailRows.length" class="rank-detail-list">
									<view v-for="detail in rankDetailRows" :key="detail.label" class="rank-detail-row">
										<text class="rank-detail-label">{{ detail.label }}</text>
										<text class="rank-detail-value">{{ formatRankScore(detail.value) }}</text>
									</view>
								</view>
								<text v-else-if="myRankNote" class="rank-note">{{ myRankNote }}</text>
							</view>

							<view class="rank-card opponent">
								<text class="rank-card-label">对手排位分</text>
								<text :class="['rank-card-value', opponentRankScoreClass]">{{ formatRankScore(matchData.opponent_rank_change) }}</text>
							</view>
						</view>
					</view>
				</view>

				<view
					v-if="rewardSummary.visible"
					:class="['reward-section', 'info-card', { 'is-pending': rewardSummary.state === 'pending' }]"
				>
					<view v-if="rewardSummary.state === 'pending'" class="reward-pending">
						<view class="reward-pending-icon">
							<uni-icons type="spinner-cycle" size="24" :color="isDarkMode ? '#D6C5A3' : '#7C6846'"></uni-icons>
						</view>
						<view class="reward-pending-copy">
							<text class="reward-pending-title">正在同步本场荣誉</text>
							<text class="reward-pending-message">{{ rewardSummary.message }}</text>
							<text class="reward-pending-hint">
								{{ rewardSummary.shouldRetry ? '即将自动重试，请稍候…' : '稍后再次进入本页即可继续查看' }}
							</text>
						</view>
					</view>

					<view v-else class="reward-ready-content">
						<view class="reward-section-head">
							<view class="reward-heading-copy">
								<view class="reward-kicker">
									<uni-icons type="medal" size="16" :color="rewardIconColor"></uni-icons>
									<text>本场新解锁</text>
								</view>
								<text class="reward-section-title">荣誉已永久记录</text>
								<text class="reward-section-caption">{{ rewardSummary.message }}</text>
							</view>
							<text class="reward-count">+{{ rewardSummary.rewards.length }}</text>
						</view>

						<view class="reward-list">
							<view
								v-for="(reward, index) in rewardSummary.rewards"
								:key="reward.id || reward.key || index"
								class="reward-item"
							>
								<view class="reward-icon-shell">
									<image v-if="reward.icon" class="reward-icon-image" :src="reward.icon" mode="aspectFit"></image>
									<uni-icons v-else type="trophy" size="26" :color="rewardIconColor"></uni-icons>
								</view>
								<view class="reward-item-copy">
									<text class="reward-item-label">新成就</text>
									<text class="reward-item-name">{{ reward.achievementName }}</text>
									<text class="reward-item-description">{{ reward.description }}</text>
									<view v-if="reward.rewardTitleName" class="reward-title-pill">
										<uni-icons type="medal-filled" size="14" :color="rewardIconColor"></uni-icons>
										<text>奖励称号 · {{ reward.rewardTitleName }}</text>
									</view>
								</view>
							</view>
						</view>

						<button class="reward-wall-button" @tap="handleHonorWall">
							<text>查看荣誉墙</text>
							<uni-icons type="right" size="16" :color="rewardIconColor"></uni-icons>
						</button>
					</view>
				</view>

				<!-- 本场用杆：只对已完成对局的选手展示，读取失败只影响这张卡片 -->
				<matchGearCard :match-id="matchId" :enabled="showMatchGear" />

				<!-- 活力值变化与追分值核验卡片 -->
				<matchVitalityChaseCard :match-id="matchId" :match-data="matchData" @submitted="loadMatchData" />

				<view class="referee-card info-card" v-if="refereeCard.hasReferee">
					<view class="referee-card-head">
						<uni-icons type="person-filled" size="18" color="#E0AE12"></uni-icons>
						<text class="referee-card-title">{{ refereeCard.neutralLabel }}</text>
					</view>
					<view class="referee-card-body">
						<image class="referee-card-avatar" :src="resolveAvatarUrl(refereeCard.refereeAvatar, refereeCard.refereeUserId)" mode="aspectFill"/>
						<view class="referee-card-info">
							<text class="referee-card-name">{{ refereeCard.refereeName }}</text>
							<text class="referee-card-duration" v-if="refereeCard.refereeDurationText">执裁时长 {{ refereeCard.refereeDurationText }}</text>
						</view>
					</view>
					<view class="referee-card-footer" v-if="refereeCard.hasReliableAttribution">
						<text class="referee-attribution-label">{{ refereeCard.completionLabel }}</text>
					</view>
				</view>

				<view class="insight-section info-card" v-if="refereeViewConfig.showPersonalInsights">
					<view class="section-head">
						<view>
							<text class="section-title">本场亮点</text>
						</view>
					</view>
					<view v-if="highlightItems.length" class="highlight-grid">
						<view
							v-for="item in highlightItems"
							:key="item.label"
							:class="['highlight-card', item.tone]"
						>
							<view class="highlight-icon">
								<uni-icons :type="item.icon" size="20" :color="item.iconColor"></uni-icons>
							</view>
							<text class="highlight-value">{{ item.value }}</text>
							<text class="highlight-label">{{ item.label }}</text>
							<text v-if="item.desc" class="highlight-desc">{{ item.desc }}</text>
						</view>
					</view>
					<view v-else class="empty-state">
						<uni-icons type="info" size="18" :color="isDarkMode ? '#9F926E' : '#6E6242'"></uni-icons>
						<text class="empty-state-text">暂无特殊战绩，本场战绩已正常计入记录。</text>
					</view>
					<view :class="['ranking-rights-card', rankingRightsSummary.tone]">
						<view class="ranking-rights-head">
							<text class="ranking-rights-badge">{{ rankingRightsSummary.badgeText }}</text>
							<text class="ranking-rights-title">{{ rankingRightsSummary.title }}</text>
						</view>
						<text class="ranking-rights-desc">{{ rankingRightsSummary.description }}</text>
					</view>
				</view>

				<!-- 九球追分：双方得分构成，明细在详情页看 -->
				<matchChasingScoreCard v-if="scoreBreakdown" :view="scoreBreakdown" :show-events="false" />

				<view class="stats-section info-card" v-if="refereeViewConfig.showPersonalInsights">
					<view class="section-head">
						<view>
							<text class="section-title">本场数据</text>
						</view>
					</view>
					<view class="stats-list">
						<view v-for="stat in statsData" :key="stat.label" class="stat-row">
							<view class="stat-main">
								<view class="stat-icon">
									<uni-icons :type="stat.icon" size="18" :color="stat.iconColor"></uni-icons>
								</view>
								<view class="stat-copy">
									<text class="stat-label">{{ stat.label }}</text>
									<text class="stat-desc">{{ stat.desc }}</text>
								</view>
							</view>
							<text class="stat-value">{{ stat.value }}</text>
						</view>
					</view>
				</view>
			</view>
		</scroll-view>

		<view class="footer" v-if="!loading && !loadError && refereeViewConfig.showH2HActions">
			<button
				v-if="!fromHistory"
				class="footer-btn btn-primary"
				@click="handleRematch"
			>
				{{ primaryActionText }}
			</button>
			<button class="footer-btn btn-secondary" @click="handleShare">
				{{ secondaryActionText }}
			</button>
			<button class="footer-btn btn-link" @click="handleH2H">查看交锋记录</button>
			<button v-if="showReplayEntry" class="footer-btn btn-link" @click="handleReplay">单场复盘</button>
		</view>
	</view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad, onShareAppMessage, onUnload } from '@dcloudio/uni-app'
import { getMatchDetail, getMatchRewardSummary } from '@/api/match.js'
import { useUserStore } from '@/store/user.js'
import { formatDateTime, formatRelativeTime, parseDateTime } from '@/utils/format.js'
import memberAvatar from '@/components/memberAvatar.vue'
import matchGearCard from '@/components/matchGearCard.vue'
import matchChasingScoreCard from '@/components/matchChasingScoreCard.vue'
import matchVitalityChaseCard from '@/components/matchVitalityChaseCard.vue'
import { resolveChasingScoreView } from '@/utils/chasing-score.js'
import { shouldShowMatchGear } from '@/utils/gear-match.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { resolveMatchRankingRightsSummary } from '@/utils/member-ranking-rights.js'
import { resolveAvatarUrl } from '@/utils/user-profile.js'
import { buildMatchShareCard } from '@/utils/share-card.js'
import { buildRematchContext } from '@/utils/match-core-flow.js'
import { startQuickScan } from '@/utils/quick-scan-entry.js'
import { buildMatchReplayUrl, canOpenMatchReplay } from '@/utils/match-replay-entry.js'
import { resolveFinishMethodText } from '@/utils/finish-countdown.js'
import { resolveRefereeIdentityCard, resolveRefereeResultViewConfig, resolveCompletionSourceLabel } from '@/utils/match-referee-view.js'
import {
	buildMatchRewardHonorWallUrl,
	formatMatchSummaryStatValue,
	MATCH_REWARD_MAX_ATTEMPTS,
	MATCH_REWARD_RETRY_DELAY_MS,
	resolveMatchRewardSummary,
	resolveMatchScoreSummaryText,
	resolveMatchViewerOutcome
} from '@/utils/match-result-page.js'

const SHARE_LINK = 'https://appgallery.huawei.com/app/detail?id=hm.dianzaozao.ballmall&channelId=SHARE&source=appshare'

const userStore = useUserStore()
const matchId = ref(null)
const fromHistory = ref(false)
const loading = ref(true)
const loadError = ref('')
const isRedirecting = ref(false)
const rewardSummary = ref(resolveMatchRewardSummary({ success: true, status: 'ready', list: [] }))
let rewardRetryTimer = null
let rewardSummaryDisposed = false
// 对局数据回来后才知道查看者角色，奖励请求只发一次。
let rewardSummaryRequested = false
const matchData = ref({
	my_score: 0,
	opponent_score: 0,
	my_name: '我',
	opponent_name: '对手',
	my_avatar: '',
	opponent_avatar: '',
	game_type: 3,
	my_win_rate: 0,
	opponent_win_rate: 0,
	my_max_score: 0,
	opponent_max_score: 0,
	my_rank_change: 0,
	opponent_rank_change: 0,
	my_rank_details: [],
	summary_highlights: [],
	summary_stats: [],
	achievements: {},
	created_at: ''
})

const statusBarHeight = ref(0)
const { isDarkMode } = usePageTheme()
const headerIconColor = computed(() => (isDarkMode.value ? '#FFF7E1' : '#231C0B'))
const rewardIconColor = computed(() => (isDarkMode.value ? '#F0C542' : '#C69200'))

const refereeCard = computed(() => resolveRefereeIdentityCard({
	refereeBound: matchData.value.referee_bound,
	refereeUserId: matchData.value.referee_user_id,
	refereeName: matchData.value.referee_name,
	refereeAvatar: matchData.value.referee_avatar,
	refereeJoinedAt: matchData.value.referee_joined_at,
	refereeDurationSeconds: matchData.value.referee_duration_seconds,
	completedByUserId: matchData.value.completed_by_user_id,
	completionSource: matchData.value.completion_source,
	status: matchData.value.status
}))

const refereeViewConfig = computed(() => resolveRefereeResultViewConfig({
	viewerRole: matchData.value.viewer_role,
	status: 2
}))

const completionLabel = computed(() => resolveCompletionSourceLabel(matchData.value.completion_source))
// 排位赛写明“X发起 · Y确认”或“X发起 · 30秒未处理，自动结束”；练习赛无法区分手动与达标结束，不显示。
const finishMethodText = computed(() => resolveFinishMethodText(matchData.value))

const systemInfo = uni.getSystemInfoSync()
statusBarHeight.value = systemInfo.statusBarHeight || 20

const isReferee = computed(() => matchData.value.viewer_role === 'referee')
// 详情接口只返回双方选手 ID：裁判视角固定选手1/选手2，选手视角按 is_player1 对齐「我/对手」。
const toUserId = (value) => {
	const id = Number(value)
	return Number.isFinite(id) && id > 0 ? id : 0
}
const avatarUserIds = computed(() => {
	const data = matchData.value
	const player1Id = toUserId(data.player1_id)
	const player2Id = toUserId(data.player2_id)
	const fallbackMine = toUserId(data.my_user_id || data.user_id)
	const fallbackOpponent = toUserId(data.opponent_id)
	if (isReferee.value) {
		return { left: player1Id || fallbackMine, right: player2Id || fallbackOpponent }
	}
	return data.is_player1
		? { left: player1Id || fallbackMine, right: player2Id || fallbackOpponent }
		: { left: player2Id || fallbackMine, right: player1Id || fallbackOpponent }
})
// 参与者详情按 is_player1 标记当前查看者是不是选手1；裁判固定选手1 / 选手2 视角。
const scoreBreakdown = computed(() => {
	if (matchData.value.game_type !== 2 || !matchData.value.score_breakdown) return null
	return resolveChasingScoreView(matchData.value.score_breakdown, {
		swap: matchData.value.is_player1 === false,
		neutral: isReferee.value
	})
})
const showMatchGear = computed(() => shouldShowMatchGear({
	status: matchData.value.status,
	viewerRole: matchData.value.viewer_role,
	isPlayer1: matchData.value.is_player1
}))
// 单场复盘只给本场选手；资格由服务端最终判断。
const showReplayEntry = computed(() => canOpenMatchReplay({
	status: matchData.value.status,
	viewerRole: matchData.value.viewer_role
}))
const viewerOutcome = computed(() => resolveMatchViewerOutcome({
	result: matchData.value.result,
	myScore: matchData.value.my_score,
	opponentScore: matchData.value.opponent_score
}))
const isWin = computed(() => !isReferee.value && viewerOutcome.value === 'win')
const isDraw = computed(() => !isReferee.value && viewerOutcome.value === 'draw')
const scoreGap = computed(() => Math.abs((matchData.value.my_score || 0) - (matchData.value.opponent_score || 0)))
// 练习赛不结算排位，不展示排位变化；缺少 match_mode 的旧响应按排位赛处理。
const showRankChange = computed(() => refereeViewConfig.value.showRankChange && (!matchData.value.match_mode || matchData.value.match_mode === 'ranked'))

const gameTypeName = computed(() => {
	switch (matchData.value.game_type) {
		case 1:
			return '斯诺克'
		case 2:
			return '九球追分'
		case 3:
			return '中式八球'
		case 4:
			return '美式九球'
		default:
			return '台球'
	}
})

const resultTitle = computed(() => {
	if (isReferee.value) return '执裁记录'
	if (isDraw.value) return '握手言和'
	return isWin.value ? '拿下这一场' : '这场先记下'
})

const resultTagText = computed(() => {
	if (isReferee.value) return '裁判视角'
	if (isDraw.value) return '平局战报'
	return isWin.value ? '胜利战报' : '复盘战报'
})

const resultSubtitle = computed(() => {
	if (isReferee.value) return '你已完成本场执裁，对局结果已录入系统。'
	if (isDraw.value) return '双方打成平手，下一场再分高下。'
	// 整场认输按认输事件判定胜负，局分可能与胜负方向不一致，需要明确说明。
	if (matchData.value.snooker_frame_end_reason === 'match_concession') {
		return isWin.value ? '对手认输整场，本场判你获胜。' : '你已认输整场，本场记为失利。'
	}
	if (isWin.value) {
		if (scoreGap.value >= 3) {
			return '整场节奏控制稳定，关键分兑现得更彻底。'
		}
		return '比分咬得很紧，但你在收官阶段更稳。'
	}

	if (scoreGap.value <= 1) {
		return '差距很小，下一场把关键球处理得更坚决。'
	}

	return '这场被对手带走节奏，回看数据后更容易找到突破口。'
})

// 接口只给开始时间；已完成且有时长时按「开始时间 + 时长」还原结束时刻。
const matchEndTime = computed(() => {
	const data = matchData.value
	const duration = Number(data.duration_seconds) || 0
	if (data.status !== 2 || duration <= 0) return null
	const start = parseDateTime(data.created_at)
	if (!(start instanceof Date) || Number.isNaN(start.getTime())) return null
	return new Date(start.getTime() + duration * 1000)
})

const matchTimeRelativeText = computed(() => {
	const time = matchEndTime.value || matchData.value.created_at
	if (!time) return '刚刚结束'
	return formatRelativeTime(time)
})

const matchTimeFullText = computed(() => {
	const time = matchEndTime.value || matchData.value.created_at
	if (!time) return '时间待同步'
	return formatDateTime(time)
})

const matchTimeMetaLabel = computed(() => (matchEndTime.value ? '结束时间' : '开始时间'))

const formatDuration = (durationSeconds) => {
	const seconds = Number(durationSeconds) || 0
	if (seconds <= 0) return ''
	const totalMinutes = Math.floor(seconds / 60)
	if (totalMinutes < 1) return `${seconds}秒`
	if (totalMinutes < 60) return `${totalMinutes}分钟`
	const hours = Math.floor(totalMinutes / 60)
	const remainMinutes = totalMinutes % 60
	if (hours < 24) return remainMinutes > 0 ? `${hours}小时${remainMinutes}分钟` : `${hours}小时`
	const days = Math.floor(hours / 24)
	const remainHours = hours % 24
	return remainHours > 0 ? `${days}天${remainHours}小时` : `${days}天`
}

const scoreSummaryText = computed(() => resolveMatchScoreSummaryText({
	isReferee: isReferee.value,
	outcome: viewerOutcome.value,
	gameType: matchData.value.game_type,
	myScore: matchData.value.my_score,
	opponentScore: matchData.value.opponent_score,
	isMatchConcession: matchData.value.snooker_frame_end_reason === 'match_concession'
}))

const heroMetaItems = computed(() => {
	const items = [{ label: '项目', value: gameTypeName.value }]
	const durationText = formatDuration(matchData.value.duration_seconds)
	if (durationText) {
		items.push({ label: '用时', value: durationText })
	}
	items.push({ label: matchTimeMetaLabel.value, value: matchTimeFullText.value })
	return items
})

const myRankScoreClass = computed(() => getRankClass(matchData.value.my_rank_change))
const opponentRankScoreClass = computed(() => getRankClass(matchData.value.opponent_rank_change))

const rankDetailRows = computed(() => {
	if (!Array.isArray(matchData.value.my_rank_details)) return []
	return matchData.value.my_rank_details.filter((detail) => detail && detail.label)
})

const myRankNote = computed(() => {
	const change = matchData.value.my_rank_change || 0
	if (change === 0) return '本场对排位暂无直接影响，可能触发了平局或 0 分保护。'
	return ''
})

const highlightItems = computed(() => {
	const highlights = Array.isArray(matchData.value.summary_highlights) ? matchData.value.summary_highlights : []
	return highlights.map((item) => ({
		...item,
		tone: item.tone || 'blue',
		iconColor: getToneColor(item.tone)
	}))
})

const rankingRightsSummary = computed(() => resolveMatchRankingRightsSummary(matchData.value))

const statsData = computed(() => {
	const stats = Array.isArray(matchData.value.summary_stats) ? matchData.value.summary_stats : []
	return stats.map((item) => ({
		...item,
		value: formatMatchSummaryStatValue(item?.value),
		iconColor: getToneColor(item.tone)
	}))
})

const primaryActionText = computed(() => '再来一局')
const secondaryActionText = computed(() => (fromHistory.value ? '生成战绩海报' : '分享战绩'))

onLoad((options) => {
	if (options.match_id) {
		matchId.value = parseInt(options.match_id, 10)
	}
	fromHistory.value = options.from === 'history'
	loadMatchData()
})

// #ifdef MP-WEIXIN
onShareAppMessage(() => buildMatchShareCard(matchData.value, userStore.isLoggedIn))
// #endif

onUnload(() => {
	rewardSummaryDisposed = true
	if (rewardRetryTimer) clearTimeout(rewardRetryTimer)
})

const loadMatchData = async () => {
	if (!matchId.value) {
		loadError.value = '缺少对局信息'
		loading.value = false
		return
	}

	loadError.value = ''
	loading.value = true

	try {
		const res = await getMatchDetail({ match_id: matchId.value })
		if (res.success && res.match) {
			matchData.value = {
				...matchData.value,
				...res.match
			}
			// 裁判不是参与者，本场荣誉奖励接口会直接拒绝，不发起请求。
			if (!rewardSummaryRequested && matchData.value.viewer_role !== 'referee') {
				rewardSummaryRequested = true
				loadRewardSummary()
			}
			return
		}
		loadError.value = res.message || '暂无可用的对局总结数据'
	} catch (error) {
		console.error('加载对局数据失败:', error)
		loadError.value = error?.message || '加载对局数据失败，请重试'
	} finally {
		loading.value = false
	}
}

const loadRewardSummary = async (attempt = 1) => {
	if (!matchId.value) return

	try {
		const res = await getMatchRewardSummary({ match_id: matchId.value })
		if (rewardSummaryDisposed) return
		rewardSummary.value = resolveMatchRewardSummary(res, {
			attempt,
			maxAttempts: MATCH_REWARD_MAX_ATTEMPTS
		})
		if (rewardSummary.value.shouldRetry) {
			rewardRetryTimer = setTimeout(() => {
				rewardRetryTimer = null
				loadRewardSummary(attempt + 1)
			}, MATCH_REWARD_RETRY_DELAY_MS)
		}
	} catch (error) {
		if (rewardSummaryDisposed) return
		console.error('加载本场荣誉奖励失败:', error)
		rewardSummary.value = resolveMatchRewardSummary()
	}
}

const formatRankScore = (value) => {
	if (!value) return '0'
	return value > 0 ? `+${value}` : `${value}`
}

const formatWinRate = (value) => {
	if (value === null || value === undefined || value === '') return '--'
	return `${Number(value).toFixed(0)}%`
}

const getRankClass = (value) => {
	if (value > 0) return 'is-positive'
	if (value < 0) return 'is-negative'
	return 'is-zero'
}

const getToneColor = (tone) => {
	switch (tone) {
		case 'gold':
			return '#f59e0b'
		case 'blue':
			return '#3b82f6'
		case 'red':
			return '#ef4444'
		case 'green':
			return '#22c55e'
		case 'emerald':
			return '#10b981'
		case 'purple':
			return '#8b5cf6'
		case 'orange':
			return '#f97316'
		case 'cyan':
			return '#06b6d4'
		case 'slate':
		default:
			return '#6E6242'
	}
}

const handleBack = () => {
	if (fromHistory.value) {
		uni.navigateBack()
		return
	}
	redirectToMatchHistory()
}

const handleClose = () => {
	redirectToMatchHistory()
}

const redirectToMatchHistory = () => {
	if (isRedirecting.value) return
	isRedirecting.value = true

	uni.switchTab({
		url: '/pages/user/index',
		success: () => {
			setTimeout(() => {
				uni.navigateTo({
					url: '/subPages/user/matchHistory',
					fail: () => {
						isRedirecting.value = false
					}
				})
			}, 120)
		},
		fail: () => {
			isRedirecting.value = false
			uni.reLaunch({
				url: '/subPages/user/matchHistory'
			})
		}
	})
}

const handleRematch = () => {
	const context = buildRematchContext(matchData.value)
	if (!context.opponent_id) {
		uni.showToast({ title: '缺少对手信息，请重新扫码开局', icon: 'none' })
		return
	}
	// 直接进入统一扫码流程；只接受原对手的匹配码，球种与类型预填为上一场的设置
	startQuickScan({ rematch: context })
}

const handleReplay = () => {
	uni.navigateTo({ url: buildMatchReplayUrl(matchId.value) })
}

const handleH2H = () => {
	const opponentId = Number(matchData.value.opponent_id || 0)
	if (!opponentId) {
		uni.showToast({ title: '暂无可用的交锋记录', icon: 'none' })
		return
	}
	uni.navigateTo({
		url: `/subPages/user/h2hRecord?opponent_id=${opponentId}&opponent_name=${encodeURIComponent(matchData.value.opponent_name || '对手')}`
	})
}

const handleShare = () => {
	if (!matchId.value) {
		copyShareLink()
		return
	}

	uni.navigateTo({
		url: `/subPages/match/shareResult?match_id=${matchId.value}`,
		fail: () => {
			copyShareLink()
		}
	})
}

const handleHonorWall = () => {
	uni.navigateTo({
		url: buildMatchRewardHonorWallUrl(matchData.value.game_type)
	})
}

const copyShareLink = () => {
	uni.setClipboardData({
		data: SHARE_LINK,
		success: () => {
			uni.showToast({
				title: '分享链接已复制',
				icon: 'none'
			})
		}
	})
}
</script>

<style lang="scss" scoped>
@import './matchResult.scss';
</style>
