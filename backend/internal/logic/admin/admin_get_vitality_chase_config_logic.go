package admin

import (
	"context"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type AdminGetVitalityChaseConfigLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取活力值与追分值配置（管理员）
func NewAdminGetVitalityChaseConfigLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminGetVitalityChaseConfigLogic {
	return &AdminGetVitalityChaseConfigLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminGetVitalityChaseConfigLogic) AdminGetVitalityChaseConfig() (resp *types.AdminGetVitalityChaseConfigResp, err error) {
	cfgRow, data, err := logicx.NewVitalityChaseConfigService(l.svcCtx).GetConfig()
	if err != nil {
		l.Logger.Errorf("读取活力与追分配置失败: %v", err)
		return &types.AdminGetVitalityChaseConfigResp{
			Code:    500,
			Success: false,
			Message: "读取配置失败",
			Config:  toAdminVitalityChaseConfigPayload(model.DefaultVitalityChaseConfigData()),
		}, nil
	}
	updatedAt := ""
	var updatedBy int64
	if cfgRow != nil {
		if !cfgRow.UpdatedAt.IsZero() {
			updatedAt = logicx.FormatUTC8RFC3339(cfgRow.UpdatedAt)
		}
		updatedBy = cfgRow.UpdatedBy
	}
	return &types.AdminGetVitalityChaseConfigResp{
		Code:      0,
		Success:   true,
		Message:   "ok",
		Config:    toAdminVitalityChaseConfigPayload(data),
		UpdatedAt: updatedAt,
		UpdatedBy: updatedBy,
	}, nil
}

func toAdminVitalityChaseConfigPayload(data model.VitalityChaseConfigData) types.AdminVitalityChaseConfigPayload {
	tiers := make([]types.ChaseRedeemTierItem, 0, len(data.RedeemTiers))
	for _, t := range data.RedeemTiers {
		tiers = append(tiers, types.ChaseRedeemTierItem{
			Code:       t.Code,
			Name:       t.Name,
			PointsCost: t.PointsCost,
			MemberDays: t.MemberDays,
			Enabled:    t.Enabled,
		})
	}
	return types.AdminVitalityChaseConfigPayload{
		VitalityGateEnabled:        data.VitalityGateEnabled,
		VitalityGateEffectiveAt:    data.VitalityGateEffectiveAt,
		ChasePointsEnabled:         data.ChasePointsEnabled,
		ChasePointsEffectiveAt:     data.ChasePointsEffectiveAt,
		MaxVitality:                data.MaxVitality,
		MemberDailyCardEnabled:     data.MemberDailyCardEnabled,
		CheckinStreakDays:          data.CheckinStreakDays,
		CheckinCardValidDays:       data.CheckinCardValidDays,
		VoucherUploadDeadlineHours: data.VoucherUploadDeadlineHours,
		VoucherRetentionDays:       data.VoucherRetentionDays,
		SeasonQualifiedReward:      data.SeasonQualifiedReward,
		SeasonRank1Reward:          data.SeasonRank1Reward,
		SeasonRank2Reward:          data.SeasonRank2Reward,
		SeasonRank3Reward:          data.SeasonRank3Reward,
		SeasonRank4To10Reward:      data.SeasonRank4To10Reward,
		RedeemTiers:                tiers,
	}
}
