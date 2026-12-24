package logic

import (
	"context"
	"errors"
	"math"
	"strings"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/pkg/matchinvite"
	"chasing_points/internal/pkg/ws"
	"chasing_points/internal/svc"

	"github.com/zeromicro/go-zero/core/logx"
)

const (
	// MatchInviteExpiredMessage 统一用于短码失效、token 过期和邀请人不可用，不暴露具体原因。
	MatchInviteExpiredMessage     = "匹配二维码已失效，请让对方刷新二维码"
	MatchInviteUnavailableMessage = "匹配二维码服务暂不可用"
	// MatchInviteBusyMessage 用于匹配码正被其他用户占用。
	MatchInviteBusyMessage = "对方正在与其他球友确认对局，请稍后再试"

	// 客户端据此区分“稍后可重试”和“必须重新扫码”；服务异常不带原因。
	MatchInviteBlockBusy    = "invite_busy"
	MatchInviteBlockExpired = "invite_expired"

	matchInviteStateMessageType = "match_invite_state"
	matchInviteStateLocked      = "locked"
	matchInviteStateReleased    = "released"
)

// NewMatchInviteSigner 按配置创建匹配邀请签名器；签发、校验与短码兑换共用。
func NewMatchInviteSigner(svcCtx *svc.ServiceContext) (*matchinvite.Signer, error) {
	if svcCtx == nil {
		return nil, matchinvite.ErrSignerConfig
	}
	return matchinvite.NewSigner(
		svcCtx.Config.Security.MatchInvite.SigningSecret,
		time.Duration(svcCtx.Config.Security.MatchInvite.TTLSeconds)*time.Second,
	)
}

// VerifyMatchInvite 校验签名 token，失败时返回面向用户的提示。
func VerifyMatchInvite(svcCtx *svc.ServiceContext, token string) (*matchinvite.Claims, string) {
	signer, err := NewMatchInviteSigner(svcCtx)
	if err != nil {
		return nil, MatchInviteUnavailableMessage
	}
	claims, err := signer.Verify(strings.TrimSpace(token))
	if err == nil {
		return claims, ""
	}
	if errors.Is(err, matchinvite.ErrExpiredToken) {
		return nil, MatchInviteExpiredMessage
	}
	return nil, "无效的匹配二维码"
}

// MatchInviteCodeResult 是短码兑换后的可信结果，供登录态兑换与匿名预览共同使用。
type MatchInviteCodeResult struct {
	Token     string
	ExpiresAt time.Time
	Claims    *matchinvite.Claims
	Inviter   *model.User
}

func ResolveMatchInviteCode(ctx context.Context, svcCtx *svc.ServiceContext, code string) (*MatchInviteCodeResult, string) {
	if svcCtx == nil || svcCtx.MatchInviteCodeStore == nil || svcCtx.UserModel == nil {
		return nil, MatchInviteUnavailableMessage
	}
	token, err := svcCtx.MatchInviteCodeStore.Resolve(ctx, strings.TrimSpace(code))
	if err != nil {
		if errors.Is(err, matchinvite.ErrCodeNotFound) || errors.Is(err, matchinvite.ErrInvalidCode) {
			return nil, MatchInviteExpiredMessage
		}
		return nil, MatchInviteUnavailableMessage
	}

	// 短码入口不区分签名无效与过期，统一按失效提示。
	claims, message := VerifyMatchInvite(svcCtx, token)
	if message == MatchInviteUnavailableMessage {
		return nil, message
	}
	if message != "" {
		return nil, MatchInviteExpiredMessage
	}

	inviter, err := svcCtx.UserModel.FindByIdWithContext(ctx, claims.InviterUserID)
	if err != nil {
		return nil, MatchInviteUnavailableMessage
	}
	if inviter == nil || inviter.Status != 1 {
		return nil, MatchInviteExpiredMessage
	}

	return &MatchInviteCodeResult{
		Token:     token,
		ExpiresAt: time.Unix(claims.ExpiresAt, 0).UTC(),
		Claims:    claims,
		Inviter:   inviter,
	}, ""
}

// MatchInviteBlockReason 把失败提示映射为原因码；服务异常返回空，客户端不应据此丢弃扫码结果。
func MatchInviteBlockReason(message string) string {
	switch message {
	case "", MatchInviteUnavailableMessage:
		return ""
	case MatchInviteBusyMessage:
		return MatchInviteBlockBusy
	default:
		return MatchInviteBlockExpired
	}
}

// HoldMatchInvite 在登录用户扫码或续期时独占匹配码，并告知出示方；本人扫自己的码不占用。
func HoldMatchInvite(ctx context.Context, svcCtx *svc.ServiceContext, claims *matchinvite.Claims, userID int64) string {
	if claims != nil && claims.InviterUserID == userID {
		return ""
	}
	state, ttl, err := svcCtx.MatchInviteCodeStore.Claim(ctx, claims, userID)
	if errors.Is(err, matchinvite.ErrExpiredToken) {
		return MatchInviteExpiredMessage
	}
	if err != nil {
		logx.WithContext(ctx).Errorf("占用匹配二维码失败: userId=%d err=%v", userID, err)
		return MatchInviteUnavailableMessage
	}
	switch state {
	case matchinvite.LockHeld:
		publishMatchInviteState(claims, matchInviteStateLocked, ttl)
		return ""
	case matchinvite.LockBusy:
		return MatchInviteBusyMessage
	default:
		return MatchInviteExpiredMessage
	}
}

// ReleaseMatchInvite 释放本人的占用；确实释放时通知出示方换新码。
func ReleaseMatchInvite(ctx context.Context, svcCtx *svc.ServiceContext, claims *matchinvite.Claims, userID int64) error {
	released, err := svcCtx.MatchInviteCodeStore.Release(ctx, claims, userID)
	if err != nil {
		return err
	}
	if released {
		publishMatchInviteState(claims, matchInviteStateReleased, 0)
	}
	return nil
}

func publishMatchInviteState(claims *matchinvite.Claims, state string, ttl time.Duration) {
	if ws.GlobalHub == nil {
		return
	}
	ws.GlobalHub.SendToUser(claims.InviterUserID, &ws.Message{
		Type: matchInviteStateMessageType,
		Data: map[string]interface{}{
			"invite_id":          claims.Nonce,
			"state":              state,
			"expires_in_seconds": int64(math.Ceil(ttl.Seconds())),
		},
	})
}
