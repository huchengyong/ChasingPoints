package migrations

import (
	"os"
	"strings"
	"testing"
)

func TestChallengeAbsoluteScheduleMigration(t *testing.T) {
	content, err := os.ReadFile("20261214140000_challenge_absolute_schedule.sql")
	if err != nil {
		t.Fatalf("read challenge absolute schedule migration: %v", err)
	}
	text := string(content)
	for _, want := range []string{
		"-- +goose Up",
		"-- +goose Down",
		"information_schema.COLUMNS",
		"scheduled_start_at",
		"scheduled_end_at",
		"DATE_ADD(TIMESTAMP(`scheduled_date`, '00:00:00'), INTERVAL `end_hour` HOUR)",
		"TIMESTAMPDIFF(MINUTE, UTC_TIMESTAMP(), NOW()) - 480",
	} {
		if !strings.Contains(text, want) {
			t.Fatalf("migration missing %q", want)
		}
	}
	if strings.Contains(text, "DROP COLUMN `scheduled_date`") {
		t.Fatal("migration must keep legacy columns for safe rollback")
	}
}
