package user

import (
	"context"
	"fmt"

	logicx "chasing_points/internal/logic"
	publiclogic "chasing_points/internal/logic/public"
	seasonlogic "chasing_points/internal/logic/season"
	"chasing_points/internal/pkg/wechatmini"
	"chasing_points/internal/svc"

	"github.com/zeromicro/go-zero/core/logx"
)

// HandleWechatMediaCheck 处理微信推送的头像检测结论，未通过时清空该头像，客户端回落为默认头像。
// 返回错误表示需要微信重推；未知或重复的 trace_id 直接忽略。
func HandleWechatMediaCheck(ctx context.Context, svcCtx *svc.ServiceContext, event *wechatmini.MediaCheckEvent) error {
	if event == nil || event.Event != wechatmini.EventMediaCheck || event.TraceID == "" {
		return nil
	}
	pending, err := logicx.FindPendingAvatarCheck(ctx, svcCtx, event.TraceID)
	if err != nil || pending == nil {
		return err
	}

	logger := logx.WithContext(ctx)
	if event.ErrCode != 0 {
		// 例如 -1008 图片下载失败：结论无效，保留头像并留日志排查，避免 CDN 异常时误删全部新头像。
		logger.Errorf("微信头像检测未得出结论: userId=%d traceId=%s errcode=%d", pending.UserID, event.TraceID, event.ErrCode)
		return logicx.FinishAvatarCheck(ctx, svcCtx, event.TraceID)
	}
	if !event.Result.Passed() {
		cleared, err := svcCtx.UserModel.ClearAvatarIfMatches(ctx, pending.UserID, pending.AvatarURL)
		if err != nil {
			return fmt.Errorf("clear rejected avatar: %w", err)
		}
		if cleared {
			logger.Infof("头像未通过微信内容安全检测，已清空: userId=%d traceId=%s label=%d", pending.UserID, event.TraceID, event.Result.Label)
		}
		if err := publiclogic.BumpAllLeaderboardCacheVersions(ctx, svcCtx); err != nil {
			return fmt.Errorf("invalidate leaderboard profile cache: %w", err)
		}
		if err := seasonlogic.BumpSeasonLeaderboardProfileVersion(ctx, svcCtx); err != nil {
			return fmt.Errorf("invalidate season profile cache: %w", err)
		}
	}
	return logicx.FinishAvatarCheck(ctx, svcCtx, event.TraceID)
}
