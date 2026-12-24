package matchinvite

import (
	"context"
	"errors"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

func testClaims(ttl time.Duration) *Claims {
	return &Claims{InviterUserID: 1, ExpiresAt: time.Now().Add(ttl).Unix(), Nonce: "nonce"}
}

func claimState(t *testing.T, store *CodeStore, claims *Claims, userID int64) LockState {
	t.Helper()
	state, _, err := store.Claim(context.Background(), claims, userID)
	if err != nil {
		t.Fatalf("claim by %d: %v", userID, err)
	}
	return state
}

func TestLockAllowsOnlyOneOfManyConcurrentScanners(t *testing.T) {
	store, _ := newTestCodeStore(t)
	claims := testClaims(5 * time.Minute)
	var held atomic.Int32
	var wg sync.WaitGroup
	for userID := int64(10); userID < 30; userID++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			if state, _, err := store.Claim(context.Background(), claims, userID); err == nil && state == LockHeld {
				held.Add(1)
			}
		}()
	}
	wg.Wait()
	if held.Load() != 1 {
		t.Fatalf("exactly one scanner may hold the code, got %d", held.Load())
	}
}

func TestLockRenewsForOwnerAndExpiresWhenAbandoned(t *testing.T) {
	store, mr := newTestCodeStore(t)
	claims := testClaims(5 * time.Minute)

	if state := claimState(t, store, claims, 2); state != LockHeld {
		t.Fatalf("first scan must hold: %v", state)
	}
	mr.FastForward(40 * time.Second)
	if state := claimState(t, store, claims, 2); state != LockHeld {
		t.Fatalf("owner must be able to renew: %v", state)
	}
	mr.FastForward(40 * time.Second)
	if state := claimState(t, store, claims, 3); state != LockBusy {
		t.Fatalf("renewed lock must still block others: %v", state)
	}
	mr.FastForward(LockTTL)
	if state := claimState(t, store, claims, 3); state != LockHeld {
		t.Fatalf("abandoned lock must expire: %v", state)
	}
}

func TestLockNeverOutlivesToken(t *testing.T) {
	store, _ := newTestCodeStore(t)
	_, ttl, err := store.Claim(context.Background(), testClaims(10*time.Second), 2)
	if err != nil || ttl > 10*time.Second {
		t.Fatalf("lock ttl must be capped by token: ttl=%s err=%v", ttl, err)
	}
	if _, _, err := store.Claim(context.Background(), testClaims(-time.Second), 2); !errors.Is(err, ErrExpiredToken) {
		t.Fatalf("expired token cannot be claimed: %v", err)
	}
}

func TestLockReleaseOnlyAffectsOwnerAndKeepsUsedCodeVoid(t *testing.T) {
	store, mr := newTestCodeStore(t)
	ctx := context.Background()
	claims := testClaims(5 * time.Minute)
	claimState(t, store, claims, 2)

	if released, err := store.Release(ctx, claims, 3); err != nil || released {
		t.Fatalf("others must not release: %v %v", released, err)
	}
	if released, err := store.Release(ctx, claims, 2); err != nil || !released {
		t.Fatalf("owner must release: %v %v", released, err)
	}
	if state := claimState(t, store, claims, 3); state != LockHeld {
		t.Fatalf("released code must be scannable: %v", state)
	}

	if err := store.MarkUsed(ctx, claims, 3); err != nil {
		t.Fatal(err)
	}
	if released, err := store.Release(ctx, claims, 3); err != nil || released {
		t.Fatalf("used code must stay void: %v %v", released, err)
	}
	mr.FastForward(2 * LockTTL)
	if state := claimState(t, store, claims, 2); state != LockUsed {
		t.Fatalf("used code must reject others: %v", state)
	}
	if state := claimState(t, store, claims, 3); state != LockUsedBySelf {
		t.Fatalf("used code must recognise its scanner: %v", state)
	}
	if used, err := store.Used(ctx, claims); err != nil || !used {
		t.Fatalf("used state must be readable: %v %v", used, err)
	}
}
