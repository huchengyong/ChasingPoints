package ws

import (
	"testing"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"

	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

// 认输后自动开始的一局还没有记录时，WS 同步快照与 HTTP 快照一样允许结束整场，且不提供普通撤销。
func TestSnookerAutoFrameSyncCapabilities(t *testing.T) {
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := db.AutoMigrate(&model.MatchAction{}); err != nil {
		t.Fatalf("prepare schema: %v", err)
	}
	svcCtx := &svc.ServiceContext{DB: db, MatchModel: model.NewMatchModel(db)}
	opponentID := int64(202)
	match := &model.Match{
		Id: 1, UserId: 101, OpponentId: &opponentID, GameType: 1, SnookerRulesVersion: model.SnookerRulesVersionWPBSA,
		SnookerFormat: model.SnookerFormatFree, MatchMode: model.MatchModePractice, Status: 1, OpponentScore: 1, CurrentFrameStarted: true,
	}
	sync := func() MatchSyncData {
		data := buildMatchSyncDataForViewer(match, 101, 1, model.SnookerRoundState{}, nil)
		applySnookerAutoFrameCapabilities(svcCtx, match, 101, &data)
		return data
	}

	manualID, autoID := "manual", model.SnookerAutoFrameActionID("concede")
	if err := db.Create(&model.MatchAction{MatchId: 1, RoundNo: 2, ActionType: "round_start", ClientActionId: &manualID}).Error; err != nil {
		t.Fatalf("seed manual start: %v", err)
	}
	if data := sync(); !data.CanUndo || data.CanFinish {
		t.Fatalf("手动开局保持原有权限: %+v", data)
	}
	if err := db.Model(&model.MatchAction{}).Where("client_action_id = ?", manualID).Update("client_action_id", autoID).Error; err != nil {
		t.Fatalf("seed auto start: %v", err)
	}
	if data := sync(); data.CanUndo || !data.CanFinish {
		t.Fatalf("自动开局还没有记录时权限不正确: %+v", data)
	}
}
