// 斯诺克 V2 选手视角布局：大比分记分牌 + 彩球拨盘，邀请裁判、赛制、认输与判局收进「···」菜单。
// 与原生 iOS / Android 的 `snookerV2MenuOptions`、`snookerV2StrikerSide` 保持 1:1。

/**
 * 当前击球方在记分牌上的位置：0 左、1 右、-1 未确定。左侧固定是当前视角下的己方（裁判 / 观赛为选手1）。
 */
export const resolveSnookerStrikerSide = ({ striker, isPlayer1 = true } = {}) => {
	const actor = Number(striker)
	if (actor !== 1 && actor !== 2) return -1
	return actor === (isPlayer1 ? 1 : 2) ? 0 : 1
}

/**
 * 「···」菜单项，顺序即展示顺序。`danger` 标出会改变比赛走向的操作。
 */
export const buildSnookerV2MenuOptions = ({
	viewerRole = 'player1',
	showInviteReferee = false,
	canChangeFormat = false,
	canScore = false,
	canRecordShot = false,
	currentFrameStarted = false,
	respottedBlackPending = false,
	pendingConcessionActor = 0
} = {}) => {
	const options = []
	if (canRecordShot && (viewerRole === 'player1' || viewerRole === 'player2')) {
		options.push({ key: 'opponent_miss', title: '对手未进球', danger: false })
	}
	if (showInviteReferee) options.push({ key: 'invite_referee', title: '邀请裁判', danger: false })
	if (canChangeFormat) options.push({ key: 'snooker_format', title: '对局赛制', danger: false })
	const canDecideFrame = canScore && currentFrameStarted && !respottedBlackPending && !pendingConcessionActor
	if (viewerRole === 'referee') {
		if (canDecideFrame) {
			options.push({ key: 'award_frame_1', title: '本局判给选手1', danger: true })
			options.push({ key: 'award_frame_2', title: '本局判给选手2', danger: true })
			options.push({ key: 'record_concession', title: '记录双方已接受的认输', danger: true })
		}
	} else if (viewerRole !== 'spectator') {
		if (canDecideFrame) options.push({ key: 'concede_frame', title: '提出本局认输', danger: true })
		options.push({ key: 'concede_match', title: '认输整场比赛', danger: true })
	}
	return options
}

/** 拨盘卡片下方的小标签：自由球、手中球与连续 Miss 警告。 */
export const buildSnookerV2Alerts = (state = {}) => {
	const alerts = []
	if (state.freeBallAvailable) alerts.push({ text: '已宣告自由球', danger: false })
	if (state.cueBallInHand) alerts.push({ text: '母球 D 区手中球', danger: false })
	if (state.missWarningActive) alerts.push({ text: '连续 Miss 警告', danger: true })
	return alerts
}
