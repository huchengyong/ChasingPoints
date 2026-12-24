package matchinvite

import (
	"context"
	"errors"
	"strconv"
	"time"

	"github.com/redis/go-redis/v9"
)

const (
	// LockTTL 是扫码者占用匹配码的时长；确认页打开期间由客户端续期，离开后最多这么久自动释放。
	LockTTL = 60 * time.Second

	lockKeyPrefix   = "match_invite_lock:"
	lockHoldPrefix  = "hold:"
	lockStartPrefix = "used:"
)

// ErrInvalidLock 表示占用参数不完整。
var ErrInvalidLock = errors.New("invalid match invite lock")

// LockState 是一次占用请求的结果。
type LockState int

const (
	// LockBusy 匹配码正被其他用户占用。
	LockBusy LockState = iota
	// LockHeld 当前用户已占用（首次占用或续期）。
	LockHeld
	// LockUsed 匹配码已被其他用户用于开局。
	LockUsed
	// LockUsedBySelf 匹配码已被当前用户用于开局，只能回到那场对局。
	LockUsedBySelf
)

// 读取与写入必须在同一步完成，否则两台设备同时扫码会都以为自己占用成功。
var (
	claimLockScript = redis.NewScript(`
local current = redis.call('GET', KEYS[1])
if current == false or current == ARGV[1] then
  redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[3])
  return 1
end
if current == ARGV[2] then
  return 3
end
if string.sub(current, 1, 5) == 'used:' then
  return 2
end
return 0
`)
	releaseLockScript = redis.NewScript(`
if redis.call('GET', KEYS[1]) == ARGV[1] then
  return redis.call('DEL', KEYS[1])
end
return 0
`)
)

// Claim 让用户独占匹配码；同一用户重复调用视为续期。占用时长不超过 token 剩余有效期。
func (s *CodeStore) Claim(ctx context.Context, claims *Claims, userID int64) (LockState, time.Duration, error) {
	if s == nil || s.client == nil {
		return LockBusy, 0, ErrCodeStoreMissing
	}
	if claims == nil || claims.Nonce == "" || userID <= 0 {
		return LockBusy, 0, ErrInvalidLock
	}
	ttl := time.Until(time.Unix(claims.ExpiresAt, 0))
	if ttl <= 0 {
		return LockBusy, 0, ErrExpiredToken
	}
	if ttl > LockTTL {
		ttl = LockTTL
	}
	owner := strconv.FormatInt(userID, 10)
	state, err := claimLockScript.Run(ctx, s.client, []string{lockKeyPrefix + claims.Nonce},
		lockHoldPrefix+owner, lockStartPrefix+owner, max(ttl.Milliseconds(), 1)).Int()
	if err != nil {
		return LockBusy, 0, err
	}
	return LockState(state), ttl, nil
}

// Release 只释放本人的占用；已开局或已被他人占用时不做任何事。
func (s *CodeStore) Release(ctx context.Context, claims *Claims, userID int64) (bool, error) {
	if s == nil || s.client == nil {
		return false, ErrCodeStoreMissing
	}
	if claims == nil || claims.Nonce == "" || userID <= 0 {
		return false, ErrInvalidLock
	}
	deleted, err := releaseLockScript.Run(ctx, s.client, []string{lockKeyPrefix + claims.Nonce},
		lockHoldPrefix+strconv.FormatInt(userID, 10)).Int()
	return deleted == 1, err
}

// MarkUsed 在开局成功后让匹配码作废，直到 token 自身过期。
func (s *CodeStore) MarkUsed(ctx context.Context, claims *Claims, userID int64) error {
	if s == nil || s.client == nil {
		return ErrCodeStoreMissing
	}
	if claims == nil || claims.Nonce == "" || userID <= 0 {
		return ErrInvalidLock
	}
	ttl := time.Until(time.Unix(claims.ExpiresAt, 0))
	if ttl <= 0 {
		return nil
	}
	return s.client.Set(ctx, lockKeyPrefix+claims.Nonce,
		lockStartPrefix+strconv.FormatInt(userID, 10), ttl).Err()
}

// Used 只读判断匹配码是否已用于开局，供匿名预览使用，不会占用匹配码。
func (s *CodeStore) Used(ctx context.Context, claims *Claims) (bool, error) {
	if s == nil || s.client == nil {
		return false, ErrCodeStoreMissing
	}
	if claims == nil || claims.Nonce == "" {
		return false, ErrInvalidLock
	}
	value, err := s.client.Get(ctx, lockKeyPrefix+claims.Nonce).Result()
	if errors.Is(err, redis.Nil) {
		return false, nil
	}
	if err != nil {
		return false, err
	}
	return len(value) > len(lockStartPrefix) && value[:len(lockStartPrefix)] == lockStartPrefix, nil
}
