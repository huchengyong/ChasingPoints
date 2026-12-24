package match

import (
	"context"
	"fmt"
	"time"

	logicx "chasing_points/internal/logic"
	achievementx "chasing_points/internal/logic/achievement"
	publiclogic "chasing_points/internal/logic/public"
	seasonlogic "chasing_points/internal/logic/season"
	"chasing_points/internal/model"
	"chasing_points/internal/pkg/ws"
	"chasing_points/internal/ranking"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
	"gorm.io/gorm"
)

type FinishMatchLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 结束对局
func NewFinishMatchLogic(ctx context.Context, svcCtx *svc.ServiceContext) *FinishMatchLogic {
	return &FinishMatchLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *FinishMatchLogic) FinishMatch(req *types.FinishMatchReq) (resp *types.FinishMatchResp, err error) {
	return l.finishMatchImmediately(req, false)
}

func (l *FinishMatchLogic) finishMatchImmediately(req *types.FinishMatchReq, force bool) (resp *types.FinishMatchResp, err error) {
	// 获取用户ID
	userId, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.FinishMatchResp{Success: false}, nil
	}

	// 查询对局
	match, err := l.svcCtx.MatchModel.FindById(req.MatchId)
	if err != nil || match == nil {
		l.Logger.Errorf("对局不存在: %v", err)
		return &types.FinishMatchResp{Success: false}, nil
	}
	// 验证用户权限；约球创建的比赛放宽参赛方单方结束（裁判接管也只放宽结束）。
	challengeFinisher := isChallengeFinisher(match, userId)
	_, authorityErr := validateMatchWriteAuthority(match, userId)
	if authorityErr != nil && challengeFinisher && authorityErr == errMatchWriteForbiddenByReferee {
		authorityErr = nil
	}
	if authorityErr != nil {
		if authorityErr == errMatchViewerNotParticipant {
			l.Logger.Errorf("用户不是对局参与者: matchUserId=%d, matchOpponentId=%v, refereeUserId=%v, currentUserId=%d",
				match.UserId, match.OpponentId, match.RefereeUserId, userId)
			return &types.FinishMatchResp{Success: false}, nil
		}
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			l.Logger.Errorf("加载权限拒绝快照失败: matchId=%d, userId=%d, err=%v", match.Id, userId, stateErr)
			return &types.FinishMatchResp{Success: false, Accepted: false}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		result := 3
		if match.Result != nil {
			result = *match.Result
		}
		return &types.FinishMatchResp{
			Success:        false,
			Accepted:       false,
			Result:         result,
			ServerRevision: view.Snapshot.ServerRevision,
			Snapshot:       view.Snapshot,
			MyScore:        scoreView.MyScore,
			OpponentScore:  scoreView.OpponentScore,
		}, nil
	}
	if req.ClientActionId == "" {
		return &types.FinishMatchResp{Success: false, Accepted: false}, nil
	}
	existingAction, err := l.svcCtx.MatchModel.FindActionByClientActionID(match.Id, req.ClientActionId)
	if err != nil {
		l.Logger.Errorf("查询幂等操作失败: matchId=%d, clientActionId=%s, err=%v", match.Id, req.ClientActionId, err)
		return &types.FinishMatchResp{Success: false, Accepted: false}, nil
	}
	if existingAction != nil {
		if existingAction.ActionType != "match_end" || existingAction.Actor != resolveFinishActionActor(match, userId) || existingAction.BaseRevision != req.BaseRevision {
			return &types.FinishMatchResp{Success: false, Accepted: false, ClientActionId: req.ClientActionId}, nil
		}
		if model.NormalizeMatchMode(match.MatchMode) == model.MatchModeRanked {
			l.awardMemberGrowthForMatch(match.Id, match.UserId, match.OpponentId)
		}
		l.syncAchievementProgressForCompletedMatch(match)
		// 幂等重放补发失效事件：首次提交后的通知可能因快照失败而漏发。
		result := 3
		if match.Result != nil {
			result = *match.Result
		}
		broadcastRankInfoUpdated(match, result)
		broadcastUserDataUpdated(match, result, nil)
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			l.Logger.Errorf("加载重放快照失败: matchId=%d, clientActionId=%s, err=%v", match.Id, req.ClientActionId, stateErr)
			return &types.FinishMatchResp{Success: false, Accepted: false}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		// 合法重放补发比赛终态广播：首次提交后可能因快照失败漏发 match_end。
		broadcastMatchEnd(match, result, view.Snapshot)
		return &types.FinishMatchResp{
			Accepted:       true,
			Success:        true,
			Result:         result,
			ClientActionId: req.ClientActionId,
			ServerRevision: view.Snapshot.ServerRevision,
			Snapshot:       view.Snapshot,
			MyScore:        scoreView.MyScore,
			OpponentScore:  scoreView.OpponentScore,
		}, nil
	}
	finishBasis, _, err := snookerBetweenFramesView(l.svcCtx, nil, match)
	if err != nil {
		return &types.FinishMatchResp{Success: false, Accepted: false, Message: "加载对局状态失败"}, nil
	}
	if isSnookerV2Match(match) && !snookerNormalFinishEligible(finishBasis) {
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			return &types.FinishMatchResp{Success: false, Accepted: false, Message: "加载对局快照失败"}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		return &types.FinishMatchResp{
			Success:        false,
			Accepted:       false,
			Message:        "当前斯诺克赛制尚未满足正常结束条件",
			ClientActionId: req.ClientActionId,
			ServerRevision: view.Snapshot.ServerRevision,
			Snapshot:       view.Snapshot,
			MyScore:        scoreView.MyScore,
			OpponentScore:  scoreView.OpponentScore,
		}, nil
	}
	if model.IsFlexiblePoolMatch(match) && !poolNormalFinishEligible(match) {
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			return &types.FinishMatchResp{Success: false, Accepted: false, Message: "加载对局快照失败"}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		return &types.FinishMatchResp{
			Success:        false,
			Accepted:       false,
			Message:        "当前赛制尚未满足正常结束条件",
			ClientActionId: req.ClientActionId,
			ServerRevision: view.Snapshot.ServerRevision,
			Snapshot:       view.Snapshot,
			MyScore:        scoreView.MyScore,
			OpponentScore:  scoreView.OpponentScore,
		}, nil
	}
	if isNineBallMatch(match) && !nineBallNormalFinishEligible(match) {
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			return &types.FinishMatchResp{Success: false, Accepted: false, Message: "加载对局快照失败"}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		return &types.FinishMatchResp{
			Success:        false,
			Accepted:       false,
			Message:        "当前九球追分尚未记分，无法结束对局",
			ClientActionId: req.ClientActionId,
			ServerRevision: view.Snapshot.ServerRevision,
			Snapshot:       view.Snapshot,
			MyScore:        scoreView.MyScore,
			OpponentScore:  scoreView.OpponentScore,
		}, nil
	}
	if !force && shouldRequestRankedFinish(match, userId) {
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			return &types.FinishMatchResp{Success: false, Accepted: false, Message: "加载对局快照失败"}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		return &types.FinishMatchResp{
			Success:        false,
			Accepted:       false,
			Message:        "本场排位赛需要双方确认，请使用结束确认流程",
			Result:         3,
			ClientActionId: req.ClientActionId,
			ServerRevision: view.Snapshot.ServerRevision,
			Snapshot:       view.Snapshot,
			MyScore:        scoreView.MyScore,
			OpponentScore:  scoreView.OpponentScore,
		}, nil
	}
	if err := validateMatchActionMeta(matchActionMeta{
		ClientActionID: req.ClientActionId,
		BaseRevision:   req.BaseRevision,
	}, match.SyncRevision); err != nil {
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			l.Logger.Errorf("加载冲突快照失败: matchId=%d, clientActionId=%s, err=%v", match.Id, req.ClientActionId, stateErr)
			return &types.FinishMatchResp{Success: false, Accepted: false}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		result := 3
		if match.Result != nil {
			result = *match.Result
		}
		return &types.FinishMatchResp{
			Accepted:       false,
			Success:        false,
			Result:         result,
			ClientActionId: req.ClientActionId,
			ServerRevision: view.Snapshot.ServerRevision,
			Snapshot:       view.Snapshot,
			MyScore:        scoreView.MyScore,
			OpponentScore:  scoreView.OpponentScore,
		}, nil
	}

	var settlement finishMatchSettlement
	err = l.svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		var err error
		settlement, err = l.settleMatchWithTx(tx, match, userId, req)
		return err
	})
	if err != nil {
		if isRetryableMatchWriteError(err) {
			replayState, replayErr := reloadMatchWriteReplayState(l.svcCtx, userId, req.MatchId, req.ClientActionId)
			if replayErr != nil {
				l.Logger.Errorf("重载写入快照失败: matchId=%d, clientActionId=%s, err=%v", req.MatchId, req.ClientActionId, replayErr)
				return &types.FinishMatchResp{Success: false, Accepted: false}, nil
			}
			scoreView := buildMatchWriteScoreView(userId, replayState.Match)
			result := 3
			if replayState.Match != nil && replayState.Match.Result != nil {
				result = *replayState.Match.Result
			}
			if replayState.ExistingAction != nil {
				if replayState.Match == nil ||
					replayState.ExistingAction.ActionType != "match_end" ||
					replayState.ExistingAction.Actor != resolveFinishActionActor(replayState.Match, userId) ||
					replayState.ExistingAction.BaseRevision != req.BaseRevision ||
					replayState.Match.Status != 2 {
					// 只有已提交的结束动作才能报告结束成功并广播终态；
					// 幂等键被其他操作（如记局）占用时按普通冲突返回。
					return &types.FinishMatchResp{
						Accepted:       false,
						Success:        false,
						Result:         result,
						ClientActionId: req.ClientActionId,
						ServerRevision: replayState.View.Snapshot.ServerRevision,
						Snapshot:       replayState.View.Snapshot,
						MyScore:        scoreView.MyScore,
						OpponentScore:  scoreView.OpponentScore,
					}, nil
				}
				if model.NormalizeMatchMode(replayState.Match.MatchMode) == model.MatchModeRanked {
					l.awardMemberGrowthForMatch(replayState.Match.Id, replayState.Match.UserId, replayState.Match.OpponentId)
				}
				l.syncAchievementProgressForCompletedMatch(replayState.Match)
				// 幂等重放补发失效事件：首次提交后的通知可能因快照失败而漏发。
				broadcastRankInfoUpdated(replayState.Match, result)
				broadcastUserDataUpdated(replayState.Match, result, nil)
				broadcastMatchEnd(replayState.Match, result, replayState.View.Snapshot)
				return &types.FinishMatchResp{
					Accepted:       true,
					Success:        true,
					Result:         result,
					ClientActionId: req.ClientActionId,
					ServerRevision: replayState.View.Snapshot.ServerRevision,
					Snapshot:       replayState.View.Snapshot,
					MyScore:        scoreView.MyScore,
					OpponentScore:  scoreView.OpponentScore,
				}, nil
			}
			return &types.FinishMatchResp{
				Accepted:       false,
				Success:        false,
				Result:         result,
				ClientActionId: req.ClientActionId,
				ServerRevision: replayState.View.Snapshot.ServerRevision,
				Snapshot:       replayState.View.Snapshot,
				MyScore:        scoreView.MyScore,
				OpponentScore:  scoreView.OpponentScore,
			}, nil
		}
		l.Logger.Errorf("结束对局事务失败: %v", err)
		return &types.FinishMatchResp{Success: false}, nil
	}
	result := settlement.Result
	return l.finishMatchPostCommit(req, userId, match, result, settlement.CompetitiveRevisions, settlement.SeasonID)
}

func (l *FinishMatchLogic) finishMatchPostCommit(req *types.FinishMatchReq, userId int64, match *model.Match, result int, competitiveRevisions map[int64]int64, seasonID int64) (*types.FinishMatchResp, error) {
	// 对局用杆记录只是附加信息：失败只记日志，不影响完成与结算；放在广播之前，客户端收到结束通知时记录已经可读。
	if err := logicx.RecordMatchGearSnapshots(l.svcCtx, match); err != nil {
		l.Logger.Errorf("记录对局用杆失败: matchId=%d err=%v", match.Id, err)
	}
	if model.NormalizeMatchMode(match.MatchMode) == model.MatchModeRanked {
		l.applyMatchReputation(match)
	}
	// 失效与排名广播紧跟已提交的事务结果：响应快照组装失败也不能漏发。
	broadcastRankInfoUpdated(match, result)
	broadcastUserDataUpdated(match, result, competitiveRevisions)
	l.invalidateCompetitiveSharedReads(match, result, seasonID)
	// 约球比赛被参赛方直接结束时，另一方收到“X结束了对局 · 比分”，不再重复发送结果通知。
	challengeNoticeSent := l.dispatchChallengeFinishNotices(match)
	if result != 3 {
		resultText := "胜利"
		if result == 2 {
			resultText = "失败"
		}
		content := fmt.Sprintf("你的对局已结束，结果：%s（%d:%d）", resultText, match.MyScore, match.OpponentScore)
		if challengeNoticeSent[match.UserId] {
			// 创建者已收到约球结束提醒。
		} else if notifyErr := logicx.DispatchNotification(l.svcCtx, logicx.NotificationDispatchInput{
			UserId:      match.UserId,
			Type:        "match_result",
			DedupeKey:   fmt.Sprintf("match:%d", match.Id),
			Title:       "对局已结束",
			Content:     content,
			Data:        buildNotificationPayload("/subPages/match/matchResult", match.Id, 0),
			PushTitle:   "对局已结束",
			PushContent: fmt.Sprintf("结果：%s（%d:%d）", resultText, match.MyScore, match.OpponentScore),
			PushData: map[string]interface{}{
				"url": fmt.Sprintf("/subPages/match/matchResult?match_id=%d", match.Id),
			},
			WSCategory: "match_result",
		}); notifyErr != nil {
			l.Logger.Errorf("分发己方对局结束通知失败: matchId=%d userId=%d err=%v", match.Id, match.UserId, notifyErr)
		}
		if match.OpponentId != nil && *match.OpponentId > 0 && !challengeNoticeSent[*match.OpponentId] {
			opResultText := "胜利"
			if result == 1 {
				opResultText = "失败"
			}
			opContent := fmt.Sprintf("你的对局已结束，结果：%s（%d:%d）", opResultText, match.OpponentScore, match.MyScore)
			if notifyErr := logicx.DispatchNotification(l.svcCtx, logicx.NotificationDispatchInput{
				UserId:      *match.OpponentId,
				Type:        "match_result",
				DedupeKey:   fmt.Sprintf("match:%d", match.Id),
				Title:       "对局已结束",
				Content:     opContent,
				Data:        buildNotificationPayload("/subPages/match/matchResult", match.Id, 0),
				PushTitle:   "对局已结束",
				PushContent: fmt.Sprintf("结果：%s（%d:%d）", opResultText, match.OpponentScore, match.MyScore),
				PushData: map[string]interface{}{
					"url": fmt.Sprintf("/subPages/match/matchResult?match_id=%d", match.Id),
				},
				WSCategory: "match_result",
			}); notifyErr != nil {
				l.Logger.Errorf("分发对手对局结束通知失败: matchId=%d userId=%d err=%v", match.Id, *match.OpponentId, notifyErr)
			}
		}
	}
	if model.NormalizeMatchMode(match.MatchMode) == model.MatchModeRanked {
		l.awardMemberGrowthForMatch(match.Id, match.UserId, match.OpponentId)
	}
	l.syncAchievementProgressForCompletedMatch(match)

	l.Logger.Infof("用户 %d 结束对局 %d，比分: %d:%d，结果: %d",
		userId, match.Id, match.MyScore, match.OpponentScore, result)
	view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
	if stateErr != nil {
		// 快照组装失败只降级响应细节：结算已提交、通知已送达，
		// 终态广播与响应快照改用比赛对象上的权威字段兑底，不再返回假零值。
		l.Logger.Errorf("加载写入快照失败: matchId=%d, clientActionId=%s, err=%v", match.Id, req.ClientActionId, stateErr)
		fallback := degradedMatchEndSnapshot(match)
		// 降级快照也要按访问者视角携带真实比分与完成归因，避免客户端比分被覆盖为 0:0。
		snapshot := degradedMatchWriteSnapshot(match, userId, resolveCompletedByUserId(match), resolveCompletionSource(match), fallback)
		broadcastMatchEnd(match, result, fallback)
		scoreView := buildMatchWriteScoreView(userId, match)
		return &types.FinishMatchResp{
			Accepted:       true,
			Success:        true,
			Result:         result,
			ClientActionId: req.ClientActionId,
			ServerRevision: fallback.ServerRevision,
			Snapshot:       snapshot,
			MyScore:        scoreView.MyScore,
			OpponentScore:  scoreView.OpponentScore,
		}, nil
	}
	if ws.GlobalHub != nil {
		l.Logger.Infof("广播对局结束: matchId=%d, result=%d, player1=%d, player2=%d",
			match.Id, result, match.MyScore, match.OpponentScore)
		broadcastMatchEnd(match, result, view.Snapshot)
	}

	scoreView := buildMatchWriteScoreView(userId, match)
	return &types.FinishMatchResp{
		Accepted:       true,
		Success:        true,
		Result:         result,
		ClientActionId: req.ClientActionId,
		ServerRevision: view.Snapshot.ServerRevision,
		Snapshot:       view.Snapshot,
		MyScore:        scoreView.MyScore,
		OpponentScore:  scoreView.OpponentScore,
	}, nil
}

// dispatchChallengeFinishNotices 在约球比赛由参赛方直接结束（练习赛）后，通知另一名参赛方“X结束了对局 · 比分”。
// 排位赛经确认或超时完成，沿用普通结果通知。返回已收到该提醒的用户，调用方据此跳过重复的结果通知。
func (l *FinishMatchLogic) dispatchChallengeFinishNotices(match *model.Match) map[int64]bool {
	sent := map[int64]bool{}
	if match == nil || match.ChallengeId == nil || *match.ChallengeId <= 0 || match.CompletedByUserId == nil ||
		match.CompletionSource != model.CompletionSourcePlayerDirect || match.OpponentId == nil || *match.OpponentId <= 0 || l.svcCtx.UserModel == nil {
		return sent
	}
	finisherID := *match.CompletedByUserId
	if finisherID != match.UserId && finisherID != *match.OpponentId {
		return sent
	}
	recipientID := match.UserId
	recipientScore, otherScore := match.MyScore, match.OpponentScore
	if finisherID == match.UserId {
		recipientID = *match.OpponentId
		recipientScore, otherScore = match.OpponentScore, match.MyScore
	}
	name := "对方"
	if user, err := l.svcCtx.UserModel.FindById(finisherID); err == nil && user != nil && user.Nickname != "" {
		name = user.Nickname
	}
	content := fmt.Sprintf("%s结束了对局 · %d:%d", name, recipientScore, otherScore)
	if err := logicx.DispatchNotification(l.svcCtx, logicx.NotificationDispatchInput{
		UserId:      recipientID,
		Type:        "match_result",
		DedupeKey:   fmt.Sprintf("match:%d", match.Id),
		Title:       "对局已结束",
		Content:     content,
		Data:        buildNotificationPayload("/subPages/match/matchResult", match.Id, 0),
		PushTitle:   "对局已结束",
		PushContent: content,
		PushData: map[string]interface{}{
			"url": fmt.Sprintf("/subPages/match/matchResult?match_id=%d", match.Id),
		},
		WSCategory: "match_result",
	}); err != nil {
		l.Logger.Errorf("分发约球结束提醒失败: matchId=%d userId=%d err=%v", match.Id, recipientID, err)
		return sent
	}
	sent[recipientID] = true
	return sent
}

// degradedMatchEndSnapshot 快照组装失败时，match_end 与响应仍携带比赛对象上的权威字段，
// 避免终态广播缺失或假零值覆盖客户端比分；未读取到的细节（如局数、斯诺克局面）才留空。
func degradedMatchEndSnapshot(match *model.Match) types.MatchSyncSnapshot {
	if match == nil {
		return types.MatchSyncSnapshot{}
	}
	// 与权威快照同源组装：所有只依赖比赛对象的字段统一填充，避免逐字段补丁继续遗漏。
	snookerFormat, snookerTargetWins := normalizedSnookerFormat(match)
	matchFormat, targetWins := normalizedPoolMatchFormat(match)
	snapshot := types.MatchSyncSnapshot{
		MatchId:                   match.Id,
		ServerRevision:            match.SyncRevision,
		Status:                    match.Status,
		MatchMode:                 model.NormalizeMatchMode(match.MatchMode),
		Visibility:                model.NormalizeMatchVisibility(match.Visibility, match.MatchMode),
		FinishState:               model.NormalizeFinishState(match.FinishState),
		FinishRequestedBy:         resolveFinishRequestedBy(match),
		MyScore:                   match.MyScore,
		OpponentScore:             match.OpponentScore,
		CurrentFrameStarted:       match.CurrentFrameStarted,
		CurrentFrameMyScore:       match.CurrentFrameMyScore,
		CurrentFrameOpponentScore: match.CurrentFrameOpponentScore,
		SnookerRulesVersion:       match.SnookerRulesVersion,
		BestOfFrames:              match.BestOfFrames,
		SnookerFormat:             snookerFormat,
		SnookerTargetWins:         snookerTargetWins,
		MatchFormat:               matchFormat,
		TargetWins:                targetWins,
		StartingActor:             match.StartingActor,
	}
	if match.ChallengeId != nil {
		snapshot.ChallengeId = challengeIdOf(match)
	}
	return snapshot
}

// degradedMatchWriteSnapshot 在降级快照上补齐访问者视角与完成归因：与权威快照同源，
// 未读取到的细节才留空。调用方提供 userId 与已提交的完成信息。
func degradedMatchWriteSnapshot(match *model.Match, userId int64, completedBy int64, source string, fallback types.MatchSyncSnapshot) types.MatchSyncSnapshot {
	if match == nil {
		return fallback
	}
	capabilities := resolveMatchViewerCapabilities(match, userId)
	snapshot := fallback
	snapshot.ViewerRole = capabilities.ViewerRole
	snapshot.RefereeBound = capabilities.RefereeBound
	snapshot.RefereeUserId = capabilities.RefereeUserId
	// 访问者视角比分来自比赛对象：player1 视角即原存储方向。
	snapshot.MyScore = match.MyScore
	snapshot.OpponentScore = match.OpponentScore
	snapshot.CurrentFrameMyScore = match.CurrentFrameMyScore
	snapshot.CurrentFrameOpponentScore = match.CurrentFrameOpponentScore
	if capabilities.ViewerRole == matchViewerRolePlayer2 {
		snapshot.MyScore = match.OpponentScore
		snapshot.OpponentScore = match.MyScore
		snapshot.CurrentFrameMyScore = match.CurrentFrameOpponentScore
		snapshot.CurrentFrameOpponentScore = match.CurrentFrameMyScore
	}
	if match.Status == 2 {
		if completedBy > 0 {
			snapshot.CompletedByUserId = completedBy
		}
		if source != "" {
			snapshot.CompletionSource = source
		}
	}
	return snapshot
}

// broadcastMatchEnd 向比赛房间发送/补发终态消息；快照由调用方提供。
func broadcastMatchEnd(match *model.Match, result int, snapshot types.MatchSyncSnapshot) {
	if ws.GlobalHub == nil || match == nil {
		return
	}
	ws.GlobalHub.BroadcastToMatch(match.Id, &ws.Message{
		Type: "match_end",
		Data: map[string]interface{}{
			"match_id":                match.Id,
			"server_revision":         snapshot.ServerRevision,
			"my_score":                match.MyScore,
			"opponent_score":          match.OpponentScore,
			"player1_score":           match.MyScore,
			"player2_score":           match.OpponentScore,
			"status":                  match.Status,
			"result":                  result,
			"match_mode":              model.NormalizeMatchMode(match.MatchMode),
			"match_format":            snapshot.MatchFormat,
			"target_wins":             snapshot.TargetWins,
			"can_change_match_format": snapshot.CanChangeMatchFormat,
		},
	})
}

func broadcastUserDataUpdated(match *model.Match, result int, competitiveRevisions map[int64]int64) {
	if match == nil {
		return
	}
	scopes := []string{"history", "h2h", "opponents"}
	if match.ChallengeId != nil && *match.ChallengeId > 0 {
		// 约球比赛终态已在同一事务同步结束关联约球，双方主 Tab 活动卡需要失效。
		scopes = append(scopes, "challenge")
	}
	if result != 3 && model.NormalizeMatchMode(match.MatchMode) == model.MatchModeRanked {
		scopes = append(scopes, "rank", "stats", "honor", "season", "leaderboard")
	}
	userIDs := []int64{match.UserId}
	if match.OpponentId != nil && *match.OpponentId > 0 && *match.OpponentId != match.UserId {
		userIDs = append(userIDs, *match.OpponentId)
	}
	for _, targetUserID := range userIDs {
		logicx.SendUserDataUpdated(targetUserID, logicx.UserDataUpdatedEvent{
			Scopes:              scopes,
			CompetitiveRevision: competitiveRevisions[targetUserID],
			MatchID:             match.Id,
			GameType:            match.GameType,
		})
	}
}

func (l *FinishMatchLogic) invalidateCompetitiveSharedReads(match *model.Match, result int, seasonID int64) {
	if l == nil || l.svcCtx == nil || l.svcCtx.Redis == nil || match == nil || result == 3 || model.NormalizeMatchMode(match.MatchMode) != model.MatchModeRanked {
		return
	}
	if err := publiclogic.BumpLeaderboardCacheVersion(l.ctx, l.svcCtx, match.GameType); err != nil {
		l.Logger.Errorf("失效公共排行榜缓存失败: matchId=%d gameType=%d err=%v", match.Id, match.GameType, err)
	}
	if seasonID <= 0 && l.svcCtx.SeasonModel != nil {
		completedAt := match.MatchTime
		if match.CompletedAt != nil {
			completedAt = *match.CompletedAt
		} else if match.EndTime != nil {
			completedAt = *match.EndTime
		}
		season, err := l.svcCtx.SeasonModel.FindByEffectiveTime(completedAt)
		if err != nil {
			l.Logger.Errorf("解析赛季排行榜缓存版本失败: matchId=%d err=%v", match.Id, err)
		} else if season != nil {
			seasonID = season.Id
		}
	}
	if seasonID > 0 {
		if err := seasonlogic.BumpSeasonLeaderboardCacheVersion(l.ctx, l.svcCtx, seasonID, match.GameType); err != nil {
			l.Logger.Errorf("失效赛季排行榜缓存失败: matchId=%d seasonId=%d gameType=%d err=%v", match.Id, seasonID, match.GameType, err)
		}
	}
}

func broadcastRankInfoUpdated(match *model.Match, result int) {
	if ws.GlobalHub == nil || match == nil || result == 3 || model.NormalizeMatchMode(match.MatchMode) != model.MatchModeRanked {
		return
	}

	userIds := map[int64]struct{}{match.UserId: struct{}{}}
	if match.OpponentId != nil && *match.OpponentId > 0 {
		userIds[*match.OpponentId] = struct{}{}
	}
	for userId := range userIds {
		if userId <= 0 {
			continue
		}
		ws.GlobalHub.SendToUser(userId, &ws.Message{
			Type: "rank_info_updated",
			Data: map[string]interface{}{
				"match_id":  match.Id,
				"game_type": match.GameType,
			},
		})
	}
}

func resolveCompletedByUserId(match *model.Match) int64 {
	if match == nil || match.Status != 2 || match.CompletedByUserId == nil {
		return 0
	}
	return *match.CompletedByUserId
}

func resolveCompletionSource(match *model.Match) string {
	if match == nil || match.Status != 2 || match.CompletionSource == "" {
		return model.CompletionSourceUnknown
	}
	return match.CompletionSource
}

type finishMatchSettlement struct {
	Result               int
	ServerRevision       int64
	CompetitiveRevisions map[int64]int64
	SeasonID             int64
}

func (l *FinishMatchLogic) settleMatchWithTx(tx *gorm.DB, match *model.Match, userId int64, req *types.FinishMatchReq) (finishMatchSettlement, error) {
	return l.settleMatchWithCompletionSourceTx(tx, match, userId, req, "")
}

// settleMatchWithWinnerTx 由规则事件（如斯诺克整场认输）直接决定胜方，不按整场比分推导胜负。
func (l *FinishMatchLogic) settleMatchWithWinnerTx(tx *gorm.DB, match *model.Match, userId int64, req *types.FinishMatchReq, winner int) (finishMatchSettlement, error) {
	if winner != 1 && winner != 2 {
		return finishMatchSettlement{}, errFinishActionInvalid
	}
	return l.settleMatchResultTx(tx, match, userId, req, "", winner)
}

func (l *FinishMatchLogic) settleMatchWithCompletionSourceTx(tx *gorm.DB, match *model.Match, userId int64, req *types.FinishMatchReq, completionSource string) (finishMatchSettlement, error) {
	return l.settleMatchResultTx(tx, match, userId, req, completionSource, 0)
}

// settleMatchResultTx 的 winner 为 0 时按整场比分推导胜负。
func (l *FinishMatchLogic) settleMatchResultTx(tx *gorm.DB, match *model.Match, userId int64, req *types.FinishMatchReq, completionSource string, winner int) (finishMatchSettlement, error) {
	if match == nil || match.Status != 1 || req == nil {
		return finishMatchSettlement{}, errFinishActionInvalid
	}

	result := winner
	if result == 0 {
		result = 3
		if match.MyScore > match.OpponentScore {
			result = 1
		} else if match.MyScore < match.OpponentScore {
			result = 2
		}
	}
	now := time.Now()
	match.Status = 2
	match.Result = &result
	match.EndTime = &now
	match.CompletedAt = &now
	clearFinishRequest(match)

	// 比赛正常完成同步结束关联约球（仅本场比赛，条件更新不触碰其他约球）。
	if match.ChallengeId != nil && *match.ChallengeId > 0 {
		if _, err := l.svcCtx.ChallengeModel.MarkCompletedByMatchIdWithTx(tx, *match.ChallengeId); err != nil {
			return finishMatchSettlement{}, err
		}
	}

	// 写入完成归因：记录实际完成人；仅绑定裁判本人结束时才记为裁判完成。
	if match.CompletedByUserId == nil {
		completedBy := userId
		source := completionSource
		if source == "" {
			if match.RefereeUserId != nil && *match.RefereeUserId > 0 && *match.RefereeUserId == userId {
				source = model.CompletionSourceReferee
			} else {
				source = model.CompletionSourcePlayerDirect
			}
		}
		match.CompletedByUserId = &completedBy
		match.CompletionSource = source
	}
	if match.GameType == 1 {
		match.CurrentFrameStarted = false
		match.CurrentFrameMyScore = 0
		match.CurrentFrameOpponentScore = 0
	}
	if req.Remark != "" {
		match.Remark = req.Remark
	}

	if isSnookerV2Match(match) {
		actions, err := l.svcCtx.MatchModel.ListActiveActionsWithTx(tx, match.Id)
		if err != nil {
			return finishMatchSettlement{}, err
		}
		countsByActor, err := calculateSnookerBreakAchievementCounts(actions)
		if err != nil {
			return finishMatchSettlement{}, err
		}
		for actor, counts := range countsByActor {
			for _, item := range []struct {
				achievementType string
				count           int
			}{
				{achievementType: "break_50", count: counts.FiftyPlus},
				{achievementType: "break_100", count: counts.Centuries},
				{achievementType: "break_147", count: counts.Break147},
			} {
				if item.count > 0 {
					if err := l.svcCtx.MatchModel.SaveAchievementWithTx(tx, match.Id, item.achievementType, item.count, actor); err != nil {
						return finishMatchSettlement{}, err
					}
				}
			}
		}
	}

	player1Win := result == 1
	player1RawAchievementScore := 0
	player2RawAchievementScore := 0
	completedRounds := 0
	// 排位规则 V2 按完成时间生效：只看胜负与对手实力，不再计算会员高光分。
	ratingV2 := ranking.RulesFor(l.svcCtx.Config).V2ActiveAt(resolveRankChangeEffectiveAt(match))
	var completedRoundRows []model.MatchRound
	if result != 3 && model.NormalizeMatchMode(match.MatchMode) == model.MatchModeRanked {
		rounds, err := l.svcCtx.MatchModel.ListCompletedRoundsWithTx(tx, match.Id)
		if err != nil {
			return finishMatchSettlement{}, err
		}
		completedRoundRows = rounds
		completedRounds = len(rounds)
		if !ratingV2 {
			rewardMap, err := l.getAchievementRewardMap(match.GameType)
			if err != nil {
				return finishMatchSettlement{}, err
			}
			actions, err := l.svcCtx.MatchModel.ListActiveActionsWithTx(tx, match.Id)
			if err != nil {
				return finishMatchSettlement{}, err
			}
			player1RawAchievementScore, player2RawAchievementScore, err = resolveReplayAchievementScoresStrict(
				match.GameType,
				rounds,
				actions,
				nil,
				rewardMap,
			)
			if err != nil {
				return finishMatchSettlement{}, err
			}
		}
	}

	serverRevision, err := l.svcCtx.MatchModel.BumpMatchRevisionWithTx(tx, match)
	if err != nil {
		return finishMatchSettlement{}, err
	}
	if err := l.svcCtx.MatchModel.CreateActionWithRevisionWithTx(tx, &model.MatchAction{
		MatchId:        match.Id,
		RoundNo:        0,
		ActionType:     "match_end",
		Actor:          resolveFinishActionActor(match, userId),
		ScoreChange:    0,
		ClientActionId: stringPointer(req.ClientActionId),
		BaseRevision:   req.BaseRevision,
	}, serverRevision); err != nil {
		return finishMatchSettlement{}, err
	}

	if result == 3 || model.NormalizeMatchMode(match.MatchMode) == model.MatchModePractice {
		projection, err := projectCompetitiveReadModelWithTx(tx, l.svcCtx, logicx.CompetitiveProjectionInput{Match: match})
		if err != nil {
			return finishMatchSettlement{}, err
		}
		return finishMatchSettlement{
			Result:               result,
			ServerRevision:       serverRevision,
			CompetitiveRevisions: projection.CompetitiveRevisions,
			SeasonID:             projection.SeasonID,
		}, nil
	}

	if ratingV2 {
		return l.settleRatingV2WithTx(tx, match, result, completedRoundRows, serverRevision)
	}

	settlementService := NewRankSettlementService(l.svcCtx.RankingModel)
	effectiveAt := resolveRankChangeEffectiveAt(match)
	player1Ranking, err := l.svcCtx.RankingModel.FindOrCreateWithTx(tx, match.UserId, match.GameType)
	if err != nil {
		return finishMatchSettlement{}, err
	}
	player1OpponentScore := -1
	var player2Ranking *model.UserRanking
	player2OpponentScore := -1
	if match.OpponentId != nil && *match.OpponentId > 0 {
		player2Ranking, err = l.svcCtx.RankingModel.FindOrCreateWithTx(tx, *match.OpponentId, match.GameType)
		if err != nil {
			return finishMatchSettlement{}, err
		}
		player1OpponentScore = player2Ranking.RankScore
		player2OpponentScore = player1Ranking.RankScore
	}

	player1Policy, err := buildRankSettlementPolicy(
		tx,
		l.svcCtx,
		match.UserId,
		match.OpponentId,
		match.GameType,
		effectiveAt,
		match.Id,
		completedRounds,
		player1OpponentScore,
	)
	if err != nil {
		return finishMatchSettlement{}, err
	}
	player1AchievementScore := 0
	if player1Policy.MemberActive {
		player1AchievementScore = calculateMemberAchievementRankingScoreWithPercent(player1RawAchievementScore, player1Win, true, player1Policy.MemberMultiplierPercent)
	} else if player1Policy.OrdinaryUserAchievementEnabled && player1Win {
		player1AchievementScore = player1RawAchievementScore
	}
	player1Settlement := settlementService.SettleWithPolicy(player1Ranking, player1Win, player1AchievementScore, player1Policy)
	applySettlementToRanking(player1Ranking, player1Settlement)
	if err := l.svcCtx.RankingModel.UpdateRankingSnapshot(tx, player1Ranking); err != nil {
		return finishMatchSettlement{}, err
	}

	player1BeforeProjection := &model.UserRanking{
		UserId: match.UserId, GameType: match.GameType,
		RankScore: player1Settlement.BeforeScore, RankLevel: player1Settlement.BeforeLevel,
	}
	player1AfterProjection := &model.UserRanking{
		UserId: match.UserId, GameType: match.GameType,
		RankScore: player1Settlement.AfterScore, RankLevel: player1Settlement.AfterLevel,
	}
	var player2BeforeProjection, player2AfterProjection *model.UserRanking
	changeLogs := []model.RankChangeLog{
		buildRankChangeLog(match.Id, match.UserId, match.GameType, resultLabel(player1Win, false), effectiveAt, player1Settlement),
	}
	if match.OpponentId != nil && *match.OpponentId > 0 {
		player2Policy, err := buildRankSettlementPolicy(
			tx,
			l.svcCtx,
			*match.OpponentId,
			&match.UserId,
			match.GameType,
			effectiveAt,
			match.Id,
			completedRounds,
			player2OpponentScore,
		)
		if err != nil {
			return finishMatchSettlement{}, err
		}
		player2AchievementScore := 0
		if player2Policy.MemberActive {
			player2AchievementScore = calculateMemberAchievementRankingScoreWithPercent(player2RawAchievementScore, !player1Win, true, player2Policy.MemberMultiplierPercent)
		} else if player2Policy.OrdinaryUserAchievementEnabled && !player1Win {
			player2AchievementScore = player2RawAchievementScore
		}
		player2Settlement := settlementService.SettleWithPolicy(player2Ranking, !player1Win, player2AchievementScore, player2Policy)
		player2BeforeProjection = &model.UserRanking{
			UserId: *match.OpponentId, GameType: match.GameType,
			RankScore: player2Settlement.BeforeScore, RankLevel: player2Settlement.BeforeLevel,
		}
		player2AfterProjection = &model.UserRanking{
			UserId: *match.OpponentId, GameType: match.GameType,
			RankScore: player2Settlement.AfterScore, RankLevel: player2Settlement.AfterLevel,
		}
		applySettlementToRanking(player2Ranking, player2Settlement)
		if err := l.svcCtx.RankingModel.UpdateRankingSnapshot(tx, player2Ranking); err != nil {
			return finishMatchSettlement{}, err
		}
		changeLogs = append(changeLogs, buildRankChangeLog(match.Id, *match.OpponentId, match.GameType, resultLabel(!player1Win, false), effectiveAt, player2Settlement))
	}
	if err := l.svcCtx.RankingModel.CreateRankChangeLogs(tx, changeLogs); err != nil {
		return finishMatchSettlement{}, err
	}
	projection, err := projectCompetitiveReadModelWithTx(tx, l.svcCtx, logicx.CompetitiveProjectionInput{
		Match:         match,
		Player1Before: player1BeforeProjection,
		Player1After:  player1AfterProjection,
		Player2Before: player2BeforeProjection,
		Player2After:  player2AfterProjection,
	})
	if err != nil {
		return finishMatchSettlement{}, err
	}
	return finishMatchSettlement{
		Result:               result,
		ServerRevision:       serverRevision,
		CompetitiveRevisions: projection.CompetitiveRevisions,
		SeasonID:             projection.SeasonID,
	}, nil
}

// settleRatingV2WithTx 按排位规则 V2 结算；对手不是注册用户时只投影比赛、不计排位分。
func (l *FinishMatchLogic) settleRatingV2WithTx(tx *gorm.DB, match *model.Match, result int, rounds []model.MatchRound, serverRevision int64) (finishMatchSettlement, error) {
	input := logicx.CompetitiveProjectionInput{Match: match}
	if match.OpponentId != nil && *match.OpponentId > 0 && *match.OpponentId != match.UserId {
		completedAt := resolveRankChangeEffectiveAt(match)
		settlement, err := logicx.SettleRatingV2WithTx(tx, l.svcCtx, logicx.RatingV2MatchFacts{
			MatchId:     match.Id,
			GameType:    match.GameType,
			Player1Id:   match.UserId,
			Player2Id:   *match.OpponentId,
			Player1Won:  result == 1,
			RaceLength:  logicx.RatingV2RaceLength(match, rounds),
			CompletedAt: completedAt,
		})
		if err != nil {
			return finishMatchSettlement{}, err
		}
		input.Player1Before, input.Player1After = settlement.Player1Before, settlement.Player1After
		input.Player2Before, input.Player2After = settlement.Player2Before, settlement.Player2After
		projection, err := projectCompetitiveReadModelWithTx(tx, l.svcCtx, input)
		if err != nil {
			return finishMatchSettlement{}, err
		}
		if settlement.Player1Before != nil && settlement.Player1After != nil && settlement.Player2Before != nil && settlement.Player2After != nil {
			if err := logicx.SettleMatchVitalityAndChasePointsWithTx(tx, l.svcCtx, logicx.MatchVitalityAndChaseInput{
				Match:                     match,
				Player1Id:                 match.UserId,
				Player2Id:                 *match.OpponentId,
				Player1Won:                result == 1,
				Rated:                     settlement.Player1Outcome.Rated,
				Player1BeforeScore:        settlement.Player1Before.RankScore,
				Player1AfterScore:         settlement.Player1After.RankScore,
				Player1BeforeRatedMatches: settlement.Player1BeforeRatedMatches,
				Player2BeforeScore:        settlement.Player2Before.RankScore,
				Player2AfterScore:         settlement.Player2After.RankScore,
				Player2BeforeRatedMatches: settlement.Player2BeforeRatedMatches,
				CompletedAt:               completedAt,
			}); err != nil {
				return finishMatchSettlement{}, err
			}
		}
		return finishMatchSettlement{
			Result:               result,
			ServerRevision:       serverRevision,
			CompetitiveRevisions: projection.CompetitiveRevisions,
			SeasonID:             projection.SeasonID,
		}, nil
	}
	projection, err := projectCompetitiveReadModelWithTx(tx, l.svcCtx, input)
	if err != nil {
		return finishMatchSettlement{}, err
	}
	return finishMatchSettlement{
		Result:               result,
		ServerRevision:       serverRevision,
		CompetitiveRevisions: projection.CompetitiveRevisions,
		SeasonID:             projection.SeasonID,
	}, nil
}

func projectCompetitiveReadModelWithTx(tx *gorm.DB, svcCtx *svc.ServiceContext, input logicx.CompetitiveProjectionInput) (logicx.CompetitiveProjectionResult, error) {
	if svcCtx == nil || svcCtx.CompetitiveReadModel == nil {
		return logicx.CompetitiveProjectionResult{
			AppliedUsers:         map[int64]bool{},
			CompetitiveRevisions: map[int64]int64{},
		}, nil
	}
	return logicx.NewCompetitiveProjector(svcCtx).ProjectWithTx(tx, input)
}

func (l *FinishMatchLogic) getAchievementRewardMap(gameType int) (map[string]int, error) {
	config, err := logicx.NewMemberRightsConfigService(l.svcCtx).GetConfig()
	if err == nil {
		return buildAchievementRewardMapFromRightsRules(config.RankingRights), nil
	}

	configs, err := l.svcCtx.RankingModel.GetAchievementRewardConfigs(gameType)
	if err != nil {
		return nil, err
	}

	rewardMap := make(map[string]int, len(configs))
	for _, item := range configs {
		rewardMap[item.AchievementType] = item.RewardScore
	}
	return rewardMap, nil
}

func (l *FinishMatchLogic) awardMemberGrowthForMatch(matchId, userId int64, opponentId *int64) {
	memberGrowthService := NewMemberGrowthService(l.svcCtx, nil)
	if growthResult, growthErr := memberGrowthService.AwardCompletedMatch(userId, matchId); growthErr != nil {
		l.Logger.Errorf("发放创建者会员成长失败: matchId=%d, userId=%d, err=%v", matchId, userId, growthErr)
	} else {
		l.Logger.Infof("创建者会员成长结算完成: matchId=%d, userId=%d, granted=%v, reason=%s, growthPoints=%d",
			matchId, userId, growthResult.Granted, growthResult.Reason, growthResult.GrowthPoints)
	}

	if opponentId != nil && *opponentId > 0 {
		if growthResult, growthErr := memberGrowthService.AwardCompletedMatch(*opponentId, matchId); growthErr != nil {
			l.Logger.Errorf("发放对手会员成长失败: matchId=%d, userId=%d, err=%v", matchId, *opponentId, growthErr)
		} else {
			l.Logger.Infof("对手会员成长结算完成: matchId=%d, userId=%d, granted=%v, reason=%s, growthPoints=%d",
				matchId, *opponentId, growthResult.Granted, growthResult.Reason, growthResult.GrowthPoints)
		}
	}
}

func (l *FinishMatchLogic) syncAchievementProgressForCompletedMatch(match *model.Match) {
	if err := l.syncAchievementProgressForCompletedMatchWithError(match); err != nil {
		l.Logger.Errorf("同步对局成就进度失败: matchId=%d, err=%v", match.Id, err)
	}
}

func (l *FinishMatchLogic) syncAchievementProgressForCompletedMatchWithError(match *model.Match) error {
	if match == nil || match.Status != 2 {
		return nil
	}
	if match.AchievementSyncedAt != nil {
		return nil
	}
	if l.svcCtx == nil || l.svcCtx.DB == nil || l.svcCtx.MatchModel == nil {
		return fmt.Errorf("achievement sync infrastructure is unavailable")
	}
	if match.Result == nil {
		return fmt.Errorf("completed match %d has no result", match.Id)
	}
	if model.NormalizeMatchMode(match.MatchMode) == model.MatchModePractice || *match.Result == 3 ||
		match.OpponentId == nil || *match.OpponentId <= 0 || *match.OpponentId == match.UserId {
		return l.markAchievementSyncComplete(match)
	}
	if l.svcCtx.RankingModel == nil || l.svcCtx.AchievementProgressEventModel == nil {
		return fmt.Errorf("achievement sync infrastructure is unavailable")
	}

	roundCount, err := l.svcCtx.MatchModel.GetRoundCount(match.Id)
	if err != nil {
		return err
	}
	if roundCount == 0 {
		return l.markAchievementSyncComplete(match)
	}

	player1ID := match.UserId
	player2ID := *match.OpponentId
	playerIDs := []int64{player1ID, player2ID}
	userByActor := map[int]int64{1: player1ID, 2: player2ID}
	progressService := achievementx.NewAchievementProgressService(l.svcCtx)

	for _, playerID := range playerIDs {
		if err := appendMatchAchievementProgressEvent(progressService, playerID, match, achievementx.MetricMatchesTotal, 1); err != nil {
			return err
		}
	}

	winnerID := player1ID
	if *match.Result == 2 {
		winnerID = player2ID
	}
	if err := appendMatchAchievementProgressEvent(progressService, winnerID, match, achievementx.MetricWinsTotal, 1); err != nil {
		return err
	}

	for _, playerID := range playerIDs {
		ranking, err := l.svcCtx.RankingModel.FindOrCreateByGameType(playerID, match.GameType)
		if err != nil {
			return err
		}
		if err := appendMatchAchievementProgressEvent(progressService, playerID, match, achievementx.MetricMaxWinStreak, ranking.MaxStreak); err != nil {
			return err
		}
	}

	records, err := l.svcCtx.MatchModel.GetAchievements(match.Id)
	if err != nil {
		return err
	}
	for _, record := range records {
		metricKey := metricKeyFromMatchAchievement(record.AchievementType)
		playerID, ok := userByActor[record.Actor]
		if !ok || metricKey == "" || record.Count <= 0 {
			continue
		}
		if err := appendMatchAchievementProgressEvent(progressService, playerID, match, metricKey, record.Count); err != nil {
			return err
		}
	}

	for _, playerID := range playerIDs {
		if _, err := progressService.RefreshUserAchievementsWithSource(playerID, achievementx.SourceTypeMatch, match.Id); err != nil {
			return err
		}
	}
	return l.markAchievementSyncComplete(match)
}

func (l *FinishMatchLogic) markAchievementSyncComplete(match *model.Match) error {
	now := time.Now()
	if err := l.svcCtx.MatchModel.MarkAchievementSynced(match.Id, now); err != nil {
		return err
	}
	match.AchievementSyncedAt = &now
	return nil
}

func appendMatchAchievementProgressEvent(service *achievementx.AchievementProgressService, userId int64, match *model.Match, metricKey string, metricValue int) error {
	_, err := service.AppendEvent(achievementx.AchievementProgressEventInput{
		UserId:      userId,
		SourceType:  achievementx.SourceTypeMatch,
		SourceId:    match.Id,
		GameType:    match.GameType,
		MetricKey:   metricKey,
		MetricValue: metricValue,
		OccurredAt:  resolveRankChangeEffectiveAt(match),
	})
	return err
}

func metricKeyFromMatchAchievement(achievementType string) string {
	switch normalizeAchievementType(achievementType) {
	case "break_and_run":
		return achievementx.MetricBreakClearTotal
	case "run_out":
		return achievementx.MetricContinueClearTotal
	case "golden_break":
		return achievementx.MetricGoldenBreakTotal
	case "nine_on_break":
		return achievementx.MetricNineOnBreakTotal
	case "break_50":
		return achievementx.MetricBreak50Total
	case "break_100":
		return achievementx.MetricBreak100Total
	case "break_147":
		return achievementx.MetricBreak147Total
	default:
		return ""
	}
}

func normalizeAchievementType(achievementType string) string {
	switch achievementType {
	case "break_clear":
		return "break_and_run"
	case "continue_clear":
		return "run_out"
	case "small_gold":
		return "golden_break"
	case "big_gold":
		return "nine_on_break"
	default:
		return achievementType
	}
}

func calculateAchievementScoresByActor(rounds []model.MatchRound, rewardMap map[string]int) (int, int) {
	actor1 := 0
	actor2 := 0

	for _, round := range rounds {
		if round.Winner == nil {
			continue
		}
		normalized := normalizeAchievementType(round.WinType)
		if normalized == "" || normalized == "normal" || normalized == "start" {
			continue
		}
		reward := rewardMap[normalized]
		if reward <= 0 {
			continue
		}

		if *round.Winner == 1 {
			actor1 += reward
		} else if *round.Winner == 2 {
			actor2 += reward
		}
	}

	return actor1, actor2
}

func applySettlementToRanking(ranking *model.UserRanking, settlement RankSettlementResult) {
	ranking.RankScore = settlement.AfterScore
	ranking.RankLevel = settlement.AfterLevel
	ranking.TotalWins = settlement.TotalWins
	ranking.TotalLosses = settlement.TotalLosses
	ranking.CurrentStreak = settlement.CurrentStreak
	ranking.MaxStreak = settlement.MaxStreak
}

func resolveRankChangeEffectiveAt(match *model.Match) time.Time {
	if match == nil {
		return time.Now()
	}
	if match.EndTime != nil && !match.EndTime.IsZero() {
		return *match.EndTime
	}
	if !match.MatchTime.IsZero() {
		return match.MatchTime
	}
	return time.Now()
}

func buildRankChangeLog(matchId, userId int64, gameType int, result string, effectiveAt time.Time, settlement RankSettlementResult) model.RankChangeLog {
	return model.RankChangeLog{
		UserId:           userId,
		MatchId:          matchId,
		ChangeType:       "match_result",
		GameType:         gameType,
		Result:           result,
		BaseScore:        settlement.BaseScore,
		AchievementScore: settlement.AchievementScore,
		FinalChange:      settlement.FinalChange,
		BeforeScore:      settlement.BeforeScore,
		AfterScore:       settlement.AfterScore,
		BeforeLevel:      settlement.BeforeLevel,
		AfterLevel:       settlement.AfterLevel,
		Remark:           buildRankSettlementRemark(settlement),
		EffectiveAt:      effectiveAt,
	}
}

func resultLabel(isWin bool, isDraw bool) string {
	if isDraw {
		return "draw"
	}
	if isWin {
		return "win"
	}
	return "lose"
}
