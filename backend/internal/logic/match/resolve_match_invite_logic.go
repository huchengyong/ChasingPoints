package match

import (
	"context"

	logic "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type ResolveMatchInviteLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 用匹配码短码兑换邀请 token
func NewResolveMatchInviteLogic(ctx context.Context, svcCtx *svc.ServiceContext) *ResolveMatchInviteLogic {
	return &ResolveMatchInviteLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx,
	}
}

func (l *ResolveMatchInviteLogic) ResolveMatchInvite(req *types.MatchInviteResolveReq) (resp *types.MatchInviteResolveResp, err error) {
	userId, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.MatchInviteResolveResp{Success: false, Message: "获取用户信息失败"}, nil
	}
	if req == nil {
		return blockedInviteResolve(logic.MatchInviteExpiredMessage), nil
	}
	resolved, message := logic.ResolveMatchInviteCode(l.ctx, l.svcCtx, req.InviteCode)
	if message != "" {
		return blockedInviteResolve(message), nil
	}
	// 兑换成功即由当前用户占用；本人可重复兑换，其他人要等占用释放。
	if message := logic.HoldMatchInvite(l.ctx, l.svcCtx, resolved.Claims, userId); message != "" {
		return blockedInviteResolve(message), nil
	}

	return &types.MatchInviteResolveResp{
		Success:     true,
		InviteToken: resolved.Token,
		Preview: &types.MatchInvitePreviewInfo{
			OpponentId:          resolved.Inviter.Id,
			OpponentName:        resolved.Inviter.Nickname,
			OpponentAvatar:      resolved.Inviter.Avatar,
			ExpiresAt:           logic.FormatInstant(resolved.ExpiresAt),
			VitalityGateEnabled: loadInviteVitalityGateEnabled(l.svcCtx, l.Logger),
		},
	}, nil
}

func blockedInviteResolve(message string) *types.MatchInviteResolveResp {
	return &types.MatchInviteResolveResp{
		Success:     false,
		Message:     message,
		BlockReason: logic.MatchInviteBlockReason(message),
	}
}

func loadInviteVitalityGateEnabled(svcCtx *svc.ServiceContext, logger logx.Logger) bool {
	_, cfgData, cfgErr := logic.NewVitalityChaseConfigService(svcCtx).GetConfig()
	if cfgErr != nil {
		logger.Errorf("读取活力追分配置失败: err=%v", cfgErr)
		return false
	}
	return cfgData.VitalityGateEnabled
}
