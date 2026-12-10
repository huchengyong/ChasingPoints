package vitality

import (
	"context"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetVitalityLogsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取活力值流水
func NewGetVitalityLogsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetVitalityLogsLogic {
	return &GetVitalityLogsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetVitalityLogsLogic) GetVitalityLogs(req *types.GetVitalityLogsReq) (resp *types.GetVitalityLogsResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.GetVitalityLogsResp{Success: false, List: []types.VitalityLogItem{}}, nil
	}
	page, pageSize := 1, 20
	if req != nil {
		if req.Page > 0 {
			page = req.Page
		}
		if req.PageSize > 0 {
			pageSize = min(req.PageSize, 100)
		}
	}
	if l.svcCtx == nil || l.svcCtx.VitalityModel == nil {
		return &types.GetVitalityLogsResp{Success: true, Page: page, PageSize: pageSize, List: []types.VitalityLogItem{}}, nil
	}
	rows, total, err := l.svcCtx.VitalityModel.ListLogs(userID, page, pageSize)
	if err != nil {
		l.Logger.Errorf("查询活力值流水失败: userId=%d err=%v", userID, err)
		return &types.GetVitalityLogsResp{Success: false, List: []types.VitalityLogItem{}}, nil
	}
	items := make([]types.VitalityLogItem, 0, len(rows))
	for _, r := range rows {
		items = append(items, types.VitalityLogItem{
			Id:           r.Id,
			BizType:      r.BizType,
			ChangeAmount: r.ChangeAmount,
			BalanceAfter: r.BalanceAfter,
			MatchId:      r.MatchId,
			Remark:       r.Remark,
			BizDate:      r.BizDate,
			CreatedAt:    logicx.FormatUTC8RFC3339(r.CreatedAt),
		})
	}
	return &types.GetVitalityLogsResp{
		Success:  true,
		Total:    total,
		Page:     page,
		PageSize: pageSize,
		List:     items,
	}, nil
}
