package match

import (
	"context"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
	"gorm.io/gorm"
)

// matchConcedeActionType 是中八/美九整场认输的操作记录，Actor 为认输方。
const matchConcedeActionType = "match_concede"

type ConcedeMatchLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 中八/美九抢 N 局制整场认输
func NewConcedeMatchLogic(ctx context.Context, svcCtx *svc.ServiceContext) *ConcedeMatchLogic {
	return &ConcedeMatchLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

// ConcedeMatch 认输方放弃整场：正在打的一局判给对方，对方胜局补到目标局数后立即结算。
// 选手本来就能逐局记满对手的胜局，因此不需要对方确认。
func (l *ConcedeMatchLogic) ConcedeMatch(req *types.ConcedeMatchReq) (resp *types.FinishMatchResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.FinishMatchResp{}, nil
	}

	finishLogic := NewFinishMatchLogic(l.ctx, l.svcCtx)
	var match *model.Match
	var settlement finishMatchSettlement
	rejection := ""
	err = l.svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		locked, err := l.svcCtx.MatchModel.FindByIdForUpdateWithTx(tx, req.MatchId)
		if err != nil {
			return err
		}
		match = locked
		if locked == nil {
			rejection = "对局不存在"
			return nil
		}
		capabilities, authorityErr := validateMatchWriteAuthority(locked, userID)
		if authorityErr != nil {
			rejection = authorityErr.Error()
			return nil
		}
		existing, err := l.svcCtx.MatchModel.FindActionByClientActionIDWithTx(tx, locked.Id, req.ClientActionId)
		if err != nil {
			return err
		}
		if existing != nil {
			if !isMatchActionReplay(existing, matchConcedeActionType, req.Actor, req.BaseRevision) || locked.Result == nil {
				rejection = errClientActionIDReused.Error()
				return nil
			}
			// 重放不再写入，只按已提交的结果补发通知与响应。
			settlement.Result = *locked.Result
			return nil
		}
		if rejection = concedeMatchRejection(locked, capabilities, req.Actor); rejection != "" {
			return nil
		}
		if metaErr := validateMatchActionMeta(matchActionMeta{ClientActionID: req.ClientActionId, BaseRevision: req.BaseRevision}, locked.SyncRevision); metaErr != nil {
			rejection = "对局状态已更新，请重试"
			return nil
		}

		roundCount, err := l.svcCtx.MatchModel.GetRoundCountWithTx(tx, locked.Id)
		if err != nil {
			return err
		}
		winner := 3 - req.Actor
		_, targetWins := normalizedPoolMatchFormat(locked)
		if winner == 1 {
			locked.MyScore = targetWins
		} else {
			locked.OpponentScore = targetWins
		}
		revision, err := l.svcCtx.MatchModel.BumpMatchRevisionWithTx(tx, locked)
		if err != nil {
			return err
		}
		roundNo := int(roundCount) + 1
		if err := l.svcCtx.MatchModel.CreateRoundWithTx(tx, &model.MatchRound{
			MatchId:       locked.Id,
			RoundNo:       roundNo,
			MyScore:       locked.MyScore,
			OpponentScore: locked.OpponentScore,
			Winner:        &winner,
			WinType:       model.SnookerFrameEndMatchConcession,
		}); err != nil {
			return err
		}
		if err := l.svcCtx.MatchModel.CreateActionWithRevisionWithTx(tx, &model.MatchAction{
			MatchId:        locked.Id,
			RoundNo:        roundNo,
			ActionType:     matchConcedeActionType,
			Actor:          req.Actor,
			ClientActionId: stringPointer(req.ClientActionId),
			BaseRevision:   req.BaseRevision,
		}, revision); err != nil {
			return err
		}
		settlement, err = finishLogic.settleMatchWithWinnerTx(tx, locked, userID, &types.FinishMatchReq{
			MatchId:        locked.Id,
			ClientActionId: autoPoolFinishActionID(req.ClientActionId),
			BaseRevision:   locked.SyncRevision,
		}, winner)
		return err
	})
	if err != nil {
		l.Logger.Errorf("整场认输事务失败: matchId=%d userId=%d err=%v", req.MatchId, userID, err)
		return &types.FinishMatchResp{Message: "认输失败，请重试"}, nil
	}
	if rejection != "" {
		return l.rejectedResp(req, userID, match, rejection), nil
	}
	return finishLogic.finishMatchPostCommit(&types.FinishMatchReq{
		MatchId:        req.MatchId,
		ClientActionId: req.ClientActionId,
		BaseRevision:   req.BaseRevision,
	}, userID, match, settlement.Result, settlement.CompetitiveRevisions, settlement.SeasonID)
}

// concedeMatchRejection 返回当前对局不能认输的原因；可以认输时为空。
func concedeMatchRejection(match *model.Match, capabilities matchViewerCapabilities, actor int) string {
	format, _ := normalizedPoolMatchFormat(match)
	switch {
	case match.Status != 1:
		return "对局已结束"
	case format != model.MatchFormatRaceTo:
		return "当前赛制不支持整场认输"
	case poolMatchFormatLimitReached(match):
		return "当前赛制已达到结束条件"
	case actor != 1 && actor != 2:
		return "认输方只能是选手1或选手2"
	case capabilities.ViewerRole != matchViewerRoleReferee && viewerMayTargetActor(capabilities.ViewerRole, actor):
		// 选手能记录的是对手，能认输的只有自己。
		return "只能提交本人认输"
	}
	return ""
}

func (l *ConcedeMatchLogic) rejectedResp(req *types.ConcedeMatchReq, userID int64, match *model.Match, message string) *types.FinishMatchResp {
	resp := &types.FinishMatchResp{Message: message, ClientActionId: req.ClientActionId}
	if match == nil || resolveMatchViewerCapabilities(match, userID).ViewerRole == matchViewerRoleUnknown {
		return resp
	}
	view, err := loadMatchWriteState(l.svcCtx, userID, match)
	if err != nil {
		l.Logger.Errorf("加载认输拒绝快照失败: matchId=%d userId=%d err=%v", match.Id, userID, err)
		return resp
	}
	scoreView := buildMatchWriteScoreView(userID, match)
	resp.ServerRevision = view.Snapshot.ServerRevision
	resp.Snapshot = view.Snapshot
	resp.MyScore = scoreView.MyScore
	resp.OpponentScore = scoreView.OpponentScore
	return resp
}
