package chasepoints

import (
	"context"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type SubmitChaseVoucherLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 提交开台订单核验凭证
func NewSubmitChaseVoucherLogic(ctx context.Context, svcCtx *svc.ServiceContext) *SubmitChaseVoucherLogic {
	return &SubmitChaseVoucherLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *SubmitChaseVoucherLogic) SubmitChaseVoucher(req *types.SubmitChaseVoucherReq) (resp *types.SubmitChaseVoucherResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.SubmitChaseVoucherResp{Success: false, Message: "用户未登录"}, nil
	}
	if req == nil || req.MatchId <= 0 {
		return &types.SubmitChaseVoucherResp{Success: false, Message: "请选择有效对局"}, nil
	}
	res, err := logicx.SubmitChaseVoucher(l.ctx, l.svcCtx, userID, logicx.SubmitChaseVoucherInput{
		MatchId:        req.MatchId,
		ReuseVoucherId: req.ReuseVoucherId,
		VenueId:        req.VenueId,
		VenueName:      req.VenueName,
		OrderNo:        req.OrderNo,
		OrderStartAt:   req.OrderStartAt,
		OrderEndAt:     req.OrderEndAt,
		ImageURLs:      req.ImageUrls,
	}, time.Now())
	if err != nil {
		l.Logger.Errorf("提交开台凭证失败: userId=%d matchId=%d err=%v", userID, req.MatchId, err)
		return &types.SubmitChaseVoucherResp{Success: false, Message: "提交开台凭证失败"}, nil
	}
	return &types.SubmitChaseVoucherResp{
		Success:    res.Success,
		Message:    res.Message,
		VoucherId:  res.VoucherId,
		Status:     res.Status,
		Suspicious: res.Suspicious,
	}, nil
}
