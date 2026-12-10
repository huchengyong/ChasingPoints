package model

import (
	"encoding/json"
	"errors"
	"strings"
	"time"

	"gorm.io/gorm"
)

const DefaultVitalityChaseConfigKey = "vitality_chase"

var (
	ErrVitalityChaseConfigDBNil = errors.New("vitality chase config db is nil")
	ErrVitalityChaseConfigNil   = errors.New("vitality chase config is nil")
)

type ChasePointRedeemTier struct {
	Code       string `json:"code"`
	Name       string `json:"name"`
	PointsCost int    `json:"points_cost"`
	MemberDays int    `json:"member_days"`
	Enabled    bool   `json:"enabled"`
}

type VitalityChaseConfigData struct {
	VitalityGateEnabled        bool                   `json:"vitality_gate_enabled"`
	VitalityGateEffectiveAt    string                 `json:"vitality_gate_effective_at"`
	ChasePointsEnabled         bool                   `json:"chase_points_enabled"`
	ChasePointsEffectiveAt     string                 `json:"chase_points_effective_at"`
	MaxVitality                int                    `json:"max_vitality"`
	MemberDailyCardEnabled     bool                   `json:"member_daily_card_enabled"`
	CheckinStreakDays          int                    `json:"checkin_streak_days"`
	CheckinCardValidDays       int                    `json:"checkin_card_valid_days"`
	VoucherUploadDeadlineHours int                    `json:"voucher_upload_deadline_hours"`
	VoucherRetentionDays       int                    `json:"voucher_retention_days"`
	SeasonQualifiedReward      int                    `json:"season_qualified_reward"`
	SeasonRank1Reward          int                    `json:"season_rank1_reward"`
	SeasonRank2Reward          int                    `json:"season_rank2_reward"`
	SeasonRank3Reward          int                    `json:"season_rank3_reward"`
	SeasonRank4To10Reward      int                    `json:"season_rank4_to_10_reward"`
	RedeemTiers                []ChasePointRedeemTier `json:"redeem_tiers"`
}

type VitalityChaseConfig struct {
	Id         int64     `gorm:"primarykey" json:"id"`
	ConfigKey  string    `gorm:"size:64;not null;uniqueIndex:uk_vitality_chase_configs_key" json:"config_key"`
	ConfigJSON string    `gorm:"type:text;not null" json:"config_json"`
	UpdatedBy  int64     `gorm:"not null;default:0" json:"updated_by"`
	CreatedAt  time.Time `gorm:"autoCreateTime" json:"created_at"`
	UpdatedAt  time.Time `gorm:"autoUpdateTime" json:"updated_at"`
}

func (VitalityChaseConfig) TableName() string {
	return "vitality_chase_configs"
}

func DefaultVitalityChaseConfigData() VitalityChaseConfigData {
	return VitalityChaseConfigData{
		VitalityGateEnabled:        false,
		VitalityGateEffectiveAt:    "",
		ChasePointsEnabled:         false,
		ChasePointsEffectiveAt:     "",
		MaxVitality:                3,
		MemberDailyCardEnabled:     true,
		CheckinStreakDays:          3,
		CheckinCardValidDays:       3,
		VoucherUploadDeadlineHours: 48,
		VoucherRetentionDays:       90,
		SeasonQualifiedReward:      100,
		SeasonRank1Reward:          1000,
		SeasonRank2Reward:          600,
		SeasonRank3Reward:          400,
		SeasonRank4To10Reward:      200,
		RedeemTiers: []ChasePointRedeemTier{
			{Code: "vip_7d", Name: "7天会员", PointsCost: 300, MemberDays: 7, Enabled: true},
			{Code: "vip_30d", Name: "30天会员", PointsCost: 1000, MemberDays: 30, Enabled: true},
		},
	}
}

func DefaultVitalityChaseConfig() *VitalityChaseConfig {
	cfg := &VitalityChaseConfig{
		ConfigKey: DefaultVitalityChaseConfigKey,
		UpdatedBy: 0,
	}
	cfg.SetData(DefaultVitalityChaseConfigData())
	return cfg
}

func (c *VitalityChaseConfig) SetData(data VitalityChaseConfigData) {
	raw, _ := json.Marshal(data)
	c.ConfigJSON = string(raw)
}

func (c *VitalityChaseConfig) Data() (VitalityChaseConfigData, error) {
	data := DefaultVitalityChaseConfigData()
	if c == nil || strings.TrimSpace(c.ConfigJSON) == "" {
		return data, nil
	}
	err := json.Unmarshal([]byte(c.ConfigJSON), &data)
	return data, err
}

type VitalityChaseConfigModel struct {
	db *gorm.DB
}

func NewVitalityChaseConfigModel(db *gorm.DB) *VitalityChaseConfigModel {
	return &VitalityChaseConfigModel{db: db}
}

func (m *VitalityChaseConfigModel) FindByConfigKey(configKey string) (*VitalityChaseConfig, error) {
	return m.FindByConfigKeyWithTx(nil, configKey)
}

func (m *VitalityChaseConfigModel) FindByConfigKeyWithTx(tx *gorm.DB, configKey string) (*VitalityChaseConfig, error) {
	if m == nil || m.db == nil {
		return nil, ErrVitalityChaseConfigDBNil
	}
	db := m.db
	if tx != nil {
		db = tx
	}
	var cfg VitalityChaseConfig
	err := db.Where("config_key = ?", strings.TrimSpace(configKey)).First(&cfg).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &cfg, nil
}

func (m *VitalityChaseConfigModel) Upsert(cfg *VitalityChaseConfig) error {
	if m == nil || m.db == nil {
		return ErrVitalityChaseConfigDBNil
	}
	if cfg == nil {
		return ErrVitalityChaseConfigNil
	}
	cfg.ConfigKey = strings.TrimSpace(cfg.ConfigKey)
	if cfg.ConfigKey == "" {
		cfg.ConfigKey = DefaultVitalityChaseConfigKey
	}
	existing, err := m.FindByConfigKey(cfg.ConfigKey)
	if err != nil {
		return err
	}
	if existing == nil {
		return m.db.Create(cfg).Error
	}
	return m.db.Model(&VitalityChaseConfig{}).
		Where("id = ?", existing.Id).
		Updates(map[string]any{
			"config_json": cfg.ConfigJSON,
			"updated_by":  cfg.UpdatedBy,
		}).Error
}
