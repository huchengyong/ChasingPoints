package public

import (
	"context"
	"reflect"
	"testing"
	"time"

	"chasing_points/internal/config"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/testsupport"

	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func openWstPlayerAvatarTestDB(t *testing.T) *gorm.DB {
	t.Helper()
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := testsupport.PrepareEventNewsSchema(db); err != nil {
		t.Fatalf("prepare schema: %v", err)
	}
	return db
}

func TestGetWstPlayerAvatarsFiltersDeduplicatesAndExcludesDeleted(t *testing.T) {
	db := openWstPlayerAvatarTestDB(t)

	const (
		cdnDomain = "https://cdn.example.com"
		avatarA   = "https://cdn.example.com/wst/players/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.png"
		avatarB   = "https://cdn.example.com/wst/players/bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb.jpg"
		deleted   = "https://cdn.example.com/wst/players/cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc.png"
		otherPath = "https://cdn.example.com/wst/tournaments/dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd.png"
		wstRaw    = "https://images.gc.wstservices.co.uk/fit-in/400x600/raw.png"
	)

	players := []model.Player{
		{Id: 1, SourceType: "official", SourcePlayerId: "p1", DisplayName: "P1", Avatar: avatarB},
		{Id: 2, SourceType: "official", SourcePlayerId: "p2", DisplayName: "P2", Avatar: avatarA},
		{Id: 3, SourceType: "official", SourcePlayerId: "p3", DisplayName: "P3", Avatar: avatarA},
		{Id: 4, SourceType: "official", SourcePlayerId: "p4", DisplayName: "P4", Avatar: deleted, DeletedAt: gorm.DeletedAt{Time: time.Now(), Valid: true}},
		{Id: 5, SourceType: "official", SourcePlayerId: "p5", DisplayName: "P5", Avatar: wstRaw},
		{Id: 6, SourceType: "official", SourcePlayerId: "p6", DisplayName: "P6", Avatar: otherPath},
		{Id: 7, SourceType: "official", SourcePlayerId: "p7", DisplayName: "P7", Avatar: ""},
	}
	if err := db.Create(&players).Error; err != nil {
		t.Fatalf("seed players: %v", err)
	}

	var cfg config.Config
	cfg.Qiniu.PublicDomain = cdnDomain + "/"
	cfg.WSTSync.MediaAuthorized = true
	svcCtx := &svc.ServiceContext{
		Config:      cfg,
		PlayerModel: model.NewPlayerModel(db),
	}

	resp, err := NewGetWstPlayerAvatarsLogic(context.Background(), svcCtx).GetWstPlayerAvatars()
	if err != nil {
		t.Fatalf("GetWstPlayerAvatars: %v", err)
	}
	want := []string{avatarA, avatarB}
	if !resp.Success || !reflect.DeepEqual(resp.Urls, want) {
		t.Fatalf("unexpected resp: got=%#v want urls=%#v", resp, want)
	}
}

func TestGetWstPlayerAvatarsReturnsEmptyWhenPublicDomainMissing(t *testing.T) {
	db := openWstPlayerAvatarTestDB(t)
	if err := db.Create(&model.Player{
		Id:             1,
		SourceType:     "official",
		SourcePlayerId: "p1",
		DisplayName:    "P1",
		Avatar:         "https://cdn.example.com/wst/players/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.png",
	}).Error; err != nil {
		t.Fatalf("seed player: %v", err)
	}

	var cfg config.Config
	cfg.WSTSync.MediaAuthorized = true
	svcCtx := &svc.ServiceContext{
		Config:      cfg,
		PlayerModel: model.NewPlayerModel(db),
	}

	resp, err := NewGetWstPlayerAvatarsLogic(context.Background(), svcCtx).GetWstPlayerAvatars()
	if err != nil {
		t.Fatalf("GetWstPlayerAvatars: %v", err)
	}
	if !resp.Success || resp.Urls == nil || len(resp.Urls) != 0 {
		t.Fatalf("expected empty non-nil urls, got=%#v", resp)
	}
}

func TestGetWstPlayerAvatarsReturnsFallbackWhenUnauthorized(t *testing.T) {
	db := openWstPlayerAvatarTestDB(t)
	if err := db.Create(&model.Player{
		Id:             1,
		SourceType:     "official",
		SourcePlayerId: "p1",
		DisplayName:    "P1",
		Avatar:         "https://cdn.example.com/wst/players/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.png",
	}).Error; err != nil {
		t.Fatalf("seed player: %v", err)
	}

	var cfg config.Config
	cfg.Qiniu.PublicDomain = "https://cdn.example.com"
	svcCtx := &svc.ServiceContext{
		Config:      cfg,
		PlayerModel: model.NewPlayerModel(db),
	}

	resp, err := NewGetWstPlayerAvatarsLogic(context.Background(), svcCtx).GetWstPlayerAvatars()
	if err != nil {
		t.Fatalf("GetWstPlayerAvatars: %v", err)
	}
	want := []string{"https://cdn.example.com/static/images/wst-fallback/wst-player-placeholder.png"}
	if !resp.Success || !reflect.DeepEqual(resp.Urls, want) {
		t.Fatalf("unexpected resp: got=%#v want=%#v", resp, want)
	}
}

func TestGetWstPlayerAvatarsReturnsDefaultDomainFallbackWhenUnauthorizedAndDomainEmpty(t *testing.T) {
	svcCtx := &svc.ServiceContext{}
	resp, err := NewGetWstPlayerAvatarsLogic(context.Background(), svcCtx).GetWstPlayerAvatars()
	if err != nil {
		t.Fatalf("GetWstPlayerAvatars: %v", err)
	}
	want := []string{"https://cdn.zhuifen.cn/static/images/wst-fallback/wst-player-placeholder.png"}
	if !resp.Success || !reflect.DeepEqual(resp.Urls, want) {
		t.Fatalf("unexpected resp: got=%#v want=%#v", resp, want)
	}
}
