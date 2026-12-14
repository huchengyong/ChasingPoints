package tournament

import (
	"testing"
	"time"
)

func TestParseTournamentTimeStrictlyRequiresRFC3339Offsets(t *testing.T) {
	want := time.Date(2026, 12, 14, 12, 30, 0, 0, time.UTC)

	for _, raw := range []string{
		"2026-12-14T12:30:00Z",
		"2026-12-14T12:30:00.000Z",
		"2026-12-14T20:30:00+08:00",
		"2026-12-14T04:30:00-08:00",
	} {
		got, err := parseTournamentTime(raw)
		if err != nil {
			t.Fatalf("parseTournamentTime(%q) error = %v", raw, err)
		}
		if got == nil || !got.Equal(want) {
			t.Fatalf("parseTournamentTime(%q) = %v, want instant %v", raw, got, want)
		}
	}

	empty, err := parseTournamentTime("   ")
	if err != nil || empty != nil {
		t.Fatalf("blank input must return (nil, nil), got (%v, %v)", empty, err)
	}

	for _, invalid := range []string{
		"2026-12-14 20:30:00",
		"2026-12-14 20:30",
		"not-a-timestamp",
	} {
		if _, err := parseTournamentTime(invalid); err == nil {
			t.Fatalf("expected error for non-RFC3339 tournament timestamp %q", invalid)
		}
	}
}
