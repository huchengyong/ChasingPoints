package challenge

import (
	"testing"
	"time"
)

func mustParseTestInstant(t *testing.T, value string) time.Time {
	t.Helper()
	parsed, err := time.Parse(time.RFC3339, value)
	if err != nil {
		t.Fatalf("parse RFC3339 %q: %v", value, err)
	}
	return parsed
}

func TestValidateChallengeScheduleAcceptsCrossTimezoneSlots(t *testing.T) {
	now := mustParseTestInstant(t, "2026-08-25T15:20:00+08:00")

	// 北京 16:00-17:00 (+08:00) == UTC 08:00-09:00，失效时刻为 +12h 即次日 04:00+08:00
	startAt, endAt, expiresAt, err := ValidateChallengeSchedule(ChallengeScheduleInput{
		ScheduledStartAt: "2026-08-25T16:00:00+08:00",
		ScheduledEndAt:   "2026-08-25T17:00:00+08:00",
	}, now)
	if err != nil {
		t.Fatalf("valid +08:00 slot rejected: %v", err)
	}
	if want := mustParseTestInstant(t, "2026-08-25T08:00:00Z"); !startAt.Equal(want) {
		t.Fatalf("unexpected startAt: %v want %v", startAt, want)
	}
	if want := mustParseTestInstant(t, "2026-08-25T09:00:00Z"); !endAt.Equal(want) {
		t.Fatalf("unexpected endAt: %v want %v", endAt, want)
	}
	if want := mustParseTestInstant(t, "2026-08-25T21:00:00Z"); !expiresAt.Equal(want) {
		t.Fatalf("unexpected expiresAt (+12h): %v want %v", expiresAt, want)
	}

	// 美西提交等价绝对时刻（-07:00），与北京对应同一服务端瞬时
	laStart, laEnd, laExp, err := ValidateChallengeSchedule(ChallengeScheduleInput{
		ScheduledStartAt: "2026-08-25T01:00:00-07:00",
		ScheduledEndAt:   "2026-08-25T02:00:00-07:00",
	}, now)
	if err != nil || !laStart.Equal(startAt) || !laEnd.Equal(endAt) || !laExp.Equal(expiresAt) {
		t.Fatalf("cross-timezone equivalent slot mismatch: err=%v start=%v end=%v exp=%v", err, laStart, laEnd, laExp)
	}

	// 印度半小时时区 (+05:30) 整点合法
	if _, _, _, err := ValidateChallengeSchedule(ChallengeScheduleInput{
		ScheduledStartAt: "2026-08-25T16:00:00+05:30",
		ScheduledEndAt:   "2026-08-25T17:00:00+05:30",
	}, now); err != nil {
		t.Fatalf("+05:30 half-hour offset slot must be accepted: %v", err)
	}
}

func TestValidateChallengeScheduleAllows72HourWindowAnd24HourMaxSpan(t *testing.T) {
	now := mustParseTestInstant(t, "2026-08-25T15:00:00Z")

	// 恰好 72 小时后的开始时刻应放行
	if _, _, expiresAt, err := ValidateChallengeSchedule(ChallengeScheduleInput{
		ScheduledStartAt: "2026-08-28T15:00:00Z",
		ScheduledEndAt:   "2026-08-28T16:00:00Z",
	}, now); err != nil {
		t.Fatalf("72h boundary must be accepted: %v", err)
	} else if want := mustParseTestInstant(t, "2026-08-29T04:00:00Z"); !expiresAt.Equal(want) {
		t.Fatalf("unexpected expiresAt: %v", expiresAt)
	}

	// 24 小时跨度应放行
	if _, _, _, err := ValidateChallengeSchedule(ChallengeScheduleInput{
		ScheduledStartAt: "2026-08-26T00:00:00Z",
		ScheduledEndAt:   "2026-08-27T00:00:00Z",
	}, now); err != nil {
		t.Fatalf("24h span must be accepted: %v", err)
	}
}

func TestValidateChallengeScheduleRejectsInvalidInputs(t *testing.T) {
	now := mustParseTestInstant(t, "2026-08-25T07:20:00Z")
	cases := []ChallengeScheduleInput{
		{ScheduledStartAt: "", ScheduledEndAt: "2026-08-25T09:00:00Z"},
		{ScheduledStartAt: "2026-08-25 16:00:00", ScheduledEndAt: "2026-08-25 17:00:00"}, // 无偏移
		{ScheduledStartAt: "2026-08-25T08:05:00Z", ScheduledEndAt: "2026-08-25T09:05:00Z"}, // 非整点/15分粒度
		{ScheduledStartAt: "2026-08-25T09:00:00Z", ScheduledEndAt: "2026-08-25T09:00:00Z"}, // 相等
		{ScheduledStartAt: "2026-08-25T10:00:00Z", ScheduledEndAt: "2026-08-25T09:00:00Z"}, // 倒挂
		{ScheduledStartAt: "2026-08-25T08:00:00Z", ScheduledEndAt: "2026-08-26T09:00:00Z"}, // 超 24h
		{ScheduledStartAt: "2026-08-28T08:00:00Z", ScheduledEndAt: "2026-08-28T09:00:00Z"}, // 超 72h
		{ScheduledStartAt: "2026-08-25T06:00:00Z", ScheduledEndAt: "2026-08-25T07:00:00Z"}, // 已完全过去
	}
	for index, input := range cases {
		if _, _, _, err := ValidateChallengeSchedule(input, now); err == nil {
			t.Fatalf("case %d must be rejected: %+v", index, input)
		}
	}
}

func TestValidateChallengeScheduleAllowsOngoingSlot(t *testing.T) {
	now := mustParseTestInstant(t, "2026-08-25T09:30:00Z")
	if _, _, _, err := ValidateChallengeSchedule(ChallengeScheduleInput{
		ScheduledStartAt: "2026-08-25T09:00:00Z",
		ScheduledEndAt:   "2026-08-25T10:00:00Z",
	}, now); err != nil {
		t.Fatalf("ongoing interval must be allowed: %v", err)
	}
}

func TestChallengeScheduleExpiredBoundary(t *testing.T) {
	expires := mustParseTestInstant(t, "2026-08-26T04:00:00Z")
	if ChallengeScheduleExpired(expires, mustParseTestInstant(t, "2026-08-26T03:59:59Z")) {
		t.Fatal("1s before expiry must not be expired")
	}
	if !ChallengeScheduleExpired(expires, mustParseTestInstant(t, "2026-08-26T04:00:00Z")) {
		t.Fatal("at expiry must be expired")
	}
}
