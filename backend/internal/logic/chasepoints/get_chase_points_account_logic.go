package chasepoints

import (
	"context"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/ranking"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetChasePointsAccountLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取追分值账户及当前赛季追分线
func NewGetChasePointsAccountLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetChasePointsAccountLogic {
	return &GetChasePointsAccountLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetChasePointsAccountLogic) GetChasePointsAccount() (resp *types.GetChasePointsAccountResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.GetChasePointsAccountResp{Success: false, Watermarks: []types.ChasePointWatermarkItem{}}, nil
	}
	now := time.Now()
	_, cfg, cfgErr := logicx.NewVitalityChaseConfigService(l.svcCtx).GetConfig()
	if cfgErr != nil {
		l.Logger.Errorf("读取追分值配置失败: %v", cfgErr)
		return &types.GetChasePointsAccountResp{Success: false, Watermarks: []types.ChasePointWatermarkItem{}}, nil
	}

	var account *model.UserChasePointAccount
	if l.svcCtx.ChasePointModel != nil {
		account, err = l.svcCtx.ChasePointModel.FindAccountByUserID(userID)
		if err != nil {
			l.Logger.Errorf("读取追分账户失败: userId=%d err=%v", userID, err)
			return &types.GetChasePointsAccountResp{Success: false, Watermarks: []types.ChasePointWatermarkItem{}}, nil
		}
	}

	var seasonID int64
	var seasonName string
	if l.svcCtx.SeasonModel != nil {
		season, sErr := l.svcCtx.SeasonModel.FindByEffectiveTimeInLocationWithTx(nil, now, logicx.BizLocation(l.svcCtx))
		if sErr == nil && season != nil {
			seasonID = season.Id
			seasonName = season.Name
		}
	}

	watermarkMap := map[int]model.UserChaseWatermark{}
	if l.svcCtx.ChasePointModel != nil {
		if wm, wmErr := l.svcCtx.ChasePointModel.ListWatermarksByUserAndSeason(userID, seasonID); wmErr == nil && wm != nil {
			watermarkMap = wm
		}
	}

	rankScoreMap := map[int]int{}
	if l.svcCtx.RankingModel != nil {
		if ranks, rErr := l.svcCtx.RankingModel.ListByUserId(userID); rErr == nil {
			for _, r := range ranks {
				rankScoreMap[r.GameType] = r.RankScore
			}
		}
	}
	defaultRank := ranking.RulesFor(l.svcCtx.Config).DefaultsAt(now).RankScore

	watermarks := make([]types.ChasePointWatermarkItem, 0, 4)
	for _, gt := range model.SupportedRankingGameTypes() {
		currScore, ok := rankScoreMap[gt]
		if !ok {
			currScore = defaultRank
		}
		baseline := max(ranking.InitialRating, currScore)
		watermarkScore := baseline
		if wm, exists := watermarkMap[gt]; exists {
			baseline = wm.BaselineScore
			watermarkScore = wm.WatermarkScore
		}
		watermarks = append(watermarks, types.ChasePointWatermarkItem{
			GameType:       gt,
			GameTypeName:   gameTypeDisplayName(gt),
			BaselineScore:  baseline,
			WatermarkScore: watermarkScore,
			CurrentScore:   currScore,
			Gap:            max(watermarkScore-currScore, 0),
		})
	}

	avail, pending, frozen, frozenReason := 0, 0, false, ""
	if account != nil {
		avail = account.AvailablePoints
		pending = account.PendingPoints
		frozen = account.Frozen
		frozenReason = account.FrozenReason
	}

	return &types.GetChasePointsAccountResp{
		Success:           true,
		Enabled:           logicx.ChasePointsActiveAt(cfg, now),
		AvailablePoints:   avail,
		PendingPoints:     pending,
		Frozen:            frozen,
		FrozenReason:      frozenReason,
		CurrentSeasonId:   seasonID,
		CurrentSeasonName: seasonName,
		Watermarks:        watermarks,
	}, nil
}

func gameTypeDisplayName(gameType int) string {
	switch gameType {
	case 1:
		return "斯诺克"
	case 2:
		return "九球追分"
	case 3:
		return "中式八球"
	case 4:
		return "美式九球"
	default:
		return "未知球种"
	}
}
