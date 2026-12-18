package testsupport

import (
	"testing"
	"time"

	"gorm.io/gorm"
)

type vitalityChaseConfigSchema struct {
	Id         int64     `gorm:"primarykey"`
	ConfigKey  string    `gorm:"size:64;not null;uniqueIndex:uk_vitality_chase_configs_key"`
	ConfigJSON string    `gorm:"type:text;not null"`
	UpdatedBy  int64     `gorm:"not null;default:0"`
	CreatedAt  time.Time `gorm:"autoCreateTime"`
	UpdatedAt  time.Time `gorm:"autoUpdateTime"`
}

func (vitalityChaseConfigSchema) TableName() string { return "vitality_chase_configs" }

type userVitalityProfileSchema struct {
	Id              int64     `gorm:"primarykey"`
	UserId          int64     `gorm:"not null;uniqueIndex:uk_user_vitality_profiles_user_id"`
	CurrentVitality int       `gorm:"not null"`
	LastRefillDate  string    `gorm:"size:10;not null;default:''"`
	CreatedAt       time.Time `gorm:"autoCreateTime"`
	UpdatedAt       time.Time `gorm:"autoUpdateTime"`
}

func (userVitalityProfileSchema) TableName() string { return "user_vitality_profiles" }

type userVitalityLogSchema struct {
	Id           int64     `gorm:"primarykey"`
	UserId       int64     `gorm:"not null;uniqueIndex:uk_user_vitality_logs_biz,priority:1;index:idx_user_vitality_logs_user_id,priority:1"`
	BizType      string    `gorm:"size:32;not null;uniqueIndex:uk_user_vitality_logs_biz,priority:2;index:idx_user_vitality_logs_biz_date,priority:2"`
	BizId        string    `gorm:"size:64;not null;uniqueIndex:uk_user_vitality_logs_biz,priority:3"`
	ChangeAmount int       `gorm:"not null;default:0"`
	BalanceAfter int       `gorm:"not null;default:0"`
	MatchId      int64     `gorm:"not null;default:0"`
	Remark       string    `gorm:"size:255;not null;default:''"`
	BizDate      string    `gorm:"size:10;not null;default:'';index:idx_user_vitality_logs_biz_date,priority:1"`
	CreatedAt    time.Time `gorm:"autoCreateTime"`
}

func (userVitalityLogSchema) TableName() string { return "user_vitality_logs" }

type userReviveCardSchema struct {
	Id        int64      `gorm:"primarykey"`
	UserId    int64      `gorm:"not null;uniqueIndex:uk_user_revive_cards_source,priority:1;index:idx_user_revive_cards_lookup,priority:1"`
	CardType  string     `gorm:"size:32;not null;uniqueIndex:uk_user_revive_cards_source,priority:2"`
	SourceKey string     `gorm:"size:64;not null;uniqueIndex:uk_user_revive_cards_source,priority:3"`
	Status    string     `gorm:"size:16;not null;default:'available';index:idx_user_revive_cards_lookup,priority:2"`
	ExpiresAt time.Time  `gorm:"not null;index:idx_user_revive_cards_lookup,priority:3"`
	UsedAt    *time.Time `gorm:""`
	CreatedAt time.Time  `gorm:"autoCreateTime"`
	UpdatedAt time.Time  `gorm:"autoUpdateTime"`
}

func (userReviveCardSchema) TableName() string { return "user_revive_cards" }

type userDailyCheckinSchema struct {
	Id            int64     `gorm:"primarykey"`
	UserId        int64     `gorm:"not null;uniqueIndex:uk_user_daily_checkins_user_date,priority:1;index:idx_user_daily_checkins_user_id,priority:1"`
	CheckinDate   string    `gorm:"size:10;not null;uniqueIndex:uk_user_daily_checkins_user_date,priority:2"`
	StreakDays    int       `gorm:"not null;default:1"`
	RewardGranted bool      `gorm:"not null;default:false"`
	CreatedAt     time.Time `gorm:"autoCreateTime"`
}

func (userDailyCheckinSchema) TableName() string { return "user_daily_checkins" }

type userChasePointAccountSchema struct {
	Id              int64      `gorm:"primarykey"`
	UserId          int64      `gorm:"not null;uniqueIndex:uk_user_chase_point_accounts_user_id"`
	AvailablePoints int        `gorm:"not null;default:0"`
	PendingPoints   int        `gorm:"not null;default:0"`
	Frozen          bool       `gorm:"not null;default:false;index:idx_user_chase_point_accounts_frozen"`
	FrozenReason    string     `gorm:"size:255;not null;default:''"`
	FrozenAt        *time.Time `gorm:""`
	FrozenBy        int64      `gorm:"not null;default:0"`
	CreatedAt       time.Time  `gorm:"autoCreateTime"`
	UpdatedAt       time.Time  `gorm:"autoUpdateTime"`
}

func (userChasePointAccountSchema) TableName() string { return "user_chase_point_accounts" }

type userChaseWatermarkSchema struct {
	Id             int64     `gorm:"primarykey"`
	UserId         int64     `gorm:"not null;uniqueIndex:uk_user_chase_watermarks_ugs,priority:1;index:idx_user_chase_watermarks_user_season,priority:1"`
	GameType       int       `gorm:"not null;uniqueIndex:uk_user_chase_watermarks_ugs,priority:2"`
	SeasonId       int64     `gorm:"not null;default:0;uniqueIndex:uk_user_chase_watermarks_ugs,priority:3;index:idx_user_chase_watermarks_user_season,priority:2"`
	BaselineScore  int       `gorm:"not null;default:1250"`
	WatermarkScore int       `gorm:"not null;default:1250"`
	CreatedAt      time.Time `gorm:"autoCreateTime"`
	UpdatedAt      time.Time `gorm:"autoUpdateTime"`
}

func (userChaseWatermarkSchema) TableName() string { return "user_chase_watermarks" }

type chasePointMatchGrantSchema struct {
	Id               int64      `gorm:"primarykey"`
	UserId           int64      `gorm:"not null;uniqueIndex:uk_chase_point_match_grants_user_match,priority:1;index:idx_chase_point_match_grants_user_date,priority:1"`
	MatchId          int64      `gorm:"not null;uniqueIndex:uk_chase_point_match_grants_user_match,priority:2;index:idx_chase_point_match_grants_match"`
	OpponentUserId   int64      `gorm:"not null;default:0"`
	GameType         int        `gorm:"not null"`
	SeasonId         int64      `gorm:"not null;default:0"`
	VitalityChange   int        `gorm:"not null;default:0"`
	VitalityReason   string     `gorm:"size:32;not null;default:''"`
	Points           int        `gorm:"not null;default:0"`
	Status           string     `gorm:"size:24;not null;default:'none';index:idx_chase_point_match_grants_deadline,priority:1;index:idx_chase_point_match_grants_user_date,priority:3;index:idx_chase_point_match_grants_biz_date,priority:2"`
	ReasonCode       string     `gorm:"size:32;not null;default:''"`
	ChaseLineBefore  int        `gorm:"not null;default:0"`
	ChaseLineAfter   int        `gorm:"not null;default:0"`
	MatchCompletedAt time.Time  `gorm:"not null"`
	BizDate          string     `gorm:"size:10;not null;default:'';index:idx_chase_point_match_grants_user_date,priority:2;index:idx_chase_point_match_grants_biz_date,priority:1"`
	UploadDeadlineAt *time.Time `gorm:"index:idx_chase_point_match_grants_deadline,priority:2"`
	VoucherId        int64      `gorm:"not null;default:0;index:idx_chase_point_match_grants_voucher"`
	RejectReason     string     `gorm:"size:255;not null;default:''"`
	ReviewedBy       int64      `gorm:"not null;default:0"`
	ReviewedAt       *time.Time `gorm:""`
	CreatedAt        time.Time  `gorm:"autoCreateTime"`
	UpdatedAt        time.Time  `gorm:"autoUpdateTime"`
}

func (chasePointMatchGrantSchema) TableName() string { return "chase_point_match_grants" }

type chasePointVoucherSchema struct {
	Id                int64      `gorm:"primarykey"`
	UserId            int64      `gorm:"not null;index:idx_chase_point_vouchers_user_date_venue,priority:1"`
	MatchId           int64      `gorm:"not null"`
	BizDate           string     `gorm:"size:10;not null;default:'';index:idx_chase_point_vouchers_user_date_venue,priority:2"`
	VenueId           int64      `gorm:"not null;default:0"`
	VenueName         string     `gorm:"size:128;not null;default:'';index:idx_chase_point_vouchers_user_date_venue,priority:3;index:idx_chase_point_vouchers_order_venue,priority:2"`
	OrderNo           string     `gorm:"size:128;not null;default:'';index:idx_chase_point_vouchers_order_venue,priority:1"`
	OrderStartAt      *time.Time `gorm:""`
	OrderEndAt        *time.Time `gorm:""`
	ImageURLsJSON     string     `gorm:"column:image_urls_json;type:text;not null"`
	ImagesPurgedAt    *time.Time `gorm:"index:idx_chase_point_vouchers_purge,priority:2"`
	Status            string     `gorm:"size:24;not null;default:'pending';index:idx_chase_point_vouchers_status_created,priority:1"`
	Suspicious        bool       `gorm:"not null;default:false"`
	SuspiciousReasons string     `gorm:"size:255;not null;default:''"`
	RejectReason      string     `gorm:"size:255;not null;default:''"`
	ReviewedBy        int64      `gorm:"not null;default:0"`
	ReviewedAt        *time.Time `gorm:"index:idx_chase_point_vouchers_purge,priority:1"`
	CreatedAt         time.Time  `gorm:"autoCreateTime;index:idx_chase_point_vouchers_status_created,priority:2"`
	UpdatedAt         time.Time  `gorm:"autoUpdateTime"`
}

func (chasePointVoucherSchema) TableName() string { return "chase_point_vouchers" }

type userChasePointLogSchema struct {
	Id              int64     `gorm:"primarykey"`
	UserId          int64     `gorm:"not null;uniqueIndex:uk_user_chase_point_logs_biz,priority:1;index:idx_user_chase_point_logs_user_id,priority:1"`
	BizType         string    `gorm:"size:32;not null;uniqueIndex:uk_user_chase_point_logs_biz,priority:2;index:idx_user_chase_point_logs_biz_date,priority:2"`
	BizId           string    `gorm:"size:64;not null;uniqueIndex:uk_user_chase_point_logs_biz,priority:3"`
	AvailableChange int       `gorm:"not null;default:0"`
	PendingChange   int       `gorm:"not null;default:0"`
	AvailableAfter  int       `gorm:"not null;default:0"`
	PendingAfter    int       `gorm:"not null;default:0"`
	MatchId         int64     `gorm:"not null;default:0"`
	SeasonId        int64     `gorm:"not null;default:0"`
	OperatorId      int64     `gorm:"not null;default:0"`
	Remark          string    `gorm:"size:255;not null;default:''"`
	BizDate         string    `gorm:"size:10;not null;default:'';index:idx_user_chase_point_logs_biz_date,priority:1"`
	CreatedAt       time.Time `gorm:"autoCreateTime"`
}

func (userChasePointLogSchema) TableName() string { return "user_chase_point_logs" }

type chasePointRedemptionSchema struct {
	Id                  int64      `gorm:"primarykey"`
	RequestNo           string     `gorm:"size:64;not null;uniqueIndex:uk_chase_point_redemptions_req"`
	UserId              int64      `gorm:"not null;index:idx_chase_point_redemptions_user_id,priority:1"`
	TierCode            string     `gorm:"size:32;not null"`
	TierName            string     `gorm:"size:64;not null"`
	PointsCost          int        `gorm:"not null"`
	MemberDays          int        `gorm:"not null"`
	MemberExpiresBefore *time.Time `gorm:""`
	MemberExpiresAfter  time.Time  `gorm:"not null"`
	BizDate             string     `gorm:"size:10;not null;default:'';index:idx_chase_point_redemptions_biz_date"`
	CreatedAt           time.Time  `gorm:"autoCreateTime"`
}

func (chasePointRedemptionSchema) TableName() string { return "chase_point_redemptions" }

// EnsureVitalityChaseSchema creates all vitality and chase-points tables in a test SQLite DB without importing model.
func EnsureVitalityChaseSchema(t *testing.T, db *gorm.DB) {
	t.Helper()
	if err := db.AutoMigrate(
		&vitalityChaseConfigSchema{},
		&userVitalityProfileSchema{},
		&userVitalityLogSchema{},
		&userReviveCardSchema{},
		&userDailyCheckinSchema{},
		&userChasePointAccountSchema{},
		&userChaseWatermarkSchema{},
		&chasePointMatchGrantSchema{},
		&chasePointVoucherSchema{},
		&userChasePointLogSchema{},
		&chasePointRedemptionSchema{},
	); err != nil {
		t.Fatalf("ensure vitality chase schema: %v", err)
	}
}
