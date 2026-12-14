package model

import (
	"testing"
	"time"

	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func TestCountCreatedBetweenUsesHalfOpenWindow(t *testing.T) {
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite db: %v", err)
	}
	if err := db.AutoMigrate(&User{}); err != nil {
		t.Fatalf("prepare user schema: %v", err)
	}

	loc := time.Local
	start := time.Date(2026, 12, 14, 0, 0, 0, 0, loc)
	end := start.AddDate(0, 0, 1)

	fixtures := []User{
		{Id: 1, Nickname: "边界前", CreatedAt: start.Add(-time.Second)},
		{Id: 2, Nickname: "起点整", CreatedAt: start},
		{Id: 3, Nickname: "窗口内", CreatedAt: start.Add(12 * time.Hour)},
		{Id: 4, Nickname: "终点整", CreatedAt: end},
	}
	if err := db.Create(&fixtures).Error; err != nil {
		t.Fatalf("seed users: %v", err)
	}

	got, err := NewUserModel(db).CountCreatedBetween(start, end)
	if err != nil {
		t.Fatalf("CountCreatedBetween error: %v", err)
	}
	if got != 2 {
		t.Fatalf("CountCreatedBetween = %d, want 2 (only start inclusive, end exclusive)", got)
	}
}
