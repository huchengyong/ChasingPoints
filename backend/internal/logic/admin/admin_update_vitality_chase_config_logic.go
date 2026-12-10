package admin

import (
	"context"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type AdminUpdateVitalityChaseConfigLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 更新活力值与追分值配置（管理员）
func NewAdminUpdateVitalityChaseConfigLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminUpdateVitalityChaseConfigLogic {
	return &AdminUpdateVitalityChaseConfigLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminUpdateVitalityChaseConfigLogic) AdminUpdateVitalityChaseConfig(req *types.AdminUpdateVitalityChaseConfigReq) (resp *types.AdminWriteResp, err error) {
	if req == nil {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: "配置内容不能为空"}, nil
	}
	adminID, _ := utils.GetAdminIDFromCtx(l.ctx)
	tiers := make([]model.ChasePointRedeemTier, 0, len(req.Config.RedeemTiers))
	for _, t := range req.Config.RedeemTiers {
		tiers = append(tiers, model.ChasePointRedeemTier{
			Code:       t.Code,
			Name:       t.Name,
			PointsCost: t.PointsCost,
			MemberDays: t.MemberDays,
			Enabled:    t.Enabled,
		})
	}
	data := model.VitalityChaseConfigData{
		VitalityGateEnabled:        req.Config.VitalityGateEnabled,
		VitalityGateEffectiveAt:    req.Config.VitalityGateEffectiveAt,
		ChasePointsEnabled:         req.Config.ChasePointsEnabled,
		ChasePointsEffectiveAt:     req.Config.ChasePointsEffectiveAt,
		MaxVitality:                req.Config.MaxVitality,
		MemberDailyCardEnabled:     req.Config.MemberDailyCardEnabled,
		CheckinStreakDays:          req.Config.CheckinStreakDays,
		CheckinCardValidDays:       req.Config.CheckinCardValidDays,
		VoucherUploadDeadlineHours: req.Config.VoucherUploadDeadlineHours,
		VoucherRetentionDays:       req.Config.VoucherRetentionDays,
		SeasonQualifiedReward:      req.Config.SeasonQualifiedReward,
		SeasonRank1Reward:          req.Config.SeasonRank1Reward,
		SeasonRank2Reward:          req.Config.SeasonRank2Reward,
		SeasonRank3Reward:          req.Config.SeasonRank3Reward,
		SeasonRank4To10Reward:      req.Config.SeasonRank4To10Reward,
		RedeemTiers:                tiers,
	}
	if _, err := logicx.NewVitalityChaseConfigService(l.svcCtx).UpdateConfig(l.ctx, int64(adminID), data); err != nil {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: err.Error()}, nil
	}
	return &types.AdminWriteResp{Code: 0, Success: true, Message: "保存成功"}, nil
}
