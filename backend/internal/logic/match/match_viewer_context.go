package match

import (
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"

	"gorm.io/gorm"
)

const (
	matchViewerRoleUnknown = ""
	matchViewerRolePlayer1 = "player1"
	matchViewerRolePlayer2 = "player2"
	matchViewerRoleReferee = "referee"
)

type matchViewerCapabilities struct {
	ViewerRole        string
	RefereeBound      bool
	RefereeUserId     int64
	CanScore          bool
	CanUndo           bool
	CanFinish         bool
	CanRequestFinish  bool
	CanConfirmFinish  bool
	CanDisputeFinish  bool
	CanWithdrawFinish bool
}

// resolveLiveMatchViewerCapabilities 在通用权限上补充认输后自动开局的情况：
// 新局还没有记录时按局间处理，可以直接结束整场；撤销认输只由认输方在倒计时内发起，不再作为普通撤销提供。
func resolveLiveMatchViewerCapabilities(svcCtx *svc.ServiceContext, tx *gorm.DB, match *model.Match, userId int64) (matchViewerCapabilities, error) {
	effective, untouched, err := snookerBetweenFramesView(svcCtx, tx, match)
	capabilities := resolveMatchViewerCapabilities(effective, userId)
	if untouched {
		capabilities.CanUndo = false
	}
	return capabilities, err
}

func resolveMatchViewerCapabilities(match *model.Match, userId int64) matchViewerCapabilities {
	capabilities := matchViewerCapabilities{}
	if match == nil || userId <= 0 {
		return capabilities
	}

	// 约球创建且已绑定裁判的比赛：参赛方仍可在合法结束点直接结束；未绑定裁判的约球排位与扫码排位一样走结束确认。
	challengeMatch := match.ChallengeId != nil && *match.ChallengeId > 0

	if match.RefereeUserId != nil && *match.RefereeUserId > 0 {
		capabilities.RefereeBound = true
		capabilities.RefereeUserId = *match.RefereeUserId
	}

	switch {
	case capabilities.RefereeBound && capabilities.RefereeUserId == userId:
		capabilities.ViewerRole = matchViewerRoleReferee
		capabilities.CanScore = true
		capabilities.CanUndo = true
		capabilities.CanFinish = true
	case match.UserId == userId:
		capabilities.ViewerRole = matchViewerRolePlayer1
		capabilities.CanScore = !capabilities.RefereeBound && match.FinishState != model.FinishStatePendingConfirmation
		capabilities.CanUndo = !capabilities.RefereeBound && match.FinishState != model.FinishStatePendingConfirmation
		// 约球创建且绑定裁判时参赛方仍可直接结束；非约球比赛不得绕过裁判。
		capabilities.CanFinish = match.Status == 1 && match.FinishState != model.FinishStatePendingConfirmation &&
			((!capabilities.RefereeBound && (model.NormalizeMatchMode(match.MatchMode) == model.MatchModePractice || !match.FinishConfirmationRequired)) || (challengeMatch && capabilities.RefereeBound))
		capabilities.CanRequestFinish = !capabilities.RefereeBound && match.FinishConfirmationRequired && model.NormalizeMatchMode(match.MatchMode) == model.MatchModeRanked && match.FinishState != model.FinishStatePendingConfirmation && match.Status == 1
	case match.OpponentId != nil && *match.OpponentId == userId:
		capabilities.ViewerRole = matchViewerRolePlayer2
		capabilities.CanScore = !capabilities.RefereeBound && match.FinishState != model.FinishStatePendingConfirmation
		capabilities.CanUndo = !capabilities.RefereeBound && match.FinishState != model.FinishStatePendingConfirmation
		capabilities.CanFinish = match.Status == 1 && match.FinishState != model.FinishStatePendingConfirmation &&
			((!capabilities.RefereeBound && (model.NormalizeMatchMode(match.MatchMode) == model.MatchModePractice || !match.FinishConfirmationRequired)) || (challengeMatch && capabilities.RefereeBound))
		capabilities.CanRequestFinish = !capabilities.RefereeBound && match.FinishConfirmationRequired && model.NormalizeMatchMode(match.MatchMode) == model.MatchModeRanked && match.FinishState != model.FinishStatePendingConfirmation && match.Status == 1
	}

	// 确认期满后只等服务端按冻结比分结束，读取与写入都不再提供撤回、确认或异议。
	if !capabilities.RefereeBound && match.FinishState == model.FinishStatePendingConfirmation && capabilities.ViewerRole != matchViewerRoleReferee && !isFinishRequestExpired(match, time.Now()) {
		requestedBy := int64(0)
		if match.FinishRequestedBy != nil {
			requestedBy = *match.FinishRequestedBy
		}
		capabilities.CanConfirmFinish = requestedBy > 0 && requestedBy != userId
		capabilities.CanDisputeFinish = capabilities.CanConfirmFinish
		capabilities.CanWithdrawFinish = requestedBy == userId
	}
	if isSnookerV2Match(match) && match.FinishState != model.FinishStatePendingConfirmation && !snookerNormalFinishEligible(match) {
		capabilities.CanFinish = false
		capabilities.CanRequestFinish = false
	}
	if model.IsFlexiblePoolMatch(match) && match.FinishState != model.FinishStatePendingConfirmation && !poolNormalFinishEligible(match) {
		capabilities.CanFinish = false
		capabilities.CanRequestFinish = false
	}
	if isNineBallMatch(match) && match.FinishState != model.FinishStatePendingConfirmation && !nineBallNormalFinishEligible(match) {
		capabilities.CanFinish = false
		capabilities.CanRequestFinish = false
	}

	return capabilities
}

func shouldUsePlayer2Perspective(role string) bool {
	return role == matchViewerRolePlayer2
}

func resolveFinishRequestedBy(match *model.Match) int64 {
	if match == nil || match.FinishRequestedBy == nil {
		return 0
	}
	return *match.FinishRequestedBy
}

func challengeIdOf(match *model.Match) int64 {
	if match == nil || match.ChallengeId == nil {
		return 0
	}
	if *match.ChallengeId <= 0 {
		return 0
	}
	return *match.ChallengeId
}

// isChallengeFinisher 约球创建的比赛：任一参赛方（含裁判接管时）可单方结束或重放已完成的结束操作。
func isChallengeFinisher(match *model.Match, userId int64) bool {
	if match == nil || userId <= 0 || (match.Status != 1 && match.Status != 2) {
		return false
	}
	if match.ChallengeId == nil || *match.ChallengeId <= 0 {
		return false
	}
	isParticipant := match.UserId == userId || (match.OpponentId != nil && *match.OpponentId == userId)
	return isParticipant && match.FinishState != model.FinishStatePendingConfirmation
}
