package challenge

import (
	"fmt"
	"time"

	logicx "chasing_points/internal/logic"
)

const (
	// challengeMaxAdvance 最多提前 72 小时预约。
	challengeMaxAdvance = 72 * time.Hour
	// challengeMinDuration / challengeMaxDuration 预约时长范围 [1h, 24h]。
	challengeMinDuration = time.Hour
	challengeMaxDuration = 24 * time.Hour
	// challengeExpireAfterEnd 未开局约球在预约结束时刻后 12 小时自动失效。
	challengeExpireAfterEnd = 12 * time.Hour
)

// ChallengeScheduleInput 客户端提交的预约绝对起止时刻（RFC3339）。
type ChallengeScheduleInput struct {
	ScheduledStartAt string
	ScheduledEndAt   string
}

// ValidateChallengeSchedule 校验基于服务端绝对时刻的约球起止时间并计算失效时刻。
// 校验规则：
//  1. 必须为合法 RFC3339；
//  2. 秒与纳秒必须为 0，且分钟为 15 分钟整数倍（兼容全球 :00/:30/:45 时区的本地整点）；
//  3. 结束晚于开始，时长 1h~24h；
//  4. 结束时刻必须晚于当前时刻（未完全过去），开始时刻不得早于当前时刻 24h 前，且不晚于未来 72h；
//  5. 失效时刻固定为预约结束时刻 + 12 小时。
func ValidateChallengeSchedule(input ChallengeScheduleInput, now time.Time) (time.Time, time.Time, time.Time, error) {
	if input.ScheduledStartAt == "" || input.ScheduledEndAt == "" {
		return time.Time{}, time.Time{}, time.Time{}, fmt.Errorf("请选择预约时间")
	}
	startAt, err := logicx.ParseInstant(input.ScheduledStartAt)
	if err != nil {
		return time.Time{}, time.Time{}, time.Time{}, fmt.Errorf("预约开始时间无效")
	}
	endAt, err := logicx.ParseInstant(input.ScheduledEndAt)
	if err != nil {
		return time.Time{}, time.Time{}, time.Time{}, fmt.Errorf("预约结束时间无效")
	}
	if !isQuarterHourBoundary(startAt) || !isQuarterHourBoundary(endAt) {
		return time.Time{}, time.Time{}, time.Time{}, fmt.Errorf("请选择有效的整点区间")
	}
	duration := endAt.Sub(startAt)
	if duration < challengeMinDuration || duration > challengeMaxDuration {
		return time.Time{}, time.Time{}, time.Time{}, fmt.Errorf("请选择有效的整点区间")
	}
	nowUTC := now.UTC()
	if !endAt.After(nowUTC) {
		return time.Time{}, time.Time{}, time.Time{}, fmt.Errorf("所选时段已过去，请重新选择")
	}
	if startAt.Before(nowUTC.Add(-challengeMaxDuration)) || startAt.After(nowUTC.Add(challengeMaxAdvance)) {
		return time.Time{}, time.Time{}, time.Time{}, fmt.Errorf("仅支持未来 72 小时内的预约，请重新选择")
	}
	expiresAt := endAt.Add(challengeExpireAfterEnd)
	loc := now.Location()
	return startAt.In(loc), endAt.In(loc), expiresAt.In(loc), nil
}

func isQuarterHourBoundary(t time.Time) bool {
	return t.Second() == 0 && t.Nanosecond() == 0 && t.Minute()%15 == 0
}

// ResolveChallengeStartAt 解析约球开始绝对时刻，兼容未回填的旧字段。
func ResolveChallengeStartAt(scheduledStartAt, legacyDate *time.Time, legacyStartHour *int) *time.Time {
	if scheduledStartAt != nil && !scheduledStartAt.IsZero() {
		utc := scheduledStartAt.UTC()
		return &utc
	}
	if legacyDate != nil && legacyStartHour != nil {
		date := logicx.InUTC8(*legacyDate)
		t := time.Date(date.Year(), date.Month(), date.Day(), *legacyStartHour, 0, 0, 0, logicx.UTC8Location).UTC()
		return &t
	}
	return nil
}

// ResolveChallengeEndAt 解析约球结束绝对时刻，兼容未回填的旧字段。
func ResolveChallengeEndAt(scheduledEndAt, legacyDate *time.Time, legacyEndHour *int) *time.Time {
	if scheduledEndAt != nil && !scheduledEndAt.IsZero() {
		utc := scheduledEndAt.UTC()
		return &utc
	}
	if legacyDate != nil && legacyEndHour != nil {
		date := logicx.InUTC8(*legacyDate)
		t := time.Date(date.Year(), date.Month(), date.Day(), 0, 0, 0, 0, logicx.UTC8Location).
			Add(time.Duration(*legacyEndHour) * time.Hour).UTC()
		return &t
	}
	return nil
}

// ChallengeScheduleExpired 未开局约球在失效时刻后不可再接受/进入；不依赖 worker。
func ChallengeScheduleExpired(expiresAt time.Time, now time.Time) bool {
	return !now.Before(expiresAt)
}
