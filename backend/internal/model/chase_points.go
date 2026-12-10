package model

import (
	"errors"
	"strings"
	"time"

	"gorm.io/gorm"
	"gorm.io/gorm/clause"
)

const (
	GrantStatusNone           = "none"
	GrantStatusPendingVoucher = "pending_voucher"
	GrantStatusPendingReview  = "pending_review"
	GrantStatusApproved       = "approved"
	GrantStatusRejected       = "rejected"
	GrantStatusExpired        = "expired"
	GrantStatusVoided         = "voided"

	GrantReasonInPlacement         = "in_placement"
	GrantReasonOpponentInPlacement = "opponent_in_placement"
	GrantReasonNotNewHigh          = "not_new_high"
	GrantReasonNotRated            = "not_rated"
	GrantReasonLegacyRules         = "legacy_rules"
	GrantReasonFrozen              = "frozen"
	GrantReasonFeatureOff          = "feature_off"

	VoucherStatusPending  = "pending"
	VoucherStatusApproved = "approved"
	VoucherStatusRejected = "rejected"

	ChaseLogBizMatchPending      = "match_pending"
	ChaseLogBizVoucherApprove    = "voucher_approve"
	ChaseLogBizVoucherReject     = "voucher_reject"
	ChaseLogBizVoucherResubmit   = "voucher_resubmit"
	ChaseLogBizVoucherExpire     = "voucher_expire"
	ChaseLogBizSeasonQualified   = "season_qualified"
	ChaseLogBizSeasonRank        = "season_rank"
	ChaseLogBizRedeemMember      = "redeem_member"
	ChaseLogBizAdminAdjust       = "admin_adjust"
	ChaseLogBizMatchVoidClawback = "match_void_clawback"
)

type UserChasePointAccount struct {
	Id              int64      `gorm:"primarykey" json:"id"`
	UserId          int64      `gorm:"not null;uniqueIndex:uk_user_chase_point_accounts_user_id" json:"user_id"`
	AvailablePoints int        `gorm:"not null;default:0" json:"available_points"`
	PendingPoints   int        `gorm:"not null;default:0" json:"pending_points"`
	Frozen          bool       `gorm:"not null;default:false;index:idx_user_chase_point_accounts_frozen" json:"frozen"`
	FrozenReason    string     `gorm:"size:255;not null;default:''" json:"frozen_reason"`
	FrozenAt        *time.Time `json:"frozen_at"`
	FrozenBy        int64      `gorm:"not null;default:0" json:"frozen_by"`
	CreatedAt       time.Time  `gorm:"autoCreateTime" json:"created_at"`
	UpdatedAt       time.Time  `gorm:"autoUpdateTime" json:"updated_at"`
}

func (UserChasePointAccount) TableName() string {
	return "user_chase_point_accounts"
}

type UserChaseWatermark struct {
	Id             int64     `gorm:"primarykey" json:"id"`
	UserId         int64     `gorm:"not null;uniqueIndex:uk_user_chase_watermarks_ugs,priority:1;index:idx_user_chase_watermarks_user_season,priority:1" json:"user_id"`
	GameType       int       `gorm:"not null;uniqueIndex:uk_user_chase_watermarks_ugs,priority:2" json:"game_type"`
	SeasonId       int64     `gorm:"not null;default:0;uniqueIndex:uk_user_chase_watermarks_ugs,priority:3;index:idx_user_chase_watermarks_user_season,priority:2" json:"season_id"`
	BaselineScore  int       `gorm:"not null;default:1250" json:"baseline_score"`
	WatermarkScore int       `gorm:"not null;default:1250" json:"watermark_score"`
	CreatedAt      time.Time `gorm:"autoCreateTime" json:"created_at"`
	UpdatedAt      time.Time `gorm:"autoUpdateTime" json:"updated_at"`
}

func (UserChaseWatermark) TableName() string {
	return "user_chase_watermarks"
}

type ChasePointMatchGrant struct {
	Id               int64      `gorm:"primarykey" json:"id"`
	UserId           int64      `gorm:"not null;uniqueIndex:uk_chase_point_match_grants_user_match,priority:1;index:idx_chase_point_match_grants_user_date,priority:1" json:"user_id"`
	MatchId          int64      `gorm:"not null;uniqueIndex:uk_chase_point_match_grants_user_match,priority:2;index:idx_chase_point_match_grants_match" json:"match_id"`
	OpponentUserId   int64      `gorm:"not null;default:0" json:"opponent_user_id"`
	GameType         int        `gorm:"not null" json:"game_type"`
	SeasonId         int64      `gorm:"not null;default:0" json:"season_id"`
	VitalityChange   int        `gorm:"not null;default:0" json:"vitality_change"`
	VitalityReason   string     `gorm:"size:32;not null;default:''" json:"vitality_reason"`
	Points           int        `gorm:"not null;default:0" json:"points"`
	Status           string     `gorm:"size:24;not null;default:'none';index:idx_chase_point_match_grants_deadline,priority:1;index:idx_chase_point_match_grants_user_date,priority:3;index:idx_chase_point_match_grants_biz_date,priority:2" json:"status"`
	ReasonCode       string     `gorm:"size:32;not null;default:''" json:"reason_code"`
	ChaseLineBefore  int        `gorm:"not null;default:0" json:"chase_line_before"`
	ChaseLineAfter   int        `gorm:"not null;default:0" json:"chase_line_after"`
	MatchCompletedAt time.Time  `gorm:"not null" json:"match_completed_at"`
	BizDate          string     `gorm:"size:10;not null;default:'';index:idx_chase_point_match_grants_user_date,priority:2;index:idx_chase_point_match_grants_biz_date,priority:1" json:"biz_date"`
	UploadDeadlineAt *time.Time `gorm:"index:idx_chase_point_match_grants_deadline,priority:2" json:"upload_deadline_at"`
	VoucherId        int64      `gorm:"not null;default:0;index:idx_chase_point_match_grants_voucher" json:"voucher_id"`
	RejectReason     string     `gorm:"size:255;not null;default:''" json:"reject_reason"`
	ReviewedBy       int64      `gorm:"not null;default:0" json:"reviewed_by"`
	ReviewedAt       *time.Time `json:"reviewed_at"`
	CreatedAt        time.Time  `gorm:"autoCreateTime" json:"created_at"`
	UpdatedAt        time.Time  `gorm:"autoUpdateTime" json:"updated_at"`
}

func (ChasePointMatchGrant) TableName() string {
	return "chase_point_match_grants"
}

type ChasePointVoucher struct {
	Id                int64      `gorm:"primarykey" json:"id"`
	UserId            int64      `gorm:"not null;index:idx_chase_point_vouchers_user_date_venue,priority:1" json:"user_id"`
	MatchId           int64      `gorm:"not null" json:"match_id"`
	BizDate           string     `gorm:"size:10;not null;default:'';index:idx_chase_point_vouchers_user_date_venue,priority:2" json:"biz_date"`
	VenueId           int64      `gorm:"not null;default:0" json:"venue_id"`
	VenueName         string     `gorm:"size:128;not null;default:'';index:idx_chase_point_vouchers_user_date_venue,priority:3;index:idx_chase_point_vouchers_order_venue,priority:2" json:"venue_name"`
	OrderNo           string     `gorm:"size:128;not null;default:'';index:idx_chase_point_vouchers_order_venue,priority:1" json:"order_no"`
	OrderStartAt      *time.Time `json:"order_start_at"`
	OrderEndAt        *time.Time `json:"order_end_at"`
	ImageURLsJSON     string     `gorm:"column:image_urls_json;type:text;not null" json:"image_urls_json"`
	ImagesPurgedAt    *time.Time `gorm:"index:idx_chase_point_vouchers_purge,priority:2" json:"images_purged_at"`
	Status            string     `gorm:"size:24;not null;default:'pending';index:idx_chase_point_vouchers_status_created,priority:1" json:"status"`
	Suspicious        bool       `gorm:"not null;default:false" json:"suspicious"`
	SuspiciousReasons string     `gorm:"size:255;not null;default:''" json:"suspicious_reasons"`
	RejectReason      string     `gorm:"size:255;not null;default:''" json:"reject_reason"`
	ReviewedBy        int64      `gorm:"not null;default:0" json:"reviewed_by"`
	ReviewedAt        *time.Time `gorm:"index:idx_chase_point_vouchers_purge,priority:1" json:"reviewed_at"`
	CreatedAt         time.Time  `gorm:"autoCreateTime;index:idx_chase_point_vouchers_status_created,priority:2" json:"created_at"`
	UpdatedAt         time.Time  `gorm:"autoUpdateTime" json:"updated_at"`
}

func (ChasePointVoucher) TableName() string {
	return "chase_point_vouchers"
}

type UserChasePointLog struct {
	Id              int64     `gorm:"primarykey" json:"id"`
	UserId          int64     `gorm:"not null;uniqueIndex:uk_user_chase_point_logs_biz,priority:1;index:idx_user_chase_point_logs_user_id,priority:1" json:"user_id"`
	BizType         string    `gorm:"size:32;not null;uniqueIndex:uk_user_chase_point_logs_biz,priority:2;index:idx_user_chase_point_logs_biz_date,priority:2" json:"biz_type"`
	BizId           string    `gorm:"size:64;not null;uniqueIndex:uk_user_chase_point_logs_biz,priority:3" json:"biz_id"`
	AvailableChange int       `gorm:"not null;default:0" json:"available_change"`
	PendingChange   int       `gorm:"not null;default:0" json:"pending_change"`
	AvailableAfter  int       `gorm:"not null;default:0" json:"available_after"`
	PendingAfter    int       `gorm:"not null;default:0" json:"pending_after"`
	MatchId         int64     `gorm:"not null;default:0" json:"match_id"`
	SeasonId        int64     `gorm:"not null;default:0" json:"season_id"`
	OperatorId      int64     `gorm:"not null;default:0" json:"operator_id"`
	Remark          string    `gorm:"size:255;not null;default:''" json:"remark"`
	BizDate         string    `gorm:"size:10;not null;default:'';index:idx_user_chase_point_logs_biz_date,priority:1" json:"biz_date"`
	CreatedAt       time.Time `gorm:"autoCreateTime" json:"created_at"`
}

func (UserChasePointLog) TableName() string {
	return "user_chase_point_logs"
}

type ChasePointRedemption struct {
	Id                  int64      `gorm:"primarykey" json:"id"`
	RequestNo           string     `gorm:"size:64;not null;uniqueIndex:uk_chase_point_redemptions_req" json:"request_no"`
	UserId              int64      `gorm:"not null;index:idx_chase_point_redemptions_user_id,priority:1" json:"user_id"`
	TierCode            string     `gorm:"size:32;not null" json:"tier_code"`
	TierName            string     `gorm:"size:64;not null" json:"tier_name"`
	PointsCost          int        `gorm:"not null" json:"points_cost"`
	MemberDays          int        `gorm:"not null" json:"member_days"`
	MemberExpiresBefore *time.Time `json:"member_expires_before"`
	MemberExpiresAfter  time.Time  `gorm:"not null" json:"member_expires_after"`
	BizDate             string     `gorm:"size:10;not null;default:'';index:idx_chase_point_redemptions_biz_date" json:"biz_date"`
	CreatedAt           time.Time  `gorm:"autoCreateTime" json:"created_at"`
}

func (ChasePointRedemption) TableName() string {
	return "chase_point_redemptions"
}

type ChasePointModel struct {
	db *gorm.DB
}

func NewChasePointModel(db *gorm.DB) *ChasePointModel {
	return &ChasePointModel{db: db}
}

func (m *ChasePointModel) dbWith(tx *gorm.DB) *gorm.DB {
	if tx != nil {
		return tx
	}
	return m.db
}

func (m *ChasePointModel) FindAccountByUserID(userID int64) (*UserChasePointAccount, error) {
	return m.FindAccountByUserIDWithTx(nil, userID, false)
}

func (m *ChasePointModel) FindAccountByUserIDWithTx(tx *gorm.DB, userID int64, lock bool) (*UserChasePointAccount, error) {
	db := m.dbWith(tx)
	if db == nil {
		return nil, errors.New("chase points db is nil")
	}
	if lock {
		db = db.Clauses(clause.Locking{Strength: "UPDATE"})
	}
	var row UserChasePointAccount
	err := db.Where("user_id = ?", userID).First(&row).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &row, nil
}

func (m *ChasePointModel) EnsureAccountForUpdateWithTx(tx *gorm.DB, userID int64) (*UserChasePointAccount, error) {
	row, err := m.FindAccountByUserIDWithTx(tx, userID, true)
	if err != nil {
		return nil, err
	}
	if row != nil {
		return row, nil
	}
	created := &UserChasePointAccount{UserId: userID}
	if err := m.dbWith(tx).Clauses(clause.OnConflict{DoNothing: true}).Create(created).Error; err != nil {
		return nil, err
	}
	return m.FindAccountByUserIDWithTx(tx, userID, true)
}

func (m *ChasePointModel) SaveAccountWithTx(tx *gorm.DB, row *UserChasePointAccount) error {
	return m.dbWith(tx).Save(row).Error
}

func (m *ChasePointModel) FindWatermarkWithTx(tx *gorm.DB, userID int64, gameType int, seasonID int64, lock bool) (*UserChaseWatermark, error) {
	db := m.dbWith(tx)
	if lock {
		db = db.Clauses(clause.Locking{Strength: "UPDATE"})
	}
	var row UserChaseWatermark
	err := db.Where("user_id = ? AND game_type = ? AND season_id = ?", userID, gameType, seasonID).First(&row).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &row, nil
}

func (m *ChasePointModel) EnsureWatermarkForUpdateWithTx(tx *gorm.DB, userID int64, gameType int, seasonID int64, initialBaseline int) (*UserChaseWatermark, error) {
	row, err := m.FindWatermarkWithTx(tx, userID, gameType, seasonID, true)
	if err != nil {
		return nil, err
	}
	if row != nil {
		return row, nil
	}
	created := &UserChaseWatermark{
		UserId:         userID,
		GameType:       gameType,
		SeasonId:       seasonID,
		BaselineScore:  initialBaseline,
		WatermarkScore: initialBaseline,
	}
	if err := m.dbWith(tx).Clauses(clause.OnConflict{DoNothing: true}).Create(created).Error; err != nil {
		return nil, err
	}
	return m.FindWatermarkWithTx(tx, userID, gameType, seasonID, true)
}

func (m *ChasePointModel) SaveWatermarkWithTx(tx *gorm.DB, row *UserChaseWatermark) error {
	return m.dbWith(tx).Save(row).Error
}

func (m *ChasePointModel) ListWatermarksByUserAndSeason(userID, seasonID int64) (map[int]UserChaseWatermark, error) {
	var rows []UserChaseWatermark
	err := m.db.Where("user_id = ? AND season_id = ?", userID, seasonID).Find(&rows).Error
	if err != nil {
		return nil, err
	}
	result := make(map[int]UserChaseWatermark, len(rows))
	for _, r := range rows {
		result[r.GameType] = r
	}
	return result, nil
}

func (m *ChasePointModel) FindMatchGrantByUserAndMatch(userID, matchID int64) (*ChasePointMatchGrant, error) {
	return m.FindMatchGrantByUserAndMatchWithTx(nil, userID, matchID, false)
}

func (m *ChasePointModel) FindMatchGrantByUserAndMatchWithTx(tx *gorm.DB, userID, matchID int64, lock bool) (*ChasePointMatchGrant, error) {
	db := m.dbWith(tx)
	if lock {
		db = db.Clauses(clause.Locking{Strength: "UPDATE"})
	}
	var row ChasePointMatchGrant
	err := db.Where("user_id = ? AND match_id = ?", userID, matchID).First(&row).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &row, nil
}

func (m *ChasePointModel) CreateMatchGrantIfAbsentWithTx(tx *gorm.DB, row *ChasePointMatchGrant) (bool, error) {
	res := m.dbWith(tx).Clauses(clause.OnConflict{DoNothing: true}).Create(row)
	if res.Error != nil {
		return false, res.Error
	}
	return res.RowsAffected > 0, nil
}

func (m *ChasePointModel) SaveMatchGrantWithTx(tx *gorm.DB, row *ChasePointMatchGrant) error {
	return m.dbWith(tx).Save(row).Error
}

func (m *ChasePointModel) ListMatchGrantsByMatchForUpdateWithTx(tx *gorm.DB, matchID int64) ([]ChasePointMatchGrant, error) {
	var rows []ChasePointMatchGrant
	err := m.dbWith(tx).Clauses(clause.Locking{Strength: "UPDATE"}).
		Where("match_id = ?", matchID).
		Order("user_id ASC").
		Find(&rows).Error
	return rows, err
}

func (m *ChasePointModel) ListMatchGrantsByVoucherForUpdateWithTx(tx *gorm.DB, voucherID int64) ([]ChasePointMatchGrant, error) {
	var rows []ChasePointMatchGrant
	err := m.dbWith(tx).Clauses(clause.Locking{Strength: "UPDATE"}).
		Where("voucher_id = ?", voucherID).
		Order("id ASC").
		Find(&rows).Error
	return rows, err
}

func (m *ChasePointModel) ListMatchGrantsByVoucherIDs(voucherIDs []int64) ([]ChasePointMatchGrant, error) {
	if len(voucherIDs) == 0 {
		return nil, nil
	}
	var rows []ChasePointMatchGrant
	err := m.db.Where("voucher_id IN ?", voucherIDs).Order("id ASC").Find(&rows).Error
	return rows, err
}

func (m *ChasePointModel) ListMatchGrantsByUserAndMatchIDs(userID int64, matchIDs []int64) ([]ChasePointMatchGrant, error) {
	if len(matchIDs) == 0 {
		return nil, nil
	}
	var rows []ChasePointMatchGrant
	err := m.db.Where("user_id = ? AND match_id IN ?", userID, matchIDs).Find(&rows).Error
	return rows, err
}

func (m *ChasePointModel) ListExpiredPendingGrants(now time.Time, limit int) ([]ChasePointMatchGrant, error) {
	if limit <= 0 {
		limit = 100
	}
	var rows []ChasePointMatchGrant
	err := m.db.Where("status = ? AND upload_deadline_at IS NOT NULL AND upload_deadline_at <= ?", GrantStatusPendingVoucher, now).
		Order("upload_deadline_at ASC, id ASC").
		Limit(limit).
		Find(&rows).Error
	return rows, err
}

func (m *ChasePointModel) FindVoucherByID(voucherID int64) (*ChasePointVoucher, error) {
	return m.FindVoucherByIDWithTx(nil, voucherID, false)
}

func (m *ChasePointModel) FindVoucherByIDWithTx(tx *gorm.DB, voucherID int64, lock bool) (*ChasePointVoucher, error) {
	db := m.dbWith(tx)
	if lock {
		db = db.Clauses(clause.Locking{Strength: "UPDATE"})
	}
	var row ChasePointVoucher
	err := db.Where("id = ?", voucherID).First(&row).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &row, nil
}

func (m *ChasePointModel) CreateVoucherWithTx(tx *gorm.DB, row *ChasePointVoucher) error {
	return m.dbWith(tx).Create(row).Error
}

func (m *ChasePointModel) SaveVoucherWithTx(tx *gorm.DB, row *ChasePointVoucher) error {
	return m.dbWith(tx).Save(row).Error
}

func (m *ChasePointModel) ListReusableVouchers(userID int64, cutoff time.Time, venueID int64, venueName string, limit int) ([]ChasePointVoucher, error) {
	if limit <= 0 {
		limit = 20
	}
	q := m.db.Where("user_id = ? AND created_at >= ? AND status != ? AND images_purged_at IS NULL", userID, cutoff, VoucherStatusRejected)
	if venueID > 0 {
		q = q.Where("venue_id = ?", venueID)
	} else if trimmed := strings.TrimSpace(venueName); trimmed != "" {
		q = q.Where("LOWER(TRIM(venue_name)) = LOWER(?)", trimmed)
	}
	var rows []ChasePointVoucher
	err := q.Order("id DESC").
		Limit(limit).
		Find(&rows).Error
	return rows, err
}

func (m *ChasePointModel) CountDistinctUsersByOrderAndVenueWithTx(tx *gorm.DB, orderNo, venueName string, excludeUserID int64) (int64, error) {
	if orderNo == "" {
		return 0, nil
	}
	var count int64
	q := m.dbWith(tx).Model(&ChasePointVoucher{}).
		Where("order_no = ? AND venue_name = ? AND status != ?", orderNo, venueName, VoucherStatusRejected)
	if excludeUserID > 0 {
		q = q.Where("user_id != ?", excludeUserID)
	}
	err := q.Distinct("user_id").Count(&count).Error
	return count, err
}

type AdminVoucherListFilter struct {
	Status     string
	Suspicious *bool
	UserID     int64
	OrderNo    string
	Page       int
	PageSize   int
}

func (m *ChasePointModel) ListVouchersForAdmin(filter AdminVoucherListFilter) ([]ChasePointVoucher, int64, error) {
	if filter.Page < 1 {
		filter.Page = 1
	}
	if filter.PageSize <= 0 {
		filter.PageSize = 20
	}
	if filter.PageSize > 100 {
		filter.PageSize = 100
	}
	q := m.db.Model(&ChasePointVoucher{})
	if filter.Status != "" {
		q = q.Where("status = ?", filter.Status)
	}
	if filter.Suspicious != nil {
		q = q.Where("suspicious = ?", *filter.Suspicious)
	}
	if filter.UserID > 0 {
		q = q.Where("user_id = ?", filter.UserID)
	}
	if filter.OrderNo != "" {
		q = q.Where("order_no LIKE ?", "%"+filter.OrderNo+"%")
	}
	var total int64
	if err := q.Count(&total).Error; err != nil {
		return nil, 0, err
	}
	var rows []ChasePointVoucher
	order := "created_at DESC, id DESC"
	if filter.Status == VoucherStatusPending {
		order = "created_at ASC, id ASC"
	}
	err := q.Order(order).Offset((filter.Page - 1) * filter.PageSize).Limit(filter.PageSize).Find(&rows).Error
	return rows, total, err
}

func (m *ChasePointModel) ListVouchersToPurgeImages(cutoff time.Time, limit int) ([]ChasePointVoucher, error) {
	if limit <= 0 {
		limit = 100
	}
	var rows []ChasePointVoucher
	err := m.db.Where("status != ? AND reviewed_at IS NOT NULL AND reviewed_at <= ? AND images_purged_at IS NULL",
		VoucherStatusPending, cutoff).
		Order("reviewed_at ASC, id ASC").
		Limit(limit).
		Find(&rows).Error
	return rows, err
}

func (m *ChasePointModel) PurgeVoucherImagesWithTx(tx *gorm.DB, voucherID int64, purgedAt time.Time) error {
	return m.dbWith(tx).Model(&ChasePointVoucher{}).
		Where("id = ? AND images_purged_at IS NULL", voucherID).
		Updates(map[string]any{
			"image_urls_json":  "[]",
			"images_purged_at": purgedAt,
		}).Error
}

func (m *ChasePointModel) CreateLogIfAbsentWithTx(tx *gorm.DB, row *UserChasePointLog) (bool, error) {
	res := m.dbWith(tx).Clauses(clause.OnConflict{DoNothing: true}).Create(row)
	if res.Error != nil {
		return false, res.Error
	}
	return res.RowsAffected > 0, nil
}

func (m *ChasePointModel) ListLogs(userID int64, page, pageSize int) ([]UserChasePointLog, int64, error) {
	if page < 1 {
		page = 1
	}
	if pageSize <= 0 {
		pageSize = 20
	}
	if pageSize > 100 {
		pageSize = 100
	}
	q := m.db.Model(&UserChasePointLog{}).Where("user_id = ?", userID)
	var total int64
	if err := q.Count(&total).Error; err != nil {
		return nil, 0, err
	}
	var rows []UserChasePointLog
	err := q.Order("id DESC").Offset((page - 1) * pageSize).Limit(pageSize).Find(&rows).Error
	return rows, total, err
}

func (m *ChasePointModel) FindRedemptionByRequestNoWithTx(tx *gorm.DB, requestNo string) (*ChasePointRedemption, error) {
	var row ChasePointRedemption
	err := m.dbWith(tx).Where("request_no = ?", requestNo).First(&row).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &row, nil
}

func (m *ChasePointModel) CreateRedemptionWithTx(tx *gorm.DB, row *ChasePointRedemption) error {
	return m.dbWith(tx).Create(row).Error
}

func (m *ChasePointModel) ListRedemptions(userID int64, page, pageSize int) ([]ChasePointRedemption, int64, error) {
	if page < 1 {
		page = 1
	}
	if pageSize <= 0 {
		pageSize = 20
	}
	if pageSize > 100 {
		pageSize = 100
	}
	q := m.db.Model(&ChasePointRedemption{}).Where("user_id = ?", userID)
	var total int64
	if err := q.Count(&total).Error; err != nil {
		return nil, 0, err
	}
	var rows []ChasePointRedemption
	err := q.Order("id DESC").Offset((page - 1) * pageSize).Limit(pageSize).Find(&rows).Error
	return rows, total, err
}

type ChasePointsDailyStats struct {
	PendingIssued    int64
	ApprovedIssued   int64
	InvalidatedTotal int64
	RedeemedPoints   int64
}

func (m *ChasePointModel) AggregateDailyStats(bizDate string) (ChasePointsDailyStats, error) {
	var stats ChasePointsDailyStats
	if err := m.db.Model(&UserChasePointLog{}).
		Where("biz_date = ? AND biz_type = ?", bizDate, ChaseLogBizMatchPending).
		Select("COALESCE(SUM(pending_change), 0)").
		Scan(&stats.PendingIssued).Error; err != nil {
		return stats, err
	}
	if err := m.db.Model(&UserChasePointLog{}).
		Where("biz_date = ? AND biz_type IN ?", bizDate, []string{ChaseLogBizVoucherApprove, ChaseLogBizSeasonQualified, ChaseLogBizSeasonRank}).
		Select("COALESCE(SUM(available_change), 0)").
		Scan(&stats.ApprovedIssued).Error; err != nil {
		return stats, err
	}
	if err := m.db.Model(&UserChasePointLog{}).
		Where("biz_date = ? AND biz_type IN ?", bizDate, []string{ChaseLogBizVoucherReject, ChaseLogBizVoucherExpire}).
		Select("COALESCE(SUM(-pending_change), 0)").
		Scan(&stats.InvalidatedTotal).Error; err != nil {
		return stats, err
	}
	if err := m.db.Model(&ChasePointRedemption{}).
		Where("biz_date = ?", bizDate).
		Select("COALESCE(SUM(points_cost), 0)").
		Scan(&stats.RedeemedPoints).Error; err != nil {
		return stats, err
	}
	return stats, nil
}

func (m *ChasePointModel) SumCirculatingBalances() (availableTotal int64, pendingTotal int64, err error) {
	type totals struct {
		Available int64
		Pending   int64
	}
	var row totals
	err = m.db.Model(&UserChasePointAccount{}).
		Select("COALESCE(SUM(available_points), 0) AS available, COALESCE(SUM(pending_points), 0) AS pending").
		Scan(&row).Error
	return row.Available, row.Pending, err
}

type OrderReuseRiskRow struct {
	OrderNo    string
	VenueName  string
	ReuseCount int64
	UserCount  int64
}

func (m *ChasePointModel) ListReusedOrders(limit int) ([]OrderReuseRiskRow, error) {
	if limit <= 0 {
		limit = 20
	}
	var rows []OrderReuseRiskRow
	err := m.db.Model(&ChasePointVoucher{}).
		Select("order_no, venue_name, COUNT(*) AS reuse_count, COUNT(DISTINCT user_id) AS user_count").
		Where("order_no != ''").
		Group("order_no, venue_name").
		Having("COUNT(*) > 1 OR COUNT(DISTINCT user_id) > 1").
		Order("user_count DESC, reuse_count DESC").
		Limit(limit).
		Scan(&rows).Error
	return rows, err
}
