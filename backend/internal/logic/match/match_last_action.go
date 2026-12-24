package match

import (
	"fmt"

	"chasing_points/internal/model"
	"chasing_points/internal/pkg/matchtext"
	"chasing_points/internal/pkg/ws"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
)

func buildMatchLastAction(svcCtx *svc.ServiceContext, userId int64, match *model.Match) *types.MatchLastAction {
	if svcCtx == nil || svcCtx.MatchModel == nil || match == nil {
		return nil
	}
	action, err := svcCtx.MatchModel.GetLastAction(match.Id)
	if err != nil {
		return nil
	}
	return buildMatchLastActionFromAction(userId, match, action)
}

func buildMatchLastActionFromAction(userId int64, match *model.Match, action *model.MatchAction) *types.MatchLastAction {
	if match == nil || action == nil {
		return nil
	}
	result := &types.MatchLastAction{
		ActionType:     action.ActionType,
		Actor:          action.Actor,
		ScoreChange:    action.ScoreChange,
		ServerRevision: action.ServerRevision,
	}
	role := resolveMatchViewerCapabilities(match, userId).ViewerRole
	actorName := "对手"
	if role == matchViewerRoleReferee || role == matchViewerRoleUnknown {
		actorName = "选手2"
		if action.Actor == 1 {
			actorName = "选手1"
		}
	} else if (role == matchViewerRolePlayer1 && action.Actor == 1) || (role == matchViewerRolePlayer2 && action.Actor == 2) {
		actorName = "我方"
	}
	switch action.ActionType {
	case "score", "round_start", "match_end", "foul", "win":
		result.Description = matchtext.LastActionDescription(role, match.GameType, action)
	case "undo":
		result.Description = "撤销了最近一次操作"
	case "finish_request":
		result.Description = fmt.Sprintf("%s发起结束确认", actorName)
	case "finish_confirm":
		result.Description = fmt.Sprintf("%s确认结束", actorName)
	case "finish_dispute":
		result.Description = fmt.Sprintf("%s提出异议", actorName)
	case "finish_withdraw":
		result.Description = fmt.Sprintf("%s撤回结束请求", actorName)
	case "finish_expired":
		result.Description = "结束请求已过期，对局恢复进行中"
	case "finish_timeout":
		result.Description = "确认超时，对局自动结束"
	case model.MatchActionTypeSnookerStroke:
		if event, err := model.DecodeSnookerEvent(action.ExtraData); err == nil {
			switch event.Outcome {
			case model.SnookerOutcomePot:
				result.Description = fmt.Sprintf("%s本杆得%d分", actorName, action.ScoreChange)
			case model.SnookerOutcomeNoScore:
				result.Description = fmt.Sprintf("%s未进球，上手结束", actorName)
			case model.SnookerOutcomeFoul:
				result.Description = matchtext.SnookerFoulDescription(role, action, event.FrameEndReason)
			}
		}
	case model.MatchActionTypeSnookerFrameAction:
		if event, err := model.DecodeSnookerEvent(action.ExtraData); err == nil {
			switch event.FrameAction {
			case model.SnookerFrameActionStartRespottedBlack:
				result.Description = fmt.Sprintf("%s先打重置黑球", actorName)
			case model.SnookerFrameActionOfferConcession:
				result.Description = fmt.Sprintf("%s提出认输", actorName)
			case model.SnookerFrameActionAcceptConcession:
				result.Description = fmt.Sprintf("%s接受认输", actorName)
			case model.SnookerFrameActionRejectConcession:
				result.Description = fmt.Sprintf("%s拒绝认输", actorName)
			case model.SnookerFrameActionConcedeFrame:
				result.Description = fmt.Sprintf("%s认输本局", actorName)
			case model.SnookerFrameActionAwardFrame:
				result.Description = "裁判完成判局"
			}
		}
	default:
		result.Description = action.ActionType
	}
	return result
}

// broadcastMatchScoreUpdate 按观看者视角附带最新 last_action（含撤销回空时的 nil）广播实时分数变更。
func broadcastMatchScoreUpdate(svcCtx *svc.ServiceContext, match *model.Match, msgType string, base ws.ScoreUpdateData) {
	if ws.GlobalHub == nil || match == nil {
		return
	}
	var action *model.MatchAction
	if svcCtx != nil && svcCtx.MatchModel != nil {
		if latest, err := svcCtx.MatchModel.GetLastAction(match.Id); err == nil {
			action = latest
		}
	}
	viewerIDs := []int64{0, match.UserId}
	if match.OpponentId != nil && *match.OpponentId > 0 {
		viewerIDs = append(viewerIDs, *match.OpponentId)
	}
	if match.RefereeUserId != nil && *match.RefereeUserId > 0 {
		viewerIDs = append(viewerIDs, *match.RefereeUserId)
	}
	messages := make(map[int64]*ws.Message, len(viewerIDs))
	for _, viewerID := range viewerIDs {
		data := base
		capabilities, _ := resolveLiveMatchViewerCapabilities(svcCtx, nil, match, viewerID)
		canUndo := capabilities.CanUndo
		canFinish := capabilities.CanFinish
		canRequestFinish := capabilities.CanRequestFinish
		data.CanUndo = &canUndo
		data.CanFinish = &canFinish
		data.CanRequestFinish = &canRequestFinish
		data.CanChangeMatchFormat = canChangeMatchFormat(svcCtx, viewerID, match)
		data.CanChangeSnookerFormat = canChangeSnookerFormat(svcCtx, viewerID, match)
		data.LastAction = buildMatchLastActionFromAction(viewerID, match, action)
		messages[viewerID] = &ws.Message{
			Type: msgType,
			Data: data,
		}
	}
	ws.GlobalHub.BroadcastToMatchForUsers(match.Id, messages)
}

type matchSyncBroadcastPayload struct {
	types.MatchSyncSnapshot
	Player1Score             int `json:"player1_score"`
	Player2Score             int `json:"player2_score"`
	CurrentFramePlayer1Score int `json:"current_frame_player1_score"`
	CurrentFramePlayer2Score int `json:"current_frame_player2_score"`
}

// broadcastMatchSyncState 按观看者视角（含观众兜底键 0）广播完整 sync 快照，
// 同时携带 player1/player2 原始比分与当前视角比分，兼容全部客户端处理器。
func broadcastMatchSyncState(svcCtx *svc.ServiceContext, match *model.Match) {
	if ws.GlobalHub == nil || svcCtx == nil || match == nil {
		return
	}
	viewerIDs := []int64{0, match.UserId}
	if match.OpponentId != nil && *match.OpponentId > 0 {
		viewerIDs = append(viewerIDs, *match.OpponentId)
	}
	if match.RefereeUserId != nil && *match.RefereeUserId > 0 {
		viewerIDs = append(viewerIDs, *match.RefereeUserId)
	}
	messages := make(map[int64]*ws.Message, len(viewerIDs))
	for _, viewerID := range viewerIDs {
		view, err := loadMatchWriteState(svcCtx, viewerID, match)
		if err != nil {
			continue
		}
		messages[viewerID] = &ws.Message{
			Type: "sync",
			Data: matchSyncBroadcastPayload{
				MatchSyncSnapshot:        view.Snapshot,
				Player1Score:             match.MyScore,
				Player2Score:             match.OpponentScore,
				CurrentFramePlayer1Score: match.CurrentFrameMyScore,
				CurrentFramePlayer2Score: match.CurrentFrameOpponentScore,
			},
		}
	}
	ws.GlobalHub.BroadcastToMatchForUsers(match.Id, messages)
}
