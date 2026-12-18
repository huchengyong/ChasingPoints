package chasepoints

import (
	"context"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetChaseRedeemTiersLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取会员兑换档位
func NewGetChaseRedeemTiersLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetChaseRedeemTiersLogic {
	return &GetChaseRedeemTiersLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetChaseRedeemTiersLogic) GetChaseRedeemTiers() (resp *types.GetChaseRedeemTiersResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.GetChaseRedeemTiersResp{Success: false, Tiers: []types.ChaseRedeemTierItem{}}, nil
	}
	_, cfg, err := logicx.NewVitalityChaseConfigService(l.svcCtx).GetConfig()
	if err != nil {
		l.Logger.Errorf("读取兑换档位配置失败: %v", err)
		return &types.GetChaseRedeemTiersResp{Success: false, Tiers: []types.ChaseRedeemTierItem{}}, nil
	}
	avail, frozen := 0, false
	if l.svcCtx.ChasePointModel != nil {
		if account, aErr := l.svcCtx.ChasePointModel.FindAccountByUserID(userID); aErr == nil && account != nil {
			avail = account.AvailablePoints
			frozen = account.Frozen
		}
	}
	tiers := make([]types.ChaseRedeemTierItem, 0, len(cfg.RedeemTiers))
	for _, t := range cfg.RedeemTiers {
		if !t.Enabled {
			continue
		}
		tiers = append(tiers, types.ChaseRedeemTierItem{
			Code:       t.Code,
			Name:       t.Name,
			PointsCost: t.PointsCost,
			MemberDays: t.MemberDays,
			Enabled:    t.Enabled,
		})
	}
	return &types.GetChaseRedeemTiersResp{
		Success:         true,
		AvailablePoints: avail,
		Frozen:          frozen,
		Tiers:           tiers,
	}, nil
}
