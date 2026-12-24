package match

import (
	"context"
	"errors"
	"sort"
	"strings"
	"time"

	"chasing_points/internal/config"
	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/pkg/matchinvite"
	"chasing_points/internal/pkg/ws"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
	"gorm.io/gorm"
)

const (
	startMatchActionCreated        = "created"
	startMatchActionResumeExisting = "resume_existing"
	startMatchActionBlocked        = "blocked"

	startMatchBlockReasonSelfOngoing     = "self_ongoing"
	startMatchBlockReasonOpponentOngoing = "opponent_ongoing"
)

type startMatchDecision struct {
	Action      string
	BlockReason string
	Message     string
	BanUntil    string
	Match       *model.Match
}

type StartMatchLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 开始对局
func NewStartMatchLogic(ctx context.Context, svcCtx *svc.ServiceContext) *StartMatchLogic {
	return &StartMatchLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *StartMatchLogic) StartMatch(req *types.StartMatchReq) (resp *types.StartMatchResp, err error) {
	// 获取用户ID
	userId, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.StartMatchResp{Success: false, Message: "获取用户信息失败"}, nil
	}
	inviteClaims, message := l.applyInviteOpponent(userId, req)
	if message != "" {
		return &types.StartMatchResp{Success: false, Message: message}, nil
	}
	inviteUsed, message := l.claimInvite(userId, inviteClaims)
	if message != "" {
		return &types.StartMatchResp{Success: false, Message: message}, nil
	}
	// 兼容旧客户端：仅显式传 ranked 时开启双方结束确认，省略 match_mode 的旧请求沿用直接结束。
	finishConfirmationRequired := req.MatchMode == model.MatchModeRanked
	if message := normalizeStartMatchOptions(req); message != "" {
		return &types.StartMatchResp{Success: false, Message: message}, nil
	}
	if message := validateStartMatchReq(userId, req); message != "" {
		return &types.StartMatchResp{Success: false, Message: message}, nil
	}
	if decision := l.loadStartMatchReputationBlock(userId); decision != nil {
		return &types.StartMatchResp{
			Success:     true,
			Action:      decision.Action,
			BlockReason: decision.BlockReason,
			Message:     decision.Message,
			BanUntil:    decision.BanUntil,
		}, nil
	}
	opponentUser, err := l.svcCtx.UserModel.FindById(req.OpponentId)
	if err != nil {
		l.Logger.Errorf("查询对手信息失败: opponentId=%d, err=%v", req.OpponentId, err)
		return &types.StartMatchResp{Success: false, Message: "查询对手信息失败"}, nil
	}
	if opponentUser == nil {
		return &types.StartMatchResp{Success: false, Message: "请选择有效的平台对手"}, nil
	}
	if decision := l.loadStartMatchReputationBlockForOpponent(req.OpponentId); decision != nil {
		return &types.StartMatchResp{
			Success:     true,
			Action:      decision.Action,
			BlockReason: decision.BlockReason,
			Message:     decision.Message,
			BanUntil:    decision.BanUntil,
		}, nil
	}

	var (
		decision     startMatchDecision
		inviteVoided bool
		vitalityGate logicx.VitalityGateResult
		createdMatch *model.Match
	)

	err = l.svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		lockUserIDs := buildStartMatchLockUserIDs(userId, req.OpponentId)
		if err := l.svcCtx.UserModel.LockUsersForUpdate(tx, lockUserIDs); err != nil {
			return err
		}
		existing, findErr := l.svcCtx.MatchModel.FindCurrentByUserIdWithTx(tx, userId)
		if findErr != nil {
			return findErr
		}

		var opponentCurrent *model.Match
		if req.OpponentId > 0 {
			opponentCurrent, findErr = l.svcCtx.MatchModel.FindCurrentByUserIdWithTx(tx, req.OpponentId)
			if findErr != nil {
				return findErr
			}
		}

		decision = evaluateStartMatchDecision(userId, req, existing, opponentCurrent)
		if decision.Action != startMatchActionCreated {
			return nil
		}
		// 用过的匹配码只能回到那场对局，不能再开新的一场。
		if inviteUsed {
			inviteVoided = true
			return nil
		}
		if req.MatchMode == model.MatchModeRanked {
			gateRes, gateErr := logicx.CheckRankedVitalityGateWithTx(tx, l.svcCtx, userId, req.OpponentId, time.Now())
			if gateErr != nil {
				return gateErr
			}
			if gateRes.Blocked {
				vitalityGate = gateRes
				decision = startMatchDecision{
					Action:      startMatchActionBlocked,
					BlockReason: gateRes.BlockReason,
					Message:     gateRes.Message,
				}
				return nil
			}
		}

		var opponentId *int64
		if req.OpponentId > 0 {
			opponentId = &req.OpponentId
		}

		match := &model.Match{
			UserId:                     userId,
			OpponentId:                 opponentId,
			OpponentName:               req.OpponentName,
			GameType:                   req.GameType,
			GameMode:                   req.GameMode,
			SnookerRulesVersion:        req.SnookerRulesVersion,
			BestOfFrames:               req.BestOfFrames,
			SnookerFormat:              req.SnookerFormat,
			SnookerTargetWins:          req.SnookerTargetWins,
			MatchFormat:                req.MatchFormat,
			TargetWins:                 req.TargetWins,
			StartingActor:              req.StartingActor,
			MatchMode:                  req.MatchMode,
			Visibility:                 req.Visibility,
			FinishConfirmationRequired: finishConfirmationRequired,
			FinishState:                model.FinishStateNone,
			CurrentFrameStarted:        true,
			CurrentFrameMyScore:        0,
			CurrentFrameOpponentScore:  0,
			Status:                     1, // 进行中
			MatchTime:                  time.Now(),
		}

		if err := l.svcCtx.MatchModel.CreateWithTx(tx, match); err != nil {
			return err
		}
		// 只有正式比赛创建成功才清除参赛双方各自的旧等待；失败则事务回滚。
		if l.svcCtx.ChallengeModel != nil {
			for _, participantID := range lockUserIDs {
				waiting, err := l.svcCtx.ChallengeModel.FindOpenWaitingByUserWithTx(tx, participantID, time.Now())
				if err != nil {
					return err
				}
				if waiting != nil {
					if _, err := l.svcCtx.ChallengeModel.ClearWaitingWithTx(tx, waiting.Id, participantID); err != nil {
						return err
					}
				}
			}
		}

		if _, err := l.svcCtx.MatchModel.FindOrCreateOpponentWithTx(tx, userId, req.OpponentName, req.OpponentAvatar); err != nil {
			l.Logger.Errorf("创建对手记录失败: %v", err)
		}

		createdMatch = match
		return nil
	})
	if err != nil {
		l.Logger.Errorf("开始对局事务失败: %v", err)
		return &types.StartMatchResp{Success: false, Message: "创建对局失败"}, nil
	}

	if inviteVoided {
		return &types.StartMatchResp{Success: false, Message: logicx.MatchInviteExpiredMessage}, nil
	}

	switch decision.Action {
	case startMatchActionResumeExisting:
		l.Logger.Infof("用户 %d 继续对局 %d", userId, decision.Match.Id)
		return &types.StartMatchResp{
			Success:      true,
			Action:       decision.Action,
			MatchId:      decision.Match.Id,
			OngoingMatch: buildCurrentMatchInfo(l.svcCtx, userId, decision.Match),
		}, nil
	case startMatchActionBlocked:
		resp := &types.StartMatchResp{
			Success:              true,
			Action:               decision.Action,
			BlockReason:          decision.BlockReason,
			Message:              decision.Message,
			HasReviveCard:        vitalityGate.HasReviveCard,
			AvailableReviveCards: vitalityGate.AvailableReviveCards,
			IsMember:             vitalityGate.IsMember,
		}
		if decision.BlockReason == startMatchBlockReasonSelfOngoing && decision.Match != nil {
			resp.MatchId = decision.Match.Id
			resp.OngoingMatch = buildCurrentMatchInfo(l.svcCtx, userId, decision.Match)
		}
		l.Logger.Infof("用户 %d 开始对局被拦截: action=%s blockReason=%s match=%v",
			userId, decision.Action, decision.BlockReason, decision.Match != nil)
		return resp, nil
	}

	if createdMatch == nil {
		return &types.StartMatchResp{Success: false, Message: "创建对局失败"}, nil
	}

	l.Logger.Infof("用户 %d 开始对局 %d，对手: %s", userId, createdMatch.Id, req.OpponentName)

	if inviteClaims != nil {
		// 对局已创建，作废失败只记录：占用仍会挡住他人，对手的进行中对局也会拦截再次开局。
		if err := l.svcCtx.MatchInviteCodeStore.MarkUsed(l.ctx, inviteClaims, userId); err != nil {
			l.Logger.Errorf("作废匹配二维码失败: userId=%d matchId=%d err=%v", userId, createdMatch.Id, err)
		}
	}

	// 通知对手有新对局（如果对手是注册用户）
	if req.OpponentId > 0 && ws.GlobalHub != nil {
		// 获取当前用户信息用于通知对手
		userInfo, _ := l.svcCtx.UserModel.FindById(userId)
		opponentName := ""
		opponentAvatar := ""
		if userInfo != nil {
			opponentName = userInfo.Nickname
			opponentAvatar = userInfo.Avatar
		}

		ws.GlobalHub.SendToUser(req.OpponentId, &ws.Message{
			Type: "match_start",
			Data: map[string]interface{}{
				"match_id":        createdMatch.Id,
				"game_type":       req.GameType,
				"opponent_id":     userId,
				"opponent_name":   opponentName,
				"opponent_avatar": opponentAvatar,
			},
		})
		l.Logger.Infof("已向对手 %d 发送对局开始通知", req.OpponentId)
	}

	return &types.StartMatchResp{
		Success: true,
		Action:  startMatchActionCreated,
		MatchId: createdMatch.Id,
		Match:   buildCurrentMatchInfo(l.svcCtx, userId, createdMatch),
	}, nil
}

func (l *StartMatchLogic) applyInviteOpponent(userId int64, req *types.StartMatchReq) (*matchinvite.Claims, string) {
	if req == nil {
		return nil, "请选择有效的平台对手"
	}
	inviteToken := strings.TrimSpace(req.InviteToken)
	if inviteToken == "" {
		if config.IsProductionEnv(l.svcCtx.Config.AppEnv) {
			return nil, "请扫描有效的匹配二维码"
		}
		return nil, ""
	}
	claims, message := verifyMatchInvite(l.svcCtx, inviteToken)
	if message != "" {
		return nil, message
	}
	if claims.InviterUserID == userId {
		return nil, "不能和自己发起 PK"
	}
	if req.OpponentId > 0 && req.OpponentId != claims.InviterUserID {
		return nil, "匹配二维码对手不匹配"
	}
	inviter, err := l.svcCtx.UserModel.FindByIdWithContext(l.ctx, claims.InviterUserID)
	if err != nil {
		l.Logger.Errorf("读取匹配邀请发起人失败: userId=%d err=%v", claims.InviterUserID, err)
		return nil, "匹配二维码服务暂不可用"
	}
	if inviter == nil || inviter.Status != 1 {
		return nil, "匹配二维码已失效，请让对方刷新二维码"
	}

	req.OpponentId = inviter.Id
	req.OpponentName = inviter.Nickname
	req.OpponentAvatar = inviter.Avatar
	req.InviteToken = inviteToken
	return claims, ""
}

// claimInvite 开局前再确认一次占用：旧客户端不会续期，期间匹配码可能已被他人占用或用掉。
// used 表示本人已用这张码开过局。
func (l *StartMatchLogic) claimInvite(userId int64, claims *matchinvite.Claims) (used bool, message string) {
	if claims == nil {
		return false, ""
	}
	state, _, err := l.svcCtx.MatchInviteCodeStore.Claim(l.ctx, claims, userId)
	if errors.Is(err, matchinvite.ErrExpiredToken) {
		return false, logicx.MatchInviteExpiredMessage
	}
	if err != nil {
		l.Logger.Errorf("开局占用匹配二维码失败: userId=%d err=%v", userId, err)
		return false, logicx.MatchInviteUnavailableMessage
	}
	switch state {
	case matchinvite.LockHeld:
		return false, ""
	case matchinvite.LockUsedBySelf:
		return true, ""
	case matchinvite.LockBusy:
		return false, logicx.MatchInviteBusyMessage
	default:
		return false, logicx.MatchInviteExpiredMessage
	}
}

func (l *StartMatchLogic) linkedChallengeResumeResponse(userId, matchID int64) *types.StartMatchResp {
	linkedMatch, err := l.svcCtx.MatchModel.FindById(matchID)
	if err != nil {
		l.Logger.Errorf("查询已关联邀约对局失败: matchId=%d err=%v", matchID, err)
		return &types.StartMatchResp{Success: false, Message: "查询已关联对局失败"}
	}
	if linkedMatch == nil {
		return &types.StartMatchResp{Success: false, Message: "邀约已处理或已关联对局"}
	}
	return &types.StartMatchResp{
		Success:      true,
		Action:       startMatchActionResumeExisting,
		MatchId:      linkedMatch.Id,
		OngoingMatch: buildCurrentMatchInfo(l.svcCtx, userId, linkedMatch),
	}
}

func challengeMatchesUsers(challenge *model.Challenge, userId, opponentId int64) bool {
	if challenge == nil || userId <= 0 || opponentId <= 0 {
		return false
	}
	return (challenge.FromUserId == userId && challenge.ToUserId == opponentId) ||
		(challenge.FromUserId == opponentId && challenge.ToUserId == userId)
}

func evaluateStartMatchDecision(
	userId int64,
	req *types.StartMatchReq,
	currentMatch *model.Match,
	opponentCurrent *model.Match,
) startMatchDecision {
	if currentMatch != nil {
		if shouldResumeExistingMatch(userId, req, currentMatch) {
			return startMatchDecision{
				Action: startMatchActionResumeExisting,
				Match:  currentMatch,
			}
		}

		return startMatchDecision{
			Action:      startMatchActionBlocked,
			BlockReason: startMatchBlockReasonSelfOngoing,
			Message:     buildSelfOngoingBlockMessage(currentMatch),
			Match:       currentMatch,
		}
	}

	if opponentCurrent != nil {
		return startMatchDecision{
			Action:      startMatchActionBlocked,
			BlockReason: startMatchBlockReasonOpponentOngoing,
			Message:     "对手还有未结束的对局，暂时无法开始新的 PK",
			Match:       opponentCurrent,
		}
	}

	return startMatchDecision{
		Action: startMatchActionCreated,
	}
}

func validateStartMatchReq(userId int64, req *types.StartMatchReq) string {
	if req == nil || req.OpponentId <= 0 {
		return "请选择有效的平台对手"
	}
	if req.OpponentId == userId {
		return "不能和自己发起 PK"
	}
	if req.GameType < 1 || req.GameType > 4 {
		return "请选择有效的球种"
	}
	if req.GameType == 1 {
		switch req.SnookerRulesVersion {
		case 0, model.SnookerRulesVersionLegacy:
			// 规则版本1已停止新建（旧客户端缺省不传版本），存量对局仍可结算与回放。
			return "当前版本过低，请更新后再开始斯诺克对局"
		case model.SnookerRulesVersionWPBSA:
			if req.SnookerFormat == "" {
				if req.BestOfFrames <= 0 || req.BestOfFrames%2 == 0 {
					return "斯诺克总局数必须为正奇数"
				}
				if req.StartingActor != 1 && req.StartingActor != 2 {
					return "请选择首局开球方"
				}
			}
			format, targetWins, valid := model.NormalizeSnookerFormat(req.SnookerFormat, req.SnookerTargetWins, req.BestOfFrames)
			// 版本2没有可正常结束的 legacy 赛制，与修改赛制接口保持一致。
			if !valid || format == model.SnookerFormatLegacy {
				return "请选择有效的斯诺克赛制"
			}
			req.SnookerFormat = format
			req.SnookerTargetWins = targetWins
			if req.BestOfFrames > 0 {
				if req.BestOfFrames%2 == 0 {
					return "斯诺克总局数必须为正奇数"
				}
				if req.StartingActor != 1 && req.StartingActor != 2 {
					return "请选择首局开球方"
				}
			} else {
				if req.StartingActor != 1 && req.StartingActor != 2 {
					req.StartingActor = 1
				}
			}
		default:
			return "不支持的斯诺克规则版本"
		}
	} else {
		req.SnookerRulesVersion = model.SnookerRulesVersionLegacy
		req.BestOfFrames = 0
		req.SnookerFormat = model.SnookerFormatLegacy
		req.SnookerTargetWins = 0
		req.StartingActor = 0
	}
	format, targetWins, valid := model.NormalizePoolMatchFormat(req.GameType, req.MatchFormat, req.TargetWins)
	if !valid {
		return "请选择有效的赛制"
	}
	req.MatchFormat = format
	req.TargetWins = targetWins
	return ""
}

// NormalizeStartMatchOptions 扫码开局与约球开局共用的对局类型、公开范围与赛制规范化校验。
func NormalizeStartMatchOptions(userId int64, req *types.StartMatchReq) string {
	if message := normalizeStartMatchOptions(req); message != "" {
		return message
	}
	return validateStartMatchReq(userId, req)
}

func normalizeStartMatchOptions(req *types.StartMatchReq) string {
	if req == nil {
		return "请选择有效的平台对手"
	}

	if req.MatchMode == "" {
		req.MatchMode = model.MatchModeRanked
	}
	if req.MatchMode != model.MatchModePractice && req.MatchMode != model.MatchModeRanked {
		return "请选择有效的对局模式"
	}

	if req.Visibility == "" {
		if req.MatchMode == model.MatchModePractice {
			req.Visibility = model.MatchVisibilityPrivate
		} else {
			req.Visibility = model.MatchVisibilityPublic
		}
	}
	if req.Visibility != model.MatchVisibilityPrivate && req.Visibility != model.MatchVisibilityPublic {
		return "请选择有效的公开范围"
	}
	if req.MatchMode == model.MatchModeRanked && req.Visibility != model.MatchVisibilityPublic {
		return "排位赛必须公开展示"
	}
	return ""
}

func shouldResumeExistingMatch(userId int64, req *types.StartMatchReq, match *model.Match) bool {
	if match == nil || req == nil || req.OpponentId <= 0 {
		return false
	}

	return resolveOpponentIDForUser(match, userId) == req.OpponentId && match.GameType == req.GameType
}

func resolveOpponentIDForUser(match *model.Match, userId int64) int64 {
	if match == nil {
		return 0
	}

	if match.UserId == userId {
		if match.OpponentId != nil {
			return *match.OpponentId
		}
		return 0
	}

	if match.OpponentId != nil && *match.OpponentId == userId {
		return match.UserId
	}

	return 0
}

func buildSelfOngoingBlockMessage(match *model.Match) string {
	gameTypeName := "当前"
	if match != nil {
		gameTypeName = GetGameTypeName(match.GameType)
	}

	return "你还有一场" + gameTypeName + "未结束，请先结束之前的对局"
}

func buildStartMatchLockUserIDs(userIDs ...int64) []int64 {
	seen := make(map[int64]struct{}, len(userIDs))
	result := make([]int64, 0, len(userIDs))
	for _, userID := range userIDs {
		if userID <= 0 {
			continue
		}
		if _, exists := seen[userID]; exists {
			continue
		}
		seen[userID] = struct{}{}
		result = append(result, userID)
	}

	sort.Slice(result, func(i, j int) bool {
		return result[i] < result[j]
	})

	return result
}
