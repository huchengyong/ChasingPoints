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

type RedeemChasePointsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 用追分值兑换会员天数
func NewRedeemChasePointsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *RedeemChasePointsLogic {
	return &RedeemChasePointsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *RedeemChasePointsLogic) RedeemChasePoints(req *types.RedeemChasePointsReq) (resp *types.RedeemChasePointsResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.RedeemChasePointsResp{Success: false, Message: "用户未登录"}, nil
	}
	if req == nil {
		return &types.RedeemChasePointsResp{Success: false, Message: "请求参数不能为空"}, nil
	}
	res, err := logicx.RedeemChasePoints(l.ctx, l.svcCtx, userID, req.TierCode, req.RequestNo, time.Now())
	if err != nil {
		l.Logger.Errorf("追分值兑换会员失败: userId=%d tier=%s err=%v", userID, req.TierCode, err)
		return &types.RedeemChasePointsResp{Success: false, Message: "兑换失败，请稍后重试"}, nil
	}
	return &types.RedeemChasePointsResp{
		Success:            res.Success,
		Message:            res.Message,
		RedemptionId:       res.RedemptionId,
		PointsCost:         res.PointsCost,
		MemberDays:         res.MemberDays,
		AvailableAfter:     res.AvailableAfter,
		MemberExpiresAfter: res.MemberExpiresAfter,
	}, nil
}
