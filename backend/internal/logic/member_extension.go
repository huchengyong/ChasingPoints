package logic

import (
	"errors"
	"time"

	"chasing_points/internal/svc"
	"gorm.io/gorm"
)

// ExtendMemberDaysWithTx 锁定用户行并按现有规则顺延会员天数；若原会员未过期则在到期日顺延，否则从 now 起算。
func ExtendMemberDaysWithTx(tx *gorm.DB, svcCtx *svc.ServiceContext, userID int64, days int, now time.Time) (before *time.Time, after time.Time, err error) {
	if tx == nil || svcCtx == nil || svcCtx.UserModel == nil {
		return nil, time.Time{}, errors.New("member extension infrastructure unavailable")
	}
	if userID <= 0 || days <= 0 {
		return nil, time.Time{}, errors.New("invalid member extension parameters")
	}
	user, err := svcCtx.UserModel.FindByIdForUpdateWithTx(tx, userID)
	if err != nil {
		return nil, time.Time{}, err
	}
	if user == nil {
		return nil, time.Time{}, errors.New("user not found")
	}

	baseTime := now
	if user.MemberExpiresAt != nil {
		prev := *user.MemberExpiresAt
		before = &prev
		if InUTC8(prev).After(InUTC8(now)) {
			baseTime = prev
		}
	}
	after = baseTime.AddDate(0, 0, days)
	if err := svcCtx.UserModel.UpdateMemberExpiresAtWithTx(tx, userID, &after); err != nil {
		return nil, time.Time{}, err
	}
	return before, after, nil
}
