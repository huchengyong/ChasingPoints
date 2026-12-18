package logic

import (
	"time"

	"chasing_points/internal/utils"
)

const (
	UTC8Layout        = "2006-01-02 15:04:05"
	UTC8RFC3339Layout = "2006-01-02T15:04:05+08:00"
)

var UTC8Location = time.FixedZone("UTC+8", 8*60*60)

// FormatInstant 将时间统一序列化为 RFC3339 UTC 字符串（例如 2026-08-01T07:04:05Z）。
func FormatInstant(t time.Time) string {
	return utils.FormatInstant(t)
}

// FormatInstantPtr 将可空时间指针序列化为 RFC3339 UTC 字符串。
func FormatInstantPtr(t *time.Time) string {
	return utils.FormatInstantPtr(t)
}

// NowInstant 返回当前服务端绝对时刻的 RFC3339 UTC 字符串。
func NowInstant() string {
	return utils.NowInstant()
}

// ParseInstant 严格解析带时区偏移或 Z 的 RFC3339 字符串并统一归一化到 UTC。
func ParseInstant(raw string) (time.Time, error) {
	return utils.ParseInstant(raw)
}

func NowUTC8() time.Time {
	return time.Now().In(UTC8Location)
}

func InUTC8(t time.Time) time.Time {
	if t.IsZero() {
		return t
	}
	return t.In(UTC8Location)
}

func FormatUTC8Time(t time.Time) string {
	if t.IsZero() {
		return ""
	}
	return InUTC8(t).Format(UTC8Layout)
}

func FormatUTC8TimePtr(t *time.Time) string {
	if t == nil {
		return ""
	}
	return FormatUTC8Time(*t)
}

func FormatUTC8RFC3339(t time.Time) string {
	if t.IsZero() {
		return ""
	}
	return InUTC8(t).Format(UTC8RFC3339Layout)
}

func FormatUTC8RFC3339Ptr(t *time.Time) string {
	if t == nil {
		return ""
	}
	return FormatUTC8RFC3339(*t)
}
