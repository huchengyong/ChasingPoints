package model

import (
	"math"
	"testing"
)

func TestNearbyBoundsContainsRadiusCandidateAndExcludesDistantLatitude(t *testing.T) {
	minLatitude, maxLatitude, minLongitude, maxLongitude := nearbyBounds(31.2304, 121.4737, 5000)
	if !(minLatitude < 31.2304 && maxLatitude > 31.2304 && minLongitude < 121.4737 && maxLongitude > 121.4737) {
		t.Fatalf("nearby bounds must contain the query point: lat=[%f,%f] lng=[%f,%f]", minLatitude, maxLatitude, minLongitude, maxLongitude)
	}
	if maxLatitude-minLatitude >= 1 || math.Abs(maxLongitude-minLongitude) >= 1 {
		t.Fatalf("5km candidate prefilter is unexpectedly broad: lat=[%f,%f] lng=[%f,%f]", minLatitude, maxLatitude, minLongitude, maxLongitude)
	}
	if minLatitude <= 30.5 || maxLatitude >= 31.9 {
		t.Fatalf("far latitude must be excluded by the bounding box: lat=[%f,%f]", minLatitude, maxLatitude)
	}
}

func TestNearbyBoundsSupportsAntiMeridianWrap(t *testing.T) {
	_, _, minLongitude, maxLongitude := nearbyBounds(0, 179.99, 5000)
	if minLongitude >= 180 || maxLongitude <= 180 {
		t.Fatalf("expected antimeridian wrapping bounds, got [%f,%f]", minLongitude, maxLongitude)
	}
}

func TestNormalizeNearbyVenueParamsCapsRadiusAndLimit(t *testing.T) {
	cases := []struct {
		radius, limit         int
		wantRadius, wantLimit int
	}{
		{0, 0, DefaultNearbyVenueRadiusMeters, DefaultNearbyVenueLimit},
		{-100, -5, DefaultNearbyVenueRadiusMeters, DefaultNearbyVenueLimit},
		{10000, 30, 10000, 30},
		{999999, 500, MaxNearbyVenueRadiusMeters, MaxNearbyVenueLimit},
	}
	for _, tc := range cases {
		gotRadius, gotLimit := NormalizeNearbyVenueParams(tc.radius, tc.limit)
		if gotRadius != tc.wantRadius || gotLimit != tc.wantLimit {
			t.Fatalf("NormalizeNearbyVenueParams(%d, %d) = (%d, %d), want (%d, %d)",
				tc.radius, tc.limit, gotRadius, gotLimit, tc.wantRadius, tc.wantLimit)
		}
	}
}

func TestIsValidVenueCoordinateRejectsOutOfRangeOrNonFinite(t *testing.T) {
	if !IsValidVenueCoordinate(31.2304, 121.4737) || !IsValidVenueCoordinate(0, 0) {
		t.Fatal("valid coordinates must be accepted")
	}
	for _, coord := range [][2]float64{
		{91, 121}, {-91, 121}, {31, 181}, {31, -181},
		{math.NaN(), 121}, {31, math.Inf(1)}, {math.Inf(-1), 121},
	} {
		if IsValidVenueCoordinate(coord[0], coord[1]) {
			t.Fatalf("invalid coordinate (%v, %v) must be rejected", coord[0], coord[1])
		}
	}
}
