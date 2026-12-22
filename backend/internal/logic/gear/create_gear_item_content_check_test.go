package gear

import (
	"context"
	"testing"

	logicx "chasing_points/internal/logic"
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

func TestCreateGearItemRejectsCustomNameBlockedByWechat(t *testing.T) {
	env := newGearEnv(t, "content_check")
	ctx, svcCtx, _ := env.request(1)
	svcCtx.WechatMiniClient = rejectingWechatClient{}

	resp, err := NewCreateGearItemLogic(ctx, svcCtx).CreateGearItem(&types.CreateGearItemReq{
		Category: "cue", BrandName: "自家小厂", ModelName: "违规名称", CueStyle: "pool", WechatLoginCode: "code",
	})
	if err != nil || resp.Success || resp.Message != logicx.ContentRejectedMessage {
		t.Fatalf("resp=%#v err=%v", resp, err)
	}
	if mine := env.mine(1); len(mine.Items) != 0 {
		t.Fatalf("blocked gear must not be saved: %#v", mine.Items)
	}
}
