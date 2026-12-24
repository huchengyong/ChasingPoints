package match

import (
	"context"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type ReleaseMatchInviteLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 放弃匹配邀请，释放对匹配码的占用
func NewReleaseMatchInviteLogic(ctx context.Context, svcCtx *svc.ServiceContext) *ReleaseMatchInviteLogic {
	return &ReleaseMatchInviteLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx,
	}
}

func (l *ReleaseMatchInviteLogic) ReleaseMatchInvite(req *types.MatchInviteReleaseReq) (resp *types.CommonResp, err error) {
	userId, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.CommonResp{Success: false, Message: "获取用户信息失败"}, nil
	}
	if req == nil {
		return &types.CommonResp{Success: false, Message: "无效的匹配二维码"}, nil
	}
	claims, message := verifyMatchInvite(l.svcCtx, req.InviteToken)
	if message != "" {
		return &types.CommonResp{Success: false, Message: message}, nil
	}
	if err := logicx.ReleaseMatchInvite(l.ctx, l.svcCtx, claims, userId); err != nil {
		l.Logger.Errorf("释放匹配二维码失败: userId=%d err=%v", userId, err)
		return &types.CommonResp{Success: false, Message: logicx.MatchInviteUnavailableMessage}, nil
	}
	return &types.CommonResp{Success: true}, nil
}
