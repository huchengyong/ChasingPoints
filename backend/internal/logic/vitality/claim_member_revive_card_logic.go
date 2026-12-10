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

type ClaimMemberReviveCardLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 领取会员每日复活卡
func NewClaimMemberReviveCardLogic(ctx context.Context, svcCtx *svc.ServiceContext) *ClaimMemberReviveCardLogic {
	return &ClaimMemberReviveCardLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *ClaimMemberReviveCardLogic) ClaimMemberReviveCard() (resp *types.ClaimMemberReviveCardResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.ClaimMemberReviveCardResp{Success: false, Message: "用户未登录"}, nil
	}
	res, err := logicx.ClaimMemberDailyCard(l.ctx, l.svcCtx, userID, time.Now())
	if err != nil {
		l.Logger.Errorf("领取会员每日复活卡失败: userId=%d err=%v", userID, err)
		return &types.ClaimMemberReviveCardResp{Success: false, Message: "领取失败"}, nil
	}
	var cardItem *types.ReviveCardItem
	if res.Card != nil {
		cardItem = &types.ReviveCardItem{
			Id:        res.Card.Id,
			CardType:  res.Card.CardType,
			SourceKey: res.Card.SourceKey,
			Status:    res.Card.Status,
			ExpiresAt: logicx.FormatUTC8RFC3339(res.Card.ExpiresAt),
		}
	}
	return &types.ClaimMemberReviveCardResp{
		Success:        res.Success,
		Message:        res.Message,
		AlreadyClaimed: res.AlreadyClaimed,
		Card:           cardItem,
	}, nil
}
