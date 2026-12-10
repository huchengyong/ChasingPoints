package vitality

import (
	"context"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetVitalityStatusLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取活力值、复活卡和签到状态
func NewGetVitalityStatusLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetVitalityStatusLogic {
	return &GetVitalityStatusLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetVitalityStatusLogic) GetVitalityStatus() (resp *types.GetVitalityStatusResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.GetVitalityStatusResp{Success: false}, nil
	}
	now := time.Now()
	snap, err := logicx.ComputeVitalitySnapshot(l.svcCtx, userID, now)
	if err != nil {
		l.Logger.Errorf("读取活力值状态失败: userId=%d err=%v", userID, err)
		return &types.GetVitalityStatusResp{Success: false}, nil
	}

	cards := make([]types.ReviveCardItem, 0, len(snap.AvailableCards))
	for _, card := range snap.AvailableCards {
		usedAt := ""
		if card.UsedAt != nil {
			usedAt = logicx.FormatUTC8RFC3339(*card.UsedAt)
		}
		cards = append(cards, types.ReviveCardItem{
			Id:        card.Id,
			CardType:  card.CardType,
			SourceKey: card.SourceKey,
			Status:    card.Status,
			ExpiresAt: logicx.FormatUTC8RFC3339(card.ExpiresAt),
			UsedAt:    usedAt,
		})
	}

	return &types.GetVitalityStatusResp{
		Success:                true,
		GateEnabled:            snap.GateEnabled,
		CurrentVitality:        snap.CurrentVitality,
		MaxVitality:            snap.MaxVitality,
		NextRefillAt:           logicx.FormatUTC8RFC3339(snap.NextRefillAt),
		IsMember:               snap.IsMember,
		MemberDailyCardEnabled: snap.MemberDailyCardEnabled,
		MemberDailyCardClaimed: snap.MemberDailyCardClaimed,
		HasAvailableReviveCard: snap.HasAvailableReviveCard,
		AvailableReviveCards:   snap.AvailableReviveCardsCount,
		Cards:                  cards,
		CheckinTodayDone:       snap.CheckinTodayDone,
		CheckinStreakDays:      snap.CheckinStreakDays,
		CheckinTargetDays:      snap.CheckinTargetDays,
		CheckinCardValidDays:   snap.CheckinCardValidDays,
	}, nil
}
