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

type AdminFreezeChasePointsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 冻结或解冻用户追分值账户（管理员）
func NewAdminFreezeChasePointsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminFreezeChasePointsLogic {
	return &AdminFreezeChasePointsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminFreezeChasePointsLogic) AdminFreezeChasePoints(req *types.AdminFreezeChasePointsReq) (resp *types.AdminWriteResp, err error) {
	if req == nil {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: "参数不能为空"}, nil
	}
	adminID, _ := utils.GetAdminIDFromCtx(l.ctx)
	if err := logicx.AdminSetChasePointsFreeze(l.ctx, l.svcCtx, int64(adminID), req.UserId, req.Frozen, req.Reason, time.Now()); err != nil {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: err.Error()}, nil
	}
	msg := "已解冻账户"
	if req.Frozen {
		msg = "已冻结账户"
	}
	return &types.AdminWriteResp{Code: 0, Success: true, Message: msg}, nil
}
