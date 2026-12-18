package logic

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/url"
	"strings"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/ranking"
	"chasing_points/internal/svc"

	"gorm.io/gorm"
)

type MatchVitalityAndChaseInput struct {
	Match                     *model.Match
	Player1Id                 int64
	Player2Id                 int64
	Player1Won                bool
	Rated                     bool
	Player1BeforeScore        int
	Player1AfterScore         int
	Player1BeforeRatedMatches int
	Player2BeforeScore        int
	Player2AfterScore         int
	Player2BeforeRatedMatches int
	CompletedAt               time.Time
}

// ComputeLiveGrantStatus 纯读计算展示状态：若已过上传截止时刻但 Worker 尚未批量处理，对外展示 expired。
func ComputeLiveGrantStatus(grant *model.ChasePointMatchGrant, now time.Time) string {
	if grant == nil {
		return model.GrantStatusNone
	}
	if grant.Status == model.GrantStatusPendingVoucher && grant.UploadDeadlineAt != nil && !now.Before(*grant.UploadDeadlineAt) {
		return model.GrantStatusExpired
	}
	return grant.Status
}

// ResolveMatchSeasonIDWithTx 按对局完成时间解析所属赛季 ID，无匹配赛季时返回 0。
func ResolveMatchSeasonIDWithTx(tx *gorm.DB, svcCtx *svc.ServiceContext, at time.Time) (int64, error) {
	if svcCtx == nil || svcCtx.SeasonModel == nil || at.IsZero() {
		return 0, nil
	}
	loc := BizLocation(svcCtx)
	season, err := svcCtx.SeasonModel.FindByEffectiveTimeInLocationWithTx(tx, at, loc)
	if err != nil || season == nil {
		return 0, err
	}
	return season.Id, nil
}

// SettleMatchVitalityAndChasePointsWithTx 在排位结算同一事务内写入双方活力消耗与追分值发放。
func SettleMatchVitalityAndChasePointsWithTx(tx *gorm.DB, svcCtx *svc.ServiceContext, in MatchVitalityAndChaseInput) error {
	if tx == nil || svcCtx == nil || in.Match == nil || svcCtx.VitalityModel == nil || svcCtx.ChasePointModel == nil {
		return nil
	}
	if in.Player1Id <= 0 || in.Player2Id <= 0 || in.Player1Id == in.Player2Id {
		return nil
	}
	completedAt := in.CompletedAt
	if completedAt.IsZero() {
		completedAt = time.Now()
	}
	seasonID, err := ResolveMatchSeasonIDWithTx(tx, svcCtx, completedAt)
	if err != nil {
		return err
	}
	_, cfg, err := NewVitalityChaseConfigService(svcCtx).GetConfigWithTx(tx)
	if err != nil {
		return err
	}
	bizDate := BizDateAt(svcCtx, completedAt)

	loserID, loserBeforeRated := in.Player2Id, in.Player2BeforeRatedMatches
	if !in.Player1Won {
		loserID, loserBeforeRated = in.Player1Id, in.Player1BeforeRatedMatches
	}
	loserVitalityChange, loserVitalityReason, err := DeductVitalityOnMatchLossWithTx(tx, svcCtx, loserID, in.Match.Id, loserBeforeRated, in.Rated, completedAt)
	if err != nil {
		return err
	}

	type sideSpec struct {
		userID            int64
		oppID             int64
		beforeScore       int
		afterScore        int
		beforeRated       int
		oppBeforeRated    int
		vitalityChange    int
		vitalityReason    string
	}
	p1VitalityChange, p1VitalityReason := 0, "winner"
	p2VitalityChange, p2VitalityReason := 0, "winner"
	if !in.Rated {
		p1VitalityReason = model.GrantReasonNotRated
		p2VitalityReason = model.GrantReasonNotRated
	} else if !in.Player1Won {
		p1VitalityChange, p1VitalityReason = loserVitalityChange, loserVitalityReason
	} else {
		p2VitalityChange, p2VitalityReason = loserVitalityChange, loserVitalityReason
	}

	sides := []sideSpec{
		{
			userID:         in.Player1Id,
			oppID:          in.Player2Id,
			beforeScore:    in.Player1BeforeScore,
			afterScore:     in.Player1AfterScore,
			beforeRated:    in.Player1BeforeRatedMatches,
			oppBeforeRated: in.Player2BeforeRatedMatches,
			vitalityChange: p1VitalityChange,
			vitalityReason: p1VitalityReason,
		},
		{
			userID:         in.Player2Id,
			oppID:          in.Player1Id,
			beforeScore:    in.Player2BeforeScore,
			afterScore:     in.Player2AfterScore,
			beforeRated:    in.Player2BeforeRatedMatches,
			oppBeforeRated: in.Player1BeforeRatedMatches,
			vitalityChange: p2VitalityChange,
			vitalityReason: p2VitalityReason,
		},
	}

	chaseActive := ChasePointsActiveAt(cfg, completedAt)
	deadlineHours := max(cfg.VoucherUploadDeadlineHours, 1)

	for _, side := range sides {
		existing, err := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatchWithTx(tx, side.userID, in.Match.Id, true)
		if err != nil {
			return err
		}
		if existing != nil {
			continue
		}

		grant := &model.ChasePointMatchGrant{
			UserId:           side.userID,
			MatchId:          in.Match.Id,
			OpponentUserId:   side.oppID,
			GameType:         in.Match.GameType,
			SeasonId:         seasonID,
			VitalityChange:   side.vitalityChange,
			VitalityReason:   side.vitalityReason,
			Status:           model.GrantStatusNone,
			MatchCompletedAt: completedAt,
			BizDate:          bizDate,
		}

		switch {
		case !chaseActive:
			grant.ReasonCode = model.GrantReasonFeatureOff
		case !in.Rated:
			grant.ReasonCode = model.GrantReasonNotRated
		case side.beforeRated < ranking.PlacementMatches:
			grant.ReasonCode = model.GrantReasonInPlacement
		case side.oppBeforeRated < ranking.PlacementMatches:
			grant.ReasonCode = model.GrantReasonOpponentInPlacement
		default:
			baseline := max(ranking.InitialRating, side.beforeScore)
			wm, err := svcCtx.ChasePointModel.EnsureWatermarkForUpdateWithTx(tx, side.userID, in.Match.GameType, seasonID, baseline)
			if err != nil {
				return err
			}
			grant.ChaseLineBefore = wm.WatermarkScore
			grant.ChaseLineAfter = wm.WatermarkScore
			if side.afterScore > wm.WatermarkScore {
				account, err := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, side.userID)
				if err != nil {
					return err
				}
				// 即使账户冻结，追分线也照常抬升，防止解冻后补领差额。
				wm.WatermarkScore = side.afterScore
				if err := svcCtx.ChasePointModel.SaveWatermarkWithTx(tx, wm); err != nil {
					return err
				}
				grant.ChaseLineAfter = side.afterScore
				if account.Frozen {
					grant.ReasonCode = model.GrantReasonFrozen
				} else {
					delta := side.afterScore - grant.ChaseLineBefore
					deadline := completedAt.Add(time.Duration(deadlineHours) * time.Hour)
					grant.Points = delta
					grant.Status = model.GrantStatusPendingVoucher
					grant.UploadDeadlineAt = &deadline

					newPending := account.PendingPoints + delta
					inserted, err := svcCtx.ChasePointModel.CreateLogIfAbsentWithTx(tx, &model.UserChasePointLog{
						UserId:         side.userID,
						BizType:        model.ChaseLogBizMatchPending,
						BizId:          fmt.Sprintf("match:%d", in.Match.Id),
						PendingChange:  delta,
						AvailableAfter: account.AvailablePoints,
						PendingAfter:   newPending,
						MatchId:        in.Match.Id,
						SeasonId:       seasonID,
						Remark:         "排位刷新赛季最高，待上传开台凭证",
						BizDate:        bizDate,
					})
					if err != nil {
						return err
					}
					if inserted {
						account.PendingPoints = newPending
						if err := svcCtx.ChasePointModel.SaveAccountWithTx(tx, account); err != nil {
							return err
						}
					}
				}
			} else {
				grant.ReasonCode = model.GrantReasonNotNewHigh
			}
		}

		if _, err := svcCtx.ChasePointModel.CreateMatchGrantIfAbsentWithTx(tx, grant); err != nil {
			return err
		}
	}
	return nil
}

type SubmitChaseVoucherInput struct {
	MatchId        int64
	ReuseVoucherId int64
	VenueId        int64
	VenueName      string
	OrderNo        string
	OrderStartAt   string
	OrderEndAt     string
	ImageURLs      []string
}

type SubmitChaseVoucherResult struct {
	Success    bool
	Message    string
	VoucherId  int64
	Status     string
	Suspicious bool
}

const VoucherReuseWindow = 6 * time.Hour

// MatchesVoucherVenue 校验候选凭证是否属于目标球馆（未传目标球馆信息时默认放行）。
func MatchesVoucherVenue(v *model.ChasePointVoucher, targetVenueID int64, targetVenueName string) bool {
	if targetVenueID > 0 {
		return v != nil && v.VenueId > 0 && v.VenueId == targetVenueID
	}
	trimmed := strings.TrimSpace(targetVenueName)
	if trimmed != "" {
		return v != nil && strings.TrimSpace(v.VenueName) != "" && strings.EqualFold(strings.TrimSpace(v.VenueName), trimmed)
	}
	return true
}

// IsVoucherWithinReuseWindow 校验复用凭证是否在 6 小时时间窗内（同时校验上传创建时间与对局时间间隔）。
func IsVoucherWithinReuseWindow(grant *model.ChasePointMatchGrant, orig *model.ChasePointVoucher, origGrant *model.ChasePointMatchGrant, now time.Time) bool {
	if grant == nil || orig == nil {
		return false
	}
	if orig.CreatedAt.IsZero() || orig.CreatedAt.Before(now.Add(-VoucherReuseWindow)) {
		return false
	}
	refTime := orig.CreatedAt
	if origGrant != nil && !origGrant.MatchCompletedAt.IsZero() {
		refTime = origGrant.MatchCompletedAt
	}
	if grant.MatchCompletedAt.IsZero() {
		return true
	}
	diff := grant.MatchCompletedAt.Sub(refTime)
	if diff < 0 {
		diff = -diff
	}
	return diff <= VoucherReuseWindow
}

func restoreRejectedPendingOnResubmitWithTx(tx *gorm.DB, svcCtx *svc.ServiceContext, grant *model.ChasePointMatchGrant, voucherID int64, now time.Time) error {
	if grant == nil || grant.Points <= 0 {
		return nil
	}
	account, err := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, grant.UserId)
	if err != nil {
		return err
	}
	newPending := account.PendingPoints + grant.Points
	inserted, err := svcCtx.ChasePointModel.CreateLogIfAbsentWithTx(tx, &model.UserChasePointLog{
		UserId:         grant.UserId,
		BizType:        model.ChaseLogBizVoucherResubmit,
		BizId:          fmt.Sprintf("grant:%d:voucher:%d", grant.Id, voucherID),
		PendingChange:  grant.Points,
		AvailableAfter: account.AvailablePoints,
		PendingAfter:   newPending,
		MatchId:        grant.MatchId,
		SeasonId:       grant.SeasonId,
		Remark:         "驳回后重新提交开台凭证",
		BizDate:        BizDateAt(svcCtx, now),
	})
	if err != nil {
		return err
	}
	if inserted {
		account.PendingPoints = newPending
		if err := svcCtx.ChasePointModel.SaveAccountWithTx(tx, account); err != nil {
			return err
		}
	}
	return nil
}

func SubmitChaseVoucher(ctx context.Context, svcCtx *svc.ServiceContext, userID int64, in SubmitChaseVoucherInput, now time.Time) (SubmitChaseVoucherResult, error) {
	if svcCtx == nil || svcCtx.DB == nil || svcCtx.ChasePointModel == nil {
		return SubmitChaseVoucherResult{}, errors.New("chase points service unavailable")
	}
	if now.IsZero() {
		now = time.Now()
	}
	venueName := strings.TrimSpace(in.VenueName)
	orderNo := strings.TrimSpace(in.OrderNo)

	loc := BizLocation(svcCtx)
	var orderStartAt, orderEndAt *time.Time
	if strings.TrimSpace(in.OrderStartAt) != "" {
		t, err := parseFlexibleTime(in.OrderStartAt, loc)
		if err != nil {
			return SubmitChaseVoucherResult{Success: false, Message: "订单开始时间格式错误"}, nil
		}
		orderStartAt = &t
	}
	if strings.TrimSpace(in.OrderEndAt) != "" {
		t, err := parseFlexibleTime(in.OrderEndAt, loc)
		if err != nil {
			return SubmitChaseVoucherResult{Success: false, Message: "订单结束时间格式错误"}, nil
		}
		orderEndAt = &t
	}

	var matchRow *model.Match
	if svcCtx.MatchModel != nil {
		matchRow, _ = svcCtx.MatchModel.FindById(in.MatchId)
	}

	var result SubmitChaseVoucherResult
	err := svcCtx.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if svcCtx.UserModel != nil {
			if err := svcCtx.UserModel.LockUsersForUpdate(tx, []int64{userID}); err != nil {
				return err
			}
		}
		grant, err := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatchWithTx(tx, userID, in.MatchId, true)
		if err != nil {
			return err
		}
		if grant == nil || grant.Points <= 0 {
			result = SubmitChaseVoucherResult{Success: false, Message: "该对局没有待核验追分值"}
			return nil
		}
		if grant.Status == model.GrantStatusPendingReview || grant.Status == model.GrantStatusApproved {
			result = SubmitChaseVoucherResult{Success: true, Message: "凭证已提交，请等待或查看审核结果", VoucherId: grant.VoucherId, Status: grant.Status}
			return nil
		}
		wasRejected := grant.Status == model.GrantStatusRejected
		if grant.Status != model.GrantStatusPendingVoucher && !wasRejected {
			result = SubmitChaseVoucherResult{Success: false, Message: "该对局追分值当前状态不可提交凭证"}
			return nil
		}
		if grant.UploadDeadlineAt != nil && !now.Before(*grant.UploadDeadlineAt) {
			if !wasRejected {
				if err := expireGrantInTx(tx, svcCtx, grant, now); err != nil {
					return err
				}
				result = SubmitChaseVoucherResult{Success: false, Message: "已超过 48 小时上传期限，该笔追分值已作废", Status: model.GrantStatusExpired}
			} else {
				result = SubmitChaseVoucherResult{Success: false, Message: "已超过 48 小时上传期限，无法重新提交", Status: model.GrantStatusRejected}
			}
			return nil
		}

		if in.ReuseVoucherId > 0 {
			orig, err := svcCtx.ChasePointModel.FindVoucherByIDWithTx(tx, in.ReuseVoucherId, true)
			if err != nil {
				return err
			}
			if orig == nil || orig.UserId != userID || orig.MatchId == grant.MatchId || orig.Status == model.VoucherStatusRejected || orig.ImagesPurgedAt != nil {
				result = SubmitChaseVoucherResult{Success: false, Message: "指定的凭证不可复用"}
				return nil
			}
			var origGrant *model.ChasePointMatchGrant
			if orig.MatchId > 0 {
				origGrant, err = svcCtx.ChasePointModel.FindMatchGrantByUserAndMatchWithTx(tx, userID, orig.MatchId, false)
				if err != nil {
					return err
				}
			}
			if !IsVoucherWithinReuseWindow(grant, orig, origGrant, now) {
				result = SubmitChaseVoucherResult{Success: false, Message: "凭证已超过 6 小时复用时限，请重新上传开台凭证"}
				return nil
			}
			if !MatchesVoucherVenue(orig, in.VenueId, venueName) {
				result = SubmitChaseVoucherResult{Success: false, Message: "跨场馆凭证不可复用，请上传当前球馆开台凭证"}
				return nil
			}
			if orig.Status == model.VoucherStatusPending {
				if wasRejected {
					if err := restoreRejectedPendingOnResubmitWithTx(tx, svcCtx, grant, orig.Id, now); err != nil {
						return err
					}
				}
				grant.VoucherId = orig.Id
				grant.Status = model.GrantStatusPendingReview
				grant.RejectReason = ""
				grant.ReviewedBy = 0
				grant.ReviewedAt = nil
				if err := svcCtx.ChasePointModel.SaveMatchGrantWithTx(tx, grant); err != nil {
					return err
				}
				result = SubmitChaseVoucherResult{
					Success:    true,
					Message:    "已关联 6 小时内同场馆待审核凭证",
					VoucherId:  orig.Id,
					Status:     model.GrantStatusPendingReview,
					Suspicious: orig.Suspicious,
				}
				return nil
			}
			// 已通过凭证复用时复制其内容建立新待审记录，保证同馆 6 小时复核可控。
			venueName = orig.VenueName
			orderNo = orig.OrderNo
			orderStartAt = orig.OrderStartAt
			orderEndAt = orig.OrderEndAt
			in.VenueId = orig.VenueId
			_ = json.Unmarshal([]byte(orig.ImageURLsJSON), &in.ImageURLs)
		}

		cleanImages, imgErr := normalizeVoucherImages(svcCtx, in.ImageURLs)
		if imgErr != nil {
			result = SubmitChaseVoucherResult{Success: false, Message: imgErr.Error()}
			return nil
		}

		suspiciousReasons := make([]string, 0, 2)
		if orderNo != "" {
			otherUsers, err := svcCtx.ChasePointModel.CountDistinctUsersByOrderAndVenueWithTx(tx, orderNo, venueName, userID)
			if err != nil {
				return err
			}
			if otherUsers >= 2 {
				suspiciousReasons = append(suspiciousReasons, "duplicate_order_over_2_users")
			}
		}
		if hasOrderTimeMismatch(matchRow, grant.MatchCompletedAt, orderStartAt, orderEndAt) {
			suspiciousReasons = append(suspiciousReasons, "order_time_mismatch")
		}

		rawImages, _ := json.Marshal(cleanImages)
		voucher := &model.ChasePointVoucher{
			UserId:            userID,
			MatchId:           in.MatchId,
			BizDate:           grant.BizDate,
			VenueId:           in.VenueId,
			VenueName:         venueName,
			OrderNo:           orderNo,
			OrderStartAt:      orderStartAt,
			OrderEndAt:        orderEndAt,
			ImageURLsJSON:     string(rawImages),
			Status:            model.VoucherStatusPending,
			Suspicious:        len(suspiciousReasons) > 0,
			SuspiciousReasons: strings.Join(suspiciousReasons, ","),
		}
		if err := svcCtx.ChasePointModel.CreateVoucherWithTx(tx, voucher); err != nil {
			return err
		}
		if wasRejected {
			if err := restoreRejectedPendingOnResubmitWithTx(tx, svcCtx, grant, voucher.Id, now); err != nil {
				return err
			}
		}
		grant.VoucherId = voucher.Id
		grant.Status = model.GrantStatusPendingReview
		grant.RejectReason = ""
		grant.ReviewedBy = 0
		grant.ReviewedAt = nil
		if err := svcCtx.ChasePointModel.SaveMatchGrantWithTx(tx, grant); err != nil {
			return err
		}
		result = SubmitChaseVoucherResult{
			Success:    true,
			Message:    "开台凭证已提交，预计 24 小时内完成核验",
			VoucherId:  voucher.Id,
			Status:     model.GrantStatusPendingReview,
			Suspicious: voucher.Suspicious,
		}
		return nil
	})
	return result, err
}

func normalizeVoucherImages(svcCtx *svc.ServiceContext, urls []string) ([]string, error) {
	cleaned := make([]string, 0, len(urls))
	for _, raw := range urls {
		trimmed := strings.TrimSpace(raw)
		if trimmed == "" {
			continue
		}
		parsed, err := url.Parse(trimmed)
		if err != nil || (parsed.Scheme != "http" && parsed.Scheme != "https") {
			return nil, errors.New("凭证图片地址不合法")
		}
		if svcCtx != nil && svcCtx.QiniuUploadService != nil && svcCtx.QiniuUploadService.Enabled() {
			if !svcCtx.QiniuUploadService.IsManagedPublicURL(trimmed) {
				return nil, errors.New("请上传本站凭证图片")
			}
		}
		cleaned = append(cleaned, trimmed)
	}
	if len(cleaned) == 0 || len(cleaned) > 3 {
		return nil, errors.New("请上传 1 到 3 张开台订单截图")
	}
	return cleaned, nil
}

func hasOrderTimeMismatch(match *model.Match, completedAt time.Time, orderStart, orderEnd *time.Time) bool {
	if orderStart == nil && orderEnd == nil {
		return false
	}
	matchStart := completedAt.Add(-2 * time.Hour)
	if match != nil && !match.MatchTime.IsZero() {
		matchStart = match.MatchTime
	}
	// 允许前后 30 分钟误差（提前开台或延迟结账）。
	windowStart := matchStart.Add(-30 * time.Minute)
	windowEnd := completedAt.Add(30 * time.Minute)
	if orderStart != nil && orderStart.After(windowEnd) {
		return true
	}
	if orderEnd != nil && orderEnd.Before(windowStart) {
		return true
	}
	return false
}

func parseFlexibleTime(raw string, loc *time.Location) (time.Time, error) {
	trimmed := strings.TrimSpace(raw)
	if t, err := ParseInstant(trimmed); err == nil {
		return t, nil
	}
	if t, err := time.ParseInLocation("2006-01-02 15:04:05", trimmed, loc); err == nil {
		return t, nil
	}
	return time.ParseInLocation("2006-01-02 15:04", trimmed, loc)
}

func expireGrantInTx(tx *gorm.DB, svcCtx *svc.ServiceContext, grant *model.ChasePointMatchGrant, now time.Time) error {
	if grant.Status != model.GrantStatusPendingVoucher {
		return nil
	}
	account, err := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, grant.UserId)
	if err != nil {
		return err
	}
	newPending := max(account.PendingPoints-grant.Points, 0)
	inserted, err := svcCtx.ChasePointModel.CreateLogIfAbsentWithTx(tx, &model.UserChasePointLog{
		UserId:         grant.UserId,
		BizType:        model.ChaseLogBizVoucherExpire,
		BizId:          fmt.Sprintf("grant:%d", grant.Id),
		PendingChange:  -grant.Points,
		AvailableAfter: account.AvailablePoints,
		PendingAfter:   newPending,
		MatchId:        grant.MatchId,
		SeasonId:       grant.SeasonId,
		Remark:         "超过 48 小时未上传凭证，追分值作废",
		BizDate:        BizDateAt(svcCtx, now),
	})
	if err != nil {
		return err
	}
	if inserted {
		account.PendingPoints = newPending
		if err := svcCtx.ChasePointModel.SaveAccountWithTx(tx, account); err != nil {
			return err
		}
	}
	grant.Status = model.GrantStatusExpired
	grant.RejectReason = "超时未上传凭证"
	return svcCtx.ChasePointModel.SaveMatchGrantWithTx(tx, grant)
}

func ReviewChaseVoucher(ctx context.Context, svcCtx *svc.ServiceContext, adminID, voucherID int64, action, rejectReason string, now time.Time) (string, error) {
	if svcCtx == nil || svcCtx.DB == nil || svcCtx.ChasePointModel == nil {
		return "", errors.New("chase points service unavailable")
	}
	if now.IsZero() {
		now = time.Now()
	}
	trimmedAction := strings.TrimSpace(action)
	trimmedReason := strings.TrimSpace(rejectReason)
	if trimmedAction != "approve" && trimmedAction != "reject" {
		return "", errors.New("审核动作必须为 approve 或 reject")
	}
	if trimmedAction == "reject" && trimmedReason == "" {
		return "", errors.New("驳回必须填写原因")
	}
	bizDate := BizDateAt(svcCtx, now)

	err := svcCtx.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		voucher, err := svcCtx.ChasePointModel.FindVoucherByIDWithTx(tx, voucherID, true)
		if err != nil {
			return err
		}
		if voucher == nil {
			return errors.New("核验凭证不存在")
		}
		if voucher.Status != model.VoucherStatusPending {
			return errors.New("该凭证已审核完成")
		}
		grants, err := svcCtx.ChasePointModel.ListMatchGrantsByVoucherForUpdateWithTx(tx, voucherID)
		if err != nil {
			return err
		}
		account, err := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, voucher.UserId)
		if err != nil {
			return err
		}

		for i := range grants {
			g := &grants[i]
			if g.Status != model.GrantStatusPendingReview {
				continue
			}
			if trimmedAction == "approve" {
				newAvail := account.AvailablePoints + g.Points
				newPending := max(account.PendingPoints-g.Points, 0)
				inserted, err := svcCtx.ChasePointModel.CreateLogIfAbsentWithTx(tx, &model.UserChasePointLog{
					UserId:          g.UserId,
					BizType:         model.ChaseLogBizVoucherApprove,
					BizId:           fmt.Sprintf("grant:%d", g.Id),
					AvailableChange: g.Points,
					PendingChange:   -g.Points,
					AvailableAfter:  newAvail,
					PendingAfter:    newPending,
					MatchId:         g.MatchId,
					SeasonId:        g.SeasonId,
					OperatorId:      adminID,
					Remark:          "开台凭证核验通过入账",
					BizDate:         bizDate,
				})
				if err != nil {
					return err
				}
				if inserted {
					account.AvailablePoints = newAvail
					account.PendingPoints = newPending
				}
				g.Status = model.GrantStatusApproved
			} else {
				newPending := max(account.PendingPoints-g.Points, 0)
				inserted, err := svcCtx.ChasePointModel.CreateLogIfAbsentWithTx(tx, &model.UserChasePointLog{
					UserId:         g.UserId,
					BizType:        model.ChaseLogBizVoucherReject,
					BizId:          fmt.Sprintf("grant:%d:voucher:%d", g.Id, voucher.Id),
					PendingChange:  -g.Points,
					AvailableAfter: account.AvailablePoints,
					PendingAfter:   newPending,
					MatchId:        g.MatchId,
					SeasonId:       g.SeasonId,
					OperatorId:     adminID,
					Remark:         "开台凭证驳回：" + trimmedReason,
					BizDate:        bizDate,
				})
				if err != nil {
					return err
				}
				if inserted {
					account.PendingPoints = newPending
				}
				g.Status = model.GrantStatusRejected
				g.RejectReason = trimmedReason
			}
			g.ReviewedBy = adminID
			g.ReviewedAt = &now
			if err := svcCtx.ChasePointModel.SaveMatchGrantWithTx(tx, g); err != nil {
				return err
			}
		}

		if err := svcCtx.ChasePointModel.SaveAccountWithTx(tx, account); err != nil {
			return err
		}
		if trimmedAction == "approve" {
			voucher.Status = model.VoucherStatusApproved
		} else {
			voucher.Status = model.VoucherStatusRejected
			voucher.RejectReason = trimmedReason
		}
		voucher.ReviewedBy = adminID
		voucher.ReviewedAt = &now
		return svcCtx.ChasePointModel.SaveVoucherWithTx(tx, voucher)
	})
	if err != nil {
		return "", err
	}
	if trimmedAction == "approve" {
		return "核验已通过，追分值已入账", nil
	}
	return "核验已驳回，用户可在上传期限内重新提交", nil
}

type RedeemChasePointsResult struct {
	Success            bool
	Message            string
	RedemptionId       int64
	PointsCost         int
	MemberDays         int
	AvailableAfter     int
	MemberExpiresAfter string
}

func RedeemChasePoints(ctx context.Context, svcCtx *svc.ServiceContext, userID int64, tierCode, requestNo string, now time.Time) (RedeemChasePointsResult, error) {
	if svcCtx == nil || svcCtx.DB == nil || svcCtx.ChasePointModel == nil || svcCtx.UserModel == nil {
		return RedeemChasePointsResult{}, errors.New("chase points service unavailable")
	}
	if now.IsZero() {
		now = time.Now()
	}
	reqNo := strings.TrimSpace(requestNo)
	if reqNo == "" {
		return RedeemChasePointsResult{Success: false, Message: "缺少幂等请求号"}, nil
	}
	code := strings.TrimSpace(tierCode)
	_, cfg, err := NewVitalityChaseConfigService(svcCtx).GetConfig()
	if err != nil {
		return RedeemChasePointsResult{}, err
	}
	var targetTier *model.ChasePointRedeemTier
	for i := range cfg.RedeemTiers {
		if cfg.RedeemTiers[i].Code == code && cfg.RedeemTiers[i].Enabled {
			targetTier = &cfg.RedeemTiers[i]
			break
		}
	}
	if targetTier == nil {
		return RedeemChasePointsResult{Success: false, Message: "兑换档位不存在或已下线"}, nil
	}

	var result RedeemChasePointsResult
	bizDate := BizDateAt(svcCtx, now)

	err = svcCtx.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := svcCtx.UserModel.LockUsersForUpdate(tx, []int64{userID}); err != nil {
			return err
		}
		existing, err := svcCtx.ChasePointModel.FindRedemptionByRequestNoWithTx(tx, reqNo)
		if err != nil {
			return err
		}
		if existing != nil {
			if existing.UserId != userID {
				result = RedeemChasePointsResult{Success: false, Message: "请求号冲突"}
				return nil
			}
			account, _ := svcCtx.ChasePointModel.FindAccountByUserIDWithTx(tx, userID, false)
			avail := 0
			if account != nil {
				avail = account.AvailablePoints
			}
			result = RedeemChasePointsResult{
				Success:            true,
				Message:            "兑换成功",
				RedemptionId:       existing.Id,
				PointsCost:         existing.PointsCost,
				MemberDays:         existing.MemberDays,
				AvailableAfter:     avail,
				MemberExpiresAfter: FormatInstant(existing.MemberExpiresAfter),
			}
			return nil
		}

		account, err := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, userID)
		if err != nil {
			return err
		}
		if account.Frozen {
			result = RedeemChasePointsResult{Success: false, Message: "账户已被冻结，暂不可兑换"}
			return nil
		}
		if account.AvailablePoints < 0 || account.AvailablePoints < targetTier.PointsCost {
			result = RedeemChasePointsResult{Success: false, Message: "可用追分值不足"}
			return nil
		}

		beforeExp, afterExp, err := ExtendMemberDaysWithTx(tx, svcCtx, userID, targetTier.MemberDays, now)
		if err != nil {
			return err
		}
		account.AvailablePoints -= targetTier.PointsCost
		if err := svcCtx.ChasePointModel.SaveAccountWithTx(tx, account); err != nil {
			return err
		}
		redemption := &model.ChasePointRedemption{
			RequestNo:           reqNo,
			UserId:              userID,
			TierCode:            targetTier.Code,
			TierName:            targetTier.Name,
			PointsCost:          targetTier.PointsCost,
			MemberDays:          targetTier.MemberDays,
			MemberExpiresBefore: beforeExp,
			MemberExpiresAfter:  afterExp,
			BizDate:             bizDate,
		}
		if err := svcCtx.ChasePointModel.CreateRedemptionWithTx(tx, redemption); err != nil {
			return err
		}
		if _, err := svcCtx.ChasePointModel.CreateLogIfAbsentWithTx(tx, &model.UserChasePointLog{
			UserId:          userID,
			BizType:         model.ChaseLogBizRedeemMember,
			BizId:           "req:" + reqNo,
			AvailableChange: -targetTier.PointsCost,
			AvailableAfter:  account.AvailablePoints,
			PendingAfter:    account.PendingPoints,
			Remark:          fmt.Sprintf("兑换 %s（%d天会员）", targetTier.Name, targetTier.MemberDays),
			BizDate:         bizDate,
		}); err != nil {
			return err
		}
		result = RedeemChasePointsResult{
			Success:            true,
			Message:            fmt.Sprintf("兑换成功，已增加 %d 天会员", targetTier.MemberDays),
			RedemptionId:       redemption.Id,
			PointsCost:         targetTier.PointsCost,
			MemberDays:         targetTier.MemberDays,
			AvailableAfter:     account.AvailablePoints,
			MemberExpiresAfter: FormatInstant(afterExp),
		}
		return nil
	})
	return result, err
}

func AdminAdjustChasePoints(ctx context.Context, svcCtx *svc.ServiceContext, adminID, userID int64, delta int, reason string, now time.Time) error {
	if svcCtx == nil || svcCtx.DB == nil || svcCtx.ChasePointModel == nil {
		return errors.New("chase points service unavailable")
	}
	trimmedReason := strings.TrimSpace(reason)
	if userID <= 0 || delta == 0 || trimmedReason == "" {
		return errors.New("用户ID、调整分值（非0）与调整原因为必填项")
	}
	if now.IsZero() {
		now = time.Now()
	}
	bizDate := BizDateAt(svcCtx, now)
	return svcCtx.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if svcCtx.UserModel != nil {
			if err := svcCtx.UserModel.LockUsersForUpdate(tx, []int64{userID}); err != nil {
				return err
			}
		}
		account, err := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, userID)
		if err != nil {
			return err
		}
		account.AvailablePoints += delta
		if err := svcCtx.ChasePointModel.SaveAccountWithTx(tx, account); err != nil {
			return err
		}
		_, err = svcCtx.ChasePointModel.CreateLogIfAbsentWithTx(tx, &model.UserChasePointLog{
			UserId:          userID,
			BizType:         model.ChaseLogBizAdminAdjust,
			BizId:           fmt.Sprintf("admin:%d:%d", adminID, now.UnixNano()),
			AvailableChange: delta,
			AvailableAfter:  account.AvailablePoints,
			PendingAfter:    account.PendingPoints,
			OperatorId:      adminID,
			Remark:          "后台手工调整：" + trimmedReason,
			BizDate:         bizDate,
		})
		return err
	})
}

func AdminSetChasePointsFreeze(ctx context.Context, svcCtx *svc.ServiceContext, adminID, userID int64, frozen bool, reason string, now time.Time) error {
	if svcCtx == nil || svcCtx.DB == nil || svcCtx.ChasePointModel == nil {
		return errors.New("chase points service unavailable")
	}
	trimmedReason := strings.TrimSpace(reason)
	if userID <= 0 {
		return errors.New("无效的用户ID")
	}
	if frozen && trimmedReason == "" {
		return errors.New("冻结账户必须填写原因")
	}
	if now.IsZero() {
		now = time.Now()
	}
	return svcCtx.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		account, err := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, userID)
		if err != nil {
			return err
		}
		account.Frozen = frozen
		if frozen {
			account.FrozenReason = trimmedReason
			account.FrozenAt = &now
			account.FrozenBy = adminID
		} else {
			account.FrozenReason = ""
			account.FrozenAt = nil
			account.FrozenBy = adminID
		}
		return svcCtx.ChasePointModel.SaveAccountWithTx(tx, account)
	})
}

func AdminVoidMatchChasePoints(ctx context.Context, svcCtx *svc.ServiceContext, adminID, matchID int64, reason string, now time.Time) error {
	if svcCtx == nil || svcCtx.DB == nil || svcCtx.ChasePointModel == nil || svcCtx.VitalityModel == nil {
		return errors.New("chase points service unavailable")
	}
	trimmedReason := strings.TrimSpace(reason)
	if matchID <= 0 || trimmedReason == "" {
		return errors.New("对局ID与作废原因为必填项")
	}
	if now.IsZero() {
		now = time.Now()
	}
	_, cfg, err := NewVitalityChaseConfigService(svcCtx).GetConfig()
	if err != nil {
		return err
	}
	bizDate := BizDateAt(svcCtx, now)

	return svcCtx.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		grants, err := svcCtx.ChasePointModel.ListMatchGrantsByMatchForUpdateWithTx(tx, matchID)
		if err != nil {
			return err
		}
		if len(grants) == 0 {
			return errors.New("未找到该对局的活力/追分记录")
		}
		touchedVoucherIDs := make(map[int64]struct{})
		for i := range grants {
			g := &grants[i]
			if g.VoucherId > 0 {
				touchedVoucherIDs[g.VoucherId] = struct{}{}
			}
			if g.Status == model.GrantStatusVoided {
				continue
			}
			account, err := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, g.UserId)
			if err != nil {
				return err
			}
			availDelta, pendingDelta := 0, 0
			switch g.Status {
			case model.GrantStatusPendingVoucher, model.GrantStatusPendingReview:
				pendingDelta = -g.Points
			case model.GrantStatusApproved:
				availDelta = -g.Points
			}
			if availDelta != 0 || pendingDelta != 0 {
				newAvail := account.AvailablePoints + availDelta
				newPending := max(account.PendingPoints+pendingDelta, 0)
				inserted, err := svcCtx.ChasePointModel.CreateLogIfAbsentWithTx(tx, &model.UserChasePointLog{
					UserId:          g.UserId,
					BizType:         model.ChaseLogBizMatchVoidClawback,
					BizId:           fmt.Sprintf("match:%d", matchID),
					AvailableChange: availDelta,
					PendingChange:   pendingDelta,
					AvailableAfter:  newAvail,
					PendingAfter:    newPending,
					MatchId:         matchID,
					SeasonId:        g.SeasonId,
					OperatorId:      adminID,
					Remark:          "对局被判无效扣回：" + trimmedReason,
					BizDate:         bizDate,
				})
				if err != nil {
					return err
				}
				if inserted {
					account.AvailablePoints = newAvail
					account.PendingPoints = newPending
					if err := svcCtx.ChasePointModel.SaveAccountWithTx(tx, account); err != nil {
						return err
					}
				}
			}
			g.Status = model.GrantStatusVoided
			g.RejectReason = trimmedReason
			g.ReviewedBy = adminID
			g.ReviewedAt = &now
			if err := svcCtx.ChasePointModel.SaveMatchGrantWithTx(tx, g); err != nil {
				return err
			}

			if g.VitalityChange < 0 {
				profile, err := svcCtx.VitalityModel.EnsureProfileForUpdateWithTx(tx, g.UserId, cfg.MaxVitality, bizDate)
				if err != nil {
					return err
				}
				if profile.LastRefillDate != bizDate {
					profile.CurrentVitality = cfg.MaxVitality
					profile.LastRefillDate = bizDate
				}
				refund := min(-g.VitalityChange, max(cfg.MaxVitality-profile.CurrentVitality, 0))
				newVit := min(profile.CurrentVitality+refund, cfg.MaxVitality)
				inserted, err := svcCtx.VitalityModel.CreateVitalityLogIfAbsentWithTx(tx, &model.UserVitalityLog{
					UserId:       g.UserId,
					BizType:      model.VitalityLogBizMatchVoidRefund,
					BizId:        fmt.Sprintf("match:%d", matchID),
					ChangeAmount: refund,
					BalanceAfter: newVit,
					MatchId:      matchID,
					Remark:       "对局被判无效返还活力值：" + trimmedReason,
					BizDate:      bizDate,
				})
				if err != nil {
					return err
				}
				if inserted {
					profile.CurrentVitality = newVit
					if err := svcCtx.VitalityModel.SaveProfileWithTx(tx, profile); err != nil {
						return err
					}
				}
			}
		}
		for vid := range touchedVoucherIDs {
			voucher, err := svcCtx.ChasePointModel.FindVoucherByIDWithTx(tx, vid, true)
			if err != nil {
				return err
			}
			if voucher == nil || voucher.Status != model.VoucherStatusPending {
				continue
			}
			siblingGrants, err := svcCtx.ChasePointModel.ListMatchGrantsByVoucherForUpdateWithTx(tx, vid)
			if err != nil {
				return err
			}
			hasPendingReview := false
			for i := range siblingGrants {
				if siblingGrants[i].Status == model.GrantStatusPendingReview {
					hasPendingReview = true
					break
				}
			}
			if hasPendingReview {
				continue
			}
			voucher.Status = model.VoucherStatusRejected
			if trimmedReason != "" {
				voucher.RejectReason = "关联对局已判无效：" + trimmedReason
			} else {
				voucher.RejectReason = "关联对局已判无效"
			}
			voucher.ReviewedBy = adminID
			voucher.ReviewedAt = &now
			if err := svcCtx.ChasePointModel.SaveVoucherWithTx(tx, voucher); err != nil {
				return err
			}
		}
		return nil
	})
}

// GrantSeasonChasePointsWithTx 在换季结算阶段内幂等发放赛季达标与前 10 名追分值奖励。
func GrantSeasonChasePointsWithTx(tx *gorm.DB, svcCtx *svc.ServiceContext, season *model.Season, records []model.SeasonRecord, now time.Time) (int, error) {
	if tx == nil || svcCtx == nil || svcCtx.ChasePointModel == nil || season == nil {
		return 0, nil
	}
	if now.IsZero() {
		now = time.Now()
	}
	_, cfg, err := NewVitalityChaseConfigService(svcCtx).GetConfigWithTx(tx)
	if err != nil {
		return 0, err
	}
	if !cfg.ChasePointsEnabled {
		return 0, nil
	}
	rules := ranking.RulesFor(svcCtx.Config)
	if !rules.IsV2Season(season) {
		return 0, nil
	}
	if cfg.ChasePointsEffectiveAt != "" {
		eff, parseErr := time.Parse(time.RFC3339, cfg.ChasePointsEffectiveAt)
		if parseErr != nil {
			return 0, nil
		}
		seasonStart := time.Date(season.StartDate.Year(), season.StartDate.Month(), season.StartDate.Day(), 0, 0, 0, 0, BizLocation(svcCtx))
		if seasonStart.Before(eff) {
			return 0, nil
		}
	}

	bizDate := BizDateAt(svcCtx, now)
	grantedCount := 0
	for _, rec := range records {
		if rec.Qualified == 0 || rec.UserId <= 0 {
			continue
		}
		account, err := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, rec.UserId)
		if err != nil {
			return grantedCount, err
		}
		if account.Frozen {
			continue
		}
		bizID := fmt.Sprintf("season:%d:game:%d", season.Id, rec.GameType)
		if cfg.SeasonQualifiedReward > 0 {
			newAvail := account.AvailablePoints + cfg.SeasonQualifiedReward
			inserted, err := svcCtx.ChasePointModel.CreateLogIfAbsentWithTx(tx, &model.UserChasePointLog{
				UserId:          rec.UserId,
				BizType:         model.ChaseLogBizSeasonQualified,
				BizId:           bizID,
				AvailableChange: cfg.SeasonQualifiedReward,
				AvailableAfter:  newAvail,
				PendingAfter:    account.PendingPoints,
				SeasonId:        season.Id,
				Remark:          fmt.Sprintf("%s 赛季达标奖励", season.Name),
				BizDate:         bizDate,
			})
			if err != nil {
				return grantedCount, err
			}
			if inserted {
				account.AvailablePoints = newAvail
				grantedCount++
			}
		}

		rankReward := seasonRankRewardPoints(cfg, rec.FinalRank)
		if rankReward > 0 {
			newAvail := account.AvailablePoints + rankReward
			inserted, err := svcCtx.ChasePointModel.CreateLogIfAbsentWithTx(tx, &model.UserChasePointLog{
				UserId:          rec.UserId,
				BizType:         model.ChaseLogBizSeasonRank,
				BizId:           bizID,
				AvailableChange: rankReward,
				AvailableAfter:  newAvail,
				PendingAfter:    account.PendingPoints,
				SeasonId:        season.Id,
				Remark:          fmt.Sprintf("%s 赛季第 %d 名奖励", season.Name, rec.FinalRank),
				BizDate:         bizDate,
			})
			if err != nil {
				return grantedCount, err
			}
			if inserted {
				account.AvailablePoints = newAvail
				grantedCount++
			}
		}

		if err := svcCtx.ChasePointModel.SaveAccountWithTx(tx, account); err != nil {
			return grantedCount, err
		}
	}
	return grantedCount, nil
}

func seasonRankRewardPoints(cfg model.VitalityChaseConfigData, finalRank int) int {
	switch {
	case finalRank == 1:
		return cfg.SeasonRank1Reward
	case finalRank == 2:
		return cfg.SeasonRank2Reward
	case finalRank == 3:
		return cfg.SeasonRank3Reward
	case finalRank >= 4 && finalRank <= 10:
		return cfg.SeasonRank4To10Reward
	default:
		return 0
	}
}
