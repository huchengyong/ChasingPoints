package user

import (
	"context"
	"errors"
	"testing"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/pkg/wechatmini"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	miniredis "github.com/alicebob/miniredis/v2"
	"github.com/redis/go-redis/v9"
	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

type contentCheckClient struct {
	wechatmini.Client
	passed    bool
	err       error
	codeCalls int
	texts     []string
	images    []string
}

func (c *contentCheckClient) ExchangeLoginCode(context.Context, string) (*wechatmini.Identity, error) {
	c.codeCalls++
	return &wechatmini.Identity{OpenID: "openid-7"}, nil
}

func (c *contentCheckClient) CheckText(_ context.Context, _, content string, _ wechatmini.ContentScene) (bool, error) {
	c.texts = append(c.texts, content)
	return c.passed, c.err
}

func (c *contentCheckClient) SubmitImageCheck(_ context.Context, _, imageURL string, _ wechatmini.ContentScene) (string, error) {
	c.images = append(c.images, imageURL)
	return "trace-1", c.err
}

func newContentCheckTestSvc(t *testing.T, client *contentCheckClient) (context.Context, *svc.ServiceContext) {
	t.Helper()
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := db.AutoMigrate(&model.User{}); err != nil {
		t.Fatalf("prepare user schema: %v", err)
	}
	if err := db.Create(&model.User{Id: 7, Nickname: "旧昵称", Avatar: "old.png"}).Error; err != nil {
		t.Fatalf("seed user: %v", err)
	}
	redisClient := redis.NewClient(&redis.Options{Addr: miniredis.RunT(t).Addr()})
	t.Cleanup(func() { _ = redisClient.Close() })
	return context.WithValue(context.Background(), "user_id", int64(7)),
		&svc.ServiceContext{Redis: redisClient, UserModel: model.NewUserModel(db), WechatMiniClient: client}
}

func assertStoredProfile(t *testing.T, svcCtx *svc.ServiceContext, nickname, avatar string) {
	t.Helper()
	user, err := svcCtx.UserModel.FindById(7)
	if err != nil || user.Nickname != nickname || user.Avatar != avatar {
		t.Fatalf("stored profile = %#v err=%v, want %s / %s", user, err, nickname, avatar)
	}
}

func TestProfileUpdateBlocksContentThatDoesNotPass(t *testing.T) {
	for _, tc := range []struct {
		name    string
		client  *contentCheckClient
		message string
	}{
		{name: "rejected", client: &contentCheckClient{}, message: logicx.ContentRejectedMessage},
		{name: "service failure", client: &contentCheckClient{err: errors.New("timeout")}, message: logicx.ContentCheckFailedMessage},
	} {
		t.Run(tc.name, func(t *testing.T) {
			ctx, svcCtx := newContentCheckTestSvc(t, tc.client)

			profile, err := NewUpdateUserProfileLogic(ctx, svcCtx).UpdateUserProfile(&types.UpdateUserProfileReq{
				Nickname: "违规昵称", Avatar: "new.png", WechatLoginCode: "code",
			})
			if err != nil || profile.Success || profile.Message != tc.message {
				t.Fatalf("profile resp=%#v err=%v", profile, err)
			}
			nickname, err := NewUpdateNicknameLogic(ctx, svcCtx).UpdateNickname(&types.UpdateNicknameReq{Nickname: "违规昵称", WechatLoginCode: "code"})
			if err != nil || nickname.Success || nickname.Message != tc.message {
				t.Fatalf("nickname resp=%#v err=%v", nickname, err)
			}
			assertStoredProfile(t, svcCtx, "旧昵称", "old.png")
		})
	}
}

func TestProfileUpdateChecksOnlyChangedMiniProgramContent(t *testing.T) {
	client := &contentCheckClient{passed: true}
	ctx, svcCtx := newContentCheckTestSvc(t, client)
	update := func(req types.UpdateUserProfileReq) {
		t.Helper()
		resp, err := NewUpdateUserProfileLogic(ctx, svcCtx).UpdateUserProfile(&req)
		if err != nil || !resp.Success {
			t.Fatalf("update profile: resp=%#v err=%v", resp, err)
		}
	}

	update(types.UpdateUserProfileReq{Nickname: "旧昵称", Avatar: "old.png", WechatLoginCode: "code"})
	if client.codeCalls != 0 {
		t.Fatal("unchanged profile must not consume the login code")
	}
	update(types.UpdateUserProfileReq{Nickname: "旧昵称", Avatar: "new.png", WechatLoginCode: "code"})
	if len(client.texts) != 0 || len(client.images) != 1 || client.images[0] != "new.png" {
		t.Fatalf("unexpected checks: texts=%v images=%v", client.texts, client.images)
	}
	// 原生 App 没有小程序登录凭证，保存行为保持不变。
	update(types.UpdateUserProfileReq{Nickname: "原生昵称"})
	if len(client.texts) != 0 {
		t.Fatalf("native update must not be checked: %v", client.texts)
	}
	assertStoredProfile(t, svcCtx, "原生昵称", "new.png")
}

func TestMediaCheckResultClearsOnlyTheRejectedAvatar(t *testing.T) {
	event := func(suggest string, errCode int) *wechatmini.MediaCheckEvent {
		return &wechatmini.MediaCheckEvent{
			Event: wechatmini.EventMediaCheck, TraceID: "trace-1", ErrCode: errCode,
			Result: wechatmini.ContentCheckResult{Suggest: suggest},
		}
	}
	for _, tc := range []struct {
		name          string
		event         *wechatmini.MediaCheckEvent
		replaceAvatar bool
		want          string
	}{
		{name: "risky", event: event("risky", 0), want: ""},
		{name: "review", event: event("review", 0), want: ""},
		{name: "pass", event: event("pass", 0), want: "new.png"},
		{name: "download failed", event: event("", -1008), want: "new.png"},
		{name: "already replaced", event: event("risky", 0), replaceAvatar: true, want: "newer.png"},
	} {
		t.Run(tc.name, func(t *testing.T) {
			ctx, svcCtx := newContentCheckTestSvc(t, &contentCheckClient{passed: true})
			resp, err := NewUpdateUserProfileLogic(ctx, svcCtx).UpdateUserProfile(&types.UpdateUserProfileReq{Avatar: "new.png", WechatLoginCode: "code"})
			if err != nil || !resp.Success {
				t.Fatalf("update avatar: resp=%#v err=%v", resp, err)
			}
			if tc.replaceAvatar {
				if resp, err := NewUpdateUserProfileLogic(ctx, svcCtx).UpdateUserProfile(&types.UpdateUserProfileReq{Avatar: "newer.png"}); err != nil || !resp.Success {
					t.Fatalf("replace avatar: resp=%#v err=%v", resp, err)
				}
			}

			// 微信可能重复推送，第二次处理必须无副作用。
			for i := 0; i < 2; i++ {
				if err := HandleWechatMediaCheck(context.Background(), svcCtx, tc.event); err != nil {
					t.Fatalf("handle event: %v", err)
				}
			}
			assertStoredProfile(t, svcCtx, "旧昵称", tc.want)
		})
	}
}

func TestMediaCheckIgnoresUnknownEvents(t *testing.T) {
	_, svcCtx := newContentCheckTestSvc(t, &contentCheckClient{})
	for _, event := range []*wechatmini.MediaCheckEvent{
		{Event: "debug_demo"},
		{Event: wechatmini.EventMediaCheck, TraceID: "unknown", Result: wechatmini.ContentCheckResult{Suggest: "risky"}},
	} {
		if err := HandleWechatMediaCheck(context.Background(), svcCtx, event); err != nil {
			t.Fatalf("event %#v: %v", event, err)
		}
	}
	assertStoredProfile(t, svcCtx, "旧昵称", "old.png")
}
