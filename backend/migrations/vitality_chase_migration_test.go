package migrations

import (
	"os"
	"strings"
	"testing"
)

func TestVitalityAndChasePointsMigrationFollowsDDLGuidelines(t *testing.T) {
	content, err := os.ReadFile("20261209100000_add_vitality_and_chase_points_tables.sql")
	if err != nil {
		t.Fatalf("read migration file: %v", err)
	}
	text := string(content)
	upper := strings.ToUpper(text)

	if !strings.Contains(text, "-- +goose Up") || !strings.Contains(text, "-- +goose Down") {
		t.Fatal("migration must include goose Up and Down markers")
	}
	for _, forbidden := range []string{"CHARSET", "CHARACTER SET", "COLLATE"} {
		if strings.Contains(upper, forbidden) {
			t.Fatalf("migration must not explicitly declare %s", forbidden)
		}
	}

	requiredTables := []string{
		"vitality_chase_configs",
		"user_vitality_profiles",
		"user_vitality_logs",
		"user_revive_cards",
		"user_daily_checkins",
		"user_chase_point_accounts",
		"user_chase_watermarks",
		"chase_point_match_grants",
		"chase_point_vouchers",
		"user_chase_point_logs",
		"chase_point_redemptions",
	}
	for _, table := range requiredTables {
		if !strings.Contains(text, "CREATE TABLE IF NOT EXISTS `"+table+"`") {
			t.Fatalf("missing CREATE TABLE IF NOT EXISTS for %s", table)
		}
		if !strings.Contains(text, "DROP TABLE IF EXISTS `"+table+"`") {
			t.Fatalf("missing DROP TABLE IF EXISTS for %s", table)
		}
	}
	if !strings.Contains(text, "chase_points_completed_at") {
		t.Fatal("missing chase_points_completed_at column on season_settlements")
	}
}
