package match

import (
	"context"
	"strings"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type PreviewMatchInviteLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 匹配邀请预览
func NewPreviewMatchInviteLogic(ctx context.Context, svcCtx *svc.ServiceContext) *PreviewMatchInviteLogic {
	return &PreviewMatchInviteLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx,
	}
}

func (l *PreviewMatchInviteLogic) PreviewMatchInvite(req *types.MatchInvitePreviewReq) (resp *types.MatchInvitePreviewResp, err error) {
	userId, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.MatchInvitePreviewResp{Success: false, Message: "获取用户信息失败"}, nil
	}
	if req == nil || strings.TrimSpace(req.InviteToken) == "" {
		return blockedInvitePreview("无效的匹配二维码"), nil
	}
	claims, message := verifyMatchInvite(l.svcCtx, req.InviteToken)
	if message != "" {
		return blockedInvitePreview(message), nil
	}
	inviter, err := l.svcCtx.UserModel.FindByIdWithContext(l.ctx, claims.InviterUserID)
	if err != nil {
		l.Logger.Errorf("读取匹配邀请发起人失败: userId=%d err=%v", claims.InviterUserID, err)
		return blockedInvitePreview(logicx.MatchInviteUnavailableMessage), nil
	}
	if inviter == nil || inviter.Status != 1 {
		return blockedInvitePreview(logicx.MatchInviteExpiredMessage), nil
	}
	// 首次预览占用匹配码，确认页打开期间重复调用即为续期。
	if message := logicx.HoldMatchInvite(l.ctx, l.svcCtx, claims, userId); message != "" {
		return blockedInvitePreview(message), nil
	}

	return &types.MatchInvitePreviewResp{
		Success: true,
		Preview: &types.MatchInvitePreviewInfo{
			OpponentId:          inviter.Id,
			OpponentName:        inviter.Nickname,
			OpponentAvatar:      inviter.Avatar,
			ExpiresAt:           time.Unix(claims.ExpiresAt, 0).UTC().Format(time.RFC3339),
			VitalityGateEnabled: loadInviteVitalityGateEnabled(l.svcCtx, l.Logger),
		},
	}, nil
}

func blockedInvitePreview(message string) *types.MatchInvitePreviewResp {
	return &types.MatchInvitePreviewResp{
		Success:     false,
		Message:     message,
		BlockReason: logicx.MatchInviteBlockReason(message),
	}
}
