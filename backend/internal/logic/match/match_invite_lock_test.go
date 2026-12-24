package match

import (
	"encoding/json"
	"strings"
	"testing"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/pkg/matchinvite"
	"chasing_points/internal/pkg/ws"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	miniredis "github.com/alicebob/miniredis/v2"
	"github.com/redis/go-redis/v9"
)

type inviteStateEvent struct {
	UserId int64
	Type   string `json:"type"`
	Data   struct {
		InviteId         string `json:"invite_id"`
		State            string `json:"state"`
		ExpiresInSeconds int64  `json:"expires_in_seconds"`
	} `json:"data"`
}

func newInviteLockTestSvc(t *testing.T) (*svc.ServiceContext, *miniredis.Miniredis, *ws.Hub) {
	t.Helper()
	svcCtx := newStartMatchChallengeTestSvc(t)
	mr := miniredis.RunT(t)
	svcCtx.MatchInviteCodeStore = matchinvite.NewCodeStore(redis.NewClient(&redis.Options{Addr: mr.Addr()}))
	svcCtx.Config.AppEnv = "production"
	svcCtx.Config.Security.MatchInvite.SigningSecret = "invite-test-secret"
	svcCtx.Config.Security.MatchInvite.TTLSeconds = 300
	seedMatchLogicUser(t, svcCtx, 1001, "出示方")
	seedMatchLogicUser(t, svcCtx, 2002, "先扫的人")
	seedMatchLogicUser(t, svcCtx, 3003, "后扫的人")

	previousHub := ws.GlobalHub
	hub := ws.NewHub()
	ws.GlobalHub = hub
	t.Cleanup(func() { ws.GlobalHub = previousHub })
	return svcCtx, mr, hub
}

func nextInviteEvent(t *testing.T, hub *ws.Hub) *inviteStateEvent {
	t.Helper()
	select {
	case message := <-hub.SendUser:
		event := &inviteStateEvent{UserId: message.UserId}
		if err := json.Unmarshal(message.Message, event); err != nil {
			t.Fatal(err)
		}
		return event
	default:
		return nil
	}
}

func issueInviteForTest(t *testing.T, svcCtx *svc.ServiceContext, userID int64) (code string, qr *types.GetMatchQRCodeResp) {
	t.Helper()
	qr, err := NewGetMatchQRCodeLogic(matchLogicCtx(userID), svcCtx).GetMatchQRCode()
	if err != nil || !qr.Success || qr.InviteId == "" {
		t.Fatalf("issue invite: resp=%+v err=%v", qr, err)
	}
	return strings.TrimPrefix(qr.QrcodeData, matchInviteEntryLinkPrefix), qr
}

func resolveInviteForTest(t *testing.T, svcCtx *svc.ServiceContext, userID int64, code string) *types.MatchInviteResolveResp {
	t.Helper()
	resp, err := NewResolveMatchInviteLogic(matchLogicCtx(userID), svcCtx).ResolveMatchInvite(&types.MatchInviteResolveReq{InviteCode: code})
	if err != nil {
		t.Fatal(err)
	}
	return resp
}

func previewInviteForTest(t *testing.T, svcCtx *svc.ServiceContext, userID int64, token string) *types.MatchInvitePreviewResp {
	t.Helper()
	resp, err := NewPreviewMatchInviteLogic(matchLogicCtx(userID), svcCtx).PreviewMatchInvite(&types.MatchInvitePreviewReq{InviteToken: token})
	if err != nil {
		t.Fatal(err)
	}
	return resp
}

func startInviteForTest(t *testing.T, svcCtx *svc.ServiceContext, userID int64, token string) *types.StartMatchResp {
	t.Helper()
	resp, err := NewStartMatchLogic(startReputationCtx(userID), svcCtx).StartMatch(&types.StartMatchReq{
		GameType: 3, InviteToken: token, MatchMode: model.MatchModePractice, Visibility: model.MatchVisibilityPrivate,
	})
	if err != nil {
		t.Fatal(err)
	}
	return resp
}

func TestScannedInviteBlocksSecondScannerAndNotifiesInviter(t *testing.T) {
	svcCtx, mr, hub := newInviteLockTestSvc(t)
	code, qr := issueInviteForTest(t, svcCtx, 1001)

	if resp := resolveInviteForTest(t, svcCtx, 2002, code); !resp.Success {
		t.Fatalf("first scan: %+v", resp)
	}
	event := nextInviteEvent(t, hub)
	if event == nil || event.UserId != 1001 || event.Type != "match_invite_state" ||
		event.Data.InviteId != qr.InviteId || event.Data.State != "locked" || event.Data.ExpiresInSeconds != 60 {
		t.Fatalf("inviter must learn the code was scanned: %+v", event)
	}

	busy := resolveInviteForTest(t, svcCtx, 3003, code)
	if busy.Success || busy.InviteToken != "" || busy.BlockReason != logicx.MatchInviteBlockBusy || busy.Message != logicx.MatchInviteBusyMessage {
		t.Fatalf("second scanner must be refused without a token: %+v", busy)
	}
	// 拿到 token 的旧客户端同样不能绕过占用。
	if resp := previewInviteForTest(t, svcCtx, 3003, qr.InviteToken); resp.Success || resp.BlockReason != logicx.MatchInviteBlockBusy {
		t.Fatalf("token preview must respect the lock: %+v", resp)
	}
	if resp := startInviteForTest(t, svcCtx, 3003, qr.InviteToken); resp.Success || resp.Message != logicx.MatchInviteBusyMessage {
		t.Fatalf("start must respect the lock: %+v", resp)
	}
	if event := nextInviteEvent(t, hub); event != nil {
		t.Fatalf("refused scans must not notify the inviter: %+v", event)
	}

	mr.FastForward(45 * time.Second)
	if resp := previewInviteForTest(t, svcCtx, 2002, qr.InviteToken); !resp.Success {
		t.Fatalf("holder must be able to renew: %+v", resp)
	}
	mr.FastForward(45 * time.Second)
	if resp := resolveInviteForTest(t, svcCtx, 3003, code); resp.Success {
		t.Fatalf("renewed invite must stay locked: %+v", resp)
	}
}

func TestReleasedOrAbandonedInviteCanBeScannedAgain(t *testing.T) {
	svcCtx, mr, hub := newInviteLockTestSvc(t)
	code, qr := issueInviteForTest(t, svcCtx, 1001)
	resolveInviteForTest(t, svcCtx, 2002, code)
	nextInviteEvent(t, hub)

	release := func(userID int64) *types.CommonResp {
		resp, err := NewReleaseMatchInviteLogic(matchLogicCtx(userID), svcCtx).ReleaseMatchInvite(&types.MatchInviteReleaseReq{InviteToken: qr.InviteToken})
		if err != nil {
			t.Fatal(err)
		}
		return resp
	}
	release(3003)
	if event := nextInviteEvent(t, hub); event != nil {
		t.Fatalf("others must not release the lock: %+v", event)
	}
	if resp := release(2002); !resp.Success {
		t.Fatalf("holder release: %+v", resp)
	}
	if event := nextInviteEvent(t, hub); event == nil || event.UserId != 1001 || event.Data.State != "released" || event.Data.InviteId != qr.InviteId {
		t.Fatalf("inviter must learn the code was released: %+v", event)
	}
	if resp := resolveInviteForTest(t, svcCtx, 3003, code); !resp.Success {
		t.Fatalf("released code must be scannable: %+v", resp)
	}

	// 后扫的人离开但没有释放：到时自动解锁，原扫码者可以重新占用。
	mr.FastForward(matchinvite.LockTTL + time.Second)
	if resp := previewInviteForTest(t, svcCtx, 2002, qr.InviteToken); !resp.Success {
		t.Fatalf("abandoned lock must expire: %+v", resp)
	}
}

func TestInviterScanningOwnCodeDoesNotLockIt(t *testing.T) {
	svcCtx, _, hub := newInviteLockTestSvc(t)
	code, _ := issueInviteForTest(t, svcCtx, 1001)
	resolveInviteForTest(t, svcCtx, 1001, code)
	if event := nextInviteEvent(t, hub); event != nil {
		t.Fatalf("self scan must not lock: %+v", event)
	}
	if resp := resolveInviteForTest(t, svcCtx, 2002, code); !resp.Success {
		t.Fatalf("opponent must still be able to scan: %+v", resp)
	}
}

func TestInviteIsVoidAfterMatchStarts(t *testing.T) {
	svcCtx, _, _ := newInviteLockTestSvc(t)
	code, qr := issueInviteForTest(t, svcCtx, 1001)
	resolveInviteForTest(t, svcCtx, 2002, code)
	started := startInviteForTest(t, svcCtx, 2002, qr.InviteToken)
	if !started.Success || started.Action != startMatchActionCreated {
		t.Fatalf("holder must start: %+v", started)
	}

	if resp := resolveInviteForTest(t, svcCtx, 3003, code); resp.Success || resp.BlockReason != logicx.MatchInviteBlockExpired {
		t.Fatalf("used code must be expired for others: %+v", resp)
	}
	if resp := startInviteForTest(t, svcCtx, 2002, qr.InviteToken); !resp.Success || resp.MatchId != started.MatchId {
		t.Fatalf("retry must converge to the same match: %+v", resp)
	}

	// 对局很快结束后，同一张码也不能再开一场。
	if err := svcCtx.DB.Model(&model.Match{}).Where("id = ?", started.MatchId).Update("status", 2).Error; err != nil {
		t.Fatal(err)
	}
	if resp := startInviteForTest(t, svcCtx, 2002, qr.InviteToken); resp.Success || resp.Message != logicx.MatchInviteExpiredMessage {
		t.Fatalf("used code must not start another match: %+v", resp)
	}
}

func TestInviteFailsClosedWhenLockStoreIsDown(t *testing.T) {
	svcCtx, mr, _ := newInviteLockTestSvc(t)
	_, qr := issueInviteForTest(t, svcCtx, 1001)
	mr.Close()

	preview := previewInviteForTest(t, svcCtx, 2002, qr.InviteToken)
	if preview.Success || preview.BlockReason != "" {
		t.Fatalf("an outage must not look like a lost code: %+v", preview)
	}
	if resp := startInviteForTest(t, svcCtx, 2002, qr.InviteToken); resp.Success {
		t.Fatalf("start must not skip the lock: %+v", resp)
	}
}
