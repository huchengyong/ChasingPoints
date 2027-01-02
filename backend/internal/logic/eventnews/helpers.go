package eventnews

import (
	"errors"
	"fmt"
	"net/url"
	"sort"
	"strconv"
	"strings"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	qiniuupload "chasing_points/internal/pkg/qiniu"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
)

const eventNewsDateLayout = "2006-01-02"
const (
	wstImageHost                    = "images.gc.wstservices.co.uk"
	defaultCDNPublicDomain          = "https://cdn.zhuifen.cn"
	wstFallbackEventCoverKey        = "static/images/wst-fallback/default-event-cover.png"
	wstFallbackPlayerAvatarKey      = "static/images/wst-fallback/wst-player-placeholder.png"
	wstMirroredPlayerPathPrefix     = "/wst/players/"
	wstMirroredTournamentPathPrefix = "/wst/tournaments/"
	wstDefaultCoverSuffix           = "/wst-default-event-cover.png"
)

type wstMediaPolicy struct {
	authorized   bool
	publicDomain string
}

func newWSTMediaPolicy(svcCtx *svc.ServiceContext) wstMediaPolicy {
	policy := wstMediaPolicy{
		publicDomain: defaultCDNPublicDomain,
	}
	if svcCtx == nil {
		return policy
	}
	policy.authorized = svcCtx.Config.WSTMediaAuthorized()
	if domain := strings.TrimSpace(svcCtx.Config.Qiniu.PublicDomain); domain != "" {
		policy.publicDomain = domain
	}
	return policy
}

func (p wstMediaPolicy) resolvedPublicDomain() string {
	if domain := strings.TrimSpace(p.publicDomain); domain != "" {
		return domain
	}
	return defaultCDNPublicDomain
}

func (p wstMediaPolicy) fallbackEventCoverURL() string {
	return qiniuupload.JoinPublicURL(p.resolvedPublicDomain(), wstFallbackEventCoverKey)
}

func (p wstMediaPolicy) fallbackPlayerAvatarURL() string {
	return qiniuupload.JoinPublicURL(p.resolvedPublicDomain(), wstFallbackPlayerAvatarKey)
}

// PublicWSTPlayerAvatarFallbackURL 返回未授权时公开接口使用的默认球员头像地址。
func PublicWSTPlayerAvatarFallbackURL(svcCtx *svc.ServiceContext) string {
	return newWSTMediaPolicy(svcCtx).fallbackPlayerAvatarURL()
}

var eventNewsNow = time.Now
var shanghaiLocation = time.FixedZone("UTC+8", 8*60*60)

type eventNewsDateWindow struct {
	From string
	To   string
}

func normalizeEventNewsPage(page, pageSize int) (int, int) {
	if page <= 0 {
		page = 1
	}
	if pageSize <= 0 {
		pageSize = 20
	}
	if pageSize > 100 {
		pageSize = 100
	}
	return page, pageSize
}

func buildEventNewsDateWindow(req *types.GetEventNewsListReq, now time.Time) (eventNewsDateWindow, error) {
	if req == nil {
		return eventNewsDateWindow{}, errors.New("请求参数错误")
	}

	fromText := strings.TrimSpace(req.From)
	toText := strings.TrimSpace(req.To)
	hasFrom := fromText != ""
	hasTo := toText != ""
	if hasFrom != hasTo {
		return eventNewsDateWindow{}, errors.New("请求参数错误")
	}

	if hasFrom {
		fromDate, err := parseEventNewsDate(fromText)
		if err != nil {
			return eventNewsDateWindow{}, err
		}
		toDate, err := parseEventNewsDate(toText)
		if err != nil {
			return eventNewsDateWindow{}, err
		}
		if toDate.Before(fromDate) {
			return eventNewsDateWindow{}, errors.New("请求参数错误")
		}

		return eventNewsDateWindow{
			From: fromDate.Format(eventNewsDateLayout),
			To:   toDate.Format(eventNewsDateLayout),
		}, nil
	}

	year := req.Year
	if year <= 0 {
		year = now.In(shanghaiLocation).Year()
	}
	if year <= 0 {
		return eventNewsDateWindow{}, errors.New("请求参数错误")
	}

	return eventNewsDateWindow{
		From: fmt.Sprintf("%04d-01-01", year),
		To:   fmt.Sprintf("%04d-12-31", year),
	}, nil
}

func parseEventNewsDate(value string) (time.Time, error) {
	trimmed := strings.TrimSpace(value)
	if trimmed == "" {
		return time.Time{}, errors.New("请求参数错误")
	}

	parsed, err := time.Parse(eventNewsDateLayout, trimmed)
	if err != nil {
		return time.Time{}, errors.New("请求参数错误")
	}
	return parsed, nil
}

func filterEventNewsItemsByDateWindow(items []model.EventNews, tournamentMap map[int64]*model.Tournament, window eventNewsDateWindow) []model.EventNews {
	if window.From == "" && window.To == "" {
		return append([]model.EventNews{}, items...)
	}

	filtered := make([]model.EventNews, 0, len(items))
	for _, item := range items {
		tournament := tournamentMap[item.TournamentId]
		startDate, endDate, ok := resolveEventNewsDateRange(item, tournament)
		if !ok {
			continue
		}
		if eventNewsDateWindowOverlaps(window, startDate, endDate) {
			filtered = append(filtered, item)
		}
	}
	return filtered
}

func resolveEventNewsDateRange(item model.EventNews, tournament *model.Tournament) (string, string, bool) {
	startDate := firstNonEmptyDateString(tournamentStartDate(tournament), item.StartDate)
	endDate := firstNonEmptyDateString(tournamentEndDate(tournament), item.EndDate)
	if startDate == "" && endDate == "" {
		return "", "", false
	}
	if startDate == "" {
		startDate = endDate
	}
	if endDate == "" {
		endDate = startDate
	}
	if startDate == "" || endDate == "" {
		return "", "", false
	}
	if endDate < startDate {
		return "", "", false
	}
	return startDate, endDate, true
}

func tournamentStartDate(item *model.Tournament) string {
	if item == nil || item.StartDate == nil {
		return ""
	}
	return item.StartDate.Format(eventNewsDateLayout)
}

func tournamentEndDate(item *model.Tournament) string {
	if item == nil || item.EndDate == nil {
		return ""
	}
	return item.EndDate.Format(eventNewsDateLayout)
}

func firstNonEmptyDateString(left string, right *time.Time) string {
	if strings.TrimSpace(left) != "" {
		return strings.TrimSpace(left)
	}
	if right == nil {
		return ""
	}
	return right.Format(eventNewsDateLayout)
}

func eventNewsDateWindowOverlaps(window eventNewsDateWindow, startDate, endDate string) bool {
	if window.From == "" || window.To == "" || startDate == "" || endDate == "" {
		return false
	}
	return !(endDate < window.From || startDate > window.To)
}

// players 用于把摘要比分里的球员名换成中文名，可为 nil。
func mapEventNewsInfo(item model.EventNews, tournament *model.Tournament, matches []model.TournamentMatch, players map[int64]model.Player, mediaPolicy wstMediaPolicy) types.EventNewsInfo {
	official := isOfficialEventNews(item, tournament)
	tournamentCover := ""
	if tournament != nil {
		tournamentCover = tournament.CoverImage
	}
	resp := types.EventNewsInfo{
		Id:          item.Id,
		Title:       item.Title,
		GameType:    item.GameType,
		SourceType:  item.SourceType,
		SourceName:  item.SourceName,
		SourceUrl:   item.SourceUrl,
		CoverImage:  resolveEventCoverImage(item.CoverImage, tournamentCover, official, mediaPolicy),
		Summary:     item.Summary,
		Content:     item.Content,
		Description: "",
		Country:     item.Country,
		City:        item.City,
		Venue:       item.Venue,
		Status:      item.Status,
		Published:   item.Published,
		MatchCount:  len(matches),
	}
	if item.StartDate != nil {
		resp.StartDate = item.StartDate.Format(eventNewsDateLayout)
	}
	if item.EndDate != nil {
		resp.EndDate = item.EndDate.Format(eventNewsDateLayout)
	}
	if item.StartTime != nil {
		resp.StartTime = formatEventNewsDisplayTime(item.StartTime)
	}
	if item.EndTime != nil {
		resp.EndTime = formatEventNewsDisplayTime(item.EndTime)
	}
	if item.SortTime != nil {
		resp.SortTime = logicx.FormatInstantPtr(item.SortTime)
	}
	if item.PublishedAt != nil {
		resp.PublishedAt = logicx.FormatInstantPtr(item.PublishedAt)
	}
	resp.CreatedAt = logicx.FormatInstant(item.CreatedAt)
	resp.UpdatedAt = logicx.FormatInstant(item.UpdatedAt)

	if tournament != nil {
		resp.TournamentId = tournament.Id
		resp.TournamentName = tournament.Name
		resp.Description = strings.TrimSpace(tournament.Description)
		if resp.GameType == 0 {
			resp.GameType = tournament.GameType
		}
		if resp.Country == "" {
			resp.Country = tournament.Country
		}
		if resp.City == "" {
			resp.City = tournament.City
		}
		if resp.Venue == "" {
			resp.Venue = tournament.VenueName
		}
		if resp.StartDate == "" && tournament.StartDate != nil {
			resp.StartDate = tournament.StartDate.Format(eventNewsDateLayout)
		}
		if resp.EndDate == "" && tournament.EndDate != nil {
			resp.EndDate = tournament.EndDate.Format(eventNewsDateLayout)
		}
		if resp.StartTime == "" && tournament.StartTime != nil {
			resp.StartTime = formatEventNewsDisplayTime(tournament.StartTime)
		}
		if resp.EndTime == "" && tournament.EndTime != nil {
			resp.EndTime = formatEventNewsDisplayTime(tournament.EndTime)
		}
	}
	if resp.TournamentName == "" {
		resp.TournamentName = item.Title
	}
	if resp.EndDate == "" {
		resp.EndDate = resp.StartDate
	}

	summaryMatch := pickSummaryMatch(matches)
	if summaryMatch != nil {
		resp.CurrentRoundText = summaryMatch.RoundName
		resp.LatestResultText = formatMatchSummary(*summaryMatch, players)
	}

	return resp
}

func mapEventNewsMatchInfo(eventID int64, item model.TournamentMatch, players map[int64]model.Player, eventOfficial bool, mediaPolicy wstMediaPolicy) types.EventNewsMatchInfo {
	officialMatch := isOfficialMatch(item, eventOfficial)
	homePlayerID := firstNonZeroInt64(item.HomePlayerId, item.Player1Id)
	awayPlayerID := firstNonZeroInt64(item.AwayPlayerId, item.Player2Id)
	homePlayer := players[homePlayerID]
	awayPlayer := players[awayPlayerID]
	homePlayerName := firstNonEmpty(item.HomePlayerName, buildPlayerDisplayName(homePlayer))
	awayPlayerName := firstNonEmpty(item.AwayPlayerName, buildPlayerDisplayName(awayPlayer))
	homeFirstName, homeLastName := resolvePlayerNameParts(homePlayer, homePlayerName)
	awayFirstName, awayLastName := resolvePlayerNameParts(awayPlayer, awayPlayerName)
	resp := types.EventNewsMatchInfo{
		Id:                    item.Id,
		EventId:               eventID,
		TournamentId:          item.TournamentId,
		SourceType:            item.SourceType,
		SourceMatchId:         item.SourceMatchId,
		RoundName:             item.RoundName,
		RoundOrder:            item.RoundOrder,
		MatchOrder:            item.MatchOrder,
		Status:                item.Status,
		BestOf:                item.BestOf,
		HomePlayerId:          homePlayerID,
		HomePlayerName:        homePlayerName,
		HomePlayerNameZh:      strings.TrimSpace(homePlayer.NameZh),
		HomePlayerFirstName:   homeFirstName,
		HomePlayerLastName:    homeLastName,
		HomePlayerFlagEmoji:   strings.TrimSpace(homePlayer.FlagEmoji),
		HomePlayerCountryCode: strings.TrimSpace(homePlayer.CountryCode),
		HomePlayerAvatar:      resolvePlayerAvatarWithPolicy(players, homePlayerID, officialMatch, mediaPolicy),
		AwayPlayerId:          awayPlayerID,
		AwayPlayerName:        awayPlayerName,
		AwayPlayerNameZh:      strings.TrimSpace(awayPlayer.NameZh),
		AwayPlayerFirstName:   awayFirstName,
		AwayPlayerLastName:    awayLastName,
		AwayPlayerFlagEmoji:   strings.TrimSpace(awayPlayer.FlagEmoji),
		AwayPlayerCountryCode: strings.TrimSpace(awayPlayer.CountryCode),
		AwayPlayerAvatar:      resolvePlayerAvatarWithPolicy(players, awayPlayerID, officialMatch, mediaPolicy),
		HomeScore:             item.HomeScore,
		AwayScore:             item.AwayScore,
		WinnerSide:            normalizeWinnerSide(item),
		IsPlaceholder:         item.IsPlaceholder,
		CreatedAt:             logicx.FormatInstant(item.CreatedAt),
		UpdatedAt:             logicx.FormatInstant(item.UpdatedAt),
	}
	if item.StartTime != nil {
		resp.StartTime = formatEventNewsDisplayTime(item.StartTime)
	}
	return resp
}

func eventNewsEffectiveTime(item model.EventNews) time.Time {
	switch {
	case item.SortTime != nil && !item.SortTime.IsZero():
		return item.SortTime.UTC()
	case item.StartTime != nil && !item.StartTime.IsZero():
		return item.StartTime.UTC()
	case item.StartDate != nil && !item.StartDate.IsZero():
		return item.StartDate.UTC()
	default:
		return item.CreatedAt.UTC()
	}
}

func eventNewsStatusPriority(status int) int {
	switch status {
	case model.EventNewsStatusLive:
		return 0
	case model.EventNewsStatusUpcoming:
		return 1
	case model.EventNewsStatusFinished:
		return 2
	case model.EventNewsStatusCanceled:
		return 3
	default:
		return 4
	}
}

func absDuration(d time.Duration) time.Duration {
	if d < 0 {
		return -d
	}
	return d
}

func eventNewsLess(now time.Time, left, right model.EventNews) bool {
	leftPriority := eventNewsStatusPriority(left.Status)
	rightPriority := eventNewsStatusPriority(right.Status)
	if leftPriority != rightPriority {
		return leftPriority < rightPriority
	}

	leftDelta := absDuration(now.Sub(eventNewsEffectiveTime(left)))
	rightDelta := absDuration(now.Sub(eventNewsEffectiveTime(right)))
	if leftDelta != rightDelta {
		return leftDelta < rightDelta
	}

	leftTime := eventNewsEffectiveTime(left)
	rightTime := eventNewsEffectiveTime(right)
	if !leftTime.Equal(rightTime) {
		return leftTime.After(rightTime)
	}

	return left.Id > right.Id
}

func sortEventNewsItems(items []model.EventNews, now time.Time) {
	sort.SliceStable(items, func(i, j int) bool {
		return eventNewsLess(now, items[i], items[j])
	})
}

func paginateEventNewsItems(items []model.EventNews, page, pageSize int) []model.EventNews {
	page, pageSize = normalizeEventNewsPage(page, pageSize)
	start := (page - 1) * pageSize
	if start >= len(items) {
		return []model.EventNews{}
	}

	end := start + pageSize
	if end > len(items) {
		end = len(items)
	}
	if start == end {
		return []model.EventNews{}
	}

	pageItems := make([]model.EventNews, 0, end-start)
	pageItems = append(pageItems, items[start:end]...)
	return pageItems
}

func mapTournamentInfo(item *model.Tournament, eventOfficial bool, mediaPolicy wstMediaPolicy) *types.TournamentInfo {
	if item == nil {
		return nil
	}

	official := eventOfficial || strings.EqualFold(strings.TrimSpace(item.SourceType), "official")
	info := &types.TournamentInfo{
		Id:             item.Id,
		CreatorId:      item.CreatorId,
		Name:           item.Name,
		Description:    item.Description,
		CoverImage:     resolveTournamentCoverImage(item.CoverImage, official, mediaPolicy),
		GameType:       item.GameType,
		Format:         item.Format,
		MaxPlayers:     item.MaxPlayers,
		CurrentPlayers: item.CurrentPlayers,
		Status:         item.Status,
		Country:        item.Country,
		City:           item.City,
		VenueName:      item.VenueName,
		CreatedAt:      logicx.FormatInstant(item.CreatedAt),
	}
	if item.StartDate != nil {
		info.StartDate = item.StartDate.Format(eventNewsDateLayout)
	}
	if item.EndDate != nil {
		info.EndDate = item.EndDate.Format(eventNewsDateLayout)
	}
	if item.StartTime != nil {
		info.StartTime = formatEventNewsDisplayTime(item.StartTime)
	}
	if item.EndTime != nil {
		info.EndTime = formatEventNewsDisplayTime(item.EndTime)
	}
	if info.EndDate == "" {
		info.EndDate = info.StartDate
	}
	return info
}

func pickSummaryMatch(matches []model.TournamentMatch) *model.TournamentMatch {
	if len(matches) == 0 {
		return nil
	}

	candidates := filterMatchesByStatus(matches, model.EventNewsStatusLive)
	if len(candidates) == 0 {
		candidates = filterMatchesByStatus(matches, model.EventNewsStatusUpcoming)
	}
	if len(candidates) == 0 {
		candidates = filterMatchesByStatus(matches, model.EventNewsStatusFinished)
	}
	if len(candidates) == 0 {
		candidates = append(candidates, matches...)
	}

	sort.SliceStable(candidates, func(i, j int) bool {
		if candidates[i].Status == model.EventNewsStatusUpcoming || candidates[j].Status == model.EventNewsStatusUpcoming {
			return matchSortValue(candidates[i]) < matchSortValue(candidates[j])
		}
		return matchSortValue(candidates[i]) > matchSortValue(candidates[j])
	})

	chosen := candidates[0]
	return &chosen
}

func filterMatchesByStatus(matches []model.TournamentMatch, status int) []model.TournamentMatch {
	filtered := make([]model.TournamentMatch, 0, len(matches))
	for _, match := range matches {
		if match.Status == status {
			filtered = append(filtered, match)
		}
	}
	return filtered
}

func matchSortValue(item model.TournamentMatch) int64 {
	return int64(item.RoundOrder)*1_000_000 + int64(item.MatchOrder)*1_000 + int64(item.Id)
}

// 有中文名时摘要用中文名，否则用比赛记录里的英文名。
func formatMatchSummary(item model.TournamentMatch, players map[int64]model.Player) string {
	home := firstNonEmpty(
		playerNameZh(players, firstNonZeroInt64(item.HomePlayerId, item.Player1Id)),
		displayPlayerName(item.HomePlayerName, item.Player1Id),
	)
	away := firstNonEmpty(
		playerNameZh(players, firstNonZeroInt64(item.AwayPlayerId, item.Player2Id)),
		displayPlayerName(item.AwayPlayerName, item.Player2Id),
	)
	scoreText := "-"
	if item.Status == model.EventNewsStatusLive || item.Status == model.EventNewsStatusFinished {
		scoreText = strings.TrimSpace(
			strings.Join([]string{intToString(item.HomeScore), "-", intToString(item.AwayScore)}, " "),
		)
	}
	if home == "" && away == "" {
		return scoreText
	}
	return strings.TrimSpace(home + " " + scoreText + " " + away)
}

func playerNameZh(players map[int64]model.Player, playerID int64) string {
	if playerID <= 0 {
		return ""
	}
	return strings.TrimSpace(players[playerID].NameZh)
}

// collectSummaryPlayerIDs 收集各赛讯摘要比赛的双方球员，供列表一次批量查询中文名。
func collectSummaryPlayerIDs(matchGroups ...[]model.TournamentMatch) []int64 {
	summaryMatches := make([]model.TournamentMatch, 0, len(matchGroups))
	for _, matches := range matchGroups {
		if summary := pickSummaryMatch(matches); summary != nil {
			summaryMatches = append(summaryMatches, *summary)
		}
	}
	return collectMatchPlayerIDs(summaryMatches)
}

func displayPlayerName(name string, fallbackID int64) string {
	if strings.TrimSpace(name) != "" {
		return strings.TrimSpace(name)
	}
	if fallbackID > 0 {
		return "选手#" + intToString(int(fallbackID))
	}
	return "待定"
}

func normalizeWinnerSide(item model.TournamentMatch) int {
	if item.WinnerSide != 0 {
		return item.WinnerSide
	}
	switch {
	case item.WinnerId > 0 && item.WinnerId == firstNonZeroInt64(item.HomePlayerId, item.Player1Id):
		return 1
	case item.WinnerId > 0 && item.WinnerId == firstNonZeroInt64(item.AwayPlayerId, item.Player2Id):
		return 2
	default:
		return 0
	}
}

func collectMatchPlayerIDs(matches []model.TournamentMatch) []int64 {
	seen := make(map[int64]struct{})
	ids := make([]int64, 0, len(matches)*2)
	for _, match := range matches {
		for _, id := range []int64{firstNonZeroInt64(match.HomePlayerId, match.Player1Id), firstNonZeroInt64(match.AwayPlayerId, match.Player2Id)} {
			if id <= 0 {
				continue
			}
			if _, ok := seen[id]; ok {
				continue
			}
			seen[id] = struct{}{}
			ids = append(ids, id)
		}
	}
	return ids
}

func isOfficialEventNews(item model.EventNews, tournament *model.Tournament) bool {
	if strings.EqualFold(strings.TrimSpace(item.SourceType), "official") ||
		strings.EqualFold(strings.TrimSpace(item.SourceName), "WST") {
		return true
	}
	return tournament != nil && strings.EqualFold(strings.TrimSpace(tournament.SourceType), "official")
}

func isOfficialMatch(match model.TournamentMatch, eventOfficial bool) bool {
	return eventOfficial || strings.EqualFold(strings.TrimSpace(match.SourceType), "official")
}

func isWSTImageURL(rawURL string) bool {
	value := strings.TrimSpace(rawURL)
	if value == "" {
		return false
	}
	parsed, err := url.Parse(value)
	if err != nil {
		return false
	}
	if strings.EqualFold(parsed.Hostname(), wstImageHost) {
		return true
	}
	lowerPath := strings.ToLower(parsed.Path)
	return strings.Contains(lowerPath, wstMirroredPlayerPathPrefix) ||
		strings.Contains(lowerPath, wstMirroredTournamentPathPrefix) ||
		strings.HasSuffix(lowerPath, wstDefaultCoverSuffix)
}

func resolveEventCoverImage(rawEventCover, rawTournamentCover string, official bool, policy wstMediaPolicy) string {
	if !policy.authorized {
		if official || isWSTImageURL(rawEventCover) || isWSTImageURL(rawTournamentCover) {
			return policy.fallbackEventCoverURL()
		}
	}
	if cover := sanitizePublicImageURL(rawEventCover); cover != "" {
		return cover
	}
	return sanitizePublicImageURL(rawTournamentCover)
}

func resolveTournamentCoverImage(rawCover string, official bool, policy wstMediaPolicy) string {
	if !policy.authorized {
		if official || isWSTImageURL(rawCover) {
			return policy.fallbackEventCoverURL()
		}
	}
	return sanitizePublicImageURL(rawCover)
}

func resolvePlayerAvatarWithPolicy(players map[int64]model.Player, playerID int64, officialMatch bool, policy wstMediaPolicy) string {
	if playerID <= 0 {
		return ""
	}
	player, ok := players[playerID]
	if !policy.authorized {
		if officialMatch ||
			(ok && strings.EqualFold(strings.TrimSpace(player.SourceType), "official")) ||
			(ok && isWSTImageURL(player.Avatar)) {
			return policy.fallbackPlayerAvatarURL()
		}
	}
	if !ok {
		return ""
	}
	return sanitizePublicImageURL(player.Avatar)
}

func sanitizePublicImageURL(rawURL string) string {
	value := strings.TrimSpace(rawURL)
	if value == "" {
		return ""
	}
	parsed, err := url.Parse(value)
	if err == nil && strings.EqualFold(parsed.Hostname(), wstImageHost) {
		return ""
	}
	return value
}

func buildPlayerDisplayName(player model.Player) string {
	return firstNonEmpty(
		player.DisplayName,
		strings.TrimSpace(strings.TrimSpace(player.FirstName)+" "+strings.TrimSpace(player.LastName)),
	)
}

func resolvePlayerNameParts(player model.Player, fallbackName string) (string, string) {
	firstName := strings.TrimSpace(player.FirstName)
	lastName := strings.TrimSpace(player.LastName)
	if firstName != "" || lastName != "" {
		return firstName, lastName
	}
	return splitPlayerName(fallbackName)
}

func splitPlayerName(name string) (string, string) {
	text := strings.TrimSpace(name)
	if text == "" || text == "待定" {
		return "", text
	}

	parts := strings.Fields(text)
	if len(parts) <= 1 {
		return "", text
	}

	firstName := strings.Join(parts[:len(parts)-1], " ")
	lastName := parts[len(parts)-1]
	return firstName, lastName
}

func formatEventNewsDisplayTime(value *time.Time) string {
	return logicx.FormatInstantPtr(value)
}

func firstNonZeroInt64(values ...int64) int64 {
	for _, value := range values {
		if value > 0 {
			return value
		}
	}
	return 0
}

func firstNonEmpty(values ...string) string {
	for _, value := range values {
		if strings.TrimSpace(value) != "" {
			return strings.TrimSpace(value)
		}
	}
	return ""
}

func intToString(value int) string {
	return strconv.Itoa(value)
}
