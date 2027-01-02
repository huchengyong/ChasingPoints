package user

import (
	"context"
	"testing"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/testsupport"
	"chasing_points/internal/types"

	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func newUserFeedbackLogicTestSvc(t *testing.T) *svc.ServiceContext {
	t.Helper()

	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite db: %v", err)
	}
	if err := testsupport.PrepareFeedbackSchema(db); err != nil {
		t.Fatalf("prepare feedback schema: %v", err)
	}

	return &svc.ServiceContext{
		DB:                  db,
		FeedbackTicketModel: model.NewFeedbackTicketModel(db),
	}
}

func TestCreateUserFeedbackTicketStoresCurrentUser(t *testing.T) {
	svcCtx := newUserFeedbackLogicTestSvc(t)
	ctx := context.WithValue(context.Background(), "user_id", int64(12345))
	logic := NewCreateUserFeedbackTicketLogic(ctx, svcCtx)

	resp, err := logic.CreateUserFeedbackTicket(&types.CreateFeedbackTicketReq{
		Source:   model.FeedbackTicketSourceApp,
		Category: model.FeedbackTicketCategoryReport,
		Content:  "App 内举报一条违规动态",
		Contact:  "13800000000",
	})
	if err != nil {
		t.Fatalf("create user feedback ticket: %v", err)
	}
	if !resp.Success || resp.TicketId == 0 {
		t.Fatalf("expected user feedback success, got %#v", resp)
	}

	stored, err := svcCtx.FeedbackTicketModel.FindById(resp.TicketId)
	if err != nil {
		t.Fatalf("find user feedback ticket: %v", err)
	}
	if stored == nil || stored.UserId == nil || *stored.UserId != 12345 {
		t.Fatalf("expected ticket user id 12345, got %#v", stored)
	}
}

func TestCreateUserFeedbackTicketStoresAndValidatesTarget(t *testing.T) {
	svcCtx := newUserFeedbackLogicTestSvc(t)
	ctx := context.WithValue(context.Background(), "user_id", int64(12345))
	logic := NewCreateUserFeedbackTicketLogic(ctx, svcCtx)

	resp, err := logic.CreateUserFeedbackTicket(&types.CreateFeedbackTicketReq{
		Category:   model.FeedbackTicketCategoryFeedback,
		TargetType: model.FeedbackTicketTargetTypeVenue,
		TargetId:   7,
		Content:    "营业时间改为 10:00-02:00",
	})
	if err != nil || !resp.Success {
		t.Fatalf("expected venue target ticket success, resp=%#v err=%v", resp, err)
	}
	stored, err := svcCtx.FeedbackTicketModel.FindById(resp.TicketId)
	if err != nil {
		t.Fatalf("find stored target ticket: %v", err)
	}
	if stored == nil || stored.TargetType != model.FeedbackTicketTargetTypeVenue || stored.TargetId != 7 {
		t.Fatalf("expected venue target 7, got %#v", stored)
	}

	userResp, err := logic.CreateUserFeedbackTicket(&types.CreateFeedbackTicketReq{
		Category:   model.FeedbackTicketCategoryReport,
		TargetType: model.FeedbackTicketTargetTypeUser,
		TargetId:   66,
		Content:    "恶意刷屏",
	})
	if err != nil || !userResp.Success {
		t.Fatalf("expected user target ticket success, resp=%#v err=%v", userResp, err)
	}

	for _, tc := range []struct {
		name       string
		targetType string
		targetId   int64
	}{
		{name: "invalid target type", targetType: "match", targetId: 7},
		{name: "missing target id", targetType: "venue", targetId: 0},
		{name: "missing target type", targetType: "", targetId: 7},
	} {
		t.Run(tc.name, func(t *testing.T) {
			invalidResp, err := logic.CreateUserFeedbackTicket(&types.CreateFeedbackTicketReq{
				Category:   model.FeedbackTicketCategoryFeedback,
				TargetType: tc.targetType,
				TargetId:   tc.targetId,
				Content:    "测试参数校验",
			})
			if err != nil {
				t.Fatalf("unexpected error: %v", err)
			}
			if invalidResp.Success {
				t.Fatalf("expected invalid target rejection, got %#v", invalidResp)
			}
		})
	}
}
