package logic

import (
	"sort"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
)

type singleHighScoreCandidate struct {
	MatchId      int64
	GameType     int
	OpponentName string
	Date         time.Time
	ViewerActor  int
	Score        int
	Actions      []model.MatchAction
}

func buildSingleHighScoreRecords(candidates []singleHighScoreCandidate, limit int) []types.SingleHighScoreRecord {
	if limit <= 0 {
		limit = 10
	}

	type rankedRecord struct {
		record    types.SingleHighScoreRecord
		timestamp time.Time
	}
	ranked := make([]rankedRecord, 0, len(candidates))
	for _, candidate := range candidates {
		score := candidate.Score
		if candidate.GameType == 1 {
			score = calculateSnookerHighestBreak(candidate.Actions, candidate.ViewerActor)
		}
		ranked = append(ranked, rankedRecord{
			record: types.SingleHighScoreRecord{
				MatchId:      candidate.MatchId,
				Score:        score,
				GameType:     candidate.GameType,
				GameTypeName: GetGameTypeName(candidate.GameType),
				OpponentName: candidate.OpponentName,
				MatchTime:    FormatInstant(candidate.Date),
			},
			timestamp: candidate.Date,
		})
	}

	sort.Slice(ranked, func(i, j int) bool {
		if ranked[i].record.Score == ranked[j].record.Score {
			return ranked[i].timestamp.After(ranked[j].timestamp)
		}
		return ranked[i].record.Score > ranked[j].record.Score
	})

	records := make([]types.SingleHighScoreRecord, 0, len(ranked))
	for _, item := range ranked {
		records = append(records, item.record)
	}
	if len(records) > limit {
		return records[:limit]
	}
	return records
}

func loadUserSingleHighScoreRecords(svcCtx *svc.ServiceContext, userId int64, gameType int, limit int) ([]types.SingleHighScoreRecord, error) {
	if svcCtx == nil {
		return []types.SingleHighScoreRecord{}, nil
	}
	if !svcCtx.CompetitiveReadModelsEnabled() {
		return loadLegacyUserSingleHighScoreRecords(svcCtx, userId, gameType, limit)
	}
	if svcCtx.CompetitiveReadModel == nil {
		return []types.SingleHighScoreRecord{}, nil
	}
	records, err := svcCtx.CompetitiveReadModel.ListParticipantHighScores(userId, gameType, limit)
	if err != nil {
		return nil, err
	}
	list := make([]types.SingleHighScoreRecord, 0, len(records))
	for _, record := range records {
		score := record.MatchHighScore
		if record.GameType == 1 {
			score = record.BestBreak
		}
		list = append(list, types.SingleHighScoreRecord{
			MatchId:      record.MatchId,
			Score:        score,
			GameType:     record.GameType,
			GameTypeName: GetGameTypeName(record.GameType),
			OpponentName: record.OpponentName,
			MatchTime:    FormatInstant(record.CompletedAt),
		})
	}
	return list, nil
}

func loadLegacyUserSingleHighScoreRecords(svcCtx *svc.ServiceContext, userId int64, gameType int, limit int) ([]types.SingleHighScoreRecord, error) {
	if svcCtx == nil || svcCtx.MatchModel == nil {
		return []types.SingleHighScoreRecord{}, nil
	}
	matches, err := svcCtx.MatchModel.ListCompletedWithPerspectiveByUserId(userId, gameType)
	if err != nil {
		return nil, err
	}
	matchIDs := make([]int64, 0, len(matches))
	for _, match := range matches {
		matchIDs = append(matchIDs, match.Id)
	}
	actionMap := map[int64][]model.MatchAction{}
	if len(matchIDs) > 0 {
		actions, err := svcCtx.MatchModel.ListActiveActionsByMatchIDs(matchIDs)
		if err != nil {
			return nil, err
		}
		for _, action := range actions {
			actionMap[action.MatchId] = append(actionMap[action.MatchId], action)
		}
	}
	candidates := make([]singleHighScoreCandidate, 0, len(matches))
	for _, match := range matches {
		viewerActor := 1
		if match.IsAsOpponent {
			viewerActor = 2
		}
		candidates = append(candidates, singleHighScoreCandidate{
			MatchId:      match.Id,
			GameType:     match.GameType,
			OpponentName: match.OpponentName,
			Date:         match.MatchTime,
			ViewerActor:  viewerActor,
			Score:        match.MyScore,
			Actions:      actionMap[match.Id],
		})
	}
	return buildSingleHighScoreRecords(candidates, limit), nil
}

func LoadUserSingleHighScoreRecords(svcCtx *svc.ServiceContext, userId int64, gameType int, limit int) ([]types.SingleHighScoreRecord, error) {
	return loadUserSingleHighScoreRecords(svcCtx, userId, gameType, limit)
}

func loadUserMaxSingleScore(svcCtx *svc.ServiceContext, userId int64, gameType int) (int, error) {
	if svcCtx == nil {
		return 0, nil
	}
	if !svcCtx.CompetitiveReadModelsEnabled() {
		records, err := loadLegacyUserSingleHighScoreRecords(svcCtx, userId, gameType, 1)
		if err != nil || len(records) == 0 {
			return 0, err
		}
		return records[0].Score, nil
	}
	if svcCtx.CompetitiveReadModel == nil {
		return 0, nil
	}
	stats, err := svcCtx.CompetitiveReadModel.FindStats(userId, gameType)
	if err != nil || stats == nil {
		return 0, err
	}
	if gameType == 1 {
		return stats.HighestBreak, nil
	}
	return stats.HighestScore, nil
}

func LoadUserMaxSingleScore(svcCtx *svc.ServiceContext, userId int64, gameType int) (int, error) {
	return loadUserMaxSingleScore(svcCtx, userId, gameType)
}
