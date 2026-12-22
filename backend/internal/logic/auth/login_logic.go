package auth

import (
	"context"
	"fmt"
	"regexp"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type LoginLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 手机号登录/注册
func NewLoginLogic(ctx context.Context, svcCtx *svc.ServiceContext) *LoginLogic {
	return &LoginLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *LoginLogic) Login(req *types.LoginReq) (resp *types.LoginResp, err error) {
	// 验证手机号格式
	if !regexp.MustCompile(`^1[3-9]\d{9}$`).MatchString(req.Phone) {
		return &types.LoginResp{
			Success: false,
		}, fmt.Errorf("手机号格式不正确")
	}

	// 验证验证码（审核专用账号只校验固定验证码，不回退到 Redis）
	if l.svcCtx.Config.Security.ReviewAccount.MatchesPhone(req.Phone) {
		if !l.svcCtx.Config.Security.ReviewAccount.MatchesCode(req.Phone, req.SmsCode) {
			return &types.LoginResp{
				Success: false,
			}, fmt.Errorf("验证码错误")
		}
	} else {
		valid, err := l.svcCtx.CodeManager.VerifyCode(l.ctx, req.Phone, req.SmsCode)
		if err != nil {
			return &types.LoginResp{
				Success: false,
			}, err
		}
		if !valid {
			return &types.LoginResp{
				Success: false,
			}, fmt.Errorf("验证码错误")
		}
	}

	// 查找用户
	user, err := l.svcCtx.UserModel.FindByPhone(req.Phone)
	if err != nil {
		l.Logger.Errorf("查找用户失败: %v", err)
		return &types.LoginResp{
			Success: false,
		}, fmt.Errorf("系统错误")
	}

	// 如果用户不存在，自动注册
	if user == nil {
		user = &model.User{
			Phone:           &req.Phone,
			Nickname:        randomDefaultNickname(),
			Status:          1,
			MemberExpiresAt: resolveWelcomeMemberExpiresAt(l.svcCtx),
		}
		if err := l.svcCtx.UserModel.Create(user); err != nil {
			l.Logger.Errorf("创建用户失败: %v", err)
			return &types.LoginResp{
				Success: false,
			}, fmt.Errorf("注册失败")
		}
	}
	if user.Status != 1 {
		return &types.LoginResp{Success: false}, fmt.Errorf("%s", loginUnavailableMessage)
	}
	if err := ensureUserRankingProfiles(l.svcCtx, user.Id); err != nil {
		l.Logger.Errorf("初始化用户段位失败: %v", err)
		return &types.LoginResp{Success: false}, fmt.Errorf("系统错误")
	}

	tokenPair, err := issueAuthTokenPair(user.Id, l.svcCtx)
	if err != nil {
		l.Logger.Errorf("生成登录令牌失败: %v", err)
		return &types.LoginResp{
			Success: false,
		}, fmt.Errorf("系统错误")
	}

	// 脱敏手机号
	maskedPhone := ""
	if user.Phone != nil {
		phone := *user.Phone
		if len(phone) == 11 {
			maskedPhone = phone[:3] + "****" + phone[7:]
		}
	}

	return &types.LoginResp{
		Success:      true,
		AccessToken:  tokenPair.AccessToken,
		RefreshToken: tokenPair.RefreshToken,
		ExpiresIn:    tokenPair.ExpiresIn,
		UserInfo: &types.UserInfo{
			Id:        user.Id,
			Phone:     maskedPhone,
			Nickname:  user.Nickname,
			Avatar:    user.Avatar,
			Status:    user.Status,
			CreatedAt: logicx.FormatInstant(user.CreatedAt),
		},
	}, nil
}
