package logic

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"time"

	"chasing_points/internal/pkg/wechatmini"
	"chasing_points/internal/svc"

	"github.com/redis/go-redis/v9"
	"github.com/zeromicro/go-zero/core/logx"
)

const (
	ContentRejectedMessage    = "内容可能包含不合规信息，请修改后重试"
	ContentCheckFailedMessage = "内容安全检测失败，请稍后重试"

	avatarCheckKeyPrefix = "wechat_avatar_check:"
	// 微信在 30 分钟内推送检测结果，多留时间覆盖延迟与重试。
	avatarCheckTTL = 24 * time.Hour
)

// WechatContent 是待检测的用户内容；Text 与 AvatarURL 为空时跳过对应检测。
type WechatContent struct {
	UserID    int64
	LoginCode string
	Scene     wechatmini.ContentScene
	Text      string
	AvatarURL string
}

// PendingAvatarCheck 记录一次头像异步检测对应的用户与图片。
type PendingAvatarCheck struct {
	UserID    int64  `json:"user_id"`
	AvatarURL string `json:"avatar_url"`
}

// CheckWechatContent 对小程序提交的内容做微信内容安全检测，返回空字符串表示可以保存，否则返回给用户的提示。
// 检测接口要求近两小时访问过小程序的 openid，因此只有携带 wx.login 凭证的小程序请求会检测，原生 App 不检测。
// 检测服务异常时拒绝保存；头像只在此提交，结论由消息推送异步送达。
func CheckWechatContent(ctx context.Context, svcCtx *svc.ServiceContext, content WechatContent) string {
	loginCode := strings.TrimSpace(content.LoginCode)
	if loginCode == "" || (content.Text == "" && content.AvatarURL == "") {
		return ""
	}

	logger := logx.WithContext(ctx)
	fail := func(step string, err error) string {
		code := 0
		var wechatErr *wechatmini.Error
		if errors.As(err, &wechatErr) {
			code = wechatErr.Code
		}
		logger.Errorf("微信内容安全检测失败: userId=%d step=%s errcode=%d err=%v", content.UserID, step, code, err)
		return ContentCheckFailedMessage
	}

	if svcCtx.WechatMiniClient == nil {
		return fail("client", errors.New("wechat mini client is not configured"))
	}
	identity, err := svcCtx.WechatMiniClient.ExchangeLoginCode(ctx, loginCode)
	if err != nil {
		return fail("login_code", err)
	}

	if content.Text != "" {
		passed, err := svcCtx.WechatMiniClient.CheckText(ctx, identity.OpenID, content.Text, content.Scene)
		if err != nil {
			return fail("text", err)
		}
		if !passed {
			return ContentRejectedMessage
		}
	}

	if content.AvatarURL != "" {
		traceID, err := svcCtx.WechatMiniClient.SubmitImageCheck(ctx, identity.OpenID, content.AvatarURL, content.Scene)
		if err != nil {
			return fail("avatar", err)
		}
		pending, err := json.Marshal(PendingAvatarCheck{UserID: content.UserID, AvatarURL: content.AvatarURL})
		if err != nil {
			return fail("avatar_pending", err)
		}
		if err := svcCtx.Redis.Set(ctx, avatarCheckKeyPrefix+traceID, pending, avatarCheckTTL).Err(); err != nil {
			return fail("avatar_pending", err)
		}
	}
	return ""
}

// FindPendingAvatarCheck 按 trace_id 读取待处理的头像检测，不存在或已处理时返回 nil。
func FindPendingAvatarCheck(ctx context.Context, svcCtx *svc.ServiceContext, traceID string) (*PendingAvatarCheck, error) {
	raw, err := svcCtx.Redis.Get(ctx, avatarCheckKeyPrefix+traceID).Bytes()
	if errors.Is(err, redis.Nil) {
		return nil, nil
	}
	if err != nil {
		return nil, fmt.Errorf("read pending avatar check: %w", err)
	}
	var pending PendingAvatarCheck
	if err := json.Unmarshal(raw, &pending); err != nil {
		return nil, fmt.Errorf("decode pending avatar check: %w", err)
	}
	return &pending, nil
}

// FinishAvatarCheck 移除已处理的头像检测记录。
func FinishAvatarCheck(ctx context.Context, svcCtx *svc.ServiceContext, traceID string) error {
	return svcCtx.Redis.Del(ctx, avatarCheckKeyPrefix+traceID).Err()
}
