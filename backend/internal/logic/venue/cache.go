package venue

import (
	"context"
	"crypto/sha1"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"math"
	"strconv"
	"time"

	"chasing_points/internal/observability"
	"chasing_points/internal/readcache"
	"chasing_points/internal/svc"

	"github.com/redis/go-redis/v9"
	"github.com/zeromicro/go-zero/core/logx"
	"golang.org/x/sync/singleflight"
)

const (
	venueListCacheTTL    = 5 * time.Minute
	venueDetailCacheTTL  = 5 * time.Minute
	venueNearbyCacheTTL  = 3 * time.Minute
	venueCheckinCountTTL = 10 * time.Minute
)

var (
	venueCacheMetrics observability.CacheMetrics
	venueCacheGroup   singleflight.Group
)

func venueCacheKey(scope string, version int64, params interface{}) string {
	return fmt.Sprintf("venue:%s:v%d:%s", scope, version, venueCacheHash(params))
}

func venueCheckinCountCacheKey(venueID int64) string {
	return fmt.Sprintf("venue:checkin_count:%d", venueID)
}

func loadVenueCache[T any](ctx context.Context, svcCtx *svc.ServiceContext, scope string, params interface{}, ttl time.Duration, load func() (T, error)) (T, error) {
	version := venueCacheVersion(ctx, svcCtx)
	key := venueCacheKey(scope, version, params)
	var client *redis.Client
	if svcCtx != nil {
		client = svcCtx.Redis
	}
	return readcache.LoadJSON(ctx, client, key, ttl, &venueCacheMetrics, &venueCacheGroup, load)
}

func BumpVenueCacheVersion(ctx context.Context, svcCtx *svc.ServiceContext) error {
	if svcCtx == nil || svcCtx.Redis == nil {
		return nil
	}
	if err := svcCtx.Redis.Incr(ctx, "venue:version").Err(); err != nil {
		venueCacheMetrics.WriteError(ctx)
		return err
	}
	return nil
}

// InvalidateVenueCheckinCache 仅失效单个球馆的详情缓存与签到计数缓存，避免任意一次签到打穿全站列表与附近球馆缓存。
func InvalidateVenueCheckinCache(ctx context.Context, svcCtx *svc.ServiceContext, venueID int64) error {
	if svcCtx == nil || svcCtx.Redis == nil || venueID <= 0 {
		return nil
	}
	version := venueCacheVersion(ctx, svcCtx)
	keys := []string{
		venueCacheKey("detail", version, venueID),
		venueCheckinCountCacheKey(venueID),
	}
	if err := svcCtx.Redis.Del(ctx, keys...).Err(); err != nil {
		venueCacheMetrics.WriteError(ctx)
		return err
	}
	return nil
}

// loadVenueCheckinCounts 批量读取球馆签到数缓存，未命中部分一次回源并写回 Redis（含 0 值防穿透）；Redis 异常时降级直查数据库。
func loadVenueCheckinCounts(ctx context.Context, svcCtx *svc.ServiceContext, venueIDs []int64) (map[int64]int64, error) {
	uniqueIDs := dedupePositiveVenueIDs(venueIDs)
	counts := make(map[int64]int64, len(uniqueIDs))
	if len(uniqueIDs) == 0 {
		return counts, nil
	}

	var client *redis.Client
	if svcCtx != nil {
		client = svcCtx.Redis
	}

	missedIDs := uniqueIDs
	if client != nil {
		keys := make([]string, len(uniqueIDs))
		for i, id := range uniqueIDs {
			keys[i] = venueCheckinCountCacheKey(id)
		}
		values, err := client.MGet(ctx, keys...).Result()
		if err != nil {
			venueCacheMetrics.RedisError(ctx)
			logx.WithContext(ctx).Errorf("批量读取球馆签到数缓存失败: count=%d err=%v", len(keys), err)
		} else {
			missedIDs = make([]int64, 0)
			for i, raw := range values {
				if raw == nil {
					missedIDs = append(missedIDs, uniqueIDs[i])
					continue
				}
				parsed, parseErr := parseCachedCount(raw)
				if parseErr != nil {
					venueCacheMetrics.DecodeError(ctx)
					missedIDs = append(missedIDs, uniqueIDs[i])
					continue
				}
				counts[uniqueIDs[i]] = parsed
			}
			if len(missedIDs) == 0 {
				venueCacheMetrics.Hit(ctx)
				return counts, nil
			}
			venueCacheMetrics.Miss(ctx)
		}
	}

	if svcCtx == nil || svcCtx.VenueModel == nil {
		return counts, nil
	}
	venueCacheMetrics.Fallback(ctx)
	loaded, err := svcCtx.VenueModel.CountCheckinsByVenueIds(missedIDs)
	if err != nil {
		return nil, err
	}
	for _, id := range missedIDs {
		counts[id] = loaded[id]
	}

	if client != nil && len(missedIDs) > 0 {
		pipe := client.Pipeline()
		for _, id := range missedIDs {
			pipe.Set(ctx, venueCheckinCountCacheKey(id), strconv.FormatInt(counts[id], 10), venueCheckinCountTTL)
		}
		if _, err := pipe.Exec(ctx); err != nil {
			venueCacheMetrics.WriteError(ctx)
			logx.WithContext(ctx).Errorf("回写球馆签到数缓存失败: count=%d err=%v", len(missedIDs), err)
		}
	}
	return counts, nil
}

func dedupePositiveVenueIDs(ids []int64) []int64 {
	if len(ids) == 0 {
		return nil
	}
	seen := make(map[int64]struct{}, len(ids))
	out := make([]int64, 0, len(ids))
	for _, id := range ids {
		if id <= 0 {
			continue
		}
		if _, ok := seen[id]; ok {
			continue
		}
		seen[id] = struct{}{}
		out = append(out, id)
	}
	return out
}

func parseCachedCount(raw interface{}) (int64, error) {
	switch v := raw.(type) {
	case string:
		return strconv.ParseInt(v, 10, 64)
	case []byte:
		return strconv.ParseInt(string(v), 10, 64)
	case int64:
		return v, nil
	default:
		return 0, fmt.Errorf("unexpected cached count type %T", raw)
	}
}

func VenueCacheMetrics() observability.CacheSnapshot {
	return venueCacheMetrics.Snapshot()
}

func ResetVenueCacheForTest() {
	venueCacheMetrics.Reset()
	venueCacheGroup = singleflight.Group{}
}

func venueCacheVersion(ctx context.Context, svcCtx *svc.ServiceContext) int64 {
	if svcCtx == nil || svcCtx.Redis == nil {
		return 0
	}
	version, err := svcCtx.Redis.Get(ctx, "venue:version").Int64()
	if err == nil {
		return version
	}
	if err != redis.Nil {
		venueCacheMetrics.RedisError(ctx)
	}
	return 0
}

func venueCacheHash(params interface{}) string {
	payload, err := json.Marshal(params)
	if err != nil {
		return "fallback"
	}
	sum := sha1.Sum(payload)
	return hex.EncodeToString(sum[:])
}

func venueLocationBucket(value float64) float64 {
	return math.Round(value*1000) / 1000
}
