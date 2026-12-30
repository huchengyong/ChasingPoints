<template>
	<view class="playing-container" :class="{ 'dark-mode': isDarkMode }">
		<view class="header" :style="{ paddingTop: statusBarHeight + 'px' }">
			<view class="header-content">
				<view class="header-left">
					<!-- 小程序右上角是系统胶囊，「···」菜单放在左侧 -->
					<button
						v-if="isPageReady && matchMenuOptions.length"
						class="header-menu-btn"
						aria-label="对局菜单"
						data-match-menu
						@click="openMatchMenu"
					>
						<uni-icons type="more-filled" size="22" :color="isDarkMode ? '#FFF7E1' : '#231C0B'"></uni-icons>
					</button>
				</view>
				<view class="header-center">
					<text class="game-title">{{ isPageReady ? gameTypeName : '' }}</text>
					<text v-if="isPageReady && !isBoardLayout" class="game-subtitle">{{ scoreboardSubtitle }}</text>
				</view>
				<view class="header-right"></view>
			</view>
		</view>

		<!-- 球种与规则版本以对局详情为准，返回前不渲染任何记分布局 -->
		<view v-if="!isPageReady" class="page-state" aria-live="polite" data-page-state>
			<text v-if="pageStatus === 'loading'" class="page-state__desc">正在加载对局...</text>
			<template v-else>
				<text class="page-state__title">对局加载失败</text>
				<text class="page-state__desc">请检查网络后重试</text>
				<button class="page-state__action" @click="handleRetryLoad">重试</button>
			</template>
		</view>

		<view v-if="isPageReady" class="main-content">
			<!-- 斯诺克 V2、九球追分、中式八球与美式九球共用的大比分记分牌 -->
			<view v-if="isBoardLayout" class="snooker-board" data-snooker-board>
				<view class="snooker-board__top">
					<template v-if="isSnookerV2Layout">
						<text class="snooker-board__round">{{ currentRoundText }}</text>
						<text class="snooker-board__frames">局分 {{ myScore }} : {{ opponentScore }}</text>
					</template>
					<template v-else-if="isPoolLayout">
						<text class="snooker-board__round">{{ currentRoundText }}</text>
						<!-- 首局开始前由发起方点按修改，之后只读 -->
						<button
							v-if="isPoolMatchFormatVisible && canChangeMatchFormat"
							class="snooker-board__format"
							:aria-label="`对局赛制：${poolMatchFormatLabel}，修改`"
							:aria-expanded="showMatchFormatEditor"
							data-pool-format
							@click="toggleMatchFormatEditor"
						>
							<text>{{ poolMatchFormatLabel }}</text>
							<uni-icons type="right" size="12" :color="isDarkMode ? '#D7C89B' : '#6E6242'"></uni-icons>
						</button>
						<text v-else-if="isPoolMatchFormatVisible" class="snooker-board__frames" data-pool-format>{{ poolMatchFormatLabel }}</text>
					</template>
					<text v-else>分差 <text class="snooker-board__stat">{{ Math.abs(myScore - opponentScore) }}</text></text>
					<view class="snooker-board__sync" @click="handleRetryRealtimeSync">
						<text :class="['snooker-board__sync-dot', { 'is-syncing': isSyncing, 'is-offline': syncStatusView.canRetry }]"></text>
						<text>{{ isSyncing ? '同步中' : syncStatusView.canRetry ? '未连接' : '已同步' }}</text>
					</view>
				</view>
				<view class="snooker-board__row is-names">
					<view class="snooker-board__name">
						<view class="snooker-board__avatar" aria-hidden="true">
							<memberAvatar :avatar="myInfo.avatar" :user-id="myInfo.userId" :vip-level="myInfo.vipLevel" :rank-level="myInfo.rankLevel" :size="96" fit-frame badge-below />
						</view>
						<view class="snooker-board__identity">
							<text :class="['snooker-board__nickname', { 'is-active': isBoardSideActive(0) }]">{{ myInfo.nickname || '我' }}</text>
							<text :class="['snooker-board__tag', { 'is-mine': !isReferee && !isSpectatorViewer }]">{{ viewerUi.leftIdentity }}</text>
						</view>
					</view>
					<view class="snooker-board__gap"></view>
					<view class="snooker-board__name">
						<view class="snooker-board__avatar" aria-hidden="true">
							<memberAvatar :avatar="opponentInfo.avatar" :user-id="opponentInfo.userId" :vip-level="opponentInfo.vipLevel" :rank-level="opponentInfo.rankLevel" :size="96" fit-frame badge-below />
						</view>
						<view class="snooker-board__identity">
							<text :class="['snooker-board__nickname', { 'is-active': isBoardSideActive(1) }]">{{ opponentInfo.nickname || '对手' }}</text>
							<text class="snooker-board__tag">{{ viewerUi.rightIdentity }}</text>
						</view>
					</view>
				</view>
				<view class="snooker-board__row is-scores">
					<view class="snooker-board__cell" :aria-label="`${viewerUi.leftIdentity}${isSnookerV2Layout ? ' 本局' : ''} ${boardScores[0]} ${isPoolLayout ? '局' : '分'}`">
						<text :class="['snooker-board__score', { 'is-active': isBoardSideActive(0) }]">{{ boardScores[0] }}</text>
					</view>
					<text class="snooker-board__colon" aria-hidden="true">:</text>
					<view class="snooker-board__cell" :aria-label="`${viewerUi.rightIdentity}${isSnookerV2Layout ? ' 本局' : ''} ${boardScores[1]} ${isPoolLayout ? '局' : '分'}`">
						<text :class="['snooker-board__score', { 'is-active': isBoardSideActive(1) }]">{{ boardScores[1] }}</text>
					</view>
				</view>
				<template v-if="isSnookerV2Layout">
					<view class="snooker-board__row is-turn">
						<view class="snooker-board__cell"><view v-if="snookerStrikerSide === 0" class="snooker-board__turn"></view></view>
						<view class="snooker-board__gap"></view>
						<view class="snooker-board__cell"><view v-if="snookerStrikerSide === 1" class="snooker-board__turn"></view></view>
					</view>
					<view class="snooker-board__row is-break" data-snooker-break>
						<view
							v-for="side in [0, 1]"
							:key="side"
							class="snooker-board__break"
							:aria-label="snookerStrikerSide === side && snookerBreakRows.length ? `单杆 ${snookerV2State.currentBreak} 分` : ''"
						>
							<template v-if="snookerStrikerSide === side">
								<view v-for="(row, index) in snookerBreakRows" :key="index" class="snooker-board__break-row">
									<text
										v-for="ball in row"
										:key="ball.key"
										class="snooker-board__break-ball"
										:style="{ background: ball.background, color: ball.color }"
									>{{ ball.count }}</text>
								</view>
							</template>
						</view>
					</view>
					<view class="snooker-board__divider"></view>
					<view class="snooker-board__stats">
						<view v-if="currentFrameStarted" class="snooker-board__remaining" aria-live="polite">
							<text>剩余分数 <text class="snooker-board__stat">{{ snookerRemainingPoints }}</text></text>
							<text v-if="isSnookerOverScored" class="snooker-board__over">已超分</text>
						</view>
						<text>剩余红球 <text class="snooker-board__stat">{{ snookerV2State.redsRemaining }}</text></text>
					</view>
				</template>
				<view v-else class="snooker-board__row is-last-score" aria-live="polite" data-last-score>
					<text v-if="boardLastScore?.side === -1" class="snooker-board__note">{{ boardLastScore.text }}</text>
					<template v-else>
						<view
							v-for="side in [0, 1]"
							:key="side"
							class="snooker-board__cell"
							:aria-label="boardLastScore?.side === side ? `${side ? viewerUi.rightIdentity : viewerUi.leftIdentity} ${boardLastScore.text}` : ''"
						>
							<text v-if="boardLastScore?.side === side" :class="['snooker-board__last-score', { 'is-foul': boardLastScore.isFoul }]">{{ boardLastScore.text }}</text>
						</view>
					</template>
				</view>
				<view v-if="refereeBound" class="viewer-banner__referee snooker-board__referee">
					<image :src="resolveAvatarUrl(refereeAvatar, refereeUserId)" mode="aspectFill"></image>
					<text>本场裁判：{{ refereeName || '裁判' }}</text>
				</view>
				<view v-if="showFinishConfirmPanel" class="finish-confirmation-panel" role="status">
					<text class="finish-confirmation-panel__title">{{ finishConfirmView.title }}<text v-if="!finishConfirmView.finishing" class="finish-countdown"> · {{ finishConfirmView.secondsLeft }} 秒</text></text>
					<text class="finish-confirmation-panel__desc">{{ finishConfirmView.desc }}</text>
					<view v-if="finishConfirmView.showWithdraw" class="finish-confirmation-panel__actions">
						<button class="finish-action" :disabled="finishActionBusy" @click="handleWithdrawFinish">撤销结束</button>
					</view>
				</view>
			</view>

			<view v-else class="scoreboard-card">
				<view class="scoreboard-compact">
					<view class="player-compact is-me">
						<view class="player-compact__main">
							<view class="player-compact__profile">
								<view class="avatar-wrapper">
									<memberAvatar :avatar="myInfo.avatar" :user-id="myInfo.userId" :vip-level="myInfo.vipLevel" :rank-level="myInfo.rankLevel" :size="72" reserve-frame />
								</view>
								<view class="player-info">
									<view class="player-name-row">
										<view class="identity-tag is-me">{{ viewerUi.leftIdentity }}</view>
										<text class="player-name">{{ myInfo.nickname || '我' }}</text>
									</view>
									<view class="player-meta">
										<text v-if="!isSpectatorViewer" class="player-meta__item">胜率 {{ myInfo.winRate || 0 }}%</text>
										<text v-if="gameType === 1" class="player-meta__item">单杆 {{ myInfo.maxScore || 0 }}</text>
									</view>
								</view>
							</view>
							<text class="player-score is-me">{{ myScore }}</text>
						</view>
					</view>

					<view class="player-compact is-opponent">
						<view class="player-compact__main">
							<view class="player-compact__profile is-reverse">
								<view class="player-info is-right">
									<view class="player-name-row is-right">
										<text class="player-name">{{ opponentInfo.nickname || '对手' }}</text>
										<view class="identity-tag is-opponent">{{ viewerUi.rightIdentity }}</view>
									</view>
									<view class="player-meta is-right">
										<text v-if="!isSpectatorViewer" class="player-meta__item">胜率 {{ opponentInfo.winRate || 0 }}%</text>
										<text v-if="gameType === 1" class="player-meta__item">单杆 {{ opponentInfo.maxScore || 0 }}</text>
									</view>
								</view>
								<view class="avatar-wrapper">
									<memberAvatar :avatar="opponentInfo.avatar" :user-id="opponentInfo.userId" :vip-level="opponentInfo.vipLevel" :rank-level="opponentInfo.rankLevel" :size="72" reserve-frame />
								</view>
							</view>
							<text class="player-score is-opponent">{{ opponentScore }}</text>
						</view>
					</view>
				</view>
				<view class="scoreboard-meta">
					<text class="scoreboard-meta__text">{{ currentRoundText }}</text>
					<text class="scoreboard-meta__divider">·</text>
					<view
						class="status-chip"
						:class="[syncStatusView.tone, { syncing: isSyncing, clickable: syncStatusView.canRetry }]"
						@click="handleRetryRealtimeSync"
					>
						<text class="status-chip__dot"></text>
						<text class="status-chip__text">{{ syncStatusText }}</text>
					</view>
				</view>
				<view class="viewer-banner">
					<text class="viewer-banner__role">{{ viewerUi.roleLabel }}</text>
					<view v-if="refereeBound" class="viewer-banner__referee">
						<image :src="resolveAvatarUrl(refereeAvatar, refereeUserId)" mode="aspectFill"></image>
						<text>本场裁判：{{ refereeName || '裁判' }}</text>
					</view>
					<text v-if="viewerUi.readonlyHint" class="viewer-banner__hint">{{ viewerUi.readonlyHint }}</text>
					<button
						v-if="showInviteRefereeAction"
						class="viewer-banner__action"
						@click="openRefereeQrModal"
					>
						邀请裁判扫码
					</button>
				</view>
				<view v-if="lastAction?.description" class="last-action-banner">
					<text class="last-action-banner__label">最近操作</text>
					<text class="last-action-banner__text">{{ lastAction.description }}</text>
				</view>
				<view v-if="showFinishConfirmPanel" class="finish-confirmation-panel" role="status">
					<text class="finish-confirmation-panel__title">{{ finishConfirmView.title }}<text v-if="!finishConfirmView.finishing" class="finish-countdown"> · {{ finishConfirmView.secondsLeft }} 秒</text></text>
					<text class="finish-confirmation-panel__desc">{{ finishConfirmView.desc }}</text>
					<view v-if="finishConfirmView.showWithdraw" class="finish-confirmation-panel__actions">
						<button class="finish-action" :disabled="finishActionBusy" @click="handleWithdrawFinish">撤销结束</button>
					</view>
				</view>
				<view v-if="gameType === 1" class="snooker-frame-summary">
					<view class="snooker-frame-summary__label">
						<text>当前局比分</text>
						<text class="snooker-frame-summary__status">{{ currentFrameStarted ? '进行中' : '待开始' }}</text>
					</view>
					<text class="snooker-frame-summary__score">{{ currentFrameMyScore }} : {{ currentFrameOpponentScore }}</text>
				</view>
			</view>

			<view v-if="gameType === 1 && isSnookerV2 && showSnookerFormatEditor" class="snooker-v2-status snooker-format-overview">
				<view class="snooker-v2-status__row">
					<text class="snooker-v2-status__phase">对局赛制</text>
					<view
						class="snooker-v2-status__format"
						:class="{ editable: canChangeSnookerFormat }"
						@click="toggleSnookerFormatEditor"
					>
						<text>{{ snookerFormatLabel }}</text>
						<uni-icons v-if="canChangeSnookerFormat" type="right" size="14" :color="isDarkMode ? '#9F926E' : '#9A8C67'"></uni-icons>
					</view>
				</view>
				<text class="snooker-format-hint">{{ snookerFormatHint }}</text>
				<view v-if="showSnookerFormatEditor && canChangeSnookerFormat" class="snooker-format-editor">
					<view class="snooker-format-modes">
						<button :class="['snooker-format-mode', { active: draftSnookerFormat === SNOOKER_FORMAT_FREE }]" @click="selectSnookerFormatMode(SNOOKER_FORMAT_FREE)">自由局数</button>
						<button :class="['snooker-format-mode', { active: draftSnookerFormat === SNOOKER_FORMAT_RACE_TO }]" @click="selectSnookerFormatMode(SNOOKER_FORMAT_RACE_TO)">抢 N 局制</button>
					</view>
					<picker-view
						v-if="draftSnookerFormat === SNOOKER_FORMAT_RACE_TO"
						class="snooker-target-picker"
						:value="[draftSnookerTargetWins - 1]"
						indicator-style="height: 44px;"
						indicator-class="snooker-target-picker__indicator"
						@change="handleSnookerTargetChange"
					>
						<picker-view-column>
							<view v-for="target in snookerTargetOptions" :key="target" class="snooker-target-picker__item">抢 {{ target }} 局制</view>
						</picker-view-column>
					</picker-view>
					<text class="snooker-format-preview">{{ draftSnookerFormatHint }}</text>
					<text v-if="snookerFormatError" class="snooker-format-error">{{ snookerFormatError }}</text>
					<button class="snooker-format-save" :disabled="snookerFormatSaving" @click="saveSnookerFormat">{{ snookerFormatSaving ? '保存中...' : '保存赛制' }}</button>
				</view>
			</view>

			<view v-if="isPoolFormatEditorVisible" class="snooker-v2-section nine-panel pool-format-editor" data-pool-format-editor>
				<view class="snooker-format-modes">
					<button :class="['snooker-format-mode', { active: draftMatchFormat === POOL_MATCH_FORMAT_FREE }]" @click="selectMatchFormatMode(POOL_MATCH_FORMAT_FREE)">自由局数</button>
					<button :class="['snooker-format-mode', { active: draftMatchFormat === POOL_MATCH_FORMAT_RACE_TO }]" @click="selectMatchFormatMode(POOL_MATCH_FORMAT_RACE_TO)">抢 N 局制</button>
				</view>
				<picker-view
					v-if="draftMatchFormat === POOL_MATCH_FORMAT_RACE_TO"
					class="snooker-target-picker"
					:value="[draftTargetWins - 1]"
					indicator-style="height: 44px;"
					indicator-class="snooker-target-picker__indicator"
					@change="handleMatchTargetChange"
				>
					<picker-view-column>
						<view v-for="target in poolTargetOptions" :key="target" class="snooker-target-picker__item">抢 {{ target }}</view>
					</picker-view-column>
				</picker-view>
				<text class="snooker-format-preview">{{ draftPoolMatchFormatHint }}</text>
				<text v-if="matchFormatError" class="snooker-format-error">{{ matchFormatError }}</text>
				<button class="snooker-format-save" :disabled="matchFormatSaving" @click="saveMatchFormat">{{ matchFormatSaving ? '保存中...' : '保存赛制' }}</button>
			</view>

			<view v-else-if="viewerUi.showActionPanel && !isLegacySnooker" class="action-panel">
				<view v-if="gameType === 1 && isSnookerV2" class="snooker-v2-layout" data-snooker-v2-panel>
					<view v-if="snookerV2State.respottedBlackPending && !snookerV2State.pendingConcessionActor" class="snooker-v2-section">
						<text class="snooker-v2-section__title">选择重置黑球先打方</text>
						<view class="snooker-v2-actions is-two">
							<button class="snooker-v2-action" @click="handleStartRespottedBlack(1)">{{ snookerActorLabel(1) }}先打</button>
							<button class="snooker-v2-action" @click="handleStartRespottedBlack(2)">{{ snookerActorLabel(2) }}先打</button>
						</view>
					</view>

					<view v-else-if="currentFrameStarted && !snookerV2State.pendingConcessionActor" class="snooker-v2-section snooker-dial" :style="{ background: snookerDialView.background }" data-snooker-dial>
						<view v-if="snookerDialView.status" class="snooker-dial__status" aria-live="polite">
							<view v-if="snookerDialView.dot" class="snooker-dial__dot" :style="{ background: snookerDialView.dot }"></view>
							<text>{{ snookerDialView.status }}</text>
						</view>
						<view v-if="snookerV2Alerts.length" class="snooker-dial__alerts">
							<text v-for="item in snookerV2Alerts" :key="item.text" :class="['snooker-dial__alert', { 'is-danger': item.danger }]">{{ item.text }}</text>
						</view>
						<view v-if="canRecordSnookerStroke" class="snooker-dial__row">
							<view :class="['snooker-dial__stage', { 'is-dimmed': snookerFoulOpen }]">
								<button
									v-for="ball in snookerDialView.balls"
									:key="ball.key"
									:class="['snooker-dial__segment', `is-${ball.key}`, { 'is-open': ball.open, 'is-active': ball.active, 'is-hidden': ball.hidden }]"
									:style="{ background: ball.background, boxShadow: ball.shadow, transform: `rotate(${ball.rotate}deg) scale(${ball.scale})` }"
									:disabled="ball.disabled"
									:aria-label="ball.ariaLabel"
									@click="handleSnookerDialBall(ball.value)"
								></button>
								<text
									v-for="ball in snookerDialView.balls"
									:key="`${ball.key}-value`"
									:class="['snooker-dial__value', { 'is-open': ball.open }]"
									:style="{ left: `${ball.x}rpx`, top: `${ball.y}rpx`, color: ball.color }"
									aria-hidden="true"
								>{{ ball.value }}</text>
								<button
									:class="['snooker-dial__hub', { 'is-neutral': snookerDialView.hub.neutral, 'is-ringed': snookerDialView.canOpenColors }]"
									:style="snookerDialView.hub.neutral ? {} : { background: snookerDialView.hub.background, color: snookerDialView.hub.color }"
									:disabled="snookerDialView.hub.disabled"
									:aria-label="snookerDialView.hub.ariaLabel"
									data-snooker-dial-hub
									@touchstart="handleSnookerDialPressStart"
									@touchmove.stop.prevent="handleSnookerDialSlide"
									@touchend="handleSnookerDialRelease"
									@touchcancel="closeSnookerDialColors"
									@longpress="handleSnookerDialLongPress"
									@click="handleSnookerDialHub"
								>
									<text :class="['snooker-dial__hub-title', { 'is-small': snookerDialView.hub.neutral }]">{{ snookerDialView.hub.title }}</text>
									<text v-if="snookerDialView.hub.sub" class="snooker-dial__hub-sub">{{ snookerDialView.hub.sub }}</text>
								</button>
							</view>
							<template v-if="!isReferee">
								<view
									v-for="item in snookerFoulFan"
									:key="item.value"
									:class="['snooker-dial__foul-segment', `is-${item.value}`, { 'is-open': snookerFoulOpen, 'is-active': item.active, 'is-disabled': item.disabled }]"
									:style="{ transform: `scale(${item.scale})` }"
									aria-hidden="true"
								></view>
								<text
									v-for="item in snookerFoulFan"
									:key="`${item.value}-label`"
									:class="['snooker-dial__foul-value', { 'is-open': snookerFoulOpen, 'is-active': item.active, 'is-disabled': item.disabled }]"
									:style="{ marginRight: `${-30 - item.x}rpx`, marginTop: `${item.y - 30}rpx` }"
									aria-hidden="true"
								>{{ item.value }}</text>
								<button
									class="snooker-dial__side is-foul"
									:aria-label="isScreenReaderOn ? '犯规，选择罚分' : '犯规，按住滑选罚分'"
									data-snooker-foul
									@touchstart="handleSnookerFoulPressStart"
									@touchmove.stop.prevent="handleSnookerFoulSlide"
									@touchend="handleSnookerFoulRelease"
									@touchcancel="closeSnookerFoulFan"
									@longpress="handleSnookerFoulLongPress"
									@click="handleSnookerFoulTap"
								>犯规</button>
							</template>
						</view>
						<text class="snooker-dial__tip">{{ snookerDialTip }}</text>
						<button v-if="isScreenReaderOn && canRecordSnookerStroke && snookerDialView.canOpenColors" class="snooker-v2-action snooker-dial__action" @click="handleSnookerColorMenu">选彩球</button>
						<button v-if="canRecordSnookerStroke && snookerShotState.freeBallAvailable" class="snooker-v2-action is-highlight snooker-dial__free" @click="handleSnookerV2FreeBall">记录自由球</button>
						<view v-if="canRecordSnookerStroke && isReferee" class="snooker-v2-actions is-two">
							<button class="snooker-v2-action snooker-dial__action" @click="handleSnookerV2NoScore">上手结束</button>
							<button class="snooker-v2-action snooker-dial__action is-danger" @click="showSnookerFoulEditor = true">记录犯规</button>
						</view>
						<button v-if="viewerUi.showUndoButton && !canConcedeSnookerFrame" class="snooker-dial__undo" @click="handleUndo">
							<uni-icons type="undo" size="16" :color="isDarkMode ? '#D7C89B' : '#6E6242'"></uni-icons>
							<text>撤销上一杆</text>
						</button>
					</view>

					<view
						v-if="isReferee && showSnookerFoulEditor && canRecordSnookerStroke"
						class="snooker-sheet-mask"
						@click="showSnookerFoulEditor = false"
					>
						<view class="snooker-sheet snooker-v2-foul-editor" role="dialog" aria-modal="true" :aria-label="snookerFoulSheetTitle" data-snooker-v2-foul-editor @click.stop>
							<view class="snooker-sheet__handle"></view>
							<view class="snooker-sheet__head">
								<text class="snooker-sheet__title is-danger">{{ snookerFoulSheetTitle }}</text>
								<text class="snooker-sheet__sub">罚分加给{{ snookerFoulScorerLabel }}</text>
							</view>
							<view v-if="snookerFoulState.ballOn === 'color_choice'" class="snooker-v2-field">
								<text class="snooker-v2-field__label">本杆目标彩球</text>
								<view class="snooker-v2-chips">
									<button v-for="item in snookerColorOptions" :key="item.value" :class="['snooker-v2-chip', { active: snookerFoulBallOnValue === item.value }]" @click="selectSnookerFoulBallOn(item.value)">{{ item.label }}</button>
								</view>
							</view>
							<view class="snooker-v2-field">
								<text class="snooker-v2-field__label">罚分</text>
								<view class="snooker-v2-chips">
									<button v-for="value in [4, 5, 6, 7]" :key="value" :class="['snooker-v2-chip', { active: snookerFoulPenalty === value }]" :disabled="value < snookerFoulMinimumPenalty" @click="snookerFoulPenalty = value">{{ value }} 分</button>
								</view>
							</view>
							<view v-if="snookerV2State.redsRemaining > 0" class="snooker-v2-field is-counter">
								<text class="snooker-v2-field__label">犯规时离台红球</text>
								<view class="snooker-v2-counter">
									<button aria-label="离台红球减 1" :disabled="snookerFoulRedsRemoved <= 0" @click="adjustSnookerFoulReds(-1)">−</button>
									<text>{{ snookerFoulRedsRemoved }}</text>
									<button aria-label="离台红球加 1" :disabled="snookerFoulRedsRemoved >= snookerV2State.redsRemaining" @click="adjustSnookerFoulReds(1)">＋</button>
								</view>
							</view>
							<view class="snooker-v2-field">
								<text class="snooker-v2-field__label">犯规后</text>
								<view class="snooker-v2-chips is-column">
									<button v-for="item in snookerFoulResolutionOptions" :key="item.value" :class="['snooker-v2-chip', { active: snookerFoulResolution === item.value }]" @click="snookerFoulResolution = item.value">{{ item.label }}</button>
								</view>
							</view>
							<view class="snooker-v2-toggle-list">
								<button :class="['snooker-v2-toggle', { active: snookerFoulAndMiss }]" :aria-pressed="snookerFoulAndMiss" @click="snookerFoulAndMiss = !snookerFoulAndMiss">Foul and a Miss</button>
								<button v-if="snookerFoulResolution === 'offender_replays_original' && snookerFoulAndMiss" :class="['snooker-v2-toggle', { active: snookerMissSequenceEligible }]" :aria-pressed="snookerMissSequenceEligible" @click="snookerMissSequenceEligible = !snookerMissSequenceEligible">具备整球直线条件</button>
								<button v-if="snookerFoulResolution === 'incoming_plays'" :class="['snooker-v2-toggle', { active: snookerFreeBallAwarded }]" :aria-pressed="snookerFreeBallAwarded" @click="snookerFreeBallAwarded = !snookerFreeBallAwarded">宣告自由球</button>
								<button v-if="snookerFoulResolution !== 'offender_replays_original'" :class="['snooker-v2-toggle', { active: snookerFoulCueBallInHand }]" :aria-pressed="snookerFoulCueBallInHand" @click="snookerFoulCueBallInHand = !snookerFoulCueBallInHand">母球D区手中球</button>
							</view>
							<view class="snooker-v2-actions is-two">
								<button class="snooker-v2-action" @click="showSnookerFoulEditor = false">取消</button>
								<button class="snooker-v2-action is-danger-solid" @click="submitSnookerV2Foul">确认 · {{ snookerFoulScorerLabel }} +{{ snookerFoulPenalty }}</button>
							</view>
						</view>
					</view>

					<view v-if="snookerV2State.pendingConcessionActor" class="snooker-v2-section">
						<text class="snooker-v2-section__title">{{ snookerActorLabel(snookerV2State.pendingConcessionActor) }}提出{{ snookerV2State.pendingConcessionScope === 'match' ? '整场' : '本局' }}认输</text>
						<view v-if="canRespondToSnookerConcession" class="snooker-v2-actions is-two">
							<button class="snooker-v2-action" @click="handleSnookerConcessionDecision('reject_concession')">拒绝</button>
							<button class="snooker-v2-action is-danger" @click="handleSnookerConcessionDecision('accept_concession')">接受</button>
						</view>
					</view>
					<view v-else-if="!(snookerV2State.respottedBlackPending && !snookerV2State.pendingConcessionActor) && !isSnookerDialVisible" class="snooker-v2-section">
						<!-- 局间只说明当前阶段，下一步按钮在底部栏 -->
						<text class="snooker-v2-section__title">{{ snookerV2PhaseLabel }}</text>
					</view>
				</view>

				<!-- 九球追分、中式八球与美式九球共用：点一下记一次胜局，都记到对手；裁判按选手分列 -->
				<view v-if="isWinDialLayout" class="snooker-v2-section snooker-dial nine-panel" data-nine-panel>
					<view v-if="isReferee" class="nine-panel__columns">
						<view v-for="group in refereeWinGroups" :key="group.actor" class="nine-panel__column" :data-referee-actor="group.actor">
							<text class="nine-panel__title">{{ group.label }}</text>
							<view class="nine-panel__wins">
								<button
									v-for="item in group.options"
									:key="item.type"
									:class="['nine-panel__btn', `is-${item.type}`, winButtonState(item, group.actor)]"
									:aria-label="item.ariaLabel"
									@click="handleWinTap(item, group.actor)"
								>
									<text>{{ item.title }}</text>
									<text v-if="item.desc">{{ item.desc }}</text>
								</button>
							</view>
							<button v-if="gameType === 2" class="nine-panel__btn is-foul" :aria-label="`${group.label}犯规，${group.foulScoringLabel}加 1 分`" @click="handleFoul(group.actor)">犯规 · 对方 +1</button>
						</view>
					</view>
					<view v-else class="snooker-dial__row">
						<text class="nine-dial__owner">记到对手</text>
						<view class="nine-dial__stage">
							<button
								v-for="item in winDialOptions"
								:key="item.type"
								:class="['nine-dial__win', `is-${item.type}`, winButtonState(item, 2)]"
								:aria-label="item.ariaLabel"
								@click="handleWinTap(item, 2)"
							>
								<view class="nine-dial__label">
									<text>{{ item.title }}</text>
									<text v-if="item.desc">{{ item.desc }}</text>
								</view>
							</button>
						</view>
						<button v-if="gameType === 2" class="nine-dial__foul" aria-label="对手犯规，我方加 1 分" @click="handleFoul(2)">
							<text>对手犯规</text>
							<text>我方 +1</text>
						</button>
					</view>
					<button v-if="viewerUi.showUndoButton" :class="['snooker-dial__undo', { 'is-hidden': !hasRecordedWin }]" @click="handleUndo">
						<uni-icons type="undo" size="16" :color="isDarkMode ? '#D7C89B' : '#6E6242'"></uni-icons>
						<text>{{ isPoolLayout ? '撤销上一局' : '撤销上一次' }}</text>
					</button>
				</view>
			</view>
			<view v-else class="readonly-panel">
				<text class="readonly-panel__title">{{ readonlyPanelTitle }}</text>
				<text class="readonly-panel__desc">{{ readonlyPanelDesc }}</text>
			</view>
		</view>

		<view v-if="isPageReady" :class="['footer', { 'is-inline-actions': isInlineFooterActions, 'is-pinned': isSolidSlider || showConcedeUndo }]">
			<view v-if="isMatchSettled" class="footer-buttons">
				<button class="footer-btn btn-primary full-width" @click="openMatchResult">查看本场战报</button>
				<button class="footer-btn btn-secondary full-width" @click="handleExitSettledMatch">返回首页</button>
			</view>
			<view v-else-if="showConcedeUndo" :key="concedeUndo.startedAt" :class="['concede-undo', { 'is-pending': concedeUndo.pending }]" data-concede-undo>
				<view class="concede-undo__bar" :style="{ animationDuration: `${CONCEDE_UNDO_MS}ms` }" aria-hidden="true"></view>
				<text class="concede-undo__text">已认输，第 {{ currentRound }} 局开始</text>
				<button class="concede-undo__btn" aria-label="撤销认输" :disabled="concedeUndo.pending" @click="handleUndoConcession">撤销</button>
			</view>
			<view v-else :class="['footer-buttons', { 'is-last-frame': lastFrameWin }]">
				<button
					v-if="isSnookerV2 && viewerUi.showActionPanel && !currentFrameStarted && canStartNextSnookerFrameValue"
					class="footer-btn btn-secondary full-width"
					@click="handleNextRound"
				>
					开始下一局
				</button>
				<button v-if="canSettleLegacyFrame" class="footer-btn btn-secondary full-width" @click="handleSettleLegacyFrame">结算本局</button>
				<button v-if="lastFrameWin" class="last-frame-cancel" aria-label="取消，先不记这一局" @click="cancelLastFrame">取消</button>
				<view
					v-if="isChallengeMatchFinishSlider || isSolidSlider"
					class="finish-slider"
					:class="{ committed: slideCommitted, 'is-concede': isSolidSlider }"
				>
					<view
						class="finish-slider-thumb"
						:class="{ dragging: slideDragging }"
						:style="{ transform: `translateX(${slideThumbOffsetPx}px)` }"
						tabindex="0"
						role="button"
						aria-role="button"
						:aria-label="finishSliderAriaLabel"
						@touchstart="handleSlideTouchStart"
						@touchmove.stop.prevent="handleSlideTouchMove"
						@touchend="handleSlideTouchEnd"
						@touchcancel="handleSlideTouchCancel"
						@mousedown="handleSlideMouseDown"
						@keydown="handleSlideKeydown"
						@click="handleSlideTap"
					>
						<text>→</text>
					</view>
					<text class="finish-slider-track-label" :style="isSolidSlider ? { opacity: 1 - slideProgressRatio } : {}">{{ finishSliderLabel }}</text>
				</view>
				<text v-if="lastFrameWin" class="finish-slider-note">结束后立即结算，不能撤销</text>
				<text v-else-if="isChallengeMatchFinishSlider" class="finish-slider-note">{{ finishSlideNote }}</text>
				<template v-else>
					<button v-if="viewerUi.showFinishButton" class="footer-btn btn-primary full-width" @click="handleFinishMatch">{{ finishButtonLabel }}</button>
					<button v-if="viewerUi.showFinishRequestButton" class="footer-btn btn-primary full-width" @click="handleRequestFinish">{{ finishRequestButtonLabel }}</button>
					<button v-if="showCancelUnscoredButton" class="footer-btn btn-secondary full-width" @click="handleCancelUnscoredMatch">取消对局</button>
				</template>
			</view>
			<!-- 记分卡片底部自带撤销，底部栏不再重复；认输滑块出现时撤销与它并排，省出一行高度 -->
			<button v-if="!isMatchSettled && viewerUi.showUndoButton && !isWinDialVisible && (!isSnookerDialVisible || canConcedeSnookerFrame)" class="undo-btn" @click="handleUndo">撤销</button>
			<text v-if="!isMatchSettled && showUnscoredNineBallWaitHint" class="footer-unscored-hint">尚未记分，开始记分后可结束，或由发起方取消对局</text>
		</view>

		<view v-if="isPageReady && showFinishConfirmDialog" class="finish-confirm-overlay">
			<view class="finish-confirm-dialog" role="dialog" aria-modal="true">
				<text class="finish-confirm-dialog__title">{{ finishConfirmView.title }}</text>
				<text class="finish-confirm-dialog__desc">{{ finishConfirmView.desc }}</text>
				<view
					v-if="finishConfirmView.showConfirm"
					class="finish-slider finish-slider--confirm"
					:class="{ committed: slideCommitted }"
				>
					<view
						class="finish-slider-thumb"
						:class="{ dragging: slideDragging }"
						:style="{ transform: `translateX(${slideThumbOffsetPx}px)` }"
						tabindex="0"
						role="button"
						aria-role="button"
						:aria-label="isScreenReaderOn ? '确认结束对局' : '滑动确认结束对局'"
						@touchstart="handleSlideTouchStart"
						@touchmove.stop.prevent="handleSlideTouchMove"
						@touchend="handleSlideTouchEnd"
						@touchcancel="handleSlideTouchCancel"
						@mousedown="handleSlideMouseDown"
						@keydown="handleSlideKeydown"
						@click="handleSlideTap"
					>
						<text>→</text>
					</view>
					<text class="finish-slider-track-label">向右滑动确认结束 ››</text>
				</view>
				<button
					v-if="finishConfirmView.showDispute"
					class="finish-confirm-dialog__dispute"
					:disabled="finishActionBusy"
					@click="handleDisputeFinish"
				>有异议，继续比赛</button>
			</view>
		</view>

		<view v-if="showRefereeQrModal" class="referee-modal-overlay" @click="closeRefereeQrModal">
			<view class="referee-modal-container" @click.stop>
				<text class="referee-modal-title">邀请裁判扫码</text>
				<text class="referee-modal-desc">让球童、助教或第三方扫码后接管本场记分</text>
				<view v-if="refereeQrcodeLoading" class="referee-modal-loading">
					<text>生成中...</text>
				</view>
				<canvas
					v-else-if="refereeQrcodeContent"
					canvas-id="match-referee-qrcode"
					id="match-referee-qrcode"
					class="referee-qrcode-image"
					:width="240"
					:height="240"
				/>
				<view v-else-if="refereeQrcodeError" class="referee-modal-loading">
					<text>{{ refereeQrcodeError }}</text>
					<button class="referee-modal-close" @click="openRefereeQrModal">刷新二维码</button>
				</view>
				<text class="referee-modal-hint">裁判加入后，选手端会自动切换为只读比分视图。</text>
				<button class="referee-modal-close" @click="closeRefereeQrModal">关闭</button>
			</view>
		</view>
	</view>
</template>

<script setup>
import { ref, computed, nextTick, onMounted, onUnmounted, watch } from 'vue'
import { onHide, onLoad, onShow } from '@dcloudio/uni-app'
import { useUserStore } from '@/store/user.js'
import { useRankStore } from '@/store/rank.js'
import { useActivityStore } from '@/store/activity.js'
import { matchWS, WS_MESSAGE_TYPES } from '@/utils/websocket.js'
import { resolveMatchSyncStatus } from '@/utils/match-sync-status.js'
import { endRound, startNextRound, matchFoul, matchUndo, cancelMatch, concedeMatch, finishMatch, requestFinishMatch, confirmFinishMatch, disputeFinishMatch, withdrawFinishMatch, getMatchDetail, getCurrentMatch, getMatchRefereeQRCode, snookerStroke, snookerFrameAction, updateSnookerFormat, updateMatchFormat } from '@/api/match.js'
import { isSlideComplete, isSlideFinishKey, isSlideResetKey, shouldCommitOnRelease, slideProgress } from '@/utils/slide-to-confirm.js'
import {
	FINISH_SETTLE_GRACE_MS,
	buildFinishSlideNote,
	captureFinishSession,
	createFinishCountdownAnchor,
	finishCountdownSecondsLeft,
	isSameFinishSession,
	resolveFinishConfirmView
} from '@/utils/finish-countdown.js'
import { consumeResultNavigationGuard, getMatchHistoryPageUrl, getMatchHistoryTabUrl, shouldLeavePlayingPage } from '@/utils/match-navigation.js'
import { buildMatchActionPayload, isUsableMatchSnapshot } from '@/utils/match-action.js'
import { renderLocalQRCode, waitForQRCodeCanvasReady } from '@/utils/local-qrcode.js'
import memberAvatar from '@/components/memberAvatar.vue'
import { usePageTheme } from '@/utils/page-theme.js'
import { buildMatchMenuOptions, canCancelUnscoredMatch, resolvePlayingViewerUi } from '@/utils/match-role-view.js'
import {
	buildJiuqiuWinOptions,
	buildPoolWinOptions,
	resolveJiuqiuLastScore,
	resolveMatchApiActor,
	resolvePoolLastWin,
	resolveScoringParticipantLabel
} from '@/utils/match-scoring-target.js'
import { resolveSnookerFinishMatchAction } from '@/utils/snooker-frame.js'
import {
	SNOOKER_BALLS,
	buildSnookerV2FoulPayload,
	buildSnookerV2NoScorePayload,
	buildSnookerV2PotPayload,
	canOfferSnookerFrameConcession,
	getSnookerV2RemainingPoints,
	getSnookerV2BallOnLabel,
	getSnookerV2FreeBallOptions,
	getSnookerV2MinimumPenalty,
	getSnookerV2PhaseLabel,
	isSnookerLastColorPending,
	isSnookerRulesV2,
	normalizeSnookerV2State,
	settleSnookerTurn,
	snookerBallOnValue
} from '@/utils/snooker-v2.js'
import { resolveAvatarUrl } from '@/utils/user-profile.js'
import { shouldInvalidateRankAfterSettlement } from '@/utils/rank-cache.js'
import { buildSnookerBreakRows, buildSnookerDialView, buildSnookerFoulFan, pickSnookerDialBall, pickSnookerFoulPenalty } from '@/utils/snooker-dial.js'
import { buildSnookerV2Alerts, buildSnookerV2MenuOptions, resolveSnookerStrikerSide } from '@/utils/snooker-v2-layout.js'
import {
	SNOOKER_FORMAT_FREE,
	SNOOKER_FORMAT_RACE_TO,
	SNOOKER_TARGET_OPTIONS,
	canFinishFreeSnookerMatch,
	canStartNextSnookerFrame,
	getSnookerFormatHint,
	getSnookerFormatLabel,
	normalizeSnookerMatchFormat
} from '@/utils/snooker-match-format.js'
import {
	POOL_MATCH_FORMAT_FREE,
	POOL_MATCH_FORMAT_LEGACY,
	POOL_MATCH_FORMAT_RACE_TO,
	POOL_TARGET_OPTIONS,
	canFinishFreePoolMatch,
	getPoolConcededScore,
	getPoolMatchFormatHint,
	getPoolMatchFormatLabel,
	isPoolMatchFormatGameType,
	normalizePoolMatchFormat,
	willPoolWinSettleMatch
} from '@/utils/pool-match-format.js'

// ========== 状态管理 ==========
const userStore = useUserStore()
const rankStore = useRankStore()
const activityStore = useActivityStore()

// ========== 响应式数据 ==========
const matchId = ref(null)
const pageStatus = ref('loading') // loading=首次加载中 failed=首次加载失败 ready=可展示对局
const isPageReady = computed(() => pageStatus.value === 'ready')
const gameType = ref(3) // 1=斯诺克 2=九球追分 3=中式八球 4=美式九球
const matchMode = ref('ranked')
const myScore = ref(0)
const opponentScore = ref(0)
const currentFrameMyScore = ref(0)
const currentFrameOpponentScore = ref(0)
const currentFrameStarted = ref(true)
const currentRound = ref(1)
const serverRevision = ref(0)
// 读屏开启时，只能滑动完成的操作改为点按；其他用户的界面不变。
const isScreenReaderOn = ref(false)
const snookerRulesVersion = ref(0)
const snookerFormat = ref(SNOOKER_FORMAT_FREE)
const snookerTargetWins = ref(0)
const canChangeSnookerFormat = ref(false)
const showSnookerFormatEditor = ref(false)
const draftSnookerFormat = ref(SNOOKER_FORMAT_FREE)
const draftSnookerTargetWins = ref(3)
const snookerFormatSaving = ref(false)
const snookerFormatError = ref('')
const matchFormat = ref('')
const targetWins = ref(0)
const canChangeMatchFormat = ref(false)
const showMatchFormatEditor = ref(false)
const draftMatchFormat = ref(POOL_MATCH_FORMAT_FREE)
const draftTargetWins = ref(10)
const matchFormatSaving = ref(false)
const matchFormatError = ref('')
const snookerV2State = ref(normalizeSnookerV2State())
const showSnookerFoulEditor = ref(false)
const snookerFoulPenalty = ref(4)
const snookerFoulBallOnValue = ref(2)
const snookerFoulRedsRemoved = ref(0)
const snookerFoulResolution = ref('incoming_plays')
const snookerFoulAndMiss = ref(false)
const snookerMissSequenceEligible = ref(false)
const snookerFreeBallAwarded = ref(false)
const snookerFoulCueBallInHand = ref(false)
const myInfo = ref({ userId: 0, avatar: '', vipLevel: 0, rankLevel: 0 })
const opponentInfo = ref({ userId: 0, avatar: '', vipLevel: 0, rankLevel: 0 })
const viewerRole = ref('player1')
const refereeBound = ref(false)
const refereeUserId = ref(0)
const refereeName = ref('')
const refereeAvatar = ref('')
const canScore = ref(true)
const canUndo = ref(true)
const canFinish = ref(true)
const canRequestFinish = ref(false)
const canConfirmFinish = ref(false)
const canDisputeFinish = ref(false)
const canWithdrawFinish = ref(false)
const finishState = ref('none')
// 约球创建的比赛：滑动结束（单方完成，无二次确认）。
const challengeId = ref(0)
const slideProgressRatio = ref(0)
const slideDragging = ref(false)
const slideCommitted = ref(false)
const SLIDE_THRESHOLD = 0.98
const finishRequestedBy = ref(0)
const lastAction = ref(null)
const showRefereeQrModal = ref(false)
const refereeQrcodeLoading = ref(false)
const refereeQrcodeContent = ref('')
const refereeQrcodeError = ref('')
const statusBarHeight = ref(0)
const isPlayer1 = ref(true) // 是否是对局创建者(用于视角判断)
const matchStatus = ref(1)
const wsState = ref(typeof matchWS.getState === 'function' ? matchWS.getState() : 'open')
const isPageVisible = ref(true)
const isSyncing = ref(false) // 比分同步中状态
const isLeavingPlayingPage = ref(false)
let syncTimeoutId = null // 同步超时定时器
let degradedSyncTimer = null // WS 断开时的静默快照补拉定时器
let degradedSyncInFlight = false
let unsubscribeWsState = null
let wsHandlersReady = false
const resultNavigationState = { hasNavigatedToResult: false }
const pendingFinishAction = ref(null) // 裁判结束确认的回退 action

const pageLog = (message, payload) => {
	if (payload === undefined) {
		console.log(`[MatchPlaying] ${message}`)
		return
	}
	console.log(`[MatchPlaying] ${message}`, payload)
}

const updateServerRevision = (revision) => {
	const normalizedRevision = Number(revision)
	if (!Number.isFinite(normalizedRevision) || normalizedRevision < 0) {
		return
	}
	serverRevision.value = Math.max(serverRevision.value, normalizedRevision)
}

const shouldApplyIncomingRevision = (revision) => {
	const normalizedRevision = Number(revision)
	if (!Number.isFinite(normalizedRevision) || normalizedRevision <= 0) {
		return true
	}
	if (normalizedRevision < serverRevision.value) {
		pageLog('忽略过期同步消息', {
			matchId: matchId.value,
			incomingRevision: normalizedRevision,
			localRevision: serverRevision.value
		})
		return false
	}
	return true
}

const buildActionRequest = (payload = {}) => buildMatchActionPayload(payload, serverRevision.value)

// ========== 计算属性 ==========
const { isDarkMode } = usePageTheme()

// 获取状态栏高度
const systemInfo = uni.getSystemInfoSync()
statusBarHeight.value = systemInfo.statusBarHeight || 20

// ========== 计算属性 ==========
const gameTypeName = computed(() => {
	switch (gameType.value) {
		case 1: return '斯诺克'
		case 2: return '九球追分'
		case 3: return '中式八球'
		case 4: return '美式九球'
		default: return '未知'
	}
})

const isSpectatorViewer = computed(() => viewerRole.value === 'spectator')

// 只有旧版斯诺克的页面还显示副标题。
const gameSubtitle = computed(() => isSpectatorViewer.value
	? '上方为整场 frame，下方同步当前局得分'
	: '上方为整场 frame，下方记录当前局得分')

const viewerUi = computed(() => resolvePlayingViewerUi({
	viewerRole: viewerRole.value,
	canScore: isSpectatorViewer.value ? false : canScore.value,
	canUndo: isSpectatorViewer.value ? false : canUndo.value,
	canFinish: isSpectatorViewer.value ? false : canFinish.value,
	canRequestFinish: isSpectatorViewer.value ? false : canRequestFinish.value,
	canConfirmFinish: isSpectatorViewer.value ? false : canConfirmFinish.value,
	canDisputeFinish: isSpectatorViewer.value ? false : canDisputeFinish.value,
	canWithdrawFinish: isSpectatorViewer.value ? false : canWithdrawFinish.value,
	finishState: finishState.value,
	lastAction: lastAction.value,
	refereeName: refereeName.value
}))

const showInviteRefereeAction = computed(() => viewerRole.value !== 'referee' && !isSpectatorViewer.value && !refereeBound.value)

const showCancelUnscoredButton = computed(() => canCancelUnscoredMatch({
	viewerRole: viewerRole.value,
	refereeBound: refereeBound.value,
	finishState: finishState.value,
	matchStatus: matchStatus.value,
	gameType: gameType.value,
	myScore: myScore.value,
	opponentScore: opponentScore.value,
	canFinish: canFinish.value,
	canRequestFinish: canRequestFinish.value
}))

const showUnscoredNineBallWaitHint = computed(() => (
	!isSpectatorViewer.value
	&& !refereeBound.value
	&& viewerRole.value === 'player2'
	&& finishState.value !== 'pending_confirmation'
	&& matchStatus.value !== 2
	&& matchStatus.value !== 3
	&& gameType.value === 2
	&& myScore.value === 0
	&& opponentScore.value === 0
	&& !canFinish.value
	&& !canRequestFinish.value
))

const isInlineFooterActions = computed(() => {
	if (isMatchSettled.value || isChallengeMatchFinishSlider.value || !viewerUi.value.showUndoButton) return false
	if (canConcedeSnookerFrame.value) return true
	const hasNextRoundBtn = isSnookerV2.value && viewerUi.value.showActionPanel && !currentFrameStarted.value && canStartNextSnookerFrameValue.value
	if (hasNextRoundBtn || canSettleLegacyFrame.value) return false
	const primaryActionCount = [
		viewerUi.value.showFinishButton,
		viewerUi.value.showFinishRequestButton,
		showCancelUnscoredButton.value
	].filter(Boolean).length
	return primaryActionCount === 1
})

const scoreboardSubtitle = computed(() => `${gameSubtitle.value} · ${viewerUi.value.subtitleSuffix}`)

const currentRoundText = computed(() => {
	if (gameType.value === 1 && !currentFrameStarted.value) {
		return `待开始第 ${currentRound.value} 局`
	}
	return `第 ${currentRound.value} 局`
})
const snookerTargetOptions = SNOOKER_TARGET_OPTIONS
const poolTargetOptions = POOL_TARGET_OPTIONS
const snookerFormatLabel = computed(() => getSnookerFormatLabel(snookerFormat.value, snookerTargetWins.value))
const snookerFormatHint = computed(() => getSnookerFormatHint(snookerFormat.value, snookerTargetWins.value))
const draftSnookerFormatHint = computed(() => getSnookerFormatHint(draftSnookerFormat.value, draftSnookerTargetWins.value))
const isPoolLayout = computed(() => isPoolMatchFormatGameType(gameType.value))
const isPoolMatchFormatVisible = computed(() => isPoolLayout.value && matchFormat.value && matchFormat.value !== POOL_MATCH_FORMAT_LEGACY)
const isPoolFormatEditorVisible = computed(() => isPoolMatchFormatVisible.value && canChangeMatchFormat.value && showMatchFormatEditor.value)
const poolMatchFormatLabel = computed(() => getPoolMatchFormatLabel(matchFormat.value, targetWins.value))
const draftPoolMatchFormatHint = computed(() => getPoolMatchFormatHint(draftMatchFormat.value, draftTargetWins.value))
const canFinishCurrentFreePoolMatch = computed(() => canFinishFreePoolMatch({
	format: matchFormat.value,
	myScore: myScore.value,
	opponentScore: opponentScore.value
}))
const isFreeNormalFinish = computed(() => {
	return (isSnookerV2.value && snookerFormat.value === SNOOKER_FORMAT_FREE) ||
		(isPoolMatchFormatVisible.value && matchFormat.value === POOL_MATCH_FORMAT_FREE)
})
const finishButtonLabel = computed(() => isFreeNormalFinish.value ? '结束整场对局' : '结束本场对局')
const finishRequestButtonLabel = computed(() => isFreeNormalFinish.value ? '结束整场对局' : '发起结束确认')
const canStartNextSnookerFrameValue = computed(() => canStartNextSnookerFrame({
	format: snookerFormat.value,
	targetWins: snookerTargetWins.value,
	myScore: myScore.value,
	opponentScore: opponentScore.value
}))
const canFinishCurrentFreeMatch = computed(() => canFinishFreeSnookerMatch({
	format: snookerFormat.value,
	myScore: myScore.value,
	opponentScore: opponentScore.value
}))
const isMatchSettled = computed(() => matchStatus.value === 2)
const syncStatusView = computed(() => resolveMatchSyncStatus({
	isSyncing: isSyncing.value,
	wsState: wsState.value,
	matchStatus: matchStatus.value
}))
const syncStatusText = computed(() => syncStatusView.value.text)
const readonlyPanelTitle = computed(() => {
	if (isLegacySnooker.value && canScore.value) return '旧版斯诺克已停止记分'
	if (viewerRole.value === 'spectator' || !viewerRole.value) return '当前为只读观赛'
	if (finishState.value === 'pending_confirmation') return '等待结束确认'
	return '当前为只读'
})

const readonlyPanelDesc = computed(() => {
	if (isLegacySnooker.value && canScore.value) return '可撤销上一杆，或按当前比分结束本场对局'
	if (viewerUi.value.readonlyHint) return viewerUi.value.readonlyHint
	return isSpectatorViewer.value ? '比分将随现场实时同步' : '请等待裁判完成记分操作'
})

const isReferee = computed(() => viewerRole.value === 'referee')
const isSnookerV2 = computed(() => gameType.value === 1 && snookerRulesVersion.value === 2)
// 规则版本 1 已停止新建，存量未结束的对局只保留比分展示、撤销、结算本局与结束。
const isLegacySnooker = computed(() => gameType.value === 1 && !isSnookerV2.value)
const canSettleLegacyFrame = computed(() => isLegacySnooker.value &&
	viewerUi.value.showActionPanel &&
	currentFrameStarted.value &&
	currentFrameMyScore.value !== currentFrameOpponentScore.value)
const viewerFixedActor = computed(() => isReferee.value ? 0 : (isPlayer1.value ? 1 : 2))
const snookerActorLabel = (actor) => {
	const normalizedActor = Number(actor)
	if (normalizedActor !== 1 && normalizedActor !== 2) return '待确定'
	if (isReferee.value) return normalizedActor === 1 ? '选手1' : '选手2'
	return normalizedActor === viewerFixedActor.value ? '我方' : '对手'
}
const snookerV2PhaseLabel = computed(() => getSnookerV2PhaseLabel(snookerV2State.value))
// 选手单向记分：进球只记对手，犯规只记自己，换手由下一杆推断；裁判按当前击球方逐杆记录。
const snookerShotState = computed(() => isReferee.value
	? snookerV2State.value
	: settleSnookerTurn(snookerV2State.value, viewerFixedActor.value === 1 ? 2 : 1))
const snookerFoulState = computed(() => isReferee.value
	? snookerV2State.value
	: settleSnookerTurn(snookerV2State.value, viewerFixedActor.value))
const snookerFoulActorLabel = computed(() => snookerActorLabel(snookerFoulState.value.striker))
const snookerFoulSheetTitle = computed(() => `${snookerFoulActorLabel.value}犯规`)
const snookerFoulScorerLabel = computed(() => {
	const actor = snookerFoulState.value.striker
	return actor === 1 || actor === 2 ? snookerActorLabel(actor === 1 ? 2 : 1) : '待确定'
})
const snookerDialPressing = ref(false)
const snookerDialColorsOpen = ref(false)
const snookerDialActiveBall = ref(0)
const snookerDialView = computed(() => buildSnookerDialView({
	state: snookerShotState.value,
	strikerLabel: snookerActorLabel(snookerShotState.value.striker),
	oneWay: !isReferee.value,
	waiting: isSnookerLastColorPending(snookerV2State.value, viewerFixedActor.value),
	colorsOpen: snookerDialColorsOpen.value,
	activeBall: snookerDialActiveBall.value,
	pressing: snookerDialPressing.value,
	isDarkMode: isDarkMode.value
}))
const snookerColorOptions = SNOOKER_BALLS.slice(1)
const snookerFoulResolutionOptions = computed(() => {
	const offender = snookerFoulActorLabel.value
	const incoming = snookerFoulScorerLabel.value
	return [
		{ value: 'incoming_plays', label: `${incoming}从现状击球` },
		{ value: 'offender_plays_from_left', label: `由${offender}从现状继续` },
		{ value: 'offender_replays_original', label: `复原球位，由${offender}重打` }
	]
})
const snookerFoulMinimumPenalty = computed(() => getSnookerV2MinimumPenalty(snookerFoulState.value, snookerFoulBallOnValue.value))
// 选手按住犯规按钮展开罚分扇面，只选 4～7 分；其余犯规细节只有裁判记录。
const snookerFoulOpen = ref(false)
const snookerFoulActivePenalty = ref(0)
const snookerPlayerFoulMinimum = computed(() => getSnookerV2MinimumPenalty(snookerFoulState.value, 2))
const snookerFoulFan = computed(() => buildSnookerFoulFan({
	open: snookerFoulOpen.value,
	active: snookerFoulActivePenalty.value,
	minimum: snookerPlayerFoulMinimum.value
}))
const snookerDialTip = computed(() => {
	if (!canRecordSnookerStroke.value) return getSnookerV2BallOnLabel(snookerV2State.value)
	if (snookerFoulOpen.value) return snookerFoulActivePenalty.value ? `犯规 ${snookerFoulActivePenalty.value} 分` : '滑到罚分上松手记录'
	return snookerDialView.value.tip
})
const canRespondToSnookerConcession = computed(() => {
	const pendingActor = snookerV2State.value.pendingConcessionActor
	return pendingActor > 0 && (isReferee.value || viewerFixedActor.value === (pendingActor === 1 ? 2 : 1))
})
// 斯诺克 V2 使用选手视角布局：大比分记分牌 + 彩球拨盘，次要操作收进「···」菜单。
const isSnookerV2Layout = computed(() => isSnookerV2.value)
// 九球追分、中式八球与美式九球沿用同一套记分牌：比分是整场总分或胜局数，不标击球方；记分用同一个拨盘。
const isWinDialLayout = computed(() => gameType.value === 2 || isPoolLayout.value)
const isBoardLayout = computed(() => isSnookerV2Layout.value || isWinDialLayout.value)
const boardScores = computed(() => isSnookerV2Layout.value
	? [currentFrameMyScore.value, currentFrameOpponentScore.value]
	: [myScore.value, opponentScore.value])
const isBoardSideActive = (side) => !isSnookerV2Layout.value || snookerStrikerSide.value === side
const snookerStrikerSide = computed(() => resolveSnookerStrikerSide({
	striker: snookerV2State.value.striker,
	isPlayer1: isPlayer1.value
}))
const snookerBreakRows = computed(() => buildSnookerBreakRows(snookerV2State.value.breakBalls))
const isSnookerDialVisible = computed(() => isSnookerV2Layout.value &&
	viewerUi.value.showActionPanel &&
	currentFrameStarted.value &&
	!snookerV2State.value.pendingConcessionActor &&
	!snookerV2State.value.respottedBlackPending)
const canRecordSnookerStroke = computed(() => isSnookerDialVisible.value && [1, 2].includes(snookerV2State.value.striker))
const isOpponentAtTable = computed(() => snookerV2State.value.striker !== viewerFixedActor.value)
const snookerV2Alerts = computed(() => buildSnookerV2Alerts(snookerV2State.value))
// 自由局数随时可以结束整场，只有抢 N 局制需要整场认输。
const canConcedePoolMatch = computed(() => isPoolLayout.value &&
	matchFormat.value === POOL_MATCH_FORMAT_RACE_TO &&
	viewerUi.value.showActionPanel &&
	!isMatchSettled.value)
const matchMenuOptions = computed(() => {
	if (isWinDialLayout.value) {
		return buildMatchMenuOptions({
			viewerRole: viewerRole.value,
			showInviteReferee: showInviteRefereeAction.value,
			canConcedeMatch: canConcedePoolMatch.value
		})
	}
	if (!isSnookerV2Layout.value) return []
	return buildSnookerV2MenuOptions({
		viewerRole: viewerRole.value,
		showInviteReferee: showInviteRefereeAction.value,
		canChangeFormat: canChangeSnookerFormat.value,
		canScore: viewerUi.value.showActionPanel,
		currentFrameStarted: currentFrameStarted.value,
		respottedBlackPending: snookerV2State.value.respottedBlackPending,
		pendingConcessionActor: snookerV2State.value.pendingConcessionActor
	})
})
const canOfferCurrentFrameConcession = computed(() => canOfferSnookerFrameConcession(
	snookerV2State.value,
	viewerFixedActor.value,
	currentFrameMyScore.value,
	currentFrameOpponentScore.value
))
const canConcedeSnookerFrame = computed(() => !isReferee.value && canRecordSnookerStroke.value && canOfferCurrentFrameConcession.value)
// 认输这一局后对方即达到赛制终点，整场比赛随之结束。
const isConcedingMatchPoint = computed(() => !canStartNextSnookerFrame({
	format: snookerFormat.value,
	targetWins: snookerTargetWins.value,
	myScore: myScore.value,
	opponentScore: opponentScore.value + 1
}))
const snookerRemainingPoints = computed(() => getSnookerV2RemainingPoints(snookerV2State.value))
const isSnookerOverScored = computed(() => [1, 2].some((actor) => canOfferSnookerFrameConcession(
	snookerV2State.value,
	actor,
	actor === 1 ? currentFrameMyScore.value : currentFrameOpponentScore.value,
	actor === 1 ? currentFrameOpponentScore.value : currentFrameMyScore.value
)))
const refereeActors = [1, 2]
const buildWinOptions = (uiActor) => gameType.value === 2
	? buildJiuqiuWinOptions({ viewerRole: viewerRole.value, uiActor })
	: buildPoolWinOptions({ gameType: gameType.value, viewerRole: viewerRole.value, uiActor })
const winDialOptions = computed(() => buildWinOptions(2))
const refereeWinGroups = computed(() => refereeActors.map(actor => ({
	actor,
	label: resolveScoringParticipantLabel({ viewerRole: 'referee', uiActor: actor }),
	foulScoringLabel: resolveScoringParticipantLabel({ viewerRole: 'referee', uiActor: actor === 1 ? 2 : 1 }),
	options: buildWinOptions(actor)
})))

const isWinDialVisible = computed(() => isWinDialLayout.value && viewerUi.value.showActionPanel)
// 每次记分都会加分，0:0 时没有可撤销的操作。
const hasRecordedWin = computed(() => myScore.value + opponentScore.value > 0)
const boardLastScore = computed(() => gameType.value === 2
	? resolveJiuqiuLastScore({
		lastAction: lastAction.value,
		isPlayer1: isPlayer1.value,
		labels: [viewerUi.value.leftIdentity, viewerUi.value.rightIdentity]
	})
	: resolvePoolLastWin({
		gameType: gameType.value,
		lastAction: lastAction.value,
		isPlayer1: isPlayer1.value
	}))

// 记下就会立即结算整场的一局先不提交，等滑动确认；局面一有新变化就作废。
const pendingLastFrame = ref(null)
const lastFrameWin = computed(() => isWinDialVisible.value && pendingLastFrame.value?.revision === serverRevision.value
	? pendingLastFrame.value
	: null)
const lastFrameScore = computed(() => {
	const actor = lastFrameWin.value?.actor
	return `${myScore.value + (actor === 1 ? 1 : 0)} : ${opponentScore.value + (actor === 2 ? 1 : 0)}`
})
const winButtonState = (item, actor) => ({
	'is-eight': gameType.value === 3 && item.type === 'normal',
	'is-dimmed': !!lastFrameWin.value && (lastFrameWin.value.type !== item.type || lastFrameWin.value.actor !== actor)
})
// 认输本局与记下最后一局都立即生效，用带质感的中性滑块；金色滑块仍是普通的结束对局。
const isSolidSlider = computed(() => canConcedeSnookerFrame.value || !!lastFrameWin.value)

// ========== 生命周期 ==========
onLoad((options) => {
	if (options.match_id) {
		matchId.value = parseInt(options.match_id)
	}
	if (!matchId.value) pageStatus.value = 'failed'
	if (options.game_type) {
		gameType.value = parseInt(options.game_type)
	}
	if (options.opponent_name) {
		opponentInfo.value.nickname = decodeURIComponent(options.opponent_name)
	}
	if (options.opponent_id) {
		opponentInfo.value.userId = Number(options.opponent_id) || 0
	}
	if (options.opponent_avatar) {
		opponentInfo.value.avatar = decodeURIComponent(options.opponent_avatar)
	}

	// 加载用户信息
	loadUserInfo()
})

onMounted(async () => {
	// 注册WebSocket消息处理
	wsHandlersReady = true
	isPageVisible.value = true
	if (typeof matchWS.getState === 'function') {
		wsState.value = matchWS.getState()
	}
	if (typeof matchWS.onStateChange === 'function') {
		unsubscribeWsState = matchWS.onStateChange((nextState) => {
			wsState.value = nextState
			if (nextState === 'open') {
				stopDegradedSyncPolling()
			} else {
				startDegradedSyncPolling()
			}
		})
	}
	matchWS.on(WS_MESSAGE_TYPES.SCORE_UPDATE, handleScoreUpdate)
	matchWS.on(WS_MESSAGE_TYPES.ROUND_END, handleRoundEnd)
	matchWS.on(WS_MESSAGE_TYPES.ROUND_START, handleRoundStart)
	matchWS.on(WS_MESSAGE_TYPES.MATCH_END, handleMatchEnd)
	matchWS.on(WS_MESSAGE_TYPES.MATCH_ROLE_CHANGED, handleRoleChanged)
	matchWS.on(WS_MESSAGE_TYPES.MATCH_FINISH_REQUEST, handleFinishStateUpdate)
	matchWS.on(WS_MESSAGE_TYPES.MATCH_FINISH_CONFIRM, handleFinishStateUpdate)
	matchWS.on(WS_MESSAGE_TYPES.MATCH_FINISH_DISPUTE, handleFinishStateUpdate)
	matchWS.on(WS_MESSAGE_TYPES.MATCH_FINISH_WITHDRAW, handleFinishStateUpdate)
	matchWS.on(WS_MESSAGE_TYPES.MATCH_FINISH_EXPIRED, handleFinishStateUpdate)
	matchWS.on(WS_MESSAGE_TYPES.MATCH_FINISH_TIMEOUT, handleFinishStateUpdate)
	matchWS.on(WS_MESSAGE_TYPES.SYNC, handleSync)

	const canStayOnPlayingPage = await loadMatchInfo()
	if (canStayOnPlayingPage && isPageReady.value) {
		connectWebSocket()
	}
})

onShow(() => {
	isPageVisible.value = true
	// 仅微信小程序提供；其他端没有这个接口，保持滑动操作。
	uni.checkIsOpenAccessibility?.({ success: ({ open }) => { isScreenReaderOn.value = Boolean(open) } })
	matchWS.setTargetActive(true)
	if (wsHandlersReady && matchId.value) {
		resumeMatchIfStillActive()
	}
	if (wsState.value !== 'open') {
		startDegradedSyncPolling()
	}
})

onHide(() => {
	matchWS.setTargetActive(false)
	isPageVisible.value = false
	stopDegradedSyncPolling()
})

const resumeMatchIfStillActive = async () => {
	const canStayOnPlayingPage = await loadMatchInfo()
	if (!canStayOnPlayingPage || isLeavingPlayingPage.value || !isPageReady.value) {
		return
	}

	if (wsHandlersReady && matchId.value) {
		if (matchWS.isConnected()) {
			matchWS.requestSync()
		} else {
			connectWebSocket()
		}
	}
}

onUnmounted(() => {
	wsHandlersReady = false
	isPageVisible.value = false
	stopDegradedSyncPolling()
	if (typeof unsubscribeWsState === 'function') {
		unsubscribeWsState()
		unsubscribeWsState = null
	}
	matchWS.off(WS_MESSAGE_TYPES.SCORE_UPDATE, handleScoreUpdate)
	matchWS.off(WS_MESSAGE_TYPES.ROUND_END, handleRoundEnd)
	matchWS.off(WS_MESSAGE_TYPES.ROUND_START, handleRoundStart)
	matchWS.off(WS_MESSAGE_TYPES.MATCH_END, handleMatchEnd)
	matchWS.off(WS_MESSAGE_TYPES.MATCH_ROLE_CHANGED, handleRoleChanged)
	matchWS.off(WS_MESSAGE_TYPES.MATCH_FINISH_REQUEST, handleFinishStateUpdate)
	matchWS.off(WS_MESSAGE_TYPES.MATCH_FINISH_CONFIRM, handleFinishStateUpdate)
	matchWS.off(WS_MESSAGE_TYPES.MATCH_FINISH_DISPUTE, handleFinishStateUpdate)
	matchWS.off(WS_MESSAGE_TYPES.MATCH_FINISH_WITHDRAW, handleFinishStateUpdate)
	matchWS.off(WS_MESSAGE_TYPES.MATCH_FINISH_EXPIRED, handleFinishStateUpdate)
	matchWS.off(WS_MESSAGE_TYPES.MATCH_FINISH_TIMEOUT, handleFinishStateUpdate)
	clearFinishCountdownTimers()
	clearConcedeUndo()
	matchWS.off(WS_MESSAGE_TYPES.SYNC, handleSync)
	// 断开WebSocket
	matchWS.disconnect()
})

// ========== 方法 ==========

/**
 * 加载用户信息
 */
const loadUserInfo = () => {
	if (userStore.userInfo) {
		myInfo.value = {
			userId: userStore.userInfo.id || 0,
			nickname: userStore.userInfo.nickname || '我',
			avatar: userStore.userInfo.avatar,
			winRate: 0, // 将由 loadMatchInfo 从API获取
			maxScore: 0
		}
	}
}

const applyViewerCapabilities = (payload = {}) => {
	if (typeof payload.viewer_role === 'string' && payload.viewer_role) {
		viewerRole.value = payload.viewer_role
	}
	if (typeof payload.referee_bound === 'boolean') {
		refereeBound.value = payload.referee_bound
		if (payload.referee_bound) {
			showRefereeQrModal.value = false
		}
	}
	if (payload.referee_user_id !== undefined) {
		refereeUserId.value = Number(payload.referee_user_id || 0)
	}
	if (payload.referee_name !== undefined) {
		refereeName.value = payload.referee_name || ''
	}
	if (payload.referee_avatar !== undefined) {
		refereeAvatar.value = payload.referee_avatar || ''
	}
	if (typeof payload.can_score === 'boolean') {
		canScore.value = payload.can_score
	}
	if (typeof payload.can_undo === 'boolean') {
		canUndo.value = payload.can_undo
	}
	if (typeof payload.can_finish === 'boolean') {
		canFinish.value = payload.can_finish
	}
	if (typeof payload.can_request_finish === 'boolean') {
		canRequestFinish.value = payload.can_request_finish
	}
	if (typeof payload.can_confirm_finish === 'boolean') {
		canConfirmFinish.value = payload.can_confirm_finish
	}
	if (typeof payload.can_dispute_finish === 'boolean') {
		canDisputeFinish.value = payload.can_dispute_finish
	}
	if (typeof payload.can_withdraw_finish === 'boolean') {
		canWithdrawFinish.value = payload.can_withdraw_finish
	}
	if (typeof payload.finish_state === 'string') {
		finishState.value = payload.finish_state || 'none'
	}
	if (payload.finish_requested_by !== undefined) {
		finishRequestedBy.value = Number(payload.finish_requested_by || 0)
	}
	if (payload.finish_request_remaining_seconds !== undefined) {
		finishCountdownAnchor.value = createFinishCountdownAnchor(payload.finish_request_remaining_seconds, Date.now())
		finishCountdownNow.value = Date.now()
	}
	if (payload.last_action !== undefined) {
		lastAction.value = payload.last_action || null
	}
	if (typeof payload.can_change_snooker_format === 'boolean') {
		canChangeSnookerFormat.value = payload.can_change_snooker_format
		if (!canChangeSnookerFormat.value) showSnookerFormatEditor.value = false
	}
	if (typeof payload.can_change_match_format === 'boolean') {
		canChangeMatchFormat.value = payload.can_change_match_format
		if (!canChangeMatchFormat.value) showMatchFormatEditor.value = false
	}
}

const handleRetryLoad = () => {
	if (!matchId.value) return
	pageStatus.value = 'loading'
	resumeMatchIfStillActive()
}

// 只影响首次加载：页面已展示后，刷新失败继续保留现有比分。
const markLoadFailed = () => {
	if (!isPageReady.value) pageStatus.value = 'failed'
}

/**
 * 加载对局信息
 */
const loadMatchInfo = async () => {
	if (!matchId.value) return
	
	try {
		const res = await getMatchDetail({ match_id: matchId.value })
			if (res.match) {
				// 设置视角标识
				isPlayer1.value = res.match.is_player1
				if (res.match.challenge_id !== undefined) {
					challengeId.value = Number(res.match.challenge_id) || 0
				}
				applyViewerCapabilities(res.match)
				updateServerRevision(res.match.server_revision)
				
				// 设置分数（API已根据视角返回正确的分数）
				myScore.value = res.match.my_score
			opponentScore.value = res.match.opponent_score
			
			pageLog('加载到对局详情', {
				matchId: matchId.value,
				isPlayer1: res.match.is_player1,
				gameType: res.match.game_type,
				myScore: res.match.my_score,
				opponentScore: res.match.opponent_score,
				currentFrameMyScore: res.match.current_frame_my_score,
				currentFrameOpponentScore: res.match.current_frame_opponent_score,
				redBallCount: res.match.red_ball_count
			})
			
			// 设置我的信息（使用API返回的胜率和单杆最高分）
			myInfo.value = {
				userId: Number(res.match.my_user_id || res.match.my_id || userStore.userInfo?.id || 0),
				nickname: res.match.my_name || '我',
				avatar: res.match.my_avatar || '',
				vipLevel: res.match.my_vip_level || 0,
				rankLevel: res.match.my_rank_level || 0,
				winRate: Math.round(res.match.my_win_rate || 0),
				maxScore: res.match.my_max_score || 0
			}
			
			// 设置对手信息（使用API返回的胜率和单杆最高分）
			opponentInfo.value = {
				userId: Number(res.match.opponent_id || opponentInfo.value.userId || 0),
				nickname: res.match.opponent_name || '对手',
				avatar: res.match.opponent_avatar || '',
				vipLevel: res.match.opponent_vip_level || 0,
				rankLevel: res.match.opponent_rank_level || 0,
				winRate: Math.round(res.match.opponent_win_rate || 0),
				maxScore: res.match.opponent_max_score || 0
			}
			
			// 设置游戏类型
			if (res.match.game_type) {
				gameType.value = res.match.game_type
			}
			if (res.match.match_mode) {
				matchMode.value = res.match.match_mode
			}
			if (typeof res.match.status === 'number') {
				matchStatus.value = res.match.status
			}
			currentFrameStarted.value = !!res.match.current_frame_started
			currentFrameMyScore.value = res.match.current_frame_my_score || 0
			currentFrameOpponentScore.value = res.match.current_frame_opponent_score || 0
			applySnookerRoundState(res.match)
			applyPoolMatchFormatState(res.match)
		}

		const currentRes = await getCurrentMatch().catch(() => null)
		const currentMatchId = currentRes?.success ? currentRes.match?.id || 0 : undefined
		if (shouldLeavePlayingPage({
			pageMatchId: matchId.value,
			detailStatus: res?.match?.status,
			currentMatchId
		})) {
			pageLog('检测到对局已结束或当前对局已切换，返回对局记录页', {
				matchId: matchId.value,
				detailStatus: res?.match?.status,
				currentMatchId
			})
			redirectToMatchHistory()
			return false
		}

			if (currentRes?.success && currentRes.match && currentRes.match.id === matchId.value) {
				updateServerRevision(currentRes.match.server_revision)
				currentRound.value = currentRes.match.current_round || currentRound.value
				applyPoolMatchFormatState(currentRes.match)
			}
		if (res?.match) pageStatus.value = 'ready'
		else markLoadFailed()
	} catch (error) {
		console.error('[MatchPlaying] 加载对局信息失败', { matchId: matchId.value, error })
		markLoadFailed()
	}

	return true
}

const redirectToMatchHistory = () => {
	if (isLeavingPlayingPage.value) return
	isLeavingPlayingPage.value = true
	matchWS.disconnect()
	if (isSpectatorViewer.value) {
		uni.navigateBack({
			fail: () => {
				isLeavingPlayingPage.value = false
				uni.switchTab({
					url: '/pages/index/index',
					fail: () => {
						uni.reLaunch({ url: '/pages/index/index' })
					}
				})
			}
		})
		return
	}
	uni.switchTab({
		url: getMatchHistoryTabUrl(),
		success: () => {
			setTimeout(() => {
				uni.navigateTo({
					url: getMatchHistoryPageUrl(),
					fail: () => {
						isLeavingPlayingPage.value = false
					}
				})
			}, 120)
		},
		fail: () => {
			isLeavingPlayingPage.value = false
			uni.reLaunch({
				url: getMatchHistoryPageUrl()
			})
		}
	})
}

/**
 * 连接WebSocket
 */
const connectWebSocket = async () => {
	if (!matchId.value || isMatchSettled.value) return
	
	try {
		await matchWS.connect(matchId.value)
		stopDegradedSyncPolling()
		pageLog('WebSocket连接成功', { matchId: matchId.value })
	} catch (error) {
		console.error('[MatchPlaying] WebSocket连接失败', { matchId: matchId.value, error })
		startDegradedSyncPolling()
	}
}

const stopDegradedSyncPolling = () => {
	if (degradedSyncTimer) {
		clearInterval(degradedSyncTimer)
		degradedSyncTimer = null
	}
}

const syncMatchSnapshotSilently = async () => {
	if (!matchId.value || degradedSyncInFlight || isSyncing.value || isLeavingPlayingPage.value || isMatchSettled.value) return
	degradedSyncInFlight = true
	try {
		const res = await getMatchDetail({ match_id: matchId.value })
		if (!res?.match || isLeavingPlayingPage.value) return
		applyMatchSnapshot(res.match)
		if (handleSettledIfNeeded(res.match)) return
		handleCancelledIfNeeded(res.match)
	} catch (_) {
	} finally {
		degradedSyncInFlight = false
	}
}

const startDegradedSyncPolling = () => {
	if (degradedSyncTimer || !isPageReady.value || !isPageVisible.value || !wsHandlersReady || isMatchSettled.value) return
	degradedSyncTimer = setInterval(() => {
		if (!isPageVisible.value || isMatchSettled.value || matchWS.isConnected()) {
			stopDegradedSyncPolling()
			return
		}
		syncMatchSnapshotSilently()
	}, 5000)
}

const handleRetryRealtimeSync = async () => {
	if (!syncStatusView.value.canRetry || !matchId.value) return
	await syncMatchSnapshotSilently()
	if (!isMatchSettled.value) {
		connectWebSocket()
	}
}

const openRefereeQrModal = async () => {
	if (!matchId.value || refereeBound.value || viewerRole.value === 'referee') return

	showRefereeQrModal.value = true
	refereeQrcodeLoading.value = true
	refereeQrcodeContent.value = ''
	refereeQrcodeError.value = ''
	try {
		const res = await getMatchRefereeQRCode({ match_id: matchId.value })
		if (res?.success && res.qrcode_data) {
			refereeQrcodeContent.value = res.qrcode_data
			refereeQrcodeLoading.value = false
			await waitForQRCodeCanvasReady(nextTick)
			if (!showRefereeQrModal.value || !refereeQrcodeContent.value) return
			renderLocalQRCode({
				canvasId: 'match-referee-qrcode',
				content: refereeQrcodeContent.value,
				size: 240,
				uniApi: uni
			})
			return
		}
		refereeQrcodeError.value = res?.message || '生成裁判码失败'
		uni.showToast({ title: res?.message || '生成裁判码失败', icon: 'none' })
	} catch (error) {
		console.error('[MatchPlaying] 生成本地裁判码失败', error)
		refereeQrcodeContent.value = ''
		refereeQrcodeError.value = '生成裁判码失败，请点击刷新'
		uni.showToast({ title: '生成裁判码失败', icon: 'none' })
	} finally {
		refereeQrcodeLoading.value = false
	}
}

const closeRefereeQrModal = () => {
	showRefereeQrModal.value = false
	refereeQrcodeContent.value = ''
	refereeQrcodeError.value = ''
}

const ensureViewerCapability = (allowed, message) => {
	if (allowed) return true
	uni.showToast({
		title: message || viewerUi.value.readonlyHint || '当前由裁判负责记分',
		icon: 'none'
	})
	return false
}

const applyServerScores = (player1Score, player2Score) => {
	if (isPlayer1.value) {
		myScore.value = player1Score
		opponentScore.value = player2Score
	} else {
		myScore.value = player2Score
		opponentScore.value = player1Score
	}
}

const applyServerCurrentFrameScores = (player1Score, player2Score) => {
	if (isPlayer1.value) {
		currentFrameMyScore.value = player1Score || 0
		currentFrameOpponentScore.value = player2Score || 0
	} else {
		currentFrameMyScore.value = player2Score || 0
		currentFrameOpponentScore.value = player1Score || 0
	}
}

const applySnookerRoundState = (payload = {}) => {
	updateServerRevision(payload.server_revision ?? payload.revision)
	if (payload.snooker_rules_version !== undefined) {
		snookerRulesVersion.value = isSnookerRulesV2(payload) ? 2 : Number(payload.snooker_rules_version || 0)
		const legacyBestOfFrames = Number(payload.best_of_frames || 0)
		const normalizedFormat = normalizeSnookerMatchFormat({
			snooker_format: payload.snooker_format || (legacyBestOfFrames > 0 ? SNOOKER_FORMAT_RACE_TO : SNOOKER_FORMAT_FREE),
			snooker_target_wins: payload.snooker_target_wins || (legacyBestOfFrames > 0 ? Math.floor(legacyBestOfFrames / 2) + 1 : 0)
		})
		snookerFormat.value = normalizedFormat.format
		snookerTargetWins.value = normalizedFormat.targetWins
		if (typeof payload.can_change_snooker_format === 'boolean') {
			canChangeSnookerFormat.value = payload.can_change_snooker_format
		}
		snookerV2State.value = normalizeSnookerV2State(payload)
		if (snookerRulesVersion.value === 2) {
			const target = snookerBallOnValue(snookerFoulState.value)
			snookerFoulBallOnValue.value = target >= 2 ? target : 2
			snookerFoulPenalty.value = getSnookerV2MinimumPenalty(snookerFoulState.value, snookerFoulBallOnValue.value)
			snookerFoulRedsRemoved.value = 0
			if (!canRecordSnookerStroke.value || !snookerV2State.value.currentFrameStarted || ['ended', 'respotted_black_pending'].includes(snookerV2State.value.phase)) {
				showSnookerFoulEditor.value = false
			}
		}
	}
}

const applyPoolMatchFormatState = (payload = {}) => {
	if (!isPoolMatchFormatGameType(payload.game_type ?? gameType.value)) {
		matchFormat.value = ''
		targetWins.value = 0
		canChangeMatchFormat.value = false
		showMatchFormatEditor.value = false
		return
	}
	if (payload.match_format !== undefined || payload.target_wins !== undefined) {
		const normalizedFormat = normalizePoolMatchFormat(payload)
		matchFormat.value = normalizedFormat.format
		targetWins.value = normalizedFormat.targetWins
	}
	if (typeof payload.can_change_match_format === 'boolean') {
		canChangeMatchFormat.value = payload.can_change_match_format
		if (!canChangeMatchFormat.value) showMatchFormatEditor.value = false
	}
}

const toggleSnookerFormatEditor = () => {
	if (!canChangeSnookerFormat.value || snookerFormatSaving.value) return
	showSnookerFormatEditor.value = !showSnookerFormatEditor.value
	if (!showSnookerFormatEditor.value) return
	draftSnookerFormat.value = snookerFormat.value
	draftSnookerTargetWins.value = snookerTargetWins.value || 3
	snookerFormatError.value = ''
}

const selectSnookerFormatMode = (format) => {
	draftSnookerFormat.value = format === SNOOKER_FORMAT_RACE_TO
		? SNOOKER_FORMAT_RACE_TO
		: SNOOKER_FORMAT_FREE
	snookerFormatError.value = ''
}

const handleSnookerTargetChange = ({ detail }) => {
	draftSnookerTargetWins.value = SNOOKER_TARGET_OPTIONS[Number(detail?.value?.[0]) || 0] || 1
}

const saveSnookerFormat = async () => {
	if (!matchId.value || !canChangeSnookerFormat.value || snookerFormatSaving.value) return
	snookerFormatSaving.value = true
	snookerFormatError.value = ''
	try {
		const res = await updateSnookerFormat({
			match_id: matchId.value,
			snooker_format: draftSnookerFormat.value,
			snooker_target_wins: draftSnookerFormat.value === SNOOKER_FORMAT_RACE_TO ? draftSnookerTargetWins.value : 0,
			base_revision: serverRevision.value
		})
		if (res?.snapshot) applyMatchSnapshot(res.snapshot)
		else if (!res?.success) await loadMatchInfo()
		if (!res?.success) {
			snookerFormatError.value = res?.message || '赛制保存失败，请重试'
			return
		}
		showSnookerFormatEditor.value = false
		uni.showToast({ title: '赛制已更新', icon: 'none' })
	} catch (error) {
		console.error('[MatchPlaying] 更新斯诺克赛制失败', { matchId: matchId.value, error })
		snookerFormatError.value = '赛制保存失败，请重试'
	} finally {
		snookerFormatSaving.value = false
	}
}

const toggleMatchFormatEditor = () => {
	if (!canChangeMatchFormat.value || matchFormatSaving.value) return
	cancelLastFrame()
	showMatchFormatEditor.value = !showMatchFormatEditor.value
	if (!showMatchFormatEditor.value) return
	draftMatchFormat.value = matchFormat.value === POOL_MATCH_FORMAT_RACE_TO
		? POOL_MATCH_FORMAT_RACE_TO
		: POOL_MATCH_FORMAT_FREE
	draftTargetWins.value = targetWins.value || 10
	matchFormatError.value = ''
}

const selectMatchFormatMode = (format) => {
	draftMatchFormat.value = format === POOL_MATCH_FORMAT_RACE_TO
		? POOL_MATCH_FORMAT_RACE_TO
		: POOL_MATCH_FORMAT_FREE
	matchFormatError.value = ''
}

const handleMatchTargetChange = ({ detail }) => {
	draftTargetWins.value = POOL_TARGET_OPTIONS[Number(detail?.value?.[0]) || 0] || 1
}

const saveMatchFormat = async () => {
	if (!matchId.value || !canChangeMatchFormat.value || matchFormatSaving.value) return
	matchFormatSaving.value = true
	matchFormatError.value = ''
	try {
		const res = await updateMatchFormat({
			match_id: matchId.value,
			match_format: draftMatchFormat.value,
			target_wins: draftMatchFormat.value === POOL_MATCH_FORMAT_RACE_TO ? draftTargetWins.value : 0,
			base_revision: serverRevision.value
		})
		if (res?.snapshot) applyMatchSnapshot(res.snapshot)
		else if (!res?.success) await loadMatchInfo()
		if (!res?.success) {
			matchFormatError.value = res?.message || '赛制保存失败，请重试'
			return
		}
		showMatchFormatEditor.value = false
	} catch (error) {
		console.error('[MatchPlaying] 更新逐局赛制失败', { matchId: matchId.value, error })
		matchFormatError.value = '赛制保存失败，请重试'
	} finally {
		matchFormatSaving.value = false
	}
}

// ========== 滑动结束（约球比赛） ==========
// 约球比赛统一用滑块：练习松手即结束；排位松手发起30秒结束确认，滑动本身即确认，不再弹窗。
const isChallengeMatchFinishSlider = computed(() => challengeId.value > 0 &&
	finishState.value !== 'pending_confirmation' &&
	(viewerUi.value.showFinishButton || viewerUi.value.showFinishRequestButton))
// 点按滑块时说明将执行的操作和后果，顺序与 executeSlideCommit 一致。
const slideTapAction = computed(() => {
	if (showFinishConfirmDialog.value) return { title: '确认结束对局', content: finishConfirmView.value.desc }
	if (lastFrameWin.value) return { title: `结束对局 ${lastFrameScore.value}`, content: '结束后立即结算，不能撤销。' }
	if (canConcedeSnookerFrame.value) {
		return isConcedingMatchPoint.value
			? { title: '认输，结束比赛', content: '本局判给对手，本场比赛随即结束。' }
			: { title: '认输本局', content: '本局判给对手，直接开始下一局。' }
	}
	if (canRequestFinish.value) return { title: '发起结束', content: '对方确认后结束；超时无人处理，则按当前比分自动结束。' }
	return { title: '结束对局', content: '按当前比分结束，无需对方确认。' }
})
const finishSliderAriaLabel = computed(() => {
	if (isScreenReaderOn.value) return slideTapAction.value.title
	if (lastFrameWin.value) return `滑动结束 ${lastFrameScore.value}`
	if (canConcedeSnookerFrame.value) return isConcedingMatchPoint.value ? '右滑认输，结束比赛' : '右滑认输本局'
	return canRequestFinish.value ? '向右滑动发起结束' : '向右滑动结束对局'
})
const finishSliderLabel = computed(() => `${finishSliderAriaLabel.value} ››`)
const finishSlideNote = computed(() => buildFinishSlideNote({
	ranked: canRequestFinish.value,
	opponentName: opponentInfo.value?.nickname,
	myScore: myScore.value,
	opponentScore: opponentScore.value
}))

// ========== 排位30秒结束确认 ==========
const finishCountdownAnchor = ref(null)
const finishCountdownNow = ref(Date.now())
const finishActionBusy = ref(false)
let finishCountdownTimer = null
let finishSettleTimer = null
const finishSecondsLeft = computed(() => finishCountdownSecondsLeft(finishCountdownAnchor.value, finishCountdownNow.value))
const finishConfirmView = computed(() => resolveFinishConfirmView({
	finishState: finishState.value,
	secondsLeft: finishSecondsLeft.value,
	isRequester: finishRequestedBy.value > 0 && finishRequestedBy.value === Number(userStore.userId),
	opponentName: opponentInfo.value?.nickname,
	myScore: myScore.value,
	opponentScore: opponentScore.value,
	canWithdrawFinish: canWithdrawFinish.value,
	canConfirmFinish: canConfirmFinish.value,
	canDisputeFinish: canDisputeFinish.value,
	viewerRole: viewerRole.value
}))
const showFinishConfirmDialog = computed(() => finishConfirmView.value.visible && finishConfirmView.value.role === 'responder' && !finishConfirmView.value.finishing)
const showFinishConfirmPanel = computed(() => finishConfirmView.value.visible && !showFinishConfirmDialog.value)

const clearFinishCountdownTimers = () => {
	if (finishCountdownTimer) clearInterval(finishCountdownTimer)
	if (finishSettleTimer) clearTimeout(finishSettleTimer)
	finishCountdownTimer = null
	finishSettleTimer = null
}

// 局面推进后，旧局面上展开的彩球和犯规弹层不再适用。
watch(() => [snookerV2State.value.striker, snookerV2State.value.ballOn, snookerV2State.value.redsRemaining].join(), () => {
	closeSnookerDialColors()
	closeSnookerFoulFan()
	showSnookerFoulEditor.value = false
})

// 拖动途中局面变化让滑块消失时，下一次出现仍从起点开始。
watch(isSolidSlider, (visible) => {
	if (!visible) resetSlide()
})

watch(finishState, (state) => {
	clearFinishCountdownTimers()
	if (state !== 'pending_confirmation') return
	finishCountdownNow.value = Date.now()
	finishCountdownTimer = setInterval(() => {
		finishCountdownNow.value = Date.now()
	}, 1000)
})

// 倒计时归零后等待服务端按冻结比分结束；若数秒内未收到结束消息，则回源读取权威状态。
watch(finishSecondsLeft, (left) => {
	if (left > 0 || finishState.value !== 'pending_confirmation' || finishSettleTimer) return
	finishSettleTimer = setTimeout(() => {
		finishSettleTimer = null
		if (finishState.value === 'pending_confirmation' && !isLeavingPlayingPage.value) {
			loadMatchInfo()
		}
	}, FINISH_SETTLE_GRACE_MS)
})
const slideTrackMaxPx = ref(0)
const slideThumbOffsetPx = computed(() => Math.round(slideProgressRatio.value * slideTrackMaxPx.value))

const resetSlide = () => {
	slideProgressRatio.value = 0
	slideDragging.value = false
}

const commitSlide = () => {
	if (slideCommitted.value) return
	slideCommitted.value = true
	executeSlideCommit().finally(() => {
		slideCommitted.value = false
		slideProgressRatio.value = 0
		slideDragging.value = false
	})
}

const measureSlideTrack = () => {
	// 轨道与滑块一次排队、一次执行；同一条件查询链上嵌套 exec 会反复回调自身。
	const query = uni.createSelectorQuery()
	query.select('.finish-slider').boundingClientRect()
	query.select('.finish-slider-thumb').boundingClientRect()
	query.exec((results) => {
		const [trackRect, thumbRect] = results || []
		if (!trackRect || !thumbRect || !trackRect.width || !thumbRect.width) return
		// 滑块嵌在轨道里时四周留有等宽的边，可拖动距离要减去左右两边。
		const inset = thumbRect.top - trackRect.top
		slideTrackMaxPx.value = Math.max(trackRect.width - thumbRect.width - inset * 2, 1)
	})
}

const updateSlideFromX = (clientX) => {
	if (slideTrackMaxPx.value <= 0) {
		measureSlideTrack()
		return
	}
	// 进度 = 手指自起点位移 / 可拖动距离；只有从滑块起点开始拖动才可能到达终点。
	const progress = slideProgress(clientX - slideDragStartX.value, slideTrackMaxPx.value)
	// 滑到底时震动一次，提示松手即生效。
	if (isSolidSlider.value && isSlideComplete(progress, 1) && !isSlideComplete(slideProgressRatio.value, 1)) {
		vibrateSnookerDial('medium')
	}
	slideProgressRatio.value = progress
}

const slideDragStartX = ref(0)

const handleSlideTouchStart = (event) => {
	const touch = event?.touches?.[0] || event?.changedTouches?.[0]
	if (!touch) return
	// 按住滑块时轻震一下，让手指知道已经抓住了。
	if (isSolidSlider.value) vibrateSnookerDial('light')
	slideDragStartX.value = touch.clientX
	slideDragging.value = true
	measureSlideTrack()
}
const handleSlideTouchMove = (event) => {
	if (!slideDragging.value) return
	const touch = event?.touches?.[0] || event?.changedTouches?.[0]
	if (!touch) return
	updateSlideFromX(touch.clientX)
}
const handleSlideTouchEnd = () => {
	if (!slideDragging.value) return
	slideDragging.value = false
	if (shouldCommitOnRelease(slideProgressRatio.value, 1)) {
		commitSlide()
	} else {
		slideProgressRatio.value = 0
	}
}
const handleSlideTouchCancel = () => resetSlide()

let slideMouseActive = false
const handleSlideMouseDown = (event) => {
	if (slideMouseActive) return
	if (typeof document === 'undefined') return
	slideMouseActive = true
	slideDragStartX.value = event.clientX
	slideDragging.value = true
	measureSlideTrack()
	const move = (moveEvent) => {
		updateSlideFromX(moveEvent.clientX)
	}
	const up = (upEvent) => {
		document.removeEventListener('mousemove', move)
		document.removeEventListener('mouseup', up)
		slideMouseActive = false
		slideDragging.value = false
		if (shouldCommitOnRelease(slideProgressRatio.value, 1)) {
			commitSlide()
		} else {
			slideProgressRatio.value = 0
		}
	}
	document.addEventListener('mousemove', move)
	document.addEventListener('mouseup', up)
}

const handleSlideKeydown = (event) => {
	const key = event?.key || ''
	if (isSlideFinishKey(key)) {
		slideProgressRatio.value = 1
		commitSlide()
	} else if (isSlideResetKey(key)) {
		resetSlide()
	}
}

// 读屏开启时点按滑块等同滑到底，先说明后果再确认；确认期间局面或操作有变化则不提交。
const handleSlideTap = () => {
	if (!isScreenReaderOn.value || slideCommitted.value) return
	const { title, content } = slideTapAction.value
	const revision = serverRevision.value
	uni.showModal({
		title,
		content,
		success: ({ confirm }) => {
			if (!confirm) return
			if (revision !== serverRevision.value || title !== slideTapAction.value.title) {
				uni.showToast({ title: '局面已更新，请重试', icon: 'none' })
				return
			}
			commitSlide()
		}
	})
}

// 同一时刻只有一个滑块：确认弹窗里的滑块确认结束；底部滑块记下最后一局、在对方超分时认输本局，局间对排位发起确认、对练习直接结束。
const executeSlideCommit = async () => {
	if (showFinishConfirmDialog.value && finishConfirmView.value.showConfirm) {
		await handleConfirmFinish()
		return
	}
	if (lastFrameWin.value) {
		const { type, score, actor } = lastFrameWin.value
		await handleOpponentWin(type, score, actor)
		return
	}
	if (canConcedeSnookerFrame.value) {
		await concedeSnookerFrame()
		return
	}
	if (canRequestFinish.value) {
		await executeChallengeSlideRequest()
		return
	}
	await executeChallengeSlideFinish()
}

const executeChallengeSlideRequest = async () => {
	if (isPoolMatchFormatVisible.value && matchFormat.value === POOL_MATCH_FORMAT_FREE && !canFinishCurrentFreePoolMatch.value) return
	if (!ensureViewerCapability(canRequestFinish.value, '当前无法发起结束确认')) return
	await submitFinishAction(requestFinishMatch, '已发起结束，等待对方确认', '发起结束失败')
}

const executeChallengeSlideFinish = async () => {
	if (gameType.value === 1) {
		const finishAction = resolveSnookerFinishMatchAction({
			currentFrameStarted: currentFrameStarted.value,
			myFrameScore: currentFrameMyScore.value,
			opponentFrameScore: currentFrameOpponentScore.value
		})
		if (finishAction.action === 'blocked') {
			uni.showToast({ title: finishAction.message, icon: 'none' })
			return
		}
		if (finishAction.action === 'settle_and_finish_match') {
			await executeFinishMatch(finishAction)
			return
		}
	}
	await executeFinishMatch({ action: 'finish_match' })
}

const applyMatchSnapshot = (snapshot = {}) => {
	if (!isUsableMatchSnapshot(snapshot, matchId.value)) {
		return
	}
	if (snapshot.challenge_id !== undefined) {
		challengeId.value = Number(snapshot.challenge_id) || 0
	}
	applyViewerCapabilities(snapshot)
	if (snapshot.match_mode) matchMode.value = snapshot.match_mode
	if (typeof snapshot.status === 'number') {
		matchStatus.value = snapshot.status
	}
	updateServerRevision(snapshot.server_revision)
	if (typeof snapshot.my_score === 'number') {
		myScore.value = snapshot.my_score
	}
	if (typeof snapshot.opponent_score === 'number') {
		opponentScore.value = snapshot.opponent_score
	}
	if (typeof snapshot.current_frame_started === 'boolean') {
		currentFrameStarted.value = snapshot.current_frame_started
	}
	if (typeof snapshot.current_frame_my_score === 'number') {
		currentFrameMyScore.value = snapshot.current_frame_my_score
	}
	if (typeof snapshot.current_frame_opponent_score === 'number') {
		currentFrameOpponentScore.value = snapshot.current_frame_opponent_score
	}
	if (typeof snapshot.current_round === 'number' && snapshot.current_round > 0) {
		currentRound.value = snapshot.current_round
	}
	applySnookerRoundState(snapshot)
	applyPoolMatchFormatState(snapshot)
}

const applyWriteResponse = (payload = {}) => {
	if (isUsableMatchSnapshot(payload?.snapshot, matchId.value)) {
		applyMatchSnapshot(payload.snapshot)
		return
	}
	// 无有效权威快照的业务拒绝响应不得用缺省/零值字段覆盖本地权限与比分。
	if (payload?.success === false && payload?.accepted !== true) {
		return
	}
	applyViewerCapabilities(payload)
	if (typeof payload?.status === 'number') {
		matchStatus.value = payload.status
	}
	updateServerRevision(payload?.server_revision)
	if (typeof payload?.my_score === 'number') {
		myScore.value = payload.my_score
	}
	if (typeof payload?.opponent_score === 'number') {
		opponentScore.value = payload.opponent_score
	}
	if (typeof payload?.current_frame_started === 'boolean') {
		currentFrameStarted.value = payload.current_frame_started
	}
	if (typeof payload?.current_frame_my_score === 'number') {
		currentFrameMyScore.value = payload.current_frame_my_score
	}
	if (typeof payload?.current_frame_opponent_score === 'number') {
		currentFrameOpponentScore.value = payload.current_frame_opponent_score
	}
	applySnookerRoundState(payload)
}

const invalidateRankAfterSettlement = (payload = {}) => {
	const snapshot = payload?.snapshot || payload
	if (snapshot?.match_mode) matchMode.value = snapshot.match_mode
	if (shouldInvalidateRankAfterSettlement({
		isParticipant: viewerRole.value === 'player1' || viewerRole.value === 'player2',
		matchMode: matchMode.value,
		status: snapshot?.status ?? payload?.status,
		result: snapshot?.result ?? payload?.result,
		player1Score: payload?.player1_score,
		player2Score: payload?.player2_score,
		myScore: snapshot?.my_score ?? payload?.my_score ?? myScore.value,
		opponentScore: snapshot?.opponent_score ?? payload?.opponent_score ?? opponentScore.value
	})) {
		rankStore.invalidate({
			userId: userStore.userId,
			authGeneration: userStore.authGeneration
		})
	}
}

const getMatchResultUrl = () => (
	isSpectatorViewer.value
		? `/subPages/match/matchDetail?match_id=${matchId.value}&mode=spectate`
		: `/subPages/match/matchResult?match_id=${matchId.value}`
)

const navigateToResultOnce = () => {
	if (!consumeResultNavigationGuard(resultNavigationState)) return
	stopDegradedSyncPolling()
	const url = getMatchResultUrl()
	pageLog('跳转对局结果页', { matchId: matchId.value, url })
	uni.navigateTo({
		url,
		fail: () => {
			// 允许用户通过底部「查看本场战报」兜底按钮再次进入战报页。
			resultNavigationState.hasNavigatedToResult = false
		}
	})
}

const openMatchResult = () => {
	if (!matchId.value) return
	uni.navigateTo({
		url: getMatchResultUrl()
	})
}

const handleExitSettledMatch = () => {
	matchWS.disconnect()
	uni.switchTab({
		url: '/pages/index/index',
		fail: () => {
			uni.reLaunch({ url: '/pages/index/index' })
		}
	})
}

const handleSettledIfNeeded = (payload = {}) => {
	const snapshot = payload?.snapshot || payload
	const nextStatus = Number(snapshot?.status ?? payload?.status)
	if (nextStatus !== 2) return false
	matchStatus.value = 2
	stopDegradedSyncPolling()
	invalidateRankAfterSettlement(payload)
	activityStore.markDirty()
	navigateToResultOnce()
	return true
}

const handleCancelledIfNeeded = (payload = {}) => {
	const snapshot = payload?.snapshot || payload
	const nextStatus = Number(snapshot?.status ?? payload?.status)
	if (nextStatus !== 3) return false
	matchStatus.value = 3
	stopDegradedSyncPolling()
	activityStore.markDirty()
	uni.showToast({ title: '对局已取消', icon: 'none' })
	redirectToMatchHistory()
	return true
}

/**
 * 显示同步loading（带超时自动关闭）
 * @param timeout - 超时时间，默认5秒
 */
const showSyncLoading = (timeout = 5000) => {
	if (isSyncing.value) return
	isSyncing.value = true
	uni.showLoading({ title: '正在同步比分...', mask: true })
	// 设置超时自动关闭
	if (syncTimeoutId) clearTimeout(syncTimeoutId)
	syncTimeoutId = setTimeout(() => {
		if (isSyncing.value) {
			isSyncing.value = false
			uni.hideLoading()
			console.warn('[MatchPlaying] 同步超时，准备请求快照', { matchId: matchId.value })
			matchWS.requestSync()
		}
	}, timeout)
}

/**
 * 关闭同步loading
 */
const hideSyncLoading = () => {
	if (syncTimeoutId) {
		clearTimeout(syncTimeoutId)
		syncTimeoutId = null
	}
	if (isSyncing.value) {
		isSyncing.value = false
		uni.hideLoading()
	}
}

/**
 * 处理分数更新消息
 * WebSocket推送的是原始视角(player1)的分数，需要根据当前用户视角转换
 */
const handleScoreUpdate = (data) => {
	if (!shouldApplyIncomingRevision(data?.server_revision)) {
		return
	}
	updateServerRevision(data?.server_revision)
	// 如果当前没有在同步，说明是对方发起的操作，显示短暂loading
	if (!isSyncing.value) {
		uni.showLoading({ title: '正在同步比分...', mask: false })
		setTimeout(() => uni.hideLoading(), 300)
	} else {
		// 收到分数更新，关闭同步loading
		hideSyncLoading()
	}
	applyServerScores(data.player1_score ?? data.my_score, data.player2_score ?? data.opponent_score)
	applyServerCurrentFrameScores(data.current_frame_player1_score, data.current_frame_player2_score)
	currentFrameStarted.value = data.current_frame_started !== false
	currentRound.value = data.current_round
	applyViewerCapabilities(data)
	applySnookerRoundState(data)
	applyPoolMatchFormatState(data)
	pageLog('收到比分更新', {
		matchId: data.match_id,
		currentRound: data.current_round,
		actionType: data.action_type,
		player1Score: data.player1_score ?? data.my_score,
		player2Score: data.player2_score ?? data.opponent_score
	})
	handleSettledIfNeeded(data)
}

/**
 * 处理局结束消息
 */
const handleRoundEnd = (data) => {
	if (!shouldApplyIncomingRevision(data?.server_revision)) {
		return
	}
	updateServerRevision(data?.server_revision)
	// 如果当前没有在同步，说明是对方发起的操作，显示短暂loading
	// 斯诺克随后有结果提示，收起 loading 会把提示一起关掉，因此不显示。
	if (isSyncing.value) {
		// 收到局结束消息，关闭同步loading
		hideSyncLoading()
	} else if (gameType.value !== 1) {
		uni.showLoading({ title: '正在同步比分...', mask: false })
		setTimeout(() => uni.hideLoading(), 300)
	}
	applyServerScores(data.player1_score ?? data.my_score, data.player2_score ?? data.opponent_score)
	applyServerCurrentFrameScores(data.current_frame_player1_score, data.current_frame_player2_score)
	currentFrameStarted.value = data.current_frame_started !== false
	currentRound.value = data.current_round
	applyViewerCapabilities(data)
	applySnookerRoundState(data)
	applyPoolMatchFormatState(data)
	pageLog('收到单局结束', {
		matchId: data.match_id,
		roundNumber: data.round_number,
		winner: data.winner,
		currentRound: data.current_round
	})
	if (handleSettledIfNeeded(data)) {
		return
	}
	
	// 其余球种一局就是一次加分，比分变化已是反馈；斯诺克要说明这一局判给了谁。
	if (gameType.value !== 1) return
	if (!currentFrameStarted.value) {
		uni.showToast({ title: `本局已判给${snookerActorLabel(data.winner)}`, icon: 'none' })
		return
	}
	// 一局结束时新局已经开始，只会是认输；认输方自己有撤销倒计时，不再提示。
	const loser = Number(data.winner) === 1 ? 2 : 1
	if (loser !== viewerFixedActor.value) {
		uni.showToast({ title: `${snookerActorLabel(loser)}认输，第${data.current_round}局开始`, icon: 'none' })
	}
}

/**
 * 处理新局开始消息
 */
const handleRoundStart = (data) => {
	if (!shouldApplyIncomingRevision(data?.server_revision)) {
		return
	}
	updateServerRevision(data?.server_revision)
	applyServerCurrentFrameScores(data.current_frame_player1_score, data.current_frame_player2_score)
	currentFrameStarted.value = data.current_frame_started !== false
	currentRound.value = data.current_round
	applySnookerRoundState(data)
	pageLog('收到下一局开始', {
		matchId: data.match_id,
		currentRound: data.current_round,
		totalRounds: data.total_rounds
	})
	uni.showToast({
		title: `第${data.current_round}局开始`,
		icon: 'none'
	})
}

const handleSync = (data) => {
	if (!shouldApplyIncomingRevision(data?.server_revision)) {
		hideSyncLoading()
		return
	}
	applyViewerCapabilities(data)
	if (data.challenge_id !== undefined) {
		// 同步快照携带权威来源约球 ID：与 HTTP 快照保持一致，避免滑动结束入口丢失。
		challengeId.value = Number(data.challenge_id) || 0
	}
	if (data.match_mode) matchMode.value = data.match_mode
	updateServerRevision(data?.server_revision)
	if (data.player1_score !== undefined || data.player2_score !== undefined) {
		applyServerScores(data.player1_score, data.player2_score)
	} else {
		if (typeof data.my_score === 'number') myScore.value = data.my_score
		if (typeof data.opponent_score === 'number') opponentScore.value = data.opponent_score
	}
	if (data.current_frame_player1_score !== undefined || data.current_frame_player2_score !== undefined) {
		applyServerCurrentFrameScores(data.current_frame_player1_score, data.current_frame_player2_score)
	} else {
		if (typeof data.current_frame_my_score === 'number') currentFrameMyScore.value = data.current_frame_my_score
		if (typeof data.current_frame_opponent_score === 'number') currentFrameOpponentScore.value = data.current_frame_opponent_score
	}
	currentFrameStarted.value = data.current_frame_started !== false
	currentRound.value = data.current_round || 1
	applySnookerRoundState(data)
	applyPoolMatchFormatState(data)
	hideSyncLoading()
	pageLog('收到同步快照', {
		matchId: data.match_id,
		currentRound: data.current_round,
		totalRounds: data.total_rounds,
		status: data.status
	})
	if (handleSettledIfNeeded(data)) {
		return
	}
	handleCancelledIfNeeded(data)
}

const handleFinishStateUpdate = (data = {}) => {
	if (!shouldApplyIncomingRevision(data?.server_revision)) return
	if (data.snapshot) {
		applyMatchSnapshot(data.snapshot)
	} else {
		applyViewerCapabilities(data)
		updateServerRevision(data.server_revision)
	}
	if (handleSettledIfNeeded(data)) {
		return
	}
	invalidateRankAfterSettlement(data)
	uni.showToast({
		title: finishState.value === 'pending_confirmation' ? '对局等待结束确认' : '对局结束状态已更新',
		icon: 'none'
	})
}

const handleRoleChanged = async () => {
	const canStayOnPlayingPage = await loadMatchInfo()
	if (!canStayOnPlayingPage || isLeavingPlayingPage.value) {
		return
	}
	if (matchWS.isConnected()) {
		matchWS.requestSync()
	}
	uni.showToast({
		title: canScore.value ? '你已接管本场记分' : (viewerUi.value.readonlyHint || '本场已切换裁判记分'),
		icon: 'none'
	})
}

/**
 * 处理对局结束消息
 */
const handleMatchEnd = (data) => {
	if (!shouldApplyIncomingRevision(data?.server_revision)) {
		return
	}
	if (data.match_mode) matchMode.value = data.match_mode
	if (typeof data.player1_score === 'number' && typeof data.player2_score === 'number') {
		applyServerScores(data.player1_score, data.player2_score)
	}
	matchStatus.value = 2
	stopDegradedSyncPolling()
	invalidateRankAfterSettlement(data)
	activityStore.markDirty()
	updateServerRevision(data?.server_revision)
	pageLog('收到对局结束消息', {
		matchId: data.match_id,
		status: data.status,
		player1Score: data.player1_score ?? data.my_score,
		player2Score: data.player2_score ?? data.opponent_score
	})
	navigateToResultOnce()
}

/**
 * 转换actor参数
 * 后端存储从player1视角：actor=1是player1，actor=2是player2
 * 前端操作从当前用户视角："我"的操作应该发送正确的actor
 */
const convertActor = (uiActor) => resolveMatchApiActor({
	viewerRole: viewerRole.value,
	isPlayer1: isPlayer1.value,
	uiActor
})

const selectActionSheetIndex = (itemList) => new Promise((resolve) => {
	uni.showActionSheet({
		itemList,
		success: ({ tapIndex }) => resolve(tapIndex),
		fail: () => resolve(-1)
	})
})

// 得分和犯规由记分牌上的数字反馈，只有不改变分数的操作才传 successMessage。
const submitSnookerV2Stroke = async (stroke, successMessage) => {
	if (!ensureViewerCapability(canScore.value, '当前只有裁判可以记分')) return false
	const actor = (stroke.outcome === 'foul' ? snookerFoulState : snookerShotState).value.striker
	if (!matchId.value || isSyncing.value || !canRecordSnookerStroke.value || stroke.actor !== actor) return false
	showSyncLoading()
	try {
		const res = await snookerStroke(buildActionRequest({ match_id: matchId.value, ...stroke }))
		applyWriteResponse(res)
		hideSyncLoading()
		if (!res?.success) {
			if (handleSettledIfNeeded(res)) return false
			uni.showToast({ title: res?.message || '局面已更新，请重试', icon: 'none' })
			return false
		}
		if (successMessage) uni.showToast({ title: successMessage, icon: 'none' })
		handleSettledIfNeeded(res)
		return true
	} catch (error) {
		hideSyncLoading()
		console.error('[MatchPlaying] 斯诺克击球提交失败', error)
		uni.showToast({ title: '操作失败', icon: 'none' })
		return false
	}
}

const submitSnookerV2FrameAction = async (payload, successMessage = '裁判决定已记录') => {
	if (!ensureViewerCapability(canScore.value, '当前只有裁判可以处理局动作')) return false
	if (!matchId.value || isSyncing.value || !isSnookerV2.value) return false
	showSyncLoading()
	try {
		const res = await snookerFrameAction(buildActionRequest({ match_id: matchId.value, ...payload }))
		applyWriteResponse(res)
		hideSyncLoading()
		if (!res?.success) {
			if (handleSettledIfNeeded(res)) return false
			uni.showToast({ title: res?.message || '局面已更新，请重试', icon: 'none' })
			return false
		}
		if (successMessage) uni.showToast({ title: successMessage, icon: 'none' })
		handleSettledIfNeeded(res)
		return true
	} catch (error) {
		hideSyncLoading()
		console.error('[MatchPlaying] 斯诺克局动作提交失败', error)
		uni.showToast({ title: '操作失败', icon: 'none' })
		return false
	}
}

const handleSnookerV2Pot = async (item) => {
	const state = snookerShotState.value
	const actor = state.striker
	if (!actor) return
	if (item.value === 1) {
		await submitSnookerV2Stroke(buildSnookerV2PotPayload({
			// 红球后又进红球：上一颗彩球没进，目标球已回到红球。
			state: { ...state, ballOn: 'red' },
			actor,
			pottedReds: 1
		}))
		return
	}
	// 目标球是红球时，要先记红球才能记彩球。
	if (state.ballOn === 'red') return
	await submitSnookerV2Stroke(buildSnookerV2PotPayload({
		state,
		actor,
		ballOnValue: item.value,
		ballOnPotted: true
	}))
}

// 记分轻震、展开彩边稍重；提交中的点按不会记分，也不震动。
const vibrateSnookerDial = (type) => {
	if (!isSyncing.value) uni.vibrateShort({ type, fail: () => {} })
}

const potSnookerDialValue = (value) => {
	const item = SNOOKER_BALLS.find(ball => ball.value === value)
	if (!item) return
	vibrateSnookerDial('light')
	handleSnookerV2Pot(item)
}

// 外圈彩边只在展开后可点。
const handleSnookerDialBall = (value) => {
	if (!snookerDialView.value.balls.some(ball => ball.value === value && !ball.disabled)) return
	closeSnookerDialColors()
	potSnookerDialValue(value)
}

const closeSnookerDialColors = () => {
	snookerDialPressing.value = false
	snookerDialColorsOpen.value = false
	snookerDialActiveBall.value = 0
}

// 舞台的屏幕位置，按下时测量，供滑选换算手指落在哪段彩边上。
let snookerDialStageRect = null
const measureSnookerDialStage = () => {
	snookerDialStageRect = null
	uni.createSelectorQuery().select('.snooker-dial__stage').boundingClientRect((rect) => {
		snookerDialStageRect = rect
	}).exec()
}

// 本次按住已触发长按或拖动。部分平台随后仍会补发 longpress / click，用这个标记避免算两次操作。
let snookerDialLongPressed = false
// 手指移动超过这个距离（px）才算拖动，轻点时的抖动不算。
const SNOOKER_DIAL_DRAG_DISTANCE = 10
const isSnookerDialDrag = (from, to) => Boolean(from && to)
	&& Math.hypot(to.clientX - from.clientX, to.clientY - from.clientY) > SNOOKER_DIAL_DRAG_DISTANCE
let snookerDialPressPoint = null

const handleSnookerDialPressStart = (event) => {
	snookerDialLongPressed = false
	snookerDialPressPoint = event?.touches?.[0] || null
	snookerDialPressing.value = !snookerDialView.value.hub.disabled
	// 刚点完红球就按住时，彩边可能在按住期间才可用，所以每次按下都测量。
	measureSnookerDialStage()
}

const openSnookerDialColors = () => {
	snookerDialPressing.value = false
	snookerDialLongPressed = true
	vibrateSnookerDial('medium')
	snookerDialColorsOpen.value = true
}

// 按住一拖就展开彩边，不用等长按；每次按住只展开一次，被局面推进收起后不再展开。
const openSnookerDialOnDrag = (touch) => {
	if (snookerDialLongPressed || !snookerDialView.value.canOpenColors || !isSnookerDialDrag(snookerDialPressPoint, touch)) return
	openSnookerDialColors()
}

const handleSnookerDialSlide = (event) => {
	const touch = event?.touches?.[0] || event?.changedTouches?.[0]
	if (!snookerDialColorsOpen.value) openSnookerDialOnDrag(touch)
	if (!snookerDialColorsOpen.value) return
	const value = pickSnookerDialBall(touch, snookerDialStageRect)
	if (value && value !== snookerDialActiveBall.value) vibrateSnookerDial('light')
	snookerDialActiveBall.value = value
}

// 按住红球滑到彩边上松手即记分；在别处松手只回到红球。按住期间局面被推进时彩边已收起，不会误记。
const handleSnookerDialRelease = (event) => {
	// 快速一划时，最后一次移动可能早于舞台测量完成，松手时按最终位置再算一次。
	if (event?.changedTouches?.length) handleSnookerDialSlide(event)
	const value = snookerDialColorsOpen.value ? snookerDialActiveBall.value : 0
	closeSnookerDialColors()
	if (value) potSnookerDialValue(value)
}

const activateSnookerDialHub = () => {
	const { hub } = snookerDialView.value
	if (hub.disabled) return
	if (hub.action === 'close') closeSnookerDialColors()
	else if (hub.action === 'miss') handleSnookerV2NoScore()
	else if (hub.value) potSnookerDialValue(hub.value)
}

const handleSnookerDialHub = () => {
	snookerDialPressing.value = false
	if (snookerDialLongPressed) {
		snookerDialLongPressed = false
		return
	}
	activateSnookerDialHub()
}

// 选手记过红球后按住展开彩边；还没记红球时只提示，不记分；其余情况长按等同轻点。
const handleSnookerDialLongPress = () => {
	if (snookerDialLongPressed) return
	snookerDialPressing.value = false
	snookerDialLongPressed = true
	if (snookerDialView.value.canOpenColors) openSnookerDialColors()
	else if (snookerDialView.value.needsRed) uni.showToast({ title: '先记一颗红球，再选彩球', icon: 'none' })
	else activateSnookerDialHub()
}

// 读屏开启时用菜单代替滑选；选择期间局面被推进则不提交，避免误记。取消或不提交返回 undefined。
const pickSnookerMenuItem = async (items, toLabel) => {
	const revision = serverRevision.value
	const index = await selectActionSheetIndex(items.map(toLabel))
	if (index < 0) return undefined
	if (revision === serverRevision.value) return items[index]
	uni.showToast({ title: '局面已更新，请重试', icon: 'none' })
	return undefined
}

const handleSnookerColorMenu = async () => {
	const ball = await pickSnookerMenuItem(snookerDialView.value.balls, (item) => `${item.label} ${item.value} 分`)
	if (ball) potSnookerDialValue(ball.value)
}

const closeSnookerFoulFan = () => {
	snookerFoulOpen.value = false
	snookerFoulActivePenalty.value = 0
}

// 犯规按钮的屏幕位置，按下时测量，供滑选换算罚分。
let snookerFoulButtonRect = null
// 本次按住已触发长按或拖动，作用同 snookerDialLongPressed。
let snookerFoulLongPressed = false
let snookerFoulPressPoint = null

const handleSnookerFoulPressStart = (event) => {
	snookerFoulLongPressed = false
	snookerFoulPressPoint = event?.touches?.[0] || null
	snookerFoulButtonRect = null
	uni.createSelectorQuery().select('.snooker-dial__side.is-foul').boundingClientRect((rect) => {
		snookerFoulButtonRect = rect
	}).exec()
}

const openSnookerFoulFan = () => {
	snookerFoulLongPressed = true
	vibrateSnookerDial('medium')
	snookerFoulOpen.value = true
}

const handleSnookerFoulLongPress = () => {
	if (snookerFoulLongPressed) return
	snookerFoulLongPressed = true
	if (!isSyncing.value) openSnookerFoulFan()
}

// 按住一拖就展开罚分，不用等长按；每次按住只展开一次。
const openSnookerFoulOnDrag = (touch) => {
	if (snookerFoulLongPressed || isSyncing.value || !isSnookerDialDrag(snookerFoulPressPoint, touch)) return
	openSnookerFoulFan()
}

const handleSnookerFoulSlide = (event) => {
	const touch = event?.touches?.[0] || event?.changedTouches?.[0]
	if (!snookerFoulOpen.value) openSnookerFoulOnDrag(touch)
	if (!snookerFoulOpen.value) return
	const value = pickSnookerFoulPenalty(touch, snookerFoulButtonRect, snookerPlayerFoulMinimum.value)
	if (value && value !== snookerFoulActivePenalty.value) vibrateSnookerDial('light')
	snookerFoulActivePenalty.value = value
}

// 滑到罚分上松手即记录；在别处松手只收起扇面。按住期间局面被推进时扇面已收起，不会误记。
const handleSnookerFoulRelease = (event) => {
	// 同红球：松手时按最终位置再算一次。
	if (event?.changedTouches?.length) handleSnookerFoulSlide(event)
	const penalty = snookerFoulOpen.value ? snookerFoulActivePenalty.value : 0
	closeSnookerFoulFan()
	if (penalty) recordSnookerPlayerFoul(penalty)
}

const recordSnookerPlayerFoul = (penalty) => {
	vibrateSnookerDial('light')
	submitSnookerV2Stroke(buildSnookerV2FoulPayload({
		state: snookerFoulState.value,
		actor: snookerFoulState.value.striker,
		penalty,
		ballOnValue: 2
	}))
}

const handleSnookerFoulTap = async () => {
	if (snookerFoulLongPressed) {
		snookerFoulLongPressed = false
		return
	}
	if (isScreenReaderOn.value) {
		const penalties = snookerFoulFan.value.filter((item) => !item.disabled)
		const picked = await pickSnookerMenuItem(penalties, (item) => `犯规 ${item.value} 分`)
		if (picked) recordSnookerPlayerFoul(picked.value)
		return
	}
	uni.showToast({ title: '按住犯规，滑选罚分', icon: 'none' })
}

const handleSnookerV2FreeBall = async () => {
	if (!canRecordSnookerStroke.value) return
	const state = snookerShotState.value
	let ballOnValue = snookerBallOnValue(state)
	if (state.ballOn === 'color_choice') {
		const targetIndex = await selectActionSheetIndex(snookerColorOptions.map(item => `本杆以${item.label}为目标球`))
		if (targetIndex < 0) return
		ballOnValue = snookerColorOptions[targetIndex].value
	}
	const freeOptions = getSnookerV2FreeBallOptions(state, ballOnValue)
	const freeIndex = await selectActionSheetIndex(freeOptions.map(item => `指定${item.label}为自由球`))
	if (freeIndex < 0) return
	const freeBallValue = freeOptions[freeIndex].value
	const actor = state.striker
	const redOn = state.ballOn === 'red'
	const resultIndex = await selectActionSheetIndex([
		'仅自由球入袋',
		'仅真实目标球入袋',
		'自由球与真实目标球同时入袋',
		'均未入袋'
	])
	if (resultIndex < 0) return
	vibrateSnookerDial('light')
	if (resultIndex === 3) {
		await submitSnookerV2Stroke(buildSnookerV2NoScorePayload({ state, actor, ballOnValue, freeBallValue }), '自由球击球未进，上手已结束')
		return
	}
	await submitSnookerV2Stroke(buildSnookerV2PotPayload({
		state,
		actor,
		ballOnValue,
		// 目标球是红球时用红球数上报，其余目标球用 ballOnPotted。
		pottedReds: redOn && resultIndex !== 0 ? 1 : 0,
		freeBallValue,
		freeBallPotted: resultIndex !== 1,
		ballOnPotted: !redOn && resultIndex !== 0
	}))
}

const handleSnookerV2NoScore = async () => {
	if (!canRecordSnookerStroke.value || (!isReferee.value && !isOpponentAtTable.value)) return
	vibrateSnookerDial('light')
	const state = snookerV2State.value
	await submitSnookerV2Stroke(buildSnookerV2NoScorePayload({
		state,
		actor: state.striker
	}), isReferee.value ? '上手已结束' : '已记录没进')
}

const selectSnookerFoulBallOn = (value) => {
	snookerFoulBallOnValue.value = value
	snookerFoulPenalty.value = Math.max(
		snookerFoulPenalty.value,
		getSnookerV2MinimumPenalty(snookerFoulState.value, value)
	)
}

const adjustSnookerFoulReds = (change) => {
	const max = Math.max(0, snookerV2State.value.redsRemaining)
	snookerFoulRedsRemoved.value = Math.min(max, Math.max(0, snookerFoulRedsRemoved.value + change))
}

const submitSnookerV2Foul = async () => {
	const minimum = getSnookerV2MinimumPenalty(snookerFoulState.value, snookerFoulBallOnValue.value)
	if (snookerFoulPenalty.value < minimum) {
		uni.showToast({ title: `当前目标球至少罚${minimum}分`, icon: 'none' })
		return
	}
	vibrateSnookerDial('light')
	const submitted = await submitSnookerV2Stroke(buildSnookerV2FoulPayload({
		state: snookerFoulState.value,
		actor: snookerFoulState.value.striker,
		penalty: snookerFoulPenalty.value,
		ballOnValue: snookerFoulBallOnValue.value,
		redsRemoved: snookerFoulRedsRemoved.value,
		resolution: snookerFoulResolution.value,
		freeBallAwarded: snookerFreeBallAwarded.value,
		foulAndMiss: snookerFoulAndMiss.value,
		missSequenceEligible: snookerMissSequenceEligible.value,
		cueBallInHand: snookerFoulCueBallInHand.value
	}))
	if (submitted) {
		showSnookerFoulEditor.value = false
		snookerFoulAndMiss.value = false
		snookerMissSequenceEligible.value = false
		snookerFreeBallAwarded.value = false
		snookerFoulCueBallInHand.value = false
	}
}

const handleStartRespottedBlack = async (actor) => {
	await submitSnookerV2FrameAction({
		actor,
		action: 'start_respotted_black'
	}, `${snookerActorLabel(actor)}先打重置黑球`)
}

const handleOfferSnookerMatchConcession = () => {
	const actor = viewerFixedActor.value
	if (!actor) return
	uni.showModal({
		title: '认输整场比赛',
		content: '对方接受后，本场比赛将立即结束，按负场结算，不可撤销。',
		confirmText: '确认提出',
		success: async ({ confirm }) => {
			if (!confirm) return
			await submitSnookerV2FrameAction({ actor, action: 'offer_concession', scope: 'match' }, '认输提议已发送')
		}
	})
}

// 认输后直接进入下一局，只在这段时间内可以撤销；局面一有新变化就不再提供。
const CONCEDE_UNDO_MS = 5000
const concedeUndo = ref(null)
let concedeUndoTimer = null
const showConcedeUndo = computed(() => !!concedeUndo.value && concedeUndo.value.revision === serverRevision.value)

const clearConcedeUndo = () => {
	clearTimeout(concedeUndoTimer)
	concedeUndo.value = null
}

const startConcedeUndo = () => {
	clearConcedeUndo()
	concedeUndo.value = { revision: serverRevision.value, startedAt: Date.now(), pending: false }
	concedeUndoTimer = setTimeout(clearConcedeUndo, CONCEDE_UNDO_MS)
}

// 对方超分后直接认输本局，不需要对方同意。
const concedeSnookerFrame = async () => {
	const conceded = await submitSnookerV2FrameAction({
		actor: viewerFixedActor.value,
		action: 'concede_frame',
		start_next_frame: true
	}, '')
	if (conceded && currentFrameStarted.value) startConcedeUndo()
}

const handleUndoConcession = async () => {
	if (!showConcedeUndo.value || concedeUndo.value.pending) return
	clearTimeout(concedeUndoTimer)
	concedeUndo.value = { ...concedeUndo.value, pending: true }
	await submitUndo()
	// 仍停在原版本说明没有撤销成功，重新给出完整的撤销时间。
	if (showConcedeUndo.value) startConcedeUndo()
	else clearConcedeUndo()
}

const openMatchMenu = async () => {
	const options = matchMenuOptions.value
	const index = await selectActionSheetIndex(options.map((item) => item.title))
	const option = options[index]
	if (!option) return
	switch (option.key) {
		case 'invite_referee':
			await openRefereeQrModal()
			break
		case 'snooker_format':
			toggleSnookerFormatEditor()
			break
		case 'concede_match':
			if (isPoolLayout.value) handleConcedePoolMatch(1)
			else handleOfferSnookerMatchConcession()
			break
		case 'concede_match_1':
			handleConcedePoolMatch(1)
			break
		case 'concede_match_2':
			handleConcedePoolMatch(2)
			break
		case 'award_frame_1':
			handleRefereeAwardFrame(1)
			break
		case 'award_frame_2':
			handleRefereeAwardFrame(2)
			break
		case 'record_concession':
			await handleRefereeAcceptedConcession()
			break
	}
}

const handleSnookerConcessionDecision = async (action) => {
	const pendingActor = snookerV2State.value.pendingConcessionActor
	const actor = pendingActor === 1 ? 2 : 1
	await submitSnookerV2FrameAction({ actor, action }, action === 'accept_concession' ? '已接受认输' : '已拒绝认输')
}

const handleRefereeAwardFrame = (winner) => {
	uni.showModal({
		title: `判给${snookerActorLabel(winner)}本局`,
		content: '仅用于裁判依规则作出的判局决定，确认后会立即结束当前局。',
		confirmText: '确认判局',
		success: async ({ confirm }) => {
			if (!confirm) return
			await submitSnookerV2FrameAction({
				actor: winner,
				action: 'award_frame',
				winner,
				reason: '裁判判局'
			}, `已判给${snookerActorLabel(winner)}`)
		}
	})
}

const handleRefereeAcceptedConcession = async () => {
	const actorIndex = await selectActionSheetIndex(['选手1认输', '选手2认输'])
	if (actorIndex < 0) return
	const scopeIndex = await selectActionSheetIndex(['认输本局', '认输整场比赛'])
	if (scopeIndex < 0) return
	const concedingActor = actorIndex === 0 ? 1 : 2
	const scope = scopeIndex === 0 ? 'frame' : 'match'
	const offered = await submitSnookerV2FrameAction({
		actor: concedingActor,
		action: 'offer_concession',
		scope
	}, '已记录认输提议')
	if (!offered) return
	await submitSnookerV2FrameAction({
		actor: concedingActor === 1 ? 2 : 1,
		action: 'accept_concession'
	}, '已记录双方接受认输')
}

/**
 * 犯规 (九球模式)
 * @param actor - UI视角的actor，1=我方犯规，2=对手犯规
 */
const handleFoul = async (actor) => {
	if (!ensureViewerCapability(canScore.value, '当前只有裁判可以记分')) return
	if (!matchId.value || isSyncing.value) return
	vibrateSnookerDial('light')
	
		try {
			showSyncLoading()
			const res = await matchFoul(buildActionRequest({
				match_id: matchId.value,
				actor: convertActor(actor)
			}))
			if (!res?.success) {
				applyWriteResponse(res)
				hideSyncLoading()
				if (handleSettledIfNeeded(res)) return
				uni.showToast({ title: res?.message || '比分已更新，请重试', icon: 'none' })
				return
			}
			applyWriteResponse(res)
			hideSyncLoading()
			pageLog('犯规HTTP成功', { matchId: matchId.value, actor, serverRevision: res?.server_revision ?? res?.snapshot?.server_revision })
			handleSettledIfNeeded(res)
		} catch (error) {
		console.error('[MatchPlaying] 犯规失败', { matchId: matchId.value, actor, error })
		hideSyncLoading()
		uni.showToast({ title: '操作失败', icon: 'none' })
	}
}

const cancelLastFrame = () => {
	pendingLastFrame.value = null
}

const handleWinTap = (item, actor) => {
	vibrateSnookerDial('light')
	if (isPoolLayout.value && willPoolWinSettleMatch({
		format: matchFormat.value,
		targetWins: targetWins.value,
		myScore: myScore.value,
		opponentScore: opponentScore.value,
		uiActor: actor,
		matchMode: matchMode.value,
		viewerRole: viewerRole.value
	})) {
		pendingLastFrame.value = { type: item.type, score: item.score, actor, revision: serverRevision.value }
		return
	}
	cancelLastFrame()
	handleOpponentWin(item.type, item.score, actor)
}

// 正在打的一局判给对方，对方直接获胜；弹窗里写明的比分变了就不再提交。
const handleConcedePoolMatch = (actor) => {
	const revision = serverRevision.value
	const score = getPoolConcededScore({
		targetWins: targetWins.value,
		myScore: myScore.value,
		opponentScore: opponentScore.value,
		uiActor: actor
	}).join(' : ')
	const loser = isReferee.value ? `选手${actor}` : ''
	uni.showModal({
		title: `${loser}认输整场比赛`,
		content: `最终比分记为 ${score}，本场比赛将立即结束，${loser}按负场结算，不可撤销。`,
		confirmText: '确认认输',
		success: async ({ confirm }) => {
			if (!confirm) return
			if (revision !== serverRevision.value) {
				uni.showToast({ title: '比分已更新，请重试', icon: 'none' })
				return
			}
			await concedePoolMatch(actor)
		}
	})
}

const concedePoolMatch = async (actor) => {
	if (!matchId.value || isSyncing.value || !canConcedePoolMatch.value) return
	showSyncLoading()
	try {
		const res = await concedeMatch(buildActionRequest({ match_id: matchId.value, actor: convertActor(actor) }))
		applyWriteResponse(res)
		hideSyncLoading()
		if (handleSettledIfNeeded(res)) return
		if (!res?.success) uni.showToast({ title: res?.message || '认输失败，请重试', icon: 'none' })
	} catch (error) {
		hideSyncLoading()
		console.error('[MatchPlaying] 整场认输失败', { matchId: matchId.value, error })
		uni.showToast({ title: '认输失败，请重试', icon: 'none' })
	}
}

/**
 * 对手获胜
 */
const handleOpponentWin = async (winType, score = 1, winnerActor = 2) => {
	if (!ensureViewerCapability(canScore.value, '当前只有裁判可以记分')) return
	if (!matchId.value || isSyncing.value) return
	
		try {
			showSyncLoading()
			// 直接调用 endRound，传入获胜分数
			// 后端会根据 score 参数加分并记录操作日志
			const res = await endRound(buildActionRequest({
				match_id: matchId.value,
				winner: convertActor(winnerActor),
				win_type: winType,
				score: score // 获胜得分
			}))
			if (!res?.success) {
				applyWriteResponse(res)
				hideSyncLoading()
				if (handleSettledIfNeeded(res)) return
				uni.showToast({ title: res?.message || '比分已更新，请重试', icon: 'none' })
				return
			}
			applyWriteResponse(res)
			hideSyncLoading()
			pageLog('结束单局HTTP成功', { matchId: matchId.value, winType, score, winnerActor, roundNo: res.round_no, serverRevision: res?.server_revision ?? res?.snapshot?.server_revision })
			handleSettledIfNeeded(res)
		} catch (error) {
		console.error('[MatchPlaying] 结束单局失败', { matchId: matchId.value, winType, score, error })
		hideSyncLoading()
		uni.showToast({ title: '操作失败', icon: 'none' })
	}
}

/**
 * 开始下一局
 */
const handleNextRound = async () => {
	if (!ensureViewerCapability(canScore.value, '当前只有裁判可以开始下一局')) return
	if (!matchId.value) return
	if (currentFrameStarted.value) {
		uni.showToast({ title: '当前局尚未按规则结束', icon: 'none' })
		return
	}
	uni.showModal({
		title: '开始下一局',
		content: '确定开始新的一局吗？',
		success: async ({ confirm }) => {
			if (!confirm) return
			showSyncLoading()
			try {
				const result = await startNextRound(buildActionRequest({ match_id: matchId.value }))
				applyWriteResponse(result)
				hideSyncLoading()
				if (!result?.success) {
					uni.showToast({ title: result?.message || '操作失败', icon: 'none' })
					return
				}
				uni.showToast({ title: `第${result.round_no}局开始`, icon: 'none' })
			} catch (error) {
				hideSyncLoading()
				uni.showToast({ title: '操作失败', icon: 'none' })
			}
		}
	})
}

/**
 * 结算旧版斯诺克的当前局：排位发起结束确认时服务端只看局分，未结算的当前局比分会丢失。
 */
const handleSettleLegacyFrame = () => {
	if (!ensureViewerCapability(canScore.value, '当前只有裁判可以结算本局')) return
	if (!matchId.value || isSyncing.value || !canSettleLegacyFrame.value) return
	const winner = currentFrameMyScore.value > currentFrameOpponentScore.value ? 1 : 2
	const winnerLabel = resolveScoringParticipantLabel({ viewerRole: viewerRole.value, uiActor: winner })
	uni.showModal({
		title: '结算本局',
		content: `按当前局比分 ${currentFrameMyScore.value} : ${currentFrameOpponentScore.value}，判定${winnerLabel}赢下本局。`,
		success: async ({ confirm }) => {
			if (!confirm) return
			showSyncLoading()
			try {
				const result = await endRound(buildActionRequest({
					match_id: matchId.value,
					winner: convertActor(winner),
					win_type: 'normal',
					score: 1
				}))
				applyWriteResponse(result)
				hideSyncLoading()
				if (handleSettledIfNeeded(result)) return
				uni.showToast({ title: result?.success ? '本局已结算' : (result?.message || '本局结算失败'), icon: 'none' })
			} catch (error) {
				console.error('[MatchPlaying] 结算旧版斯诺克当前局失败', { matchId: matchId.value, error })
				hideSyncLoading()
				uni.showToast({ title: '操作失败', icon: 'none' })
			}
		}
	})
}

/**
 * 撤销
 */
const handleUndo = async () => {
	if (!ensureViewerCapability(canUndo.value, '当前只有裁判可以撤销操作')) return
	cancelLastFrame()
	await submitUndo()
}

const submitUndo = async () => {
	if (!matchId.value) return
	
	try {
			const res = await matchUndo(buildActionRequest({
				match_id: matchId.value
			}))
			if (!res?.success) {
				applyWriteResponse(res)
				if (handleSettledIfNeeded(res)) return
				uni.showToast({ title: res?.message || '撤销失败', icon: 'none' })
				return
			}
			applyWriteResponse(res)
			if (handleSettledIfNeeded(res)) return
			matchWS.requestSync()
			pageLog('撤销HTTP成功', { matchId: matchId.value, serverRevision: res?.server_revision ?? res?.snapshot?.server_revision })
			uni.showToast({ title: res.message || '已撤销', icon: 'none' })
		} catch (error) {
		console.error('[MatchPlaying] 撤销失败', { matchId: matchId.value, error })
		uni.showToast({ title: '撤销失败', icon: 'none' })
	}
}

const handleFinishActionResponse = (res, successMessage) => {
	if (!res?.success) {
		applyWriteResponse(res)
		uni.showToast({ title: res?.message || '操作失败', icon: 'none' })
		// 确认期已满被拒时，服务端已按冻结比分结束本场，直接进入赛果。
		if (res?.snapshot?.status === 2) {
			matchStatus.value = 2
			stopDegradedSyncPolling()
			invalidateRankAfterSettlement(res)
			activityStore.markDirty()
		}
		if (res?.snapshot?.status === 2) navigateToResultOnce()
		return false
	}
	applyWriteResponse(res)
	invalidateRankAfterSettlement(res)
	uni.showToast({ title: successMessage || res.message || '操作成功', icon: 'none' })
	handleSettledIfNeeded(res)
	return true
}

// 结束确认相关动作：提交中防重；响应只在账号与认证代次未变时回写，失败时保留入口并以返回的权威状态刷新。
const submitFinishAction = async (apiFn, successMessage, failureMessage) => {
	if (!matchId.value || finishActionBusy.value) return false
	finishActionBusy.value = true
	const session = captureFinishSession(userStore)
	showSyncLoading()
	try {
		const res = await apiFn(buildActionRequest({ match_id: matchId.value }))
		if (!isSameFinishSession(session, userStore)) return false
		return handleFinishActionResponse(res, successMessage)
	} catch (error) {
		if (isSameFinishSession(session, userStore)) {
			uni.showToast({ title: failureMessage, icon: 'none' })
		}
		return false
	} finally {
		hideSyncLoading()
		finishActionBusy.value = false
	}
}

const handleRequestFinish = () => {
	if (isPoolMatchFormatVisible.value && matchFormat.value === POOL_MATCH_FORMAT_FREE && !canFinishCurrentFreePoolMatch.value) return
	if (!ensureViewerCapability(canRequestFinish.value, '当前无法发起结束确认')) return
	uni.showModal({
		title: '发起结束确认',
		content: '比分将冻结，对手需在30秒内确认；期间你可撤销，无人处理则按当前比分自动结束，之后不能再提出异议。',
		confirmText: '发起结束',
		success: async ({ confirm }) => {
			if (!confirm) return
			await submitFinishAction(requestFinishMatch, '已发起结束，等待对方确认', '发起结束失败')
		}
	})
}

const handleConfirmFinish = async () => {
	if (!ensureViewerCapability(canConfirmFinish.value, '当前没有可确认的结束请求')) return
	await submitFinishAction(confirmFinishMatch, '已确认结束并完成结算', '确认结束失败')
}

// 有异议或撤销都只是让比赛继续，比分不变，不需要二次确认。
const handleDisputeFinish = async () => {
	if (!ensureViewerCapability(canDisputeFinish.value, '当前没有可异议的结束请求')) return
	await submitFinishAction(disputeFinishMatch, '已提出异议，对局继续', '提出异议失败')
}

const handleWithdrawFinish = async () => {
	if (!ensureViewerCapability(canWithdrawFinish.value, '当前没有可撤销的结束请求')) return
	await submitFinishAction(withdrawFinishMatch, '已撤销结束，对局继续', '撤销失败')
}

/**
 * 结束对局
 */
	const executeFinishMatch = async (finishAction) => {
		try {
			showSyncLoading()
			if (finishAction.action === 'settle_and_finish_match') {
				const settleRes = await endRound(buildActionRequest({
					match_id: matchId.value,
					winner: convertActor(finishAction.winner),
					win_type: 'normal',
					score: 1
				}))
				if (!settleRes?.success) {
					applyWriteResponse(settleRes)
					hideSyncLoading()
					uni.showToast({ title: settleRes?.message || '本局结算失败', icon: 'none' })
					return
				}
				applyWriteResponse(settleRes)
			}

			const res = await finishMatch(buildActionRequest({
				match_id: matchId.value
			}))
			if (!res?.success) {
				applyWriteResponse(res)
				hideSyncLoading()
				if (handleSettledIfNeeded(res)) {
					pendingFinishAction.value = null
					return
				}
				if (res?.message && res.message.indexOf('revision') !== -1) {
					uni.showToast({ title: '比分已变化，请重新核对后完成', icon: 'none' })
				} else {
					uni.showToast({ title: res?.message || '操作失败', icon: 'none' })
				}
				pendingFinishAction.value = null
				return
			}
			applyWriteResponse(res)
			matchStatus.value = 2
			stopDegradedSyncPolling()
			invalidateRankAfterSettlement(res)
			// 比赛终态已同步结束关联约球：本机立即失效活动卡，不等 TTL 或另一端事件。
			activityStore.markDirty()
			hideSyncLoading()
			pendingFinishAction.value = null
			pageLog('结束对局HTTP成功', { matchId: matchId.value })
			navigateToResultOnce()
		} catch (error) {
			hideSyncLoading()
			pendingFinishAction.value = null
			console.error('[MatchPlaying] 结束对局失败', { matchId: matchId.value, error })
			uni.showToast({ title: '操作失败', icon: 'none' })
		}
	}

const handleFinishMatch = () => {
			if (isSnookerV2.value && snookerFormat.value === SNOOKER_FORMAT_FREE && !canFinishCurrentFreeMatch.value) return
			if (isPoolMatchFormatVisible.value && matchFormat.value === POOL_MATCH_FORMAT_FREE && !canFinishCurrentFreePoolMatch.value) return
			if (!ensureViewerCapability(canFinish.value, '当前只有裁判可以结束对局')) return
		const finishAction = gameType.value === 1
			? resolveSnookerFinishMatchAction({
				currentFrameStarted: currentFrameStarted.value,
				myFrameScore: currentFrameMyScore.value,
				opponentFrameScore: currentFrameOpponentScore.value
			})
			: { action: 'finish_match' }
		if (finishAction.action === 'blocked') {
			uni.showToast({ title: finishAction.message, icon: 'none' })
			return
		}

		pendingFinishAction.value = finishAction

		// 裁判视角：显示最终比分确认面板
		if (viewerRole.value === 'referee') {
			const confirmContent = '双方最终比分：' + myScore.value + ' : ' + opponentScore.value + '\n\n完成后立即结算且无需选手确认'
			uni.showModal({
				title: '确认最终比分并完成结算',
				content: confirmContent,
				cancelText: '继续记分',
				confirmText: '确认完成',
				success: async ({ confirm }) => {
					if (!confirm) {
						pendingFinishAction.value = null
						return
					}
					await executeFinishMatch(finishAction)
				}
			})
			return
		}

		// 选手视角：普通确认
		const finishContent = finishAction.action === 'settle_and_finish_match'
			? `当前比分：${myScore.value} : ${opponentScore.value}\n\n确认后将按当前局比分自动判定并立即结算，操作不可撤销。`
			: `当前比分：${myScore.value} : ${opponentScore.value}\n\n确认后将立即结算并结束本场对局，操作不可撤销。`
		uni.showModal({
			title: '确认结束',
			content: finishContent,
			confirmText: '确认结束',
			cancelText: '继续比赛',
			success: async ({ confirm }) => {
				if (!confirm) return
				await executeFinishMatch(finishAction)
			}
		})
	}

const handleCancelUnscoredMatch = () => {
	if (!showCancelUnscoredButton.value || !matchId.value) return
	uni.showModal({
		title: '确认取消对局',
		content: '当前尚未记分，取消后不会计入战绩或排位分。',
		confirmText: '确认取消',
		cancelText: '继续对局',
		success: async ({ confirm }) => {
			if (!confirm) return
			try {
				const res = await cancelMatch({ match_id: matchId.value })
				if (!res?.success) {
					uni.showToast({ title: res?.message || '取消对局失败', icon: 'none' })
					return
				}
				handleCancelledIfNeeded({ status: 3 })
			} catch (error) {
				console.error('[MatchPlaying] 取消对局失败', { matchId: matchId.value, error })
				uni.showToast({ title: '取消对局失败', icon: 'none' })
			}
		}
	})
}

/**
 * 返回
 */
const handleBack = () => {
	uni.showModal({
		title: '暂时离开对局',
		content: '离开页面不会结束对局或判负，可随时返回继续。',
		confirmText: '离开',
		cancelText: '继续对局',
		success: (res) => {
			if (res.confirm) {
				uni.navigateBack()
			}
		}
	})
}

/**
 * 显示菜单
 */
const showMenu = () => {
	const challengeSlider = isChallengeMatchFinishSlider.value
	uni.showActionSheet({
		itemList: challengeSlider ? ['对局设置'] : ['对局设置', isSnookerV2.value ? '认输整场比赛' : '结束对局'],
		success: (res) => {
			if (challengeSlider) return
			if (res.tapIndex === 1) {
				if (isSnookerV2.value) {
					handleOfferSnookerMatchConcession()
					return
				}
				handleFinishMatch()
			}
		}
	})
}
</script>

<style lang="scss" scoped>
@import './playing.scss';
</style>
