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

type AdminVoidMatchChasePointsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 对局判无效并冲正追分值与返还活力值（管理员）
func NewAdminVoidMatchChasePointsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminVoidMatchChasePointsLogic {
	return &AdminVoidMatchChasePointsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminVoidMatchChasePointsLogic) AdminVoidMatchChasePoints(req *types.AdminVoidMatchChasePointsReq) (resp *types.AdminWriteResp, err error) {
	if req == nil {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: "参数不能为空"}, nil
	}
	adminID, _ := utils.GetAdminIDFromCtx(l.ctx)
	if err := logicx.AdminVoidMatchChasePoints(l.ctx, l.svcCtx, int64(adminID), req.MatchId, req.Reason, time.Now()); err != nil {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: err.Error()}, nil
	}
	return &types.AdminWriteResp{Code: 0, Success: true, Message: "已冲正追分值并返还活力值"}, nil
}
