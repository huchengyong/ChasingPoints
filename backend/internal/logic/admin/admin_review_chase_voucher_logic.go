package admin

import (
	"context"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type AdminReviewChaseVoucherLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 审核开台核验凭证（管理员）
func NewAdminReviewChaseVoucherLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminReviewChaseVoucherLogic {
	return &AdminReviewChaseVoucherLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminReviewChaseVoucherLogic) AdminReviewChaseVoucher(req *types.AdminReviewChaseVoucherReq) (resp *types.AdminWriteResp, err error) {
	if req == nil || req.VoucherId <= 0 {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: "请选择有效凭证"}, nil
	}
	adminID, _ := utils.GetAdminIDFromCtx(l.ctx)
	msg, err := logicx.ReviewChaseVoucher(l.ctx, l.svcCtx, int64(adminID), req.VoucherId, req.Action, req.RejectReason, time.Now())
	if err != nil {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: err.Error()}, nil
	}
	return &types.AdminWriteResp{Code: 0, Success: true, Message: msg}, nil
}
