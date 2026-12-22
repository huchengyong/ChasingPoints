package auth

import (
	"context"
	"testing"

	"chasing_points/internal/config"
	"chasing_points/internal/types"
)

func TestLoginWithMultipleReviewAccountsUsesPerAccountFixedCodeOnly(t *testing.T) {
	svcCtx, _ := newAuthRewardTestSvc(t)
	ctx := context.Background()
	phoneA, codeA := "13900001001", "654321"
	phoneB, codeB := "13900001002", "654322"
	svcCtx.Config.Security.ReviewAccount = config.ReviewAccountConfig{
		Enabled:  true,
		Accounts: phoneA + ":" + codeA + "," + phoneB + ":" + codeB,
	}

	// Wrong/Redis code and cross-account code must fail while enabled.
	if err := svcCtx.CodeManager.SaveCode(ctx, phoneA, "111111"); err != nil {
		t.Fatalf("save redis code: %v", err)
	}
	if _, err := NewLoginLogic(ctx, svcCtx).Login(&types.LoginReq{Phone: phoneA, SmsCode: "111111"}); err == nil {
		t.Fatal("expected Redis code to be ignored when review account is enabled")
	}
	if _, err := NewLoginLogic(ctx, svcCtx).Login(&types.LoginReq{Phone: phoneA, SmsCode: codeB}); err == nil {
		t.Fatal("expected cross-account fixed code to fail")
	}

	respA, err := NewLoginLogic(ctx, svcCtx).Login(&types.LoginReq{Phone: phoneA, SmsCode: codeA})
	if err != nil {
		t.Fatalf("review account A login error: %v", err)
	}
	respB, err := NewLoginLogic(ctx, svcCtx).Login(&types.LoginReq{Phone: phoneB, SmsCode: codeB})
	if err != nil {
		t.Fatalf("review account B login error: %v", err)
	}
	if !respA.Success || respA.AccessToken == "" || respA.UserInfo == nil {
		t.Fatalf("unexpected review login response A: %+v", respA)
	}
	if !respB.Success || respB.AccessToken == "" || respB.UserInfo == nil {
		t.Fatalf("unexpected review login response B: %+v", respB)
	}
	if respA.UserInfo.Id == respB.UserInfo.Id {
		t.Fatalf("expected two distinct review user IDs, both got %d", respA.UserInfo.Id)
	}

	// Disabling review accounts restores normal Redis SMS verification.
	svcCtx.Config.Security.ReviewAccount.Enabled = false
	if _, err := NewLoginLogic(ctx, svcCtx).Login(&types.LoginReq{Phone: phoneA, SmsCode: codeA}); err == nil {
		t.Fatal("expected fixed code to fail when review accounts are disabled")
	}
	respA, err = NewLoginLogic(ctx, svcCtx).Login(&types.LoginReq{Phone: phoneA, SmsCode: "111111"})
	if err != nil || !respA.Success {
		t.Fatalf("expected normal Redis code to work when disabled, resp=%+v err=%v", respA, err)
	}
}
