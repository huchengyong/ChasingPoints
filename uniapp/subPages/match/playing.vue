<template>
	<view class="playing-container" :class="{ 'dark-mode': isDarkMode }">
		<view class="header" :style="{ paddingTop: statusBarHeight + 'px' }">
			<view class="header-content">
				<view class="header-left">
					<!-- 小程序右上角是系统胶囊，V2 的「···」菜单放在左侧 -->
					<button
						v-if="isSnookerV2Layout && snookerV2MenuOptions.length"
						class="header-menu-btn"
						aria-label="对局菜单"
						data-snooker-v2-menu
						@click="openSnookerV2Menu"
					>
						<uni-icons type="more-filled" size="22" :color="isDarkMode ? '#FFF7E1' : '#231C0B'"></uni-icons>
					</button>
				</view>
				<view class="header-center">
					<text class="game-title">{{ gameTypeName }}</text>
					<text v-if="!isSnookerV2Layout" class="game-subtitle">{{ scoreboardSubtitle }}</text>
				</view>
				<view class="header-right"></view>
			</view>
		</view>

		<view class="main-content">
			<view v-if="isSnookerV2Layout" class="snooker-board" data-snooker-board>
				<view class="snooker-board__top">
					<text class="snooker-board__round">{{ currentRoundText }}</text>
					<text class="snooker-board__frames">局分 {{ myScore }} : {{ opponentScore }}</text>
					<view class="snooker-board__sync" @click="handleRetryRealtimeSync">
						<text :class="['snooker-board__sync-dot', { 'is-syncing': isSyncing, 'is-offline': syncStatusView.canRetry }]"></text>
						<text>{{ isSyncing ? '同步中' : syncStatusView.canRetry ? '未连接' : '已同步' }}</text>
					</view>
				</view>
				<view class="snooker-board__row is-names">
					<view class="snooker-board__name">
						<text :class="['snooker-board__nickname', { 'is-active': snookerStrikerSide === 0 }]">{{ myInfo.nickname || '我' }}</text>
						<text :class="['snooker-board__tag', { 'is-mine': !isReferee && !isSpectatorViewer }]">{{ viewerUi.leftIdentity }}</text>
					</view>
					<view class="snooker-board__gap"></view>
					<view class="snooker-board__name">
						<text :class="['snooker-board__nickname', { 'is-active': snookerStrikerSide === 1 }]">{{ opponentInfo.nickname || '对手' }}</text>
						<text class="snooker-board__tag">{{ viewerUi.rightIdentity }}</text>
					</view>
				</view>
				<view class="snooker-board__row is-scores">
					<view class="snooker-board__cell" :aria-label="`${viewerUi.leftIdentity} 本局 ${currentFrameMyScore} 分`">
						<view class="snooker-board__score-wrap">
							<text :class="['snooker-board__score', { 'is-active': snookerStrikerSide === 0 }]">{{ currentFrameMyScore }}</text>
							<view class="snooker-board__avatar is-left" aria-hidden="true">
								<memberAvatar :avatar="myInfo.avatar" :user-id="myInfo.userId" :vip-level="myInfo.vipLevel" :rank-level="myInfo.rankLevel" :size="64" fit-frame />
							</view>
						</view>
					</view>
					<text class="snooker-board__colon" aria-hidden="true">:</text>
					<view class="snooker-board__cell" :aria-label="`${viewerUi.rightIdentity} 本局 ${currentFrameOpponentScore} 分`">
						<view class="snooker-board__score-wrap">
							<text :class="['snooker-board__score', { 'is-active': snookerStrikerSide === 1 }]">{{ currentFrameOpponentScore }}</text>
							<view class="snooker-board__avatar is-right" aria-hidden="true">
								<memberAvatar :avatar="opponentInfo.avatar" :user-id="opponentInfo.userId" :vip-level="opponentInfo.vipLevel" :rank-level="opponentInfo.rankLevel" :size="64" fit-frame />
							</view>
						</view>
					</view>
				</view>
				<view class="snooker-board__row is-turn">
					<view class="snooker-board__cell"><view v-if="snookerStrikerSide === 0" class="snooker-board__turn"></view></view>
					<view class="snooker-board__gap"></view>
					<view class="snooker-board__cell"><view v-if="snookerStrikerSide === 1" class="snooker-board__turn"></view></view>
				</view>
				<view class="snooker-board__divider"></view>
				<view class="snooker-board__stats">
					<text>单杆 <text class="snooker-board__stat">{{ snookerV2State.currentBreak }}</text></text>
					<view v-if="currentFrameStarted" class="snooker-board__remaining" aria-live="polite">
						<text>剩余分数 <text class="snooker-board__stat">{{ snookerRemainingPoints }}</text></text>
						<text v-if="isSnookerOverScored" class="snooker-board__over">已超分</text>
					</view>
					<text>剩余红球 <text class="snooker-board__stat">{{ snookerV2State.redsRemaining }}</text></text>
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
					<text v-if="gameType !== 2" class="scoreboard-meta__text">{{ currentRoundText }}</text>
					<text v-if="gameType !== 2" class="scoreboard-meta__divider">·</text>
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

			<view v-if="isPoolMatchFormatVisible" class="snooker-v2-status snooker-format-overview pool-format-overview">
				<view class="snooker-v2-status__row">
					<text class="snooker-v2-status__phase">对局赛制</text>
					<view
						class="snooker-v2-status__format"
						:class="{ editable: canChangeMatchFormat }"
						@click="toggleMatchFormatEditor"
					>
						<text>{{ poolMatchFormatLabel }}</text>
						<uni-icons v-if="canChangeMatchFormat" type="right" size="14" :color="isDarkMode ? '#9F926E' : '#9A8C67'"></uni-icons>
					</view>
				</view>
				<text class="snooker-format-hint">{{ poolMatchFormatHint }}</text>
				<view v-if="showMatchFormatEditor && canChangeMatchFormat" class="snooker-format-editor">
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
							<view v-for="target in poolTargetOptions" :key="target" class="snooker-target-picker__item">抢 {{ target }} 局制</view>
						</picker-view-column>
					</picker-view>
					<text class="snooker-format-preview">{{ draftPoolMatchFormatHint }}</text>
					<text v-if="matchFormatError" class="snooker-format-error">{{ matchFormatError }}</text>
					<button class="snooker-format-save" :disabled="matchFormatSaving" @click="saveMatchFormat">{{ matchFormatSaving ? '保存中...' : '保存赛制' }}</button>
				</view>
			</view>

			<view v-if="viewerUi.showActionPanel" :class="['action-panel', { 'is-snooker-v2': isSnookerV2Layout }]">
					<view v-if="!isSnookerV2Layout" class="panel-header">
						<text class="panel-title">记分操作</text>
						<text class="panel-desc">{{ actionPanelDescription }}</text>
					</view>

				<view v-if="isRoundWinMode && isReferee" class="referee-action-groups referee-round-win-groups">
					<view v-for="group in refereeRoundWinGroups" :key="group.actor" class="action-column">
						<text :class="['action-column__title', group.actor === 1 ? 'is-me' : 'is-opponent']">{{ group.label }}获胜</text>
						<view class="action-grid is-three">
							<button
								v-for="item in group.options"
								:key="item.type"
								:class="['action-btn', group.actor === 1 ? 'action-btn--me' : 'action-btn--opponent']"
								@click="handleOpponentWin(item.type, item.score, group.actor)"
							>
								<text class="action-btn__title">{{ item.title }}</text>
								<text class="action-btn__desc">{{ item.desc }}</text>
							</button>
						</view>
					</view>
				</view>
				<view v-else-if="isRoundWinMode" class="action-grid is-three">
					<button
						v-for="item in roundWinActionOptions"
						:key="item.type"
						class="action-btn action-btn--opponent"
						@click="handleOpponentWin(item.type, item.score, 2)"
					>
						<text class="action-btn__title">{{ item.title }}</text>
						<text class="action-btn__desc">{{ item.desc }}</text>
					</button>
				</view>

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
							<button v-if="canConcedeSnookerFrame" class="snooker-dial__side is-concede" data-snooker-concede @click="handleConcedeSnookerFrame">认输</button>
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
									aria-label="犯规，长按滑选罚分"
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
						<button v-if="canRecordSnookerStroke && snookerShotState.freeBallAvailable" class="snooker-v2-action is-highlight snooker-dial__free" @click="handleSnookerV2FreeBall">记录自由球</button>
						<view v-if="canRecordSnookerStroke && isReferee" class="snooker-v2-actions is-two">
							<button class="snooker-v2-action snooker-dial__action" @click="handleSnookerV2NoScore">上手结束</button>
							<button class="snooker-v2-action snooker-dial__action is-danger" @click="showSnookerFoulEditor = true">记录犯规</button>
						</view>
						<button v-if="viewerUi.showUndoButton" class="snooker-dial__undo" @click="handleUndo">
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

				<view v-else-if="gameType === 1" class="snooker-layout" data-snooker-v1-panel>
					<view class="snooker-section">
						<view class="snooker-section__head">
							<view class="snooker-section__title-group">
								<text class="action-column__title is-opponent">{{ snookerScoreTitle }}</text>
								<view v-if="isReferee" class="participant-switch" data-referee-score-target>
									<button
										v-for="actor in refereeActors"
										:key="actor"
										:class="['participant-switch__btn', { 'is-active': snookerScoringActor === actor }]"
										@click="snookerScoringActor = actor"
									>
										{{ resolveScoringParticipantLabel({ viewerRole: 'referee', uiActor: actor }) }}
									</button>
								</view>
							</view>
							<text :class="['snooker-red-counter', { 'is-warning': snookerRedBallRemaining <= 2 && !isSnookerRedDisabled, 'is-finished': isSnookerRedDisabled }]">
								{{ snookerRedBallText }}
							</text>
						</view>
						<view class="snooker-stage is-score">
							<view class="snooker-stage__left">
								<view class="snooker-ball-row is-score-top">
									<button
										v-for="item in snookerScoreTopRow"
										:key="item.key"
										:class="['snooker-ball-btn', `is-${item.color}`, { 'is-disabled': isSnookerScoreDisabled(item.score) }]"
										:disabled="isSnookerScoreDisabled(item.score)"
										@click="handleAddScore(item.score)"
									>
										<view class="snooker-ball-btn__ball">
											<text class="snooker-ball-btn__score">{{ item.score }}</text>
										</view>
										<text class="snooker-ball-btn__label">{{ item.name }}</text>
										<text class="snooker-ball-btn__meta">{{ item.score }} 分</text>
									</button>
								</view>
								<view class="snooker-ball-row is-score-bottom">
									<button
										v-for="item in snookerScoreBottomRow"
										:key="item.key"
										:class="['snooker-ball-btn', `is-${item.color}`, { 'is-disabled': isSnookerScoreDisabled(item.score) }]"
										:disabled="isSnookerScoreDisabled(item.score)"
										@click="handleAddScore(item.score)"
									>
										<view class="snooker-ball-btn__ball">
											<text class="snooker-ball-btn__score">{{ item.score }}</text>
										</view>
										<text class="snooker-ball-btn__label">{{ item.name }}</text>
										<text class="snooker-ball-btn__meta">{{ item.score }} 分</text>
									</button>
								</view>
							</view>
							<button
								:class="['snooker-ball-btn', 'is-tall', 'is-primary', `is-${snookerPrimaryScore.color}`, { 'is-disabled': isSnookerScoreDisabled(snookerPrimaryScore.score) }]"
								:disabled="isSnookerScoreDisabled(snookerPrimaryScore.score)"
								@click="handleAddScore(snookerPrimaryScore.score)"
							>
								<view class="snooker-ball-btn__ball">
									<text class="snooker-ball-btn__score">{{ snookerPrimaryScore.score }}</text>
								</view>
								<text class="snooker-ball-btn__label">{{ snookerPrimaryScore.name }}</text>
								<text class="snooker-ball-btn__meta">{{ snookerPrimaryScore.score }} 分</text>
							</button>
						</view>
						<text class="snooker-hint">{{ snookerRedHintText }}</text>
					</view>

					<view class="snooker-section">
						<view class="snooker-section__title-group">
							<text class="action-column__title is-me">{{ snookerFoulTitle }}</text>
							<view v-if="isReferee" class="participant-switch" data-referee-foul-target>
								<button
									v-for="actor in refereeActors"
									:key="actor"
									:class="['participant-switch__btn', { 'is-active': snookerFoulingActor === actor }]"
									@click="snookerFoulingActor = actor"
								>
									{{ resolveScoringParticipantLabel({ viewerRole: 'referee', uiActor: actor }) }}犯规
								</button>
							</view>
						</view>
						<view class="snooker-stage is-foul">
							<view class="snooker-stage__left">
								<view class="snooker-ball-row is-foul-top">
									<button
										v-for="item in snookerFoulTopRow"
										:key="item.key"
										:class="['snooker-ball-btn', 'is-foul', `is-${item.color}`]"
										@click="handleFoulByScore(item.score)"
									>
										<view class="snooker-ball-btn__ball">
											<text class="snooker-ball-btn__score">{{ item.score }}</text>
										</view>
										<text class="snooker-ball-btn__label">{{ item.name }}</text>
										<text class="snooker-ball-btn__meta">犯规 {{ item.score }} 分</text>
									</button>
								</view>
								<view class="snooker-ball-row is-foul-bottom">
									<button
										v-for="item in snookerFoulBottomRow"
										:key="item.key"
										:class="['snooker-ball-btn', 'is-foul', 'is-wide', `is-${item.color}`]"
										@click="handleFoulByScore(item.score)"
									>
										<view class="snooker-ball-btn__ball">
											<text class="snooker-ball-btn__score">{{ item.score }}</text>
										</view>
										<text class="snooker-ball-btn__label">{{ item.name }}</text>
										<text class="snooker-ball-btn__meta">犯规 {{ item.score }} 分</text>
									</button>
								</view>
							</view>
							<button
								:class="['snooker-ball-btn', 'is-foul', 'is-tall', 'is-primary', `is-${snookerPrimaryFoul.color}`]"
								@click="handleFoulByScore(snookerPrimaryFoul.score)"
							>
								<view class="snooker-ball-btn__ball">
									<text class="snooker-ball-btn__score">{{ snookerPrimaryFoul.score }}</text>
								</view>
								<text class="snooker-ball-btn__label">{{ snookerPrimaryFoul.name }}</text>
								<text class="snooker-ball-btn__meta">犯规 {{ snookerPrimaryFoul.score }} 分</text>
							</button>
						</view>
					</view>
				</view>

				<view v-if="gameType === 2 && isReferee" class="jiuqiu-layout referee-jiuqiu-layout">
					<view v-for="group in refereeJiuqiuGroups" :key="group.actor" class="action-column" :data-referee-actor="group.actor">
						<text :class="['action-column__title', group.actor === 1 ? 'is-me' : 'is-opponent']">记到{{ group.label }}</text>
						<button
							:class="['action-btn', group.actor === 1 ? 'action-btn--me' : 'action-btn--opponent']"
							@click="handleOpponentWin(group.options[0].type, group.options[0].score, group.actor)"
						>
							<text class="action-btn__title">{{ group.options[0].title }}</text>
							<text class="action-btn__desc">{{ group.options[0].desc }}</text>
						</button>
						<view class="action-row-two">
							<button
								v-for="item in group.options.slice(1)"
								:key="item.type"
								:class="['action-btn', 'action-btn--compact', group.actor === 1 ? 'action-btn--me' : 'action-btn--opponent']"
								@click="handleOpponentWin(item.type, item.score, group.actor)"
							>
								<text class="action-btn__title">{{ item.title }}</text>
								<text class="action-btn__desc">{{ item.desc }}</text>
							</button>
						</view>
						<button :class="['action-btn', 'action-btn--compact', group.actor === 1 ? 'action-btn--me' : 'action-btn--opponent']" @click="handleFoul(group.actor)">
							<text class="action-btn__title">{{ group.label }}犯规</text>
							<text class="action-btn__desc">{{ group.foulScoringLabel }} +1 分</text>
						</button>
					</view>
				</view>
				<view v-else-if="gameType === 2" class="jiuqiu-layout">
					<view class="action-column">
						<text class="action-column__title is-opponent">记到对手</text>
						<button
							class="action-btn action-btn--opponent"
							@click="handleOpponentWin(jiuqiuNormalOption.type, jiuqiuNormalOption.score, 2)"
						>
							<text class="action-btn__title">{{ jiuqiuNormalOption.title }}</text>
							<text class="action-btn__desc">{{ jiuqiuNormalOption.desc }}</text>
						</button>
						<view class="action-row-two">
							<button
								v-for="item in jiuqiuGoldOptions"
								:key="item.type"
								class="action-btn action-btn--opponent action-btn--compact"
								@click="handleOpponentWin(item.type, item.score, 2)"
							>
								<text class="action-btn__title">{{ item.title }}</text>
								<text class="action-btn__desc">{{ item.desc }}</text>
							</button>
						</view>
					</view>
					<view class="action-column">
						<text class="action-column__title is-me">记到我方</text>
						<button class="action-btn action-btn--me" @click="handleFoul(2)">
							<text class="action-btn__title">对手犯规</text>
							<text class="action-btn__desc">我方 +1 分</text>
						</button>
					</view>
				</view>
			</view>
			<view v-else class="readonly-panel">
				<text class="readonly-panel__title">{{ readonlyPanelTitle }}</text>
				<text class="readonly-panel__desc">{{ readonlyPanelDesc }}</text>
			</view>
		</view>

		<view :class="['footer', { 'is-inline-actions': isInlineFooterActions }]">
			<view v-if="isMatchSettled" class="footer-buttons">
				<button class="footer-btn btn-primary full-width" @click="openMatchResult">查看本场战报</button>
				<button class="footer-btn btn-secondary full-width" @click="handleExitSettledMatch">返回首页</button>
			</view>
			<view v-else class="footer-buttons">
				<button
					v-if="gameType === 1 && viewerUi.showActionPanel && (!isSnookerV2 || (!currentFrameStarted && canStartNextSnookerFrameValue))"
					class="footer-btn btn-secondary full-width"
					@click="handleNextRound"
				>
					开始下一局
				</button>
				<view
					v-if="isChallengeMatchFinishSlider"
					class="finish-slider"
					:class="{ committed: slideCommitted }"
				>
					<view
						class="finish-slider-thumb"
						:class="{ dragging: slideDragging }"
						:style="{ transform: `translateX(${slideThumbOffsetPx}px)` }"
						tabindex="0"
						role="button"
						:aria-label="finishSliderAriaLabel"
						@touchstart="handleSlideTouchStart"
						@touchmove.stop.prevent="handleSlideTouchMove"
						@touchend="handleSlideTouchEnd"
						@touchcancel="handleSlideTouchCancel"
						@mousedown="handleSlideMouseDown"
						@keydown="handleSlideKeydown"
					>
						<text>→</text>
					</view>
					<text class="finish-slider-track-label">{{ finishSliderLabel }}</text>
				</view>
				<text v-if="isChallengeMatchFinishSlider" class="finish-slider-note">{{ finishSlideNote }}</text>
				<button v-if="!isChallengeMatchFinishSlider && viewerUi.showFinishButton" class="footer-btn btn-primary full-width" @click="handleFinishMatch">{{ finishButtonLabel }}</button>
				<button v-if="!isChallengeMatchFinishSlider && viewerUi.showFinishRequestButton" class="footer-btn btn-primary full-width" @click="handleRequestFinish">{{ finishRequestButtonLabel }}</button>
				<button v-if="!isChallengeMatchFinishSlider && showCancelUnscoredButton" class="footer-btn btn-secondary full-width" @click="handleCancelUnscoredMatch">取消对局</button>
			</view>
			<!-- 斯诺克 V2 拨盘卡片底部自带"撤销上一杆"，底部栏不再重复 -->
			<button v-if="!isMatchSettled && viewerUi.showUndoButton && !isSnookerDialVisible" class="undo-btn" @click="handleUndo">撤销</button>
			<text v-if="!isMatchSettled && showUnscoredNineBallWaitHint" class="footer-unscored-hint">尚未记分，开始记分后可结束，或由发起方取消对局</text>
		</view>

		<view v-if="showFinishConfirmDialog" class="finish-confirm-overlay">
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
						aria-label="滑动确认结束对局"
						@touchstart="handleSlideTouchStart"
						@touchmove.stop.prevent="handleSlideTouchMove"
						@touchend="handleSlideTouchEnd"
						@touchcancel="handleSlideTouchCancel"
						@mousedown="handleSlideMouseDown"
						@keydown="handleSlideKeydown"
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
import { matchScore, endRound, startNextRound, matchFoul, matchUndo, cancelMatch, finishMatch, requestFinishMatch, confirmFinishMatch, disputeFinishMatch, withdrawFinishMatch, getMatchDetail, getCurrentMatch, getMatchRefereeQRCode, snookerStroke, snookerFrameAction, updateSnookerFormat, updateMatchFormat } from '@/api/match.js'
import { isSlideFinishKey, isSlideResetKey, shouldCommitOnRelease, slideProgress } from '@/utils/slide-to-confirm.js'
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
import { canCancelUnscoredMatch, resolvePlayingViewerUi } from '@/utils/match-role-view.js'
import {
	buildJiuqiuWinOptions,
	buildRoundWinActionOptions,
	resolveFoulFeedback,
	resolveMatchApiActor,
	resolveScoreFeedback,
	resolveScoringParticipantLabel,
	resolveWinFeedback
} from '@/utils/match-scoring-target.js'
import { resolveSnookerFinishMatchAction, resolveSnookerNextFrameAction } from '@/utils/snooker-frame.js'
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
	isSnookerRulesV2,
	normalizeSnookerV2State,
	settleSnookerTurn,
	snookerBallOnValue
} from '@/utils/snooker-v2.js'
import { resolveAvatarUrl } from '@/utils/user-profile.js'
import { shouldInvalidateRankAfterSettlement } from '@/utils/rank-cache.js'
import { buildSnookerDialView, buildSnookerFoulFan, pickSnookerDialBall, pickSnookerFoulPenalty } from '@/utils/snooker-dial.js'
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
	getPoolMatchFormatHint,
	getPoolMatchFormatLabel,
	isPoolMatchFormatGameType,
	normalizePoolMatchFormat
} from '@/utils/pool-match-format.js'

// ========== 状态管理 ==========
const userStore = useUserStore()
const rankStore = useRankStore()
const activityStore = useActivityStore()

// ========== 响应式数据 ==========
const matchId = ref(null)
const gameType = ref(3) // 1=斯诺克 2=九球追分 3=中式八球 4=美式九球
const matchMode = ref('ranked')
const myScore = ref(0)
const opponentScore = ref(0)
const currentFrameMyScore = ref(0)
const currentFrameOpponentScore = ref(0)
const currentFrameStarted = ref(true)
const currentRound = ref(1)
const serverRevision = ref(0)
const snookerRedBallCount = ref(0)
const snookerClearanceStarted = ref(false)
const snookerClearedColors = ref([])
const snookerExpectedClearanceScore = ref(0)
const snookerClearanceCompleted = ref(false)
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
const snookerScoringActor = ref(1)
const snookerFoulingActor = ref(1)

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

const gameSubtitle = computed(() => {
	if (gameType.value === 1 && isSnookerV2.value) {
		return '后端权威维护击球方、目标球与上手'
	}
	if (isSpectatorViewer.value) {
		return gameType.value === 1 ? '上方为整场 frame，下方同步当前局得分' : '实时同步选手1与选手2比分'
	}
	if (viewerRole.value === 'referee') {
		switch (gameType.value) {
			case 1: return '上方为整场 frame，下方记录当前局得分'
			case 2: return '分别记录选手1与选手2得分'
			case 3:
			case 4: return '明确判定双方的本局胜法'
			default: return ''
		}
	}
	switch (gameType.value) {
		case 1: return '上方为整场 frame，下方记录当前局得分'
		case 2: return '区分我方得分与对手得分'
		case 3: return '明确判定对手的本局胜法'
		case 4: return '明确判定对手的本局胜法'
		default: return ''
	}
})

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
	const hasNextRoundBtn = gameType.value === 1 && viewerUi.value.showActionPanel && (!isSnookerV2.value || (!currentFrameStarted.value && canStartNextSnookerFrameValue.value))
	if (hasNextRoundBtn) return false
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
const isPoolRoundWinGame = computed(() => isPoolMatchFormatGameType(gameType.value))
const isPoolMatchFormatVisible = computed(() => isPoolRoundWinGame.value && matchFormat.value && matchFormat.value !== POOL_MATCH_FORMAT_LEGACY)
const poolMatchFormatLabel = computed(() => getPoolMatchFormatLabel(matchFormat.value, targetWins.value))
const poolMatchFormatHint = computed(() => getPoolMatchFormatHint(matchFormat.value, targetWins.value))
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
	currentFrameStarted: currentFrameStarted.value,
	myScore: myScore.value,
	opponentScore: opponentScore.value
}))
const snookerRedBallMax = 15
const snookerRedBallText = computed(() => `红球 ${snookerRedBallCount.value}/${snookerRedBallMax}`)
const snookerRedBallRemaining = computed(() => Math.max(snookerRedBallMax - snookerRedBallCount.value, 0))
const isSnookerRedDisabled = computed(() => gameType.value === 1 && (snookerRedBallCount.value >= snookerRedBallMax || !currentFrameStarted.value))
const snookerClearedColorNames = computed(() => snookerClearedColors.value.map((score) => getSnookerColorName(score)).filter(Boolean))
const nextSnookerClearanceColorName = computed(() => getSnookerColorName(snookerExpectedClearanceScore.value))
const snookerRedHintText = computed(() => {
	if (!currentFrameStarted.value) {
		return '当前局已结束，可开始下一局，或直接结束整场比赛'
	}
	if (snookerClearanceCompleted.value) {
		return '清彩阶段已完成，请确认本局胜方'
	}
	if (snookerClearanceStarted.value) {
		const clearedText = snookerClearedColorNames.value.length ? `，已完成：${snookerClearedColorNames.value.join('、')}` : ''
		const nextText = nextSnookerClearanceColorName.value ? `，下一颗：${nextSnookerClearanceColorName.value}` : ''
		return `已进入清彩阶段，彩球需按顺序计分${clearedText}${nextText}`
	}
	if (isSnookerRedDisabled.value) return '本局红球已打完，请先记录最后一颗红球后的彩球'
	if (snookerRedBallRemaining.value <= 2) return `本局红球还剩 ${snookerRedBallRemaining.value} 颗`
	return '斯诺克最多打完15套红球'
})

const isMatchSettled = computed(() => matchStatus.value === 2)
const syncStatusView = computed(() => resolveMatchSyncStatus({
	isSyncing: isSyncing.value,
	wsState: wsState.value,
	matchStatus: matchStatus.value
}))
const syncStatusText = computed(() => syncStatusView.value.text)
const readonlyPanelTitle = computed(() => {
	if (viewerRole.value === 'spectator' || !viewerRole.value) return '当前为只读观赛'
	if (finishState.value === 'pending_confirmation') return '等待结束确认'
	return '当前为只读'
})

const readonlyPanelDesc = computed(() => {
	if (viewerUi.value.readonlyHint) return viewerUi.value.readonlyHint
	return isSpectatorViewer.value ? '比分将随现场实时同步' : '请等待裁判完成记分操作'
})

const actionPanelDescription = computed(() => {
	if (!canScore.value) {
		if (viewerUi.value.readonlyHint) return viewerUi.value.readonlyHint
		return isSpectatorViewer.value ? '比分将随现场实时同步' : '当前由裁判负责记分'
	}
	if (gameType.value === 1 && isSnookerV2.value) return '按当前击球方和目标球记录一次真实击球结果'
	if (viewerRole.value === 'referee') {
		switch (gameType.value) {
			case 1:
				return '分别选择得分方和犯规方，再记录对应球值'
			case 2:
				return '为选手1或选手2记录得分与犯规'
			case 3:
			case 4:
				return '以下按钮会判给对应选手本局胜'
			default:
				return '请按选手1 / 选手2 的实际结果记分'
		}
	}
	switch (gameType.value) {
		case 1:
			return '对手每进一个球，都在下方点击对应的球进行记分'
		case 2:
			return '对手普胜/大小金记到对手，对手犯规记到我方'
		case 3:
		case 4:
			return '以下按钮都会判给对手本局胜'
		default:
			return '请确认分数归属后再点击'
	}
})

const isReferee = computed(() => viewerRole.value === 'referee')
const isSnookerV2 = computed(() => gameType.value === 1 && snookerRulesVersion.value === 2)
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
// 选手长按犯规按钮展开罚分扇面，只选 4～7 分；其余犯规细节只有裁判记录。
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
const snookerStrikerSide = computed(() => resolveSnookerStrikerSide({
	striker: snookerV2State.value.striker,
	isPlayer1: isPlayer1.value
}))
const isSnookerDialVisible = computed(() => isSnookerV2Layout.value &&
	viewerUi.value.showActionPanel &&
	currentFrameStarted.value &&
	!snookerV2State.value.pendingConcessionActor &&
	!snookerV2State.value.respottedBlackPending)
const canRecordSnookerStroke = computed(() => isSnookerDialVisible.value && [1, 2].includes(snookerV2State.value.striker))
const isOpponentAtTable = computed(() => snookerV2State.value.striker !== viewerFixedActor.value)
const snookerV2Alerts = computed(() => buildSnookerV2Alerts(snookerV2State.value))
const snookerV2MenuOptions = computed(() => buildSnookerV2MenuOptions({
	viewerRole: viewerRole.value,
	showInviteReferee: showInviteRefereeAction.value,
	canChangeFormat: canChangeSnookerFormat.value,
	canScore: viewerUi.value.showActionPanel,
	currentFrameStarted: currentFrameStarted.value,
	respottedBlackPending: snookerV2State.value.respottedBlackPending,
	pendingConcessionActor: snookerV2State.value.pendingConcessionActor
}))
const canOfferCurrentFrameConcession = computed(() => canOfferSnookerFrameConcession(
	snookerV2State.value,
	viewerFixedActor.value,
	currentFrameMyScore.value,
	currentFrameOpponentScore.value
))
const canConcedeSnookerFrame = computed(() => !isReferee.value && canRecordSnookerStroke.value && canOfferCurrentFrameConcession.value)
const snookerRemainingPoints = computed(() => getSnookerV2RemainingPoints(snookerV2State.value))
const isSnookerOverScored = computed(() => [1, 2].some((actor) => canOfferSnookerFrameConcession(
	snookerV2State.value,
	actor,
	actor === 1 ? currentFrameMyScore.value : currentFrameOpponentScore.value,
	actor === 1 ? currentFrameOpponentScore.value : currentFrameMyScore.value
)))
const isRoundWinMode = computed(() => gameType.value === 3 || gameType.value === 4)
const refereeActors = [1, 2]

const roundWinActionOptions = computed(() => buildRoundWinActionOptions({
	gameType: gameType.value,
	viewerRole: viewerRole.value,
	uiActor: 2
}))

const refereeRoundWinGroups = computed(() => refereeActors.map(actor => ({
	actor,
	label: resolveScoringParticipantLabel({ viewerRole: 'referee', uiActor: actor }),
	options: buildRoundWinActionOptions({ gameType: gameType.value, viewerRole: 'referee', uiActor: actor })
})))

const snookerScoreBalls = computed(() => ([
	{ key: 'red', name: '红球', color: 'red', score: 1 },
	{ key: 'yellow', name: '黄球', color: 'yellow', score: 2 },
	{ key: 'green', name: '绿球', color: 'green', score: 3 },
	{ key: 'brown', name: '咖啡球', color: 'brown', score: 4 },
	{ key: 'blue', name: '蓝球', color: 'blue', score: 5 },
	{ key: 'pink', name: '粉球', color: 'pink', score: 6 },
	{ key: 'black', name: '黑球', color: 'black', score: 7 }
]))

const snookerPrimaryScore = computed(() => snookerScoreBalls.value[0])
const snookerScoreTopRow = computed(() => snookerScoreBalls.value.slice(1, 4))
const snookerScoreBottomRow = computed(() => snookerScoreBalls.value.slice(4))

const snookerFoulOptions = computed(() => ([
	{ key: 'foul4', name: '犯规 4 分', color: 'brown', score: 4 },
	{ key: 'foul5', name: '犯规 5 分', color: 'blue', score: 5 },
	{ key: 'foul6', name: '犯规 6 分', color: 'pink', score: 6 },
	{ key: 'foul7', name: '犯规 7 分', color: 'black', score: 7 }
]))

const snookerPrimaryFoul = computed(() => snookerFoulOptions.value[0])
const snookerFoulTopRow = computed(() => snookerFoulOptions.value.slice(1, 3))
const snookerFoulBottomRow = computed(() => snookerFoulOptions.value.slice(3))

const jiuqiuWinOptions = computed(() => buildJiuqiuWinOptions({
	viewerRole: viewerRole.value,
	uiActor: 2
}))

const jiuqiuNormalOption = computed(() => jiuqiuWinOptions.value[0])
const jiuqiuGoldOptions = computed(() => jiuqiuWinOptions.value.slice(1))
const refereeJiuqiuGroups = computed(() => refereeActors.map(actor => ({
	actor,
	label: resolveScoringParticipantLabel({ viewerRole: 'referee', uiActor: actor }),
	foulScoringLabel: resolveScoringParticipantLabel({ viewerRole: 'referee', uiActor: actor === 1 ? 2 : 1 }),
	options: buildJiuqiuWinOptions({ viewerRole: 'referee', uiActor: actor })
})))
const snookerScoreTitle = computed(() => isReferee.value
	? `给${resolveScoringParticipantLabel({ viewerRole: 'referee', uiActor: snookerScoringActor.value })}计分`
	: '进球')
const snookerFoulTitle = computed(() => isReferee.value
	? `${resolveScoringParticipantLabel({ viewerRole: 'referee', uiActor: snookerFoulingActor.value })}犯规，给${resolveScoringParticipantLabel({ viewerRole: 'referee', uiActor: snookerFoulingActor.value === 1 ? 2 : 1 })}加分`
	: '犯规')

// ========== 生命周期 ==========
onLoad((options) => {
	if (options.match_id) {
		matchId.value = parseInt(options.match_id)
	}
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
	if (canStayOnPlayingPage) {
		connectWebSocket()
	}
})

onShow(() => {
	isPageVisible.value = true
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
	if (!canStayOnPlayingPage || isLeavingPlayingPage.value) {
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
	} catch (error) {
		console.error('[MatchPlaying] 加载对局信息失败', { matchId: matchId.value, error })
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
	if (degradedSyncTimer || !isPageVisible.value || !wsHandlersReady || isMatchSettled.value) return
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
	snookerRedBallCount.value = payload.red_ball_count || 0
	snookerClearanceStarted.value = !!payload.snooker_clearance_started
	snookerClearedColors.value = Array.isArray(payload.snooker_cleared_colors) ? payload.snooker_cleared_colors : []
	snookerExpectedClearanceScore.value = payload.snooker_expected_clearance_score || 0
	snookerClearanceCompleted.value = !!payload.snooker_clearance_completed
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
		uni.showToast({ title: '赛制已更新', icon: 'none' })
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
const finishSliderLabel = computed(() => (canRequestFinish.value ? '向右滑动发起结束 ››' : '向右滑动结束对局 ››'))
const finishSliderAriaLabel = computed(() => (canRequestFinish.value ? '向右滑动发起结束' : '向右滑动结束对局'))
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
		slideTrackMaxPx.value = Math.max(trackRect.width - thumbRect.width, 1)
	})
}

const updateSlideFromX = (clientX) => {
	if (slideTrackMaxPx.value <= 0) {
		measureSlideTrack()
		return
	}
	// 进度 = 手指自起点位移 / 可拖动距离；只有从滑块起点开始拖动才可能到达终点。
	slideProgressRatio.value = slideProgress(clientX - slideDragStartX.value, slideTrackMaxPx.value)
}

const slideDragStartX = ref(0)

const handleSlideTouchStart = (event) => {
	const touch = event?.touches?.[0] || event?.changedTouches?.[0]
	if (!touch) return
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

// 同一时刻只有一个滑块：确认弹窗里的滑块确认结束；底部滑块对排位发起确认、对练习直接结束。
const executeSlideCommit = async () => {
	if (showFinishConfirmDialog.value && finishConfirmView.value.showConfirm) {
		await handleConfirmFinish()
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

const getSnookerColorName = (score) => {
	switch (score) {
		case 2: return '黄球'
		case 3: return '绿球'
		case 4: return '咖啡球'
		case 5: return '蓝球'
		case 6: return '粉球'
		case 7: return '黑球'
		default: return ''
	}
}

const isSnookerScoreDisabled = (score) => {
	if (gameType.value !== 1) return false
	if (!currentFrameStarted.value) return true
	if (score === 1) return isSnookerRedDisabled.value
	if (!snookerClearanceStarted.value) return false
	if (snookerExpectedClearanceScore.value > 0) {
		return score !== snookerExpectedClearanceScore.value
	}
	return false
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
	if (!isSyncing.value) {
		uni.showLoading({ title: '正在同步比分...', mask: false })
		setTimeout(() => uni.hideLoading(), 300)
	} else {
		// 收到局结束消息，关闭同步loading
		hideSyncLoading()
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
	
	if (isSnookerV2.value) {
		uni.showToast({ title: `本局已判给${snookerActorLabel(data.winner)}`, icon: 'none' })
		return
	}
	// 根据当前用户视角判断是否是自己赢
	let isMyWin = false
	if (isPlayer1.value) {
		isMyWin = data.actor === 'me'
	} else {
		isMyWin = data.actor === 'opponent'
	}
	
	uni.showToast({
		title: viewerRole.value === 'referee'
			? `本局已判给${data.winner === 1 ? '选手1' : '选手2'}`
			: (isMyWin ? '你赢得本局' : '对手赢得本局'),
		icon: 'none'
	})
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
		uni.showToast({ title: successMessage || '本杆已记录', icon: 'none' })
		handleSettledIfNeeded(res)
		return true
	} catch (error) {
		hideSyncLoading()
		console.error('[MatchPlaying] 斯诺克击球提交失败', error)
		uni.showToast({ title: '操作失败', icon: 'none' })
		return false
	}
}

const submitSnookerV2FrameAction = async (payload, successMessage) => {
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
		uni.showToast({ title: successMessage || '裁判决定已记录', icon: 'none' })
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
		}), '已记录1颗红球')
		return
	}
	// 目标球是红球时，要先记红球才能记彩球。
	if (state.ballOn === 'red') return
	await submitSnookerV2Stroke(buildSnookerV2PotPayload({
		state,
		actor,
		ballOnValue: item.value,
		ballOnPotted: true
	}), `已记录${item.label} ${item.value}分`)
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

// 部分平台长按后仍会补发 click，用这个标记避免一次长按算两次操作。
let snookerDialLongPressed = false

const handleSnookerDialPressStart = () => {
	snookerDialLongPressed = false
	snookerDialPressing.value = !snookerDialView.value.hub.disabled
	if (snookerDialView.value.canOpenColors) measureSnookerDialStage()
}

const handleSnookerDialSlide = (event) => {
	if (!snookerDialColorsOpen.value) return
	const touch = event?.touches?.[0] || event?.changedTouches?.[0]
	const value = pickSnookerDialBall(touch, snookerDialStageRect)
	if (value && value !== snookerDialActiveBall.value) vibrateSnookerDial('light')
	snookerDialActiveBall.value = value
}

// 按住红球滑到彩边上松手即记分；在别处松手只回到红球。按住期间局面被推进时彩边已收起，不会误记。
const handleSnookerDialRelease = () => {
	const value = snookerDialColorsOpen.value ? snookerDialActiveBall.value : 0
	closeSnookerDialColors()
	if (value) potSnookerDialValue(value)
}

const activateSnookerDialHub = () => {
	const { hub } = snookerDialView.value
	if (hub.disabled) return
	if (hub.action === 'close') closeSnookerDialColors()
	else if (hub.action === 'miss') {
		vibrateSnookerDial('light')
		handleSnookerV2NoScore()
	} else if (hub.value) potSnookerDialValue(hub.value)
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
	snookerDialPressing.value = false
	snookerDialLongPressed = true
	if (snookerDialView.value.canOpenColors) {
		vibrateSnookerDial('medium')
		snookerDialColorsOpen.value = true
	} else if (snookerDialView.value.needsRed) uni.showToast({ title: '先记一颗红球，再选彩球', icon: 'none' })
	else activateSnookerDialHub()
}

const closeSnookerFoulFan = () => {
	snookerFoulOpen.value = false
	snookerFoulActivePenalty.value = 0
}

// 犯规按钮的屏幕位置，按下时测量，供滑选换算罚分。
let snookerFoulButtonRect = null
let snookerFoulLongPressed = false

const handleSnookerFoulPressStart = () => {
	snookerFoulLongPressed = false
	snookerFoulButtonRect = null
	uni.createSelectorQuery().select('.snooker-dial__side.is-foul').boundingClientRect((rect) => {
		snookerFoulButtonRect = rect
	}).exec()
}

const handleSnookerFoulLongPress = () => {
	snookerFoulLongPressed = true
	if (isSyncing.value) return
	vibrateSnookerDial('medium')
	snookerFoulOpen.value = true
}

const handleSnookerFoulSlide = (event) => {
	if (!snookerFoulOpen.value) return
	const touch = event?.touches?.[0] || event?.changedTouches?.[0]
	const value = pickSnookerFoulPenalty(touch, snookerFoulButtonRect, snookerPlayerFoulMinimum.value)
	if (value && value !== snookerFoulActivePenalty.value) vibrateSnookerDial('light')
	snookerFoulActivePenalty.value = value
}

// 滑到罚分上松手即记录；在别处松手只收起扇面。按住期间局面被推进时扇面已收起，不会误记。
const handleSnookerFoulRelease = () => {
	const penalty = snookerFoulOpen.value ? snookerFoulActivePenalty.value : 0
	closeSnookerFoulFan()
	if (!penalty) return
	vibrateSnookerDial('light')
	submitSnookerV2Stroke(buildSnookerV2FoulPayload({
		state: snookerFoulState.value,
		actor: snookerFoulState.value.striker,
		penalty,
		ballOnValue: 2
	}), `已记录犯规${penalty}分`)
}

const handleSnookerFoulTap = () => {
	if (snookerFoulLongPressed) {
		snookerFoulLongPressed = false
		return
	}
	uni.showToast({ title: '长按犯规，滑选罚分', icon: 'none' })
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
	}), '自由球结果已记录')
}

const handleSnookerV2NoScore = async () => {
	if (!canRecordSnookerStroke.value || (!isReferee.value && !isOpponentAtTable.value)) return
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
	}), `已记录犯规${snookerFoulPenalty.value}分`)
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

// 对方超分后直接认输本局，不需要对方同意。
const handleConcedeSnookerFrame = () => {
	const actor = viewerFixedActor.value
	if (!actor) return
	if (!canOfferCurrentFrameConcession.value) {
		uni.showToast({ title: '对方还没有超分，不能认输本局', icon: 'none' })
		return
	}
	uni.showModal({
		title: '认输本局',
		content: '本局立即结束，判对方赢。',
		confirmText: '认输',
		success: async ({ confirm }) => {
			if (!confirm) return
			await submitSnookerV2FrameAction({ actor, action: 'concede_frame' }, '本局已认输')
		}
	})
}

const openSnookerV2Menu = async () => {
	const options = snookerV2MenuOptions.value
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
		case 'concede_frame':
			handleConcedeSnookerFrame()
			break
		case 'concede_match':
			handleOfferSnookerMatchConcession()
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
 * 加分（斯诺克模式）
 */
const handleAddScore = async (score) => {
	if (!ensureViewerCapability(canScore.value, '当前只有裁判可以记分')) return
	if (!matchId.value || isSyncing.value) return
	if (!currentFrameStarted.value) {
		uni.showToast({ title: '请先开始下一局', icon: 'none' })
		return
	}
	if (score === 1 && isSnookerRedDisabled.value) {
		uni.showToast({ title: '本局红球已打完，请改为彩球计分', icon: 'none' })
		return
	}
	if (score > 1 && isSnookerScoreDisabled(score)) {
		const nextText = nextSnookerClearanceColorName.value ? `请先记 ${nextSnookerClearanceColorName.value}` : `${getSnookerColorName(score)}当前不可计分`
		uni.showToast({ title: nextText, icon: 'none' })
		return
	}
	
		try {
			showSyncLoading()
			const scoringActor = isReferee.value ? snookerScoringActor.value : 2
			const res = await matchScore(buildActionRequest({
				match_id: matchId.value,
				actor: convertActor(scoringActor),
				score: score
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
			pageLog('加分HTTP成功', { matchId: matchId.value, score, scoringActor, serverRevision: res?.server_revision ?? res?.snapshot?.server_revision })
			if (handleSettledIfNeeded(res)) return
			uni.showToast({ title: resolveScoreFeedback({ viewerRole: viewerRole.value, uiActor: scoringActor, score }), icon: 'none' })
		} catch (error) {
		console.error('[MatchPlaying] 加分失败', { matchId: matchId.value, score, error })
		hideSyncLoading()
		uni.showToast({ title: error?.message || '操作失败', icon: 'none' })
	}
}

/**
 * 犯规 (九球模式)
 * @param actor - UI视角的actor，1=我方犯规，2=对手犯规
 */
const handleFoul = async (actor) => {
	if (!ensureViewerCapability(canScore.value, '当前只有裁判可以记分')) return
	if (!matchId.value || isSyncing.value) return
	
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
			if (handleSettledIfNeeded(res)) return
			uni.showToast({ title: resolveFoulFeedback({ viewerRole: viewerRole.value, foulingActor: actor, score: 1 }), icon: 'none' })
		} catch (error) {
		console.error('[MatchPlaying] 犯规失败', { matchId: matchId.value, actor, error })
		hideSyncLoading()
		uni.showToast({ title: '操作失败', icon: 'none' })
	}
}

const handleFoulByScore = async (score) => {
	if (!ensureViewerCapability(canScore.value, '当前只有裁判可以记分')) return
	if (!matchId.value || isSyncing.value) return

		try {
			showSyncLoading()
			const foulingActor = isReferee.value ? snookerFoulingActor.value : 1
			const res = await matchFoul(buildActionRequest({
				match_id: matchId.value,
				actor: convertActor(foulingActor),
				score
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
			pageLog('犯规加分HTTP成功', { matchId: matchId.value, score, foulingActor, serverRevision: res?.server_revision ?? res?.snapshot?.server_revision })
			if (handleSettledIfNeeded(res)) return
			uni.showToast({ title: resolveFoulFeedback({ viewerRole: viewerRole.value, foulingActor, score }), icon: 'none' })
		} catch (error) {
		console.error('[MatchPlaying] 犯规加分失败', { matchId: matchId.value, score, error })
		hideSyncLoading()
		uni.showToast({ title: '操作失败', icon: 'none' })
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
			if (handleSettledIfNeeded(res)) return
			uni.showToast({ title: resolveWinFeedback({ viewerRole: viewerRole.value, uiActor: winnerActor }), icon: 'none' })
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
	if (isSnookerV2.value) {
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
		return
	}

	const nextFrameAction = resolveSnookerNextFrameAction({
		currentFrameStarted: currentFrameStarted.value,
		myFrameScore: currentFrameMyScore.value,
		opponentFrameScore: currentFrameOpponentScore.value
	})
	if (nextFrameAction.action === 'blocked') {
		uni.showToast({ title: nextFrameAction.message, icon: 'none' })
		return
	}

	const nextFrameWinnerLabel = resolveScoringParticipantLabel({
		viewerRole: viewerRole.value,
		uiActor: nextFrameAction.winner
	})
	const modalContent = nextFrameAction.action === 'settle_and_start_next_round'
		? `将按当前局比分 ${currentFrameMyScore.value}:${currentFrameOpponentScore.value} 自动判定${nextFrameWinnerLabel}赢下本局，并开始下一局。`
		: '确定要开始新的一局吗？'

	uni.showModal({
		title: '开始下一局',
		content: modalContent,
		success: async (res) => {
			if (res.confirm) {
				try {
						if (nextFrameAction.action === 'settle_and_start_next_round') {
							const settleRes = await endRound(buildActionRequest({
								match_id: matchId.value,
								winner: convertActor(nextFrameAction.winner),
								win_type: 'normal',
								score: 1
							}))
							if (!settleRes?.success) {
								applyWriteResponse(settleRes)
								uni.showToast({ title: settleRes?.message || '本局结算失败', icon: 'none' })
								return
							}
							applyWriteResponse(settleRes)
						}

						const result = await startNextRound(buildActionRequest({
							match_id: matchId.value
						}))
						if (!result?.success) {
							applyWriteResponse(result)
							uni.showToast({ title: result?.message || '操作失败', icon: 'none' })
							return
						}
						applyWriteResponse(result)
						pageLog('开始下一局HTTP成功', { matchId: matchId.value, roundNo: result.round_no, serverRevision: result?.server_revision ?? result?.snapshot?.server_revision })
						uni.showToast({
							title: `第${result.round_no}局开始`,
							icon: 'none'
						})
					} catch (error) {
						console.error('[MatchPlaying] 开始下一局失败', { matchId: matchId.value, error })
						uni.showToast({ title: '操作失败', icon: 'none' })
				}
			}
		}
	})
}

/**
 * 撤销
 */
const handleUndo = async () => {
	if (!ensureViewerCapability(canUndo.value, '当前只有裁判可以撤销操作')) return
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
