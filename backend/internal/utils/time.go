package utils

import (
	"fmt"
	"strings"
	"time"
)

// FormatInstant 将时间统一序列化为 RFC3339 UTC 字符串（例如 2026-08-01T07:04:05Z）。
func FormatInstant(t time.Time) string {
	if t.IsZero() {
		return ""
	}
	return t.UTC().Format(time.RFC3339)
}

// FormatInstantPtr 将可空时间指针序列化为 RFC3339 UTC 字符串。
func FormatInstantPtr(t *time.Time) string {
	if t == nil {
		return ""
	}
	return FormatInstant(*t)
}

// NowInstant 返回当前服务端绝对时刻的 RFC3339 UTC 字符串。
func NowInstant() string {
	return FormatInstant(time.Now())
}

// ParseInstant 严格解析带时区偏移或 Z 的 RFC3339 字符串并统一归一化到 UTC。
func ParseInstant(raw string) (time.Time, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return time.Time{}, fmt.Errorf("empty instant")
	}
	if parsed, err := time.Parse(time.RFC3339, trimmed); err == nil {
		return parsed.UTC(), nil
	}
	if parsed, err := time.Parse(time.RFC3339Nano, trimmed); err == nil {
		return parsed.UTC(), nil
	}
	return time.Time{}, fmt.Errorf("invalid RFC3339 instant: %q", trimmed)
}
