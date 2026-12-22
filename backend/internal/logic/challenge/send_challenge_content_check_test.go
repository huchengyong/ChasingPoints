package challenge

import (
	"context"
	"testing"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/pkg/wechatmini"
	"chasing_points/internal/types"
)

type rejectingWechatClient struct{ wechatmini.Client }

func (rejectingWechatClient) ExchangeLoginCode(context.Context, string) (*wechatmini.Identity, error) {
	return &wechatmini.Identity{OpenID: "openid"}, nil
}

func (rejectingWechatClient) CheckText(context.Context, string, string, wechatmini.ContentScene) (bool, error) {
	return false, nil
}

func TestSendChallengeRejectsMessageBlockedByWechat(t *testing.T) {
	svcCtx := newChallengeLogicTestSvc(t)
	svcCtx.WechatMiniClient = rejectingWechatClient{}
	seedChallengeUsers(t, svcCtx, model.User{Id: 1001, Nickname: "小李"}, model.User{Id: 2002, Nickname: "小王"})
	for _, friend := range []model.Friend{{UserId: 1001, FriendId: 2002, Status: 1}, {UserId: 2002, FriendId: 1001, Status: 1}} {
		if err := svcCtx.DB.Create(&friend).Error; err != nil {
			t.Fatalf("seed friendship: %v", err)
		}
	}
	startAt, endAt := seedSendSchedule(t)
	send := func(message string) *types.SendChallengeResp {
		resp, err := NewSendChallengeLogic(challengeSendCtx(1001), svcCtx).SendChallenge(&types.SendChallengeReq{
			ToUserId: 2002, GameType: 3, MatchMode: model.MatchModePractice, Message: message,
			ScheduledStartAt: startAt, ScheduledEndAt: endAt, WechatLoginCode: "code",
		})
		if err != nil {
			t.Fatalf("send challenge: %v", err)
		}
		return resp
	}

	if resp := send("违规附言"); resp.Success || resp.Message != logicx.ContentRejectedMessage {
		t.Fatalf("blocked message resp = %#v", resp)
	}
	var count int64
	if err := svcCtx.DB.Model(&model.Challenge{}).Count(&count).Error; err != nil || count != 0 {
		t.Fatalf("blocked message must not create a challenge: count=%d err=%v", count, err)
	}
	if resp := send("  "); !resp.Success {
		t.Fatalf("empty message needs no check: %#v", resp)
	}
}
