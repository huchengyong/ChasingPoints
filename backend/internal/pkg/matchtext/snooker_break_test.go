package matchtext

import (
	"reflect"
	"testing"

	"chasing_points/internal/model"
	"chasing_points/internal/types"
)

func potForTest(t *testing.T, state model.SnookerRoundState, event model.SnookerEvent) model.SnookerRoundState {
	t.Helper()
	event.Version = model.SnookerEventVersion
	event.Kind = model.SnookerEventKindStroke
	event.Actor = state.Striker
	event.VisitNo = state.VisitNo
	event.Outcome = model.SnookerOutcomePot
	transition, err := model.ApplySnookerEvent(state, event)
	if err != nil {
		t.Fatal(err)
	}
	total := 0
	for _, ball := range SnookerBreakBalls(transition.State) {
		total += ball.Value * ball.Count
	}
	if total != transition.State.CurrentBreak {
		t.Fatalf("balls add up to %d, break is %d", total, transition.State.CurrentBreak)
	}
	return transition.State
}

func TestSnookerBreakBallsOfMaximumKeepClearanceSeparate(t *testing.T) {
	state, err := model.NewSnookerRoundStateV2(1, 1)
	if err != nil {
		t.Fatal(err)
	}
	for range 15 {
		state = potForTest(t, state, model.SnookerEvent{BallOnValue: 1, PottedReds: 1})
		state = potForTest(t, state, model.SnookerEvent{BallOnValue: 7, BallOnPotted: true})
	}
	if want := []types.SnookerBreakBall{{Value: 1, Count: 15}, {Value: 7, Count: 15}}; !reflect.DeepEqual(SnookerBreakBalls(state), want) {
		t.Fatalf("after 15 reds and blacks: %+v", SnookerBreakBalls(state))
	}
	for value := 2; value <= 6; value++ {
		state = potForTest(t, state, model.SnookerEvent{BallOnValue: value, BallOnPotted: true})
	}
	want := []types.SnookerBreakBall{
		{Value: 1, Count: 15}, {Value: 7, Count: 15},
		{Value: 2, Count: 1, Clearance: true}, {Value: 3, Count: 1, Clearance: true}, {Value: 4, Count: 1, Clearance: true},
		{Value: 5, Count: 1, Clearance: true}, {Value: 6, Count: 1, Clearance: true},
	}
	if got := SnookerBreakBalls(state); !reflect.DeepEqual(got, want) || state.CurrentBreak != 140 {
		t.Fatalf("during clearance: break=%d balls=%+v", state.CurrentBreak, got)
	}
}

func TestSnookerBreakBallsCountFreeBallByItsPointsAndResetOnMiss(t *testing.T) {
	state, _ := model.NewSnookerRoundStateV2(1, 1)
	state.FreeBallAvailable = true
	state = potForTest(t, state, model.SnookerEvent{BallOnValue: 1, FreeBallValue: 7, FreeBallPotted: true, PottedReds: 1})
	if got := SnookerBreakBalls(state); !reflect.DeepEqual(got, []types.SnookerBreakBall{{Value: 1, Count: 2}}) {
		t.Fatalf("free ball counts as the ball on: %+v", got)
	}
	transition, err := model.ApplySnookerEvent(state, model.SnookerEvent{
		Version: model.SnookerEventVersion, Kind: model.SnookerEventKindStroke, Actor: 1, VisitNo: state.VisitNo, Outcome: model.SnookerOutcomeNoScore,
	})
	if err != nil {
		t.Fatal(err)
	}
	if got := SnookerBreakBalls(transition.State); got != nil {
		t.Fatalf("a new visit starts empty: %+v", got)
	}
}
