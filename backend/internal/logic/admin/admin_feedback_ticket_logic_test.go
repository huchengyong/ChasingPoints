package admin

import (
	"testing"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/testsupport"
	"chasing_points/internal/types"

	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func newAdminFeedbackTicketTestSvc(t *testing.T) *svc.ServiceContext {
	t.Helper()

	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite db: %v", err)
	}
	if err := testsupport.PrepareFeedbackSchema(db); err != nil {
		t.Fatalf("prepare feedback schema: %v", err)
	}
	if err := db.AutoMigrate(&model.Venue{}, &model.User{}); err != nil {
		t.Fatalf("prepare venue/user schema: %v", err)
	}

	return &svc.ServiceContext{
		DB:                  db,
		FeedbackTicketModel: model.NewFeedbackTicketModel(db),
		VenueModel:          model.NewVenueModel(db),
		UserModel:           model.NewUserModel(db),
	}
}

func seedAdminFeedbackTicket(t *testing.T, svcCtx *svc.ServiceContext, ticket *model.FeedbackTicket) {
	t.Helper()
	if err := svcCtx.FeedbackTicketModel.Create(ticket); err != nil {
		t.Fatalf("seed feedback ticket: %v", err)
	}
}

func TestAdminGetFeedbackTicketListFiltersPendingComplaints(t *testing.T) {
	svcCtx := newAdminFeedbackTicketTestSvc(t)
	seedAdminFeedbackTicket(t, svcCtx, &model.FeedbackTicket{
		Source:   model.FeedbackTicketSourceApp,
		Category: model.FeedbackTicketCategoryComplaint,
		Content:  "App 投诉",
		Status:   model.FeedbackTicketStatusPending,
	})
	seedAdminFeedbackTicket(t, svcCtx, &model.FeedbackTicket{
		Source:   model.FeedbackTicketSourceWebsite,
		Category: model.FeedbackTicketCategoryReport,
		Content:  "官网举报",
		Status:   model.FeedbackTicketStatusResolved,
	})

	logic := NewAdminGetFeedbackTicketListLogic(adminCtx(9101), svcCtx)
	resp, err := logic.AdminGetFeedbackTicketList(&types.AdminFeedbackTicketListReq{
		Page:     1,
		PageSize: 20,
		Status:   model.FeedbackTicketStatusPending,
		Category: model.FeedbackTicketCategoryComplaint,
	})
	if err != nil {
		t.Fatalf("admin get feedback ticket list: %v", err)
	}
	if !resp.Success || resp.Total != 1 || len(resp.List) != 1 {
		t.Fatalf("expected one pending complaint, got %#v", resp)
	}
	if resp.List[0].CategoryText != "投诉" || resp.List[0].StatusText != "待处理" {
		t.Fatalf("expected display labels, got %#v", resp.List[0])
	}
}

func TestAdminProcessFeedbackTicketStoresHandlerAndResult(t *testing.T) {
	svcCtx := newAdminFeedbackTicketTestSvc(t)
	ticket := &model.FeedbackTicket{
		Source:   model.FeedbackTicketSourceWebsite,
		Category: model.FeedbackTicketCategoryReport,
		Content:  "举报冒充官方账号",
		Status:   model.FeedbackTicketStatusPending,
	}
	seedAdminFeedbackTicket(t, svcCtx, ticket)

	logic := NewAdminProcessFeedbackTicketLogic(adminCtx(9102), svcCtx)
	resp, err := logic.AdminProcessFeedbackTicket(&types.AdminFeedbackTicketProcessReq{
		TicketId:      ticket.Id,
		Status:        model.FeedbackTicketStatusResolved,
		ProcessResult: "已封禁冒充账号",
	})
	if err != nil {
		t.Fatalf("admin process feedback ticket: %v", err)
	}
	if !resp.Success {
		t.Fatalf("expected process success, got %#v", resp)
	}

	stored, err := svcCtx.FeedbackTicketModel.FindById(ticket.Id)
	if err != nil {
		t.Fatalf("find processed feedback ticket: %v", err)
	}
	if stored == nil || stored.HandlerId == nil || *stored.HandlerId != 9102 {
		t.Fatalf("expected handler id 9102, got %#v", stored)
	}
	if stored.ProcessResult != "已封禁冒充账号" || stored.ProcessedAt == nil {
		t.Fatalf("expected process result and time, got %#v", stored)
	}
}

func TestAdminGetFeedbackTicketListResolvesTargetsAndFilters(t *testing.T) {
	svcCtx := newAdminFeedbackTicketTestSvc(t)
	if err := svcCtx.VenueModel.Create(&model.Venue{Id: 7, Name: "星轨台球", City: "深圳市", Address: "科苑路 8 号", Status: 1}); err != nil {
		t.Fatalf("seed venue: %v", err)
	}
	if err := svcCtx.UserModel.Create(&model.User{Id: 66, Nickname: "球友 D", Status: 1}); err != nil {
		t.Fatalf("seed user: %v", err)
	}

	seedAdminFeedbackTicket(t, svcCtx, &model.FeedbackTicket{
		Source:     model.FeedbackTicketSourceApp,
		Category:   model.FeedbackTicketCategoryFeedback,
		TargetType: model.FeedbackTicketTargetTypeVenue,
		TargetId:   7,
		Content:    "营业时间有误",
		Status:     model.FeedbackTicketStatusPending,
	})
	seedAdminFeedbackTicket(t, svcCtx, &model.FeedbackTicket{
		Source:     model.FeedbackTicketSourceApp,
		Category:   model.FeedbackTicketCategoryReport,
		TargetType: model.FeedbackTicketTargetTypeUser,
		TargetId:   66,
		Content:    "恶意骚扰",
		Status:     model.FeedbackTicketStatusPending,
	})
	seedAdminFeedbackTicket(t, svcCtx, &model.FeedbackTicket{
		Source:     model.FeedbackTicketSourceApp,
		Category:   model.FeedbackTicketCategoryReport,
		TargetType: model.FeedbackTicketTargetTypeVenue,
		TargetId:   999,
		Content:    "已删除球馆",
		Status:     model.FeedbackTicketStatusPending,
	})

	logic := NewAdminGetFeedbackTicketListLogic(adminCtx(9103), svcCtx)
	allResp, err := logic.AdminGetFeedbackTicketList(&types.AdminFeedbackTicketListReq{
		Page:     1,
		PageSize: 20,
		Status:   -1,
	})
	if err != nil {
		t.Fatalf("admin list all tickets: %v", err)
	}
	if !allResp.Success || allResp.Total != 3 || len(allResp.List) != 3 {
		t.Fatalf("expected 3 tickets, got %#v", allResp)
	}

	byContent := make(map[string]types.AdminFeedbackTicketInfo, len(allResp.List))
	for _, item := range allResp.List {
		byContent[item.Content] = item
	}
	if item := byContent["营业时间有误"]; item.TargetType != "venue" || item.TargetTypeText != "球馆" || item.TargetId != 7 || item.TargetName != "星轨台球" {
		t.Fatalf("unexpected venue ticket info: %#v", item)
	}
	if item := byContent["恶意骚扰"]; item.TargetType != "user" || item.TargetTypeText != "用户" || item.TargetId != 66 || item.TargetName != "球友 D" {
		t.Fatalf("unexpected user ticket info: %#v", item)
	}
	if item := byContent["已删除球馆"]; item.TargetType != "venue" || item.TargetTypeText != "球馆" || item.TargetId != 999 || item.TargetName != "" {
		t.Fatalf("expected missing target to keep id with empty name, got %#v", item)
	}

	filteredResp, err := logic.AdminGetFeedbackTicketList(&types.AdminFeedbackTicketListReq{
		Page:       1,
		PageSize:   20,
		Status:     -1,
		TargetType: model.FeedbackTicketTargetTypeVenue,
		TargetId:   7,
	})
	if err != nil {
		t.Fatalf("admin filter venue 7 tickets: %v", err)
	}
	if filteredResp.Total != 1 || len(filteredResp.List) != 1 || filteredResp.List[0].TargetName != "星轨台球" {
		t.Fatalf("expected only venue 7 ticket, got %#v", filteredResp)
	}
}
