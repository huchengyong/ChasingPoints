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

type DailyCheckinLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 每日签到
func NewDailyCheckinLogic(ctx context.Context, svcCtx *svc.ServiceContext) *DailyCheckinLogic {
	return &DailyCheckinLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *DailyCheckinLogic) DailyCheckin() (resp *types.DailyCheckinResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.DailyCheckinResp{Success: false, Message: "用户未登录"}, nil
	}
	res, err := logicx.DailyCheckin(l.ctx, l.svcCtx, userID, time.Now())
	if err != nil {
		l.Logger.Errorf("每日签到失败: userId=%d err=%v", userID, err)
		return &types.DailyCheckinResp{Success: false, Message: "签到失败"}, nil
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
	return &types.DailyCheckinResp{
		Success:          res.Success,
		Message:          res.Message,
		AlreadyCheckedIn: res.AlreadyCheckedIn,
		StreakDays:       res.StreakDays,
		TargetDays:       res.TargetDays,
		RewardGranted:    res.RewardGranted,
		Card:             cardItem,
	}, nil
}
