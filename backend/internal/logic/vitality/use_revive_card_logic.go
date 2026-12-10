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

type UseReviveCardLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 使用复活卡回满活力值
func NewUseReviveCardLogic(ctx context.Context, svcCtx *svc.ServiceContext) *UseReviveCardLogic {
	return &UseReviveCardLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *UseReviveCardLogic) UseReviveCard(req *types.UseReviveCardReq) (resp *types.UseReviveCardResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.UseReviveCardResp{Success: false, Message: "用户未登录"}, nil
	}
	cardID := int64(0)
	if req != nil {
		cardID = req.CardId
	}
	res, err := logicx.UseReviveCard(l.ctx, l.svcCtx, userID, cardID, time.Now())
	if err != nil {
		l.Logger.Errorf("使用复活卡失败: userId=%d cardId=%d err=%v", userID, cardID, err)
		return &types.UseReviveCardResp{Success: false, Message: "使用复活卡失败"}, nil
	}
	return &types.UseReviveCardResp{
		Success:         res.Success,
		Message:         res.Message,
		CurrentVitality: res.CurrentVitality,
		MaxVitality:     res.MaxVitality,
		UsedCardId:      res.UsedCardID,
		UsedCardType:    res.UsedCardType,
	}, nil
}
