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

type AdminAdjustChasePointsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 手工调整用户追分值（管理员）
func NewAdminAdjustChasePointsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminAdjustChasePointsLogic {
	return &AdminAdjustChasePointsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminAdjustChasePointsLogic) AdminAdjustChasePoints(req *types.AdminAdjustChasePointsReq) (resp *types.AdminWriteResp, err error) {
	if req == nil {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: "参数不能为空"}, nil
	}
	adminID, _ := utils.GetAdminIDFromCtx(l.ctx)
	if err := logicx.AdminAdjustChasePoints(l.ctx, l.svcCtx, int64(adminID), req.UserId, req.Delta, req.Reason, time.Now()); err != nil {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: err.Error()}, nil
	}
	return &types.AdminWriteResp{Code: 0, Success: true, Message: "调整成功"}, nil
}
