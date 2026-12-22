package migrations

import (
	"context"
	"database/sql"
	"fmt"
	"net/url"
	"os"
	"os/exec"
	"strings"
	"testing"
	"time"

	"chasing_points/internal/config"
	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	seasonx "chasing_points/internal/season"
	"chasing_points/internal/svc"

	"gorm.io/driver/mysql"
	"gorm.io/gorm"
)

// TestMySQLSeasonLifecycleAcrossConnectionTimezones 复现线上 seasons 只有已结算 S1、S2 的状态，
// 验证赛季日期的读写不随 MySQL 连接时区（DSN loc）偏移：SQLite 用例没有驱动层时区换算，覆盖不到。
func TestMySQLSeasonLifecycleAcrossConnectionTimezones(t *testing.T) {
	if os.Getenv("RUN_MYSQL_SEASON_TESTS") != "1" {
		t.Skip("set RUN_MYSQL_SEASON_TESTS=1 to run MySQL season lifecycle acceptance")
	}
	for _, zone := range []string{"Asia/Shanghai", "UTC", "America/Los_Angeles"} {
		t.Run(zone, func(t *testing.T) { runMySQLSeasonLifecycle(t, zone) })
	}
}

func runMySQLSeasonLifecycle(t *testing.T, zone string) {
	admin, err := sql.Open("mysql", mysqlTestDSN(t, ""))
	if err != nil {
		t.Fatalf("open MySQL admin connection: %v", err)
	}
	defer admin.Close()
	databaseName := fmt.Sprintf("chasing_points_season_%d", time.Now().UnixNano())
	if _, err := admin.Exec("CREATE DATABASE `" + databaseName + "`"); err != nil {
		t.Fatalf("create season database: %v", err)
	}
	defer func() { _, _ = admin.Exec("DROP DATABASE IF EXISTS `" + databaseName + "`") }()
	dsn := mysqlTestDSN(t, databaseName)
	if output, err := exec.Command("goose", "-dir", ".", "mysql", dsn, "up").CombinedOutput(); err != nil {
		t.Fatalf("apply migrations: %v: %s", err, output)
	}
	db, err := gorm.Open(mysql.Open(withDSNLocation(dsn, zone)), &gorm.Config{})
	if err != nil {
		t.Fatalf("open Gorm database: %v", err)
	}
	for _, statement := range []string{
		"DELETE FROM seasons",
		"INSERT INTO seasons (id, name, start_date, end_date, status) VALUES (1,'S1','2026-08-01','2026-08-31',2),(2,'S2','2026-09-01','2026-09-30',2)",
		"INSERT INTO season_settlements (season_id, next_season_id, status, attempts, completed_at) VALUES (1,2,'completed',1,NOW()),(2,NULL,'completed',1,NOW())",
	} {
		if err := db.Exec(statement).Error; err != nil {
			t.Fatalf("seed production-like seasons: %v", err)
		}
	}
	svcCtx := &svc.ServiceContext{
		DB: db, UserModel: model.NewUserModel(db), MatchModel: model.NewMatchModel(db), RankingModel: model.NewRankingModel(db),
		CompetitiveReadModel: model.NewCompetitiveReadModel(db), SeasonModel: model.NewSeasonModel(db), SeasonRecordModel: model.NewSeasonRecordModel(db),
		SeasonSettlementModel: model.NewSeasonSettlementModel(db), SeasonChallengeSnapshotModel: model.NewSeasonChallengeSnapshotModel(db),
		UserTitleModel: model.NewUserTitleModel(db), AchievementProgressEventModel: model.NewAchievementProgressEventModel(db),
		NotificationModel: model.NewNotificationModel(db),
		Config: config.Config{SeasonLifecycle: config.SeasonLifecycleConfig{
			Enabled: true, AnchorDate: "2026-08-01", InitialNumber: 1, CycleMonths: 1, Timezone: "Asia/Shanghai",
		}},
	}
	shanghai, err := time.LoadLocation("Asia/Shanghai")
	if err != nil {
		t.Fatalf("load business timezone: %v", err)
	}
	now := time.Date(2026, 12, 22, 21, 30, 0, 0, shanghai)
	repair := logicx.NewSeasonLifecycleRepairService(svcCtx)

	preview, err := repair.DryRunAt(context.Background(), now)
	if err != nil {
		t.Fatalf("dry run: %v", err)
	}
	for index, window := range preview.Windows {
		if want := index < 2; window.Exists != want {
			t.Fatalf("dry run window %s exists = %v, want %v", window.Name, window.Exists, want)
		}
	}

	if _, err := repair.RepairAt(context.Background(), now); err != nil {
		t.Fatalf("repair: %v", err)
	}
	const wantSchedule = "1 S1 2026-08-01 2026-08-31 2|2 S2 2026-09-01 2026-09-30 2|S3 2026-10-01 2026-10-31 2|S4 2026-11-01 2026-11-30 2|S5 2026-12-01 2026-12-31 1|S6 2027-01-01 2027-01-31 0"
	assertSchedule := func(stage string) {
		t.Helper()
		var rows []string
		if err := db.Raw("SELECT CONCAT(IF(id<=2, CONCAT(id,' '), ''), name, ' ', start_date, ' ', end_date, ' ', status) FROM seasons ORDER BY start_date").Scan(&rows).Error; err != nil {
			t.Fatalf("read schedule: %v", err)
		}
		if got := strings.Join(rows, "|"); got != wantSchedule {
			t.Fatalf("%s schedule =\n%s\nwant\n%s", stage, got, wantSchedule)
		}
	}
	assertSchedule("repaired")

	result, err := logicx.NewSeasonLifecycleService(svcCtx).EnsureAt(context.Background(), now)
	if err != nil {
		t.Fatalf("ensure: %v", err)
	}
	if result.State != seasonx.StateActive || result.Created != 0 || result.Season == nil || result.Season.Name != "S5" {
		t.Fatalf("ensure result = %+v", result)
	}
	assertSchedule("ensured")

	for _, tt := range []struct {
		at   time.Time
		want string
	}{
		{time.Date(2026, 11, 30, 23, 59, 59, 0, shanghai), "S4"},
		{time.Date(2026, 12, 1, 0, 0, 0, 0, shanghai), "S5"},
		{time.Date(2026, 12, 31, 12, 0, 0, 0, shanghai), "S5"},
		{time.Date(2027, 1, 1, 0, 0, 0, 0, shanghai), "S6"},
	} {
		season, err := svcCtx.SeasonModel.FindByEffectiveTimeInLocationWithTx(nil, tt.at, shanghai)
		if err != nil || season == nil || season.Name != tt.want {
			t.Fatalf("season at %s = %+v err=%v, want %s", tt.at, season, err, tt.want)
		}
	}
}

func withDSNLocation(dsn, zone string) string {
	base, query, _ := strings.Cut(dsn, "?")
	values, _ := url.ParseQuery(query)
	values.Set("parseTime", "true")
	values.Set("loc", zone)
	return base + "?" + values.Encode()
}
