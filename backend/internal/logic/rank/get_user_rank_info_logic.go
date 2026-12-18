package rank

import (
	"context"
	"time"

	"chasing_points/internal/ranking"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetUserRankInfoLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取用户段位信息
func NewGetUserRankInfoLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetUserRankInfoLogic {
	return &GetUserRankInfoLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetUserRankInfoLogic) GetUserRankInfo(req *types.GetUserRankInfoReq) (resp *types.GetUserRankInfoResp, err error) {
	// 从上下文获取用户ID
	userId, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.GetUserRankInfoResp{
			Success: false,
		}, nil
	}

	// 获取或创建用户段位信息
	gameType := 3
	if req != nil && req.GameType > 0 {
		gameType = req.GameType
	}

	row, err := l.svcCtx.RankingModel.FindByUserIdAndGameType(userId, gameType)
	if err != nil {
		l.Logger.Errorf("获取用户段位失败: %v", err)
		return &types.GetUserRankInfoResp{
			Success: false,
		}, nil
	}
	rules := ranking.RulesFor(l.svcCtx.Config)
	now := time.Now()
	if row == nil {
		row = defaultRankingRow(rules, userId, gameType, now)
	}

	configs, err := l.svcCtx.RankingModel.GetAllRankConfigs()
	if err != nil {
		l.Logger.Errorf("获取段位配置失败: %v", err)
		return &types.GetUserRankInfoResp{
			Success: false,
		}, nil
	}
	rankInfo := buildRankInfo(row, buildRankConfigByLevel(configs), rules, now)
	if rankInfo == nil {
		l.Logger.Errorf("获取段位配置失败: 段位等级 %d 不存在", row.RankLevel)
		return &types.GetUserRankInfoResp{Success: false}, nil
	}
	chaseEnabled, watermarks := loadUserCurrentChaseWatermarks(l.svcCtx, userId, now)
	applyChaseLineToRankInfo(rankInfo, gameType, chaseEnabled, watermarks)

	return &types.GetUserRankInfoResp{
		Success:  true,
		RankInfo: rankInfo,
	}, nil
}
