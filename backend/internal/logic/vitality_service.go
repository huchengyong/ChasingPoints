package logic

import (
	"context"
	"errors"
	"fmt"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/ranking"
	"chasing_points/internal/svc"

	"gorm.io/gorm"
)

type VitalityCardItem struct {
	Id        int64     `json:"id"`
	CardType  string    `json:"card_type"`
	SourceKey string    `json:"source_key"`
	Status    string    `json:"status"`
	ExpiresAt time.Time `json:"expires_at"`
}

type VitalitySnapshot struct {
	GateEnabled               bool
	CurrentVitality           int
	MaxVitality               int
	NextRefillAt              time.Time
	IsMember                  bool
	MemberDailyCardEnabled    bool
	MemberDailyCardClaimed    bool
	HasAvailableReviveCard    bool
	AvailableReviveCardsCount int
	AvailableCards            []model.UserReviveCard
	CheckinTodayDone          bool
	CheckinStreakDays         int
	CheckinTargetDays         int
	CheckinCardValidDays      int
}

type VitalityGateResult struct {
	Blocked              bool
	BlockReason          string
	Message              string
	HasReviveCard        bool
	AvailableReviveCards int
	IsMember             bool
}

// ComputeVitalitySnapshot 纯读计算用户当前的活力值、复活卡和签到状态，不写入数据库。
func ComputeVitalitySnapshot(svcCtx *svc.ServiceContext, userID int64, now time.Time) (VitalitySnapshot, error) {
	if now.IsZero() {
		now = time.Now()
	}
	_, cfg, err := NewVitalityChaseConfigService(svcCtx).GetConfig()
	if err != nil {
		return VitalitySnapshot{}, err
	}
	today := BizDateAt(svcCtx, now)
	yesterday := PrevBizDate(svcCtx, today)
	snap := VitalitySnapshot{
		GateEnabled:            VitalityGateActiveAt(cfg, now),
		CurrentVitality:        cfg.MaxVitality,
		MaxVitality:            cfg.MaxVitality,
		NextRefillAt:           NextBizDateStart(svcCtx, now),
		MemberDailyCardEnabled: cfg.MemberDailyCardEnabled,
		CheckinTargetDays:      cfg.CheckinStreakDays,
		CheckinCardValidDays:   cfg.CheckinCardValidDays,
	}
	if svcCtx == nil || svcCtx.UserModel == nil || userID <= 0 {
		return snap, nil
	}
	user, err := svcCtx.UserModel.FindById(userID)
	if err != nil {
		return snap, err
	}
	if user != nil {
		snap.IsMember = MemberActiveAt(user.MemberExpiresAt, now)
	}
	if svcCtx.VitalityModel == nil {
		return snap, nil
	}
	profile, err := svcCtx.VitalityModel.FindProfileByUserID(userID)
	if err != nil {
		return snap, err
	}
	if profile != nil && profile.LastRefillDate == today {
		snap.CurrentVitality = min(max(profile.CurrentVitality, 0), cfg.MaxVitality)
	}
	cards, err := svcCtx.VitalityModel.ListActiveCardsByUser(userID, now)
	if err != nil {
		return snap, err
	}
	snap.AvailableCards = cards
	snap.AvailableReviveCardsCount = len(cards)

	hasUnclaimedMemberCard := false
	if cfg.MemberDailyCardEnabled && snap.IsMember {
		memberCard, err := svcCtx.VitalityModel.FindCardBySourceWithTx(nil, userID, model.ReviveCardTypeMemberDaily, today)
		if err != nil {
			return snap, err
		}
		if memberCard != nil {
			snap.MemberDailyCardClaimed = true
		} else {
			hasUnclaimedMemberCard = true
		}
	}
	snap.HasAvailableReviveCard = snap.AvailableReviveCardsCount > 0 || hasUnclaimedMemberCard

	latestCheckin, err := svcCtx.VitalityModel.FindLatestCheckin(userID)
	if err != nil {
		return snap, err
	}
	if latestCheckin != nil {
		if latestCheckin.CheckinDate == today {
			snap.CheckinTodayDone = true
			snap.CheckinStreakDays = latestCheckin.StreakDays
		} else if latestCheckin.CheckinDate == yesterday {
			snap.CheckinStreakDays = latestCheckin.StreakDays
		}
	}
	return snap, nil
}

func effectiveVitalityWithTx(tx *gorm.DB, svcCtx *svc.ServiceContext, userID int64, maxVitality int, today string) (int, error) {
	profile, err := svcCtx.VitalityModel.FindProfileByUserIDWithTx(tx, userID, true)
	if err != nil {
		return 0, err
	}
	if profile == nil || profile.LastRefillDate != today {
		return maxVitality, nil
	}
	return min(max(profile.CurrentVitality, 0), maxVitality), nil
}

// CheckRankedVitalityGateWithTx 在事务内校验排位开局双方的活力值是否满足 >= 1。
func CheckRankedVitalityGateWithTx(tx *gorm.DB, svcCtx *svc.ServiceContext, callerID, opponentID int64, now time.Time) (VitalityGateResult, error) {
	if svcCtx == nil || svcCtx.VitalityModel == nil {
		return VitalityGateResult{}, nil
	}
	if now.IsZero() {
		now = time.Now()
	}
	_, cfg, err := NewVitalityChaseConfigService(svcCtx).GetConfigWithTx(tx)
	if err != nil {
		return VitalityGateResult{}, err
	}
	if !VitalityGateActiveAt(cfg, now) {
		return VitalityGateResult{}, nil
	}
	today := BizDateAt(svcCtx, now)

	callerVal, err := effectiveVitalityWithTx(tx, svcCtx, callerID, cfg.MaxVitality, today)
	if err != nil {
		return VitalityGateResult{}, err
	}
	if callerVal < 1 {
		isMember := false
		if svcCtx.UserModel != nil {
			if caller, userErr := svcCtx.UserModel.FindByIdWithTx(tx, callerID); userErr == nil && caller != nil {
				isMember = MemberActiveAt(caller.MemberExpiresAt, now)
			}
		}
		cards, cardErr := svcCtx.VitalityModel.ListActiveCardsByUserWithTx(tx, callerID, now, false)
		if cardErr != nil {
			return VitalityGateResult{}, cardErr
		}
		availCount := len(cards)
		hasUnclaimedMemberCard := false
		if cfg.MemberDailyCardEnabled && isMember {
			memberCard, mErr := svcCtx.VitalityModel.FindCardBySourceWithTx(tx, callerID, model.ReviveCardTypeMemberDaily, today)
			if mErr != nil {
				return VitalityGateResult{}, mErr
			}
			if memberCard == nil {
				hasUnclaimedMemberCard = true
			}
		}
		hasCard := availCount > 0 || hasUnclaimedMemberCard
		msg := "活力值不足，今日无法继续排位，次日 0 点将自动回满"
		if hasCard {
			msg = "活力值不足，可使用复活卡恢复满值后继续排位"
		}
		return VitalityGateResult{
			Blocked:              true,
			BlockReason:          "self_vitality_empty",
			Message:              msg,
			HasReviveCard:        hasCard,
			AvailableReviveCards: availCount,
			IsMember:             isMember,
		}, nil
	}

	if opponentID > 0 && opponentID != callerID {
		oppVal, err := effectiveVitalityWithTx(tx, svcCtx, opponentID, cfg.MaxVitality, today)
		if err != nil {
			return VitalityGateResult{}, err
		}
		if oppVal < 1 {
			return VitalityGateResult{
				Blocked:     true,
				BlockReason: "opponent_vitality_empty",
				Message:     "对方活力值不足，暂时无法开始排位",
			}, nil
		}
	}
	return VitalityGateResult{}, nil
}

// DeductVitalityOnMatchLossWithTx 在排位结算同一事务内对负方扣除 1 点活力值（最低为 0，定级保护与幂等）。
func DeductVitalityOnMatchLossWithTx(tx *gorm.DB, svcCtx *svc.ServiceContext, loserID, matchID int64, beforeRatedMatches int, rated bool, completedAt time.Time) (int, string, error) {
	if svcCtx == nil || svcCtx.VitalityModel == nil || loserID <= 0 || matchID <= 0 {
		return 0, "", nil
	}
	_, cfg, err := NewVitalityChaseConfigService(svcCtx).GetConfigWithTx(tx)
	if err != nil {
		return 0, "", err
	}
	if !VitalityGateActiveAt(cfg, completedAt) {
		return 0, model.GrantReasonFeatureOff, nil
	}
	if !rated {
		return 0, model.GrantReasonNotRated, nil
	}
	if beforeRatedMatches < ranking.PlacementMatches {
		return 0, "placement_protected", nil
	}
	today := BizDateAt(svcCtx, completedAt)
	profile, err := svcCtx.VitalityModel.EnsureProfileForUpdateWithTx(tx, loserID, cfg.MaxVitality, today)
	if err != nil {
		return 0, "", err
	}
	if profile.LastRefillDate != today {
		profile.CurrentVitality = cfg.MaxVitality
		profile.LastRefillDate = today
	}

	deduct := 0
	newBalance := min(max(profile.CurrentVitality, 0), cfg.MaxVitality)
	if newBalance > 0 {
		deduct = -1
		newBalance--
	}
	inserted, err := svcCtx.VitalityModel.CreateVitalityLogIfAbsentWithTx(tx, &model.UserVitalityLog{
		UserId:       loserID,
		BizType:      model.VitalityLogBizMatchLoss,
		BizId:        fmt.Sprintf("match:%d", matchID),
		ChangeAmount: deduct,
		BalanceAfter: newBalance,
		MatchId:      matchID,
		Remark:       "排位负场消耗活力值",
		BizDate:      today,
	})
	if err != nil {
		return 0, "", err
	}
	if inserted {
		profile.CurrentVitality = newBalance
		if err := svcCtx.VitalityModel.SaveProfileWithTx(tx, profile); err != nil {
			return 0, "", err
		}
	}
	return deduct, model.VitalityLogBizMatchLoss, nil
}

type UseReviveCardResult struct {
	Success         bool
	Message         string
	CurrentVitality int
	MaxVitality     int
	UsedCardID      int64
	UsedCardType    string
}

func UseReviveCard(ctx context.Context, svcCtx *svc.ServiceContext, userID, cardID int64, now time.Time) (UseReviveCardResult, error) {
	if svcCtx == nil || svcCtx.DB == nil || svcCtx.VitalityModel == nil || svcCtx.UserModel == nil {
		return UseReviveCardResult{}, errors.New("vitality service unavailable")
	}
	if now.IsZero() {
		now = time.Now()
	}
	_, cfg, err := NewVitalityChaseConfigService(svcCtx).GetConfig()
	if err != nil {
		return UseReviveCardResult{}, err
	}
	today := BizDateAt(svcCtx, now)
	var out UseReviveCardResult

	err = svcCtx.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := svcCtx.UserModel.LockUsersForUpdate(tx, []int64{userID}); err != nil {
			return err
		}
		user, err := svcCtx.UserModel.FindByIdWithTx(tx, userID)
		if err != nil {
			return err
		}
		if user == nil {
			out = UseReviveCardResult{Success: false, Message: "用户不存在"}
			return nil
		}
		profile, err := svcCtx.VitalityModel.EnsureProfileForUpdateWithTx(tx, userID, cfg.MaxVitality, today)
		if err != nil {
			return err
		}
		if profile.LastRefillDate != today {
			profile.CurrentVitality = cfg.MaxVitality
			profile.LastRefillDate = today
			if err := svcCtx.VitalityModel.SaveProfileWithTx(tx, profile); err != nil {
				return err
			}
		}
		if profile.CurrentVitality > 0 {
			out = UseReviveCardResult{
				Success:         false,
				Message:         "当前活力值未耗尽，无需使用复活卡",
				CurrentVitality: profile.CurrentVitality,
				MaxVitality:     cfg.MaxVitality,
			}
			return nil
		}

		if cfg.MemberDailyCardEnabled && MemberActiveAt(user.MemberExpiresAt, now) {
			if _, err := svcCtx.VitalityModel.CreateCardIfAbsentWithTx(tx, &model.UserReviveCard{
				UserId:    userID,
				CardType:  model.ReviveCardTypeMemberDaily,
				SourceKey: today,
				Status:    model.ReviveCardStatusAvailable,
				ExpiresAt: EndOfBizDay(svcCtx, today, 0),
			}); err != nil {
				return err
			}
		}

		var chosen *model.UserReviveCard
		if cardID > 0 {
			card, err := svcCtx.VitalityModel.FindCardByIDForUpdateWithTx(tx, cardID, userID)
			if err != nil {
				return err
			}
			if card == nil || card.Status != model.ReviveCardStatusAvailable || !card.ExpiresAt.After(now) {
				out = UseReviveCardResult{Success: false, Message: "该复活卡不可用或已过期", CurrentVitality: 0, MaxVitality: cfg.MaxVitality}
				return nil
			}
			chosen = card
		} else {
			cards, err := svcCtx.VitalityModel.ListActiveCardsByUserWithTx(tx, userID, now, true)
			if err != nil {
				return err
			}
			if len(cards) == 0 {
				out = UseReviveCardResult{Success: false, Message: "暂无可用复活卡", CurrentVitality: 0, MaxVitality: cfg.MaxVitality}
				return nil
			}
			chosen = &cards[0]
		}

		ok, err := svcCtx.VitalityModel.MarkCardUsedWithTx(tx, chosen.Id, now)
		if err != nil {
			return err
		}
		if !ok {
			out = UseReviveCardResult{Success: false, Message: "复活卡已被使用", CurrentVitality: 0, MaxVitality: cfg.MaxVitality}
			return nil
		}
		profile.CurrentVitality = cfg.MaxVitality
		profile.LastRefillDate = today
		if err := svcCtx.VitalityModel.SaveProfileWithTx(tx, profile); err != nil {
			return err
		}
		if _, err := svcCtx.VitalityModel.CreateVitalityLogIfAbsentWithTx(tx, &model.UserVitalityLog{
			UserId:       userID,
			BizType:      model.VitalityLogBizReviveCard,
			BizId:        fmt.Sprintf("card:%d", chosen.Id),
			ChangeAmount: cfg.MaxVitality,
			BalanceAfter: cfg.MaxVitality,
			Remark:       "使用复活卡恢复满活力值",
			BizDate:      today,
		}); err != nil {
			return err
		}
		out = UseReviveCardResult{
			Success:         true,
			Message:         "已使用复活卡，活力值已回满",
			CurrentVitality: cfg.MaxVitality,
			MaxVitality:     cfg.MaxVitality,
			UsedCardID:      chosen.Id,
			UsedCardType:    chosen.CardType,
		}
		return nil
	})
	return out, err
}

type ClaimMemberCardResult struct {
	Success        bool
	Message        string
	AlreadyClaimed bool
	Card           *model.UserReviveCard
}

func ClaimMemberDailyCard(ctx context.Context, svcCtx *svc.ServiceContext, userID int64, now time.Time) (ClaimMemberCardResult, error) {
	if svcCtx == nil || svcCtx.DB == nil || svcCtx.VitalityModel == nil || svcCtx.UserModel == nil {
		return ClaimMemberCardResult{}, errors.New("vitality service unavailable")
	}
	if now.IsZero() {
		now = time.Now()
	}
	_, cfg, err := NewVitalityChaseConfigService(svcCtx).GetConfig()
	if err != nil {
		return ClaimMemberCardResult{}, err
	}
	if !cfg.MemberDailyCardEnabled {
		return ClaimMemberCardResult{Success: false, Message: "会员每日复活卡暂未开启"}, nil
	}
	today := BizDateAt(svcCtx, now)
	var out ClaimMemberCardResult
	err = svcCtx.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := svcCtx.UserModel.LockUsersForUpdate(tx, []int64{userID}); err != nil {
			return err
		}
		user, err := svcCtx.UserModel.FindByIdWithTx(tx, userID)
		if err != nil {
			return err
		}
		if user == nil || !MemberActiveAt(user.MemberExpiresAt, now) {
			out = ClaimMemberCardResult{Success: false, Message: "仅有效会员可领取每日复活卡"}
			return nil
		}
		created, err := svcCtx.VitalityModel.CreateCardIfAbsentWithTx(tx, &model.UserReviveCard{
			UserId:    userID,
			CardType:  model.ReviveCardTypeMemberDaily,
			SourceKey: today,
			Status:    model.ReviveCardStatusAvailable,
			ExpiresAt: EndOfBizDay(svcCtx, today, 0),
		})
		if err != nil {
			return err
		}
		card, err := svcCtx.VitalityModel.FindCardBySourceWithTx(tx, userID, model.ReviveCardTypeMemberDaily, today)
		if err != nil {
			return err
		}
		msg := "领取成功，今日 23:59 前有效"
		if !created {
			msg = "今日会员复活卡已领取"
		}
		out = ClaimMemberCardResult{
			Success:        true,
			Message:        msg,
			AlreadyClaimed: !created,
			Card:           card,
		}
		return nil
	})
	return out, err
}

type DailyCheckinResult struct {
	Success          bool
	Message          string
	AlreadyCheckedIn bool
	StreakDays       int
	TargetDays       int
	RewardGranted    bool
	Card             *model.UserReviveCard
}

func DailyCheckin(ctx context.Context, svcCtx *svc.ServiceContext, userID int64, now time.Time) (DailyCheckinResult, error) {
	if svcCtx == nil || svcCtx.DB == nil || svcCtx.VitalityModel == nil || svcCtx.UserModel == nil {
		return DailyCheckinResult{}, errors.New("vitality service unavailable")
	}
	if now.IsZero() {
		now = time.Now()
	}
	_, cfg, err := NewVitalityChaseConfigService(svcCtx).GetConfig()
	if err != nil {
		return DailyCheckinResult{}, err
	}
	today := BizDateAt(svcCtx, now)
	yesterday := PrevBizDate(svcCtx, today)
	var out DailyCheckinResult

	err = svcCtx.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := svcCtx.UserModel.LockUsersForUpdate(tx, []int64{userID}); err != nil {
			return err
		}
		existing, err := svcCtx.VitalityModel.FindCheckinByDateWithTx(tx, userID, today)
		if err != nil {
			return err
		}
		if existing != nil {
			out = DailyCheckinResult{
				Success:          true,
				Message:          "今日已完成签到",
				AlreadyCheckedIn: true,
				StreakDays:       existing.StreakDays,
				TargetDays:       cfg.CheckinStreakDays,
				RewardGranted:    existing.RewardGranted,
			}
			return nil
		}
		streak := 1
		prev, err := svcCtx.VitalityModel.FindCheckinByDateWithTx(tx, userID, yesterday)
		if err != nil {
			return err
		}
		if prev != nil {
			streak = prev.StreakDays + 1
		}
		rewardGranted := cfg.CheckinStreakDays > 0 && streak%cfg.CheckinStreakDays == 0
		created, err := svcCtx.VitalityModel.CreateCheckinIfAbsentWithTx(tx, &model.UserDailyCheckin{
			UserId:        userID,
			CheckinDate:   today,
			StreakDays:    streak,
			RewardGranted: rewardGranted,
		})
		if err != nil {
			return err
		}
		var card *model.UserReviveCard
		if created && rewardGranted {
			validDays := max(cfg.CheckinCardValidDays, 1)
			sourceKey := "checkin:" + today
			_, err := svcCtx.VitalityModel.CreateCardIfAbsentWithTx(tx, &model.UserReviveCard{
				UserId:    userID,
				CardType:  model.ReviveCardTypeCheckin,
				SourceKey: sourceKey,
				Status:    model.ReviveCardStatusAvailable,
				ExpiresAt: EndOfBizDay(svcCtx, today, validDays-1),
			})
			if err != nil {
				return err
			}
			card, err = svcCtx.VitalityModel.FindCardBySourceWithTx(tx, userID, model.ReviveCardTypeCheckin, sourceKey)
			if err != nil {
				return err
			}
		}
		msg := fmt.Sprintf("签到成功，已连续签到 %d 天", streak)
		if rewardGranted {
			msg = fmt.Sprintf("连续签到 %d 天成功，获得 1 张复活卡", streak)
		}
		out = DailyCheckinResult{
			Success:       true,
			Message:       msg,
			StreakDays:    streak,
			TargetDays:    cfg.CheckinStreakDays,
			RewardGranted: rewardGranted,
			Card:          card,
		}
		return nil
	})
	return out, err
}
