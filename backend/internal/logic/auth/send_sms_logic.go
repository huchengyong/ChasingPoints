package auth

import (
	"context"
	"errors"
	"regexp"

	"chasing_points/internal/sms"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type SendSmsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 发送短信验证码
func NewSendSmsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *SendSmsLogic {
	return &SendSmsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *SendSmsLogic) SendSms(req *types.SendSmsReq) (resp *types.SendSmsResp, err error) {
	if req == nil {
		return &types.SendSmsResp{Success: false, Message: "请求参数错误"}, nil
	}
	scene, sceneErr := sms.NormalizeScene(req.Scene)
	if sceneErr != nil {
		return &types.SendSmsResp{Success: false, Message: sceneErr.Error()}, nil
	}
	// 验证手机号格式
	if !regexp.MustCompile(`^1[3-9]\d{9}$`).MatchString(req.Phone) {
		return &types.SendSmsResp{
			Success: false,
			Message: "手机号格式不正确",
		}, nil
	}

	// 审核专用账号跳过短信下发，但仍占用发送额度以防止滥用。
	if l.svcCtx.Config.Security.ReviewAccount.MatchesPhone(req.Phone) &&
		(scene == sms.SceneLogin || scene == sms.SceneDeleteAccount) {
		if l.svcCtx.CodeManager != nil {
			if err := l.svcCtx.CodeManager.ReserveSendQuota(l.ctx, req.Phone, utils.GetClientIP(l.ctx)); err != nil {
				if errors.Is(err, sms.ErrSendLimited) {
					return &types.SendSmsResp{Success: false, Message: err.Error()}, nil
				}
				l.Logger.Errorf("检查审核账号验证码发送额度失败: %v", err)
				return &types.SendSmsResp{Success: false, Message: "系统错误，请稍后重试"}, nil
			}
		}
		return &types.SendSmsResp{
			Success: true,
			Message: "验证码已发送",
		}, nil
	}

	// 检查发送间隔
	if err := l.svcCtx.CodeManager.CheckSendInterval(l.ctx, req.Phone); err != nil {
		return &types.SendSmsResp{
			Success: false,
			Message: err.Error(),
		}, nil
	}

	// 手机号与来源 IP 的发送额度
	if err := l.svcCtx.CodeManager.ReserveSendQuota(l.ctx, req.Phone, utils.GetClientIP(l.ctx)); err != nil {
		if errors.Is(err, sms.ErrSendLimited) {
			return &types.SendSmsResp{Success: false, Message: err.Error()}, nil
		}
		l.Logger.Errorf("检查验证码发送额度失败: %v", err)
		return &types.SendSmsResp{Success: false, Message: "系统错误，请稍后重试"}, nil
	}

	// 生成验证码
	code := l.svcCtx.CodeManager.GenerateCode()

	// 保存验证码到Redis
	if err := l.svcCtx.CodeManager.SaveCodeForScene(l.ctx, req.Phone, scene, code); err != nil {
		l.Logger.Errorf("保存验证码失败: %v", err)
		return &types.SendSmsResp{
			Success: false,
			Message: "系统错误，请稍后重试",
		}, nil
	}

	// 发送短信
	if err := l.svcCtx.SmsClient.SendVerificationCode(req.Phone, code); err != nil {
		l.Logger.Errorf("发送短信失败: %v", err)
		return &types.SendSmsResp{
			Success: false,
			Message: "发送短信失败，请稍后重试",
		}, nil
	}

	// 记录发送时间
	if err := l.svcCtx.CodeManager.RecordSendTime(l.ctx, req.Phone); err != nil {
		l.Logger.Errorf("记录发送时间失败: %v", err)
	}

	return &types.SendSmsResp{
		Success: true,
		Message: "验证码已发送",
	}, nil
}
