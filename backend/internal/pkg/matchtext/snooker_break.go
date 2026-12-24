package matchtext

import (
	"chasing_points/internal/model"
	"chasing_points/internal/types"
)

// SnookerBreakBalls 把本杆的入袋数按分值列出，红球阶段在前、清彩在后，没有入袋的球不列。
func SnookerBreakBalls(state model.SnookerRoundState) []types.SnookerBreakBall {
	var balls []types.SnookerBreakBall
	for index, count := range state.BreakBalls {
		if count > 0 {
			balls = append(balls, types.SnookerBreakBall{Value: index + 1, Count: count})
		}
	}
	for index, count := range state.BreakClearance {
		if count > 0 {
			balls = append(balls, types.SnookerBreakBall{Value: index + 1, Count: count, Clearance: true})
		}
	}
	return balls
}
