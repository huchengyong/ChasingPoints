package logic

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"time"

	"chasing_points/internal/model"
	seasonx "chasing_points/internal/season"
	"chasing_points/internal/svc"
	"gorm.io/gorm"
)

type VitalityChaseConfigService struct {
	svcCtx *svc.ServiceContext
}

func NewVitalityChaseConfigService(svcCtx *svc.ServiceContext) *VitalityChaseConfigService {
	return &VitalityChaseConfigService{svcCtx: svcCtx}
}

func (s *VitalityChaseConfigService) GetConfig() (*model.VitalityChaseConfig, model.VitalityChaseConfigData, error) {
	return s.GetConfigWithTx(nil)
}

func (s *VitalityChaseConfigService) GetConfigWithTx(tx *gorm.DB) (*model.VitalityChaseConfig, model.VitalityChaseConfigData, error) {
	fallback := model.DefaultVitalityChaseConfig()
	fallbackData := model.DefaultVitalityChaseConfigData()
	if s == nil || s.svcCtx == nil || s.svcCtx.VitalityChaseConfigModel == nil {
		return fallback, fallbackData, nil
	}
	var cfg *model.VitalityChaseConfig
	var err error
	if tx != nil && s.svcCtx.Redis == nil {
		cfg, err = s.svcCtx.VitalityChaseConfigModel.FindByConfigKeyWithTx(tx, model.DefaultVitalityChaseConfigKey)
	} else {
		cfg, err = LoadVitalityChaseConfig(s.svcCtx)
	}
	if err != nil {
		return nil, fallbackData, err
	}
	if cfg == nil {
		return fallback, fallbackData, nil
	}
	data, err := cfg.Data()
	if err != nil {
		return cfg, fallbackData, err
	}
	return cfg, NormalizeVitalityChaseConfigData(data), nil
}

func (s *VitalityChaseConfigService) UpdateConfig(ctx context.Context, adminID int64, input model.VitalityChaseConfigData) (*model.VitalityChaseConfig, error) {
	if s == nil || s.svcCtx == nil || s.svcCtx.VitalityChaseConfigModel == nil {
		return nil, model.ErrVitalityChaseConfigDBNil
	}
	normalized := NormalizeVitalityChaseConfigData(input)
	if err := ValidateVitalityChaseConfigData(normalized); err != nil {
		return nil, err
	}
	record := &model.VitalityChaseConfig{
		ConfigKey: model.DefaultVitalityChaseConfigKey,
		UpdatedBy: adminID,
	}
	record.SetData(normalized)
	if err := s.svcCtx.VitalityChaseConfigModel.Upsert(record); err != nil {
		return nil, err
	}
	InvalidateRuntimeConfigCache(ctx, s.svcCtx, VitalityChaseRuntimeConfigCacheKey)
	return s.svcCtx.VitalityChaseConfigModel.FindByConfigKey(model.DefaultVitalityChaseConfigKey)
}

func LoadVitalityChaseConfig(svcCtx *svc.ServiceContext) (*model.VitalityChaseConfig, error) {
	fallback := model.DefaultVitalityChaseConfig()
	if svcCtx == nil || svcCtx.VitalityChaseConfigModel == nil {
		return fallback, nil
	}
	return loadRuntimeConfig(svcCtx, VitalityChaseRuntimeConfigCacheKey, func() (*model.VitalityChaseConfig, error) {
		cfg, err := svcCtx.VitalityChaseConfigModel.FindByConfigKey(model.DefaultVitalityChaseConfigKey)
		if err != nil {
			return nil, err
		}
		if cfg == nil {
			return model.DefaultVitalityChaseConfig(), nil
		}
		return cfg, nil
	})
}

func NormalizeVitalityChaseConfigData(data model.VitalityChaseConfigData) model.VitalityChaseConfigData {
	data.VitalityGateEffectiveAt = strings.TrimSpace(data.VitalityGateEffectiveAt)
	data.ChasePointsEffectiveAt = strings.TrimSpace(data.ChasePointsEffectiveAt)
	for i := range data.RedeemTiers {
		data.RedeemTiers[i].Code = strings.TrimSpace(data.RedeemTiers[i].Code)
		data.RedeemTiers[i].Name = strings.TrimSpace(data.RedeemTiers[i].Name)
	}
	return data
}

func ValidateVitalityChaseConfigData(data model.VitalityChaseConfigData) error {
	if data.MaxVitality < 1 || data.MaxVitality > 50 {
		return errors.New("活力值上限需在 1 到 50 之间")
	}
	if data.CheckinStreakDays < 1 || data.CheckinStreakDays > 30 {
		return errors.New("连续签到天数需在 1 到 30 之间")
	}
	if data.CheckinCardValidDays < 1 || data.CheckinCardValidDays > 30 {
		return errors.New("签到复活卡有效天数需在 1 到 30 之间")
	}
	if data.VoucherUploadDeadlineHours < 1 || data.VoucherUploadDeadlineHours > 168 {
		return errors.New("凭证上传时限需在 1 到 168 小时之间")
	}
	if data.VoucherRetentionDays < 1 || data.VoucherRetentionDays > 365 {
		return errors.New("凭证截图保留天数需在 1 到 365 天之间")
	}
	if data.SeasonQualifiedReward < 0 || data.SeasonRank1Reward < 0 || data.SeasonRank2Reward < 0 || data.SeasonRank3Reward < 0 || data.SeasonRank4To10Reward < 0 {
		return errors.New("赛季追分值奖励不能为负数")
	}
	if data.VitalityGateEffectiveAt != "" {
		if _, err := time.Parse(time.RFC3339, data.VitalityGateEffectiveAt); err != nil {
			return fmt.Errorf("活力值上线时间格式需为 RFC3339: %w", err)
		}
	}
	if data.ChasePointsEffectiveAt != "" {
		if _, err := time.Parse(time.RFC3339, data.ChasePointsEffectiveAt); err != nil {
			return fmt.Errorf("追分值上线时间格式需为 RFC3339: %w", err)
		}
	}
	if len(data.RedeemTiers) == 0 {
		return errors.New("至少保留一个会员兑换档位")
	}
	seen := make(map[string]bool, len(data.RedeemTiers))
	for _, tier := range data.RedeemTiers {
		if tier.Code == "" || tier.Name == "" {
			return errors.New("兑换档位编码和名称不能为空")
		}
		if seen[tier.Code] {
			return fmt.Errorf("兑换档位编码重复: %s", tier.Code)
		}
		seen[tier.Code] = true
		if tier.PointsCost <= 0 || tier.MemberDays <= 0 {
			return fmt.Errorf("兑换档位 %s 的追分值与会员天数必须大于 0", tier.Code)
		}
	}
	return nil
}

func VitalityGateActiveAt(data model.VitalityChaseConfigData, at time.Time) bool {
	if !data.VitalityGateEnabled {
		return false
	}
	if data.VitalityGateEffectiveAt == "" {
		return true
	}
	eff, err := time.Parse(time.RFC3339, data.VitalityGateEffectiveAt)
	if err != nil {
		return false
	}
	return !at.Before(eff)
}

func ChasePointsActiveAt(data model.VitalityChaseConfigData, at time.Time) bool {
	if !data.ChasePointsEnabled {
		return false
	}
	if data.ChasePointsEffectiveAt == "" {
		return true
	}
	eff, err := time.Parse(time.RFC3339, data.ChasePointsEffectiveAt)
	if err != nil {
		return false
	}
	return !at.Before(eff)
}

func BizLocation(svcCtx *svc.ServiceContext) *time.Location {
	if svcCtx != nil {
		if loc, err := seasonx.LocationForConfig(svcCtx.Config.SeasonLifecycle); err == nil && loc != nil {
			return loc
		}
	}
	return time.FixedZone("Asia/Shanghai", 8*3600)
}

func BizDateAt(svcCtx *svc.ServiceContext, at time.Time) string {
	return at.In(BizLocation(svcCtx)).Format(time.DateOnly)
}

func PrevBizDate(svcCtx *svc.ServiceContext, dateStr string) string {
	loc := BizLocation(svcCtx)
	t, err := time.ParseInLocation(time.DateOnly, dateStr, loc)
	if err != nil {
		return ""
	}
	return t.AddDate(0, 0, -1).Format(time.DateOnly)
}

func NextBizDateStart(svcCtx *svc.ServiceContext, at time.Time) time.Time {
	loc := BizLocation(svcCtx)
	local := at.In(loc)
	return time.Date(local.Year(), local.Month(), local.Day()+1, 0, 0, 0, 0, loc)
}

func EndOfBizDay(svcCtx *svc.ServiceContext, dateStr string, addDays int) time.Time {
	loc := BizLocation(svcCtx)
	t, err := time.ParseInLocation(time.DateOnly, dateStr, loc)
	if err != nil {
		now := time.Now().In(loc)
		t = time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, loc)
	}
	target := t.AddDate(0, 0, addDays)
	return time.Date(target.Year(), target.Month(), target.Day(), 23, 59, 59, 0, loc)
}

func BizDayRange(svcCtx *svc.ServiceContext, dateStr string) (time.Time, time.Time, error) {
	loc := BizLocation(svcCtx)
	start, err := time.ParseInLocation(time.DateOnly, dateStr, loc)
	if err != nil {
		return time.Time{}, time.Time{}, err
	}
	return start, start.AddDate(0, 0, 1), nil
}
