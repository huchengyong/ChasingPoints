package model

import (
	"errors"
	"time"

	"gorm.io/gorm"
	"gorm.io/gorm/clause"
)

const (
	VitalityLogBizMatchLoss       = "match_loss"
	VitalityLogBizReviveCard      = "revive_card"
	VitalityLogBizMatchVoidRefund = "match_void_refund"

	ReviveCardTypeMemberDaily = "member_daily"
	ReviveCardTypeCheckin     = "checkin"

	ReviveCardStatusAvailable = "available"
	ReviveCardStatusUsed      = "used"
	ReviveCardStatusExpired   = "expired"
)

type UserVitalityProfile struct {
	Id              int64     `gorm:"primarykey" json:"id"`
	UserId          int64     `gorm:"not null;uniqueIndex:uk_user_vitality_profiles_user_id" json:"user_id"`
	CurrentVitality int       `gorm:"not null" json:"current_vitality"`
	LastRefillDate  string    `gorm:"size:10;not null;default:''" json:"last_refill_date"`
	CreatedAt       time.Time `gorm:"autoCreateTime" json:"created_at"`
	UpdatedAt       time.Time `gorm:"autoUpdateTime" json:"updated_at"`
}

func (UserVitalityProfile) TableName() string {
	return "user_vitality_profiles"
}

type UserVitalityLog struct {
	Id           int64     `gorm:"primarykey" json:"id"`
	UserId       int64     `gorm:"not null;uniqueIndex:uk_user_vitality_logs_biz,priority:1;index:idx_user_vitality_logs_user_id,priority:1" json:"user_id"`
	BizType      string    `gorm:"size:32;not null;uniqueIndex:uk_user_vitality_logs_biz,priority:2;index:idx_user_vitality_logs_biz_date,priority:2" json:"biz_type"`
	BizId        string    `gorm:"size:64;not null;uniqueIndex:uk_user_vitality_logs_biz,priority:3" json:"biz_id"`
	ChangeAmount int       `gorm:"not null;default:0" json:"change_amount"`
	BalanceAfter int       `gorm:"not null;default:0" json:"balance_after"`
	MatchId      int64     `gorm:"not null;default:0" json:"match_id"`
	Remark       string    `gorm:"size:255;not null;default:''" json:"remark"`
	BizDate      string    `gorm:"size:10;not null;default:'';index:idx_user_vitality_logs_biz_date,priority:1" json:"biz_date"`
	CreatedAt    time.Time `gorm:"autoCreateTime" json:"created_at"`
}

func (UserVitalityLog) TableName() string {
	return "user_vitality_logs"
}

type UserReviveCard struct {
	Id        int64      `gorm:"primarykey" json:"id"`
	UserId    int64      `gorm:"not null;uniqueIndex:uk_user_revive_cards_source,priority:1;index:idx_user_revive_cards_lookup,priority:1" json:"user_id"`
	CardType  string     `gorm:"size:32;not null;uniqueIndex:uk_user_revive_cards_source,priority:2" json:"card_type"`
	SourceKey string     `gorm:"size:64;not null;uniqueIndex:uk_user_revive_cards_source,priority:3" json:"source_key"`
	Status    string     `gorm:"size:16;not null;default:'available';index:idx_user_revive_cards_lookup,priority:2" json:"status"`
	ExpiresAt time.Time  `gorm:"not null;index:idx_user_revive_cards_lookup,priority:3" json:"expires_at"`
	UsedAt    *time.Time `json:"used_at"`
	CreatedAt time.Time  `gorm:"autoCreateTime" json:"created_at"`
	UpdatedAt time.Time  `gorm:"autoUpdateTime" json:"updated_at"`
}

func (UserReviveCard) TableName() string {
	return "user_revive_cards"
}

type UserDailyCheckin struct {
	Id            int64     `gorm:"primarykey" json:"id"`
	UserId        int64     `gorm:"not null;uniqueIndex:uk_user_daily_checkins_user_date,priority:1;index:idx_user_daily_checkins_user_id,priority:1" json:"user_id"`
	CheckinDate   string    `gorm:"size:10;not null;uniqueIndex:uk_user_daily_checkins_user_date,priority:2" json:"checkin_date"`
	StreakDays    int       `gorm:"not null;default:1" json:"streak_days"`
	RewardGranted bool      `gorm:"not null;default:false" json:"reward_granted"`
	CreatedAt     time.Time `gorm:"autoCreateTime" json:"created_at"`
}

func (UserDailyCheckin) TableName() string {
	return "user_daily_checkins"
}

type VitalityModel struct {
	db *gorm.DB
}

func NewVitalityModel(db *gorm.DB) *VitalityModel {
	return &VitalityModel{db: db}
}

func (m *VitalityModel) dbWith(tx *gorm.DB) *gorm.DB {
	if tx != nil {
		return tx
	}
	return m.db
}

func (m *VitalityModel) FindProfileByUserID(userID int64) (*UserVitalityProfile, error) {
	return m.FindProfileByUserIDWithTx(nil, userID, false)
}

func (m *VitalityModel) FindProfileByUserIDWithTx(tx *gorm.DB, userID int64, lock bool) (*UserVitalityProfile, error) {
	db := m.dbWith(tx)
	if db == nil {
		return nil, errors.New("vitality db is nil")
	}
	if lock {
		db = db.Clauses(clause.Locking{Strength: "UPDATE"})
	}
	var profile UserVitalityProfile
	err := db.Where("user_id = ?", userID).First(&profile).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &profile, nil
}

func (m *VitalityModel) EnsureProfileForUpdateWithTx(tx *gorm.DB, userID int64, defaultMax int, bizDate string) (*UserVitalityProfile, error) {
	profile, err := m.FindProfileByUserIDWithTx(tx, userID, true)
	if err != nil {
		return nil, err
	}
	if profile != nil {
		return profile, nil
	}
	row := &UserVitalityProfile{
		UserId:          userID,
		CurrentVitality: defaultMax,
		LastRefillDate:  bizDate,
	}
	if err := m.dbWith(tx).Clauses(clause.OnConflict{DoNothing: true}).Create(row).Error; err != nil {
		return nil, err
	}
	return m.FindProfileByUserIDWithTx(tx, userID, true)
}

func (m *VitalityModel) SaveProfileWithTx(tx *gorm.DB, profile *UserVitalityProfile) error {
	return m.dbWith(tx).Save(profile).Error
}

func (m *VitalityModel) CreateVitalityLogIfAbsentWithTx(tx *gorm.DB, logRow *UserVitalityLog) (bool, error) {
	res := m.dbWith(tx).Clauses(clause.OnConflict{DoNothing: true}).Create(logRow)
	if res.Error != nil {
		return false, res.Error
	}
	return res.RowsAffected > 0, nil
}

func (m *VitalityModel) ListLogs(userID int64, page, pageSize int) ([]UserVitalityLog, int64, error) {
	if m == nil || m.db == nil {
		return nil, 0, errors.New("vitality db is nil")
	}
	if page < 1 {
		page = 1
	}
	if pageSize <= 0 {
		pageSize = 20
	}
	if pageSize > 100 {
		pageSize = 100
	}
	var total int64
	q := m.db.Model(&UserVitalityLog{}).Where("user_id = ?", userID)
	if err := q.Count(&total).Error; err != nil {
		return nil, 0, err
	}
	var list []UserVitalityLog
	err := q.Order("id DESC").Offset((page - 1) * pageSize).Limit(pageSize).Find(&list).Error
	return list, total, err
}

func (m *VitalityModel) ListActiveCardsByUser(userID int64, now time.Time) ([]UserReviveCard, error) {
	return m.ListActiveCardsByUserWithTx(nil, userID, now, false)
}

func (m *VitalityModel) ListActiveCardsByUserWithTx(tx *gorm.DB, userID int64, now time.Time, lock bool) ([]UserReviveCard, error) {
	db := m.dbWith(tx)
	if db == nil {
		return nil, errors.New("vitality db is nil")
	}
	if lock {
		db = db.Clauses(clause.Locking{Strength: "UPDATE"})
	}
	var cards []UserReviveCard
	err := db.Where("user_id = ? AND status = ? AND expires_at > ?", userID, ReviveCardStatusAvailable, now).
		Order("expires_at ASC, id ASC").
		Find(&cards).Error
	return cards, err
}

func (m *VitalityModel) ListAllCardsByUser(userID int64, limit int) ([]UserReviveCard, error) {
	if limit <= 0 {
		limit = 50
	}
	var cards []UserReviveCard
	err := m.db.Where("user_id = ?", userID).Order("id DESC").Limit(limit).Find(&cards).Error
	return cards, err
}

func (m *VitalityModel) FindCardBySourceWithTx(tx *gorm.DB, userID int64, cardType, sourceKey string) (*UserReviveCard, error) {
	var card UserReviveCard
	err := m.dbWith(tx).Where("user_id = ? AND card_type = ? AND source_key = ?", userID, cardType, sourceKey).First(&card).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &card, nil
}

func (m *VitalityModel) FindCardByIDForUpdateWithTx(tx *gorm.DB, cardID, userID int64) (*UserReviveCard, error) {
	var card UserReviveCard
	err := m.dbWith(tx).Clauses(clause.Locking{Strength: "UPDATE"}).
		Where("id = ? AND user_id = ?", cardID, userID).
		First(&card).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &card, nil
}

func (m *VitalityModel) CreateCardIfAbsentWithTx(tx *gorm.DB, card *UserReviveCard) (bool, error) {
	res := m.dbWith(tx).Clauses(clause.OnConflict{DoNothing: true}).Create(card)
	if res.Error != nil {
		return false, res.Error
	}
	return res.RowsAffected > 0, nil
}

func (m *VitalityModel) MarkCardUsedWithTx(tx *gorm.DB, cardID int64, usedAt time.Time) (bool, error) {
	res := m.dbWith(tx).Model(&UserReviveCard{}).
		Where("id = ? AND status = ?", cardID, ReviveCardStatusAvailable).
		Updates(map[string]any{
			"status":  ReviveCardStatusUsed,
			"used_at": usedAt,
		})
	if res.Error != nil {
		return false, res.Error
	}
	return res.RowsAffected > 0, nil
}

func (m *VitalityModel) FindLatestCheckin(userID int64) (*UserDailyCheckin, error) {
	return m.FindLatestCheckinWithTx(nil, userID)
}

func (m *VitalityModel) FindLatestCheckinWithTx(tx *gorm.DB, userID int64) (*UserDailyCheckin, error) {
	var row UserDailyCheckin
	err := m.dbWith(tx).Where("user_id = ?", userID).Order("checkin_date DESC, id DESC").First(&row).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &row, nil
}

func (m *VitalityModel) FindCheckinByDateWithTx(tx *gorm.DB, userID int64, checkinDate string) (*UserDailyCheckin, error) {
	var row UserDailyCheckin
	err := m.dbWith(tx).Where("user_id = ? AND checkin_date = ?", userID, checkinDate).First(&row).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &row, nil
}

func (m *VitalityModel) CreateCheckinIfAbsentWithTx(tx *gorm.DB, row *UserDailyCheckin) (bool, error) {
	res := m.dbWith(tx).Clauses(clause.OnConflict{DoNothing: true}).Create(row)
	if res.Error != nil {
		return false, res.Error
	}
	return res.RowsAffected > 0, nil
}

// CountVitalityDepletedUsersByDate 统计指定业务日因负场导致活力值归 0 的去重用户数。
func (m *VitalityModel) CountVitalityDepletedUsersByDate(bizDate string) (int64, error) {
	var count int64
	err := m.db.Model(&UserVitalityLog{}).
		Where("biz_date = ? AND biz_type = ? AND balance_after = 0", bizDate, VitalityLogBizMatchLoss).
		Distinct("user_id").
		Count(&count).Error
	return count, err
}

func (m *VitalityModel) CountReviveCardsIssuedBetween(start, end time.Time) (int64, error) {
	var count int64
	err := m.db.Model(&UserReviveCard{}).
		Where("created_at >= ? AND created_at < ?", start, end).
		Count(&count).Error
	return count, err
}

func (m *VitalityModel) CountReviveCardsUsedBetween(start, end time.Time) (int64, error) {
	var count int64
	err := m.db.Model(&UserReviveCard{}).
		Where("status = ? AND used_at >= ? AND used_at < ?", ReviveCardStatusUsed, start, end).
		Count(&count).Error
	return count, err
}
