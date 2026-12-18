package tournament

import (
	"fmt"
	"strings"
	"time"

	logicx "chasing_points/internal/logic"
)

func parseTournamentTime(value string) (*time.Time, error) {
	trimmed := strings.TrimSpace(value)
	if trimmed == "" {
		return nil, nil
	}

	parsed, err := logicx.ParseInstant(trimmed)
	if err != nil {
		return nil, fmt.Errorf("invalid time format: %w", err)
	}
	return &parsed, nil
}
