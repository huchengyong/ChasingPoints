package auth

import (
	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/types"
)

const loginUnavailableMessage = "登录失败，请稍后重试"

func buildAuthUserInfo(user *model.User) *types.UserInfo {
	if user == nil {
		return nil
	}

	maskedPhone := ""
	if user.Phone != nil && len(*user.Phone) == 11 {
		maskedPhone = (*user.Phone)[:3] + "****" + (*user.Phone)[7:]
	}

	return &types.UserInfo{
		Id:        user.Id,
		Phone:     maskedPhone,
		Nickname:  user.Nickname,
		Avatar:    user.Avatar,
		Status:    user.Status,
		CreatedAt: logicx.FormatInstant(user.CreatedAt),
	}
}
