package eventnews

import (
	"context"
	"testing"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/types"
)

func TestSanitizePublicImageURLFiltersWSTHost(t *testing.T) {
	for _, value := range []string{
		"https://images.gc.wstservices.co.uk/player.png",
		"https://IMAGES.GC.WSTSERVICES.CO.UK/cover.jpg",
		"//images.gc.wstservices.co.uk/cover.webp",
	} {
		if got := sanitizePublicImageURL(value); got != "" {
			t.Fatalf("expected WST URL to be filtered: input=%q output=%q", value, got)
		}
	}

	for _, value := range []string{
		"https://cdn.example.com/wst/player.png",
		"https://images.gc.wstservices.co.uk.evil.example/cover.png",
	} {
		if got := sanitizePublicImageURL(value); got != value {
			t.Fatalf("expected non-WST URL to remain: input=%q output=%q", value, got)
		}
	}
}

func TestMapEventNewsInfoPrefersMirroredTournamentCover(t *testing.T) {
	policy := wstMediaPolicy{authorized: true, publicDomain: "https://cdn.example.com"}
	info := mapEventNewsInfo(model.EventNews{
		Title:      "WST Event",
		SourceType: "official",
		SourceName: "WST",
		CoverImage: "https://images.gc.wstservices.co.uk/event.png",
	}, &model.Tournament{
		Name:       "WST Tournament",
		CoverImage: "https://cdn.example.com/wst/tournaments/cover.png",
	}, nil, nil, policy)

	if info.CoverImage != "https://cdn.example.com/wst/tournaments/cover.png" {
		t.Fatalf("expected mirrored tournament cover, got %#v", info)
	}
}

func TestEventNewsMappingsDoNotReturnResidualWSTImages(t *testing.T) {
	policy := wstMediaPolicy{authorized: true, publicDomain: "https://cdn.example.com"}
	info := mapEventNewsInfo(model.EventNews{
		Title:      "WST Event",
		SourceType: "official",
		SourceName: "WST",
		CoverImage: "https://images.gc.wstservices.co.uk/event.png",
	}, &model.Tournament{
		Name:       "WST Tournament",
		CoverImage: "https://images.gc.wstservices.co.uk/tournament.png",
	}, nil, nil, policy)
	if info.CoverImage != "" {
		t.Fatalf("expected residual WST event cover to be empty, got %#v", info)
	}

	tournament := mapTournamentInfo(&model.Tournament{
		Name:       "WST Tournament",
		CoverImage: "https://images.gc.wstservices.co.uk/tournament.png",
	}, true, policy)
	if tournament.CoverImage != "" {
		t.Fatalf("expected residual WST tournament cover to be empty, got %#v", tournament)
	}

	players := map[int64]model.Player{
		1: {Id: 1, Avatar: "https://images.gc.wstservices.co.uk/player.png"},
		2: {Id: 2, Avatar: "https://cdn.example.com/wst/players/player.png"},
	}
	if got := resolvePlayerAvatarWithPolicy(players, 1, true, policy); got != "" {
		t.Fatalf("expected residual WST player avatar to be empty, got %q", got)
	}
	if got := resolvePlayerAvatarWithPolicy(players, 2, true, policy); got != "https://cdn.example.com/wst/players/player.png" {
		t.Fatalf("expected mirrored player avatar, got %q", got)
	}
}

func TestWSTMediaUnauthorizedReturnsFallbackAndIsolatesCache(t *testing.T) {
	const (
		wantCover  = "https://cdn.zhuifen.cn/static/images/wst-fallback/default-event-cover.png"
		wantAvatar = "https://cdn.zhuifen.cn/static/images/wst-fallback/wst-player-placeholder.png"
		realCover  = "https://cdn.zhuifen.cn/wst/tournaments/real.png"
		realAvatar = "https://cdn.zhuifen.cn/wst/players/real.png"
		customCov  = "https://cdn.zhuifen.cn/custom/event.png"
		customAvt  = "https://cdn.zhuifen.cn/custom/player.png"
	)

	svcCtx := newEventNewsTestSvc(t)
	attachEventNewsTestRedis(t, svcCtx)
	defer withEventNewsNow(time.Date(2026, 3, 23, 12, 0, 0, 0, time.UTC))()

	start := time.Date(2026, 3, 23, 0, 0, 0, 0, time.UTC)
	end := time.Date(2026, 3, 25, 0, 0, 0, 0, time.UTC)

	wstTour := createTournament(t, svcCtx, &model.Tournament{
		Name:       "WST Open",
		SourceType: "official",
		CoverImage: realCover,
		GameType:   1,
		Status:     model.EventNewsStatusLive,
		StartDate:  mustTimePtr(start),
		EndDate:    mustTimePtr(end),
	})
	wstEvent := createEvent(t, svcCtx, &model.EventNews{
		Title:        "WST Open",
		TournamentId: wstTour.Id,
		GameType:     1,
		SourceType:   "official",
		SourceName:   "WST",
		CoverImage:   "",
		Status:       model.EventNewsStatusLive,
		Published:    true,
		SortTime:     mustTimePtr(start),
	})
	wstEmptyTour := createTournament(t, svcCtx, &model.Tournament{
		Name:       "WST Empty Cover",
		SourceType: "official",
		CoverImage: "",
		GameType:   1,
		Status:     model.EventNewsStatusUpcoming,
		StartDate:  mustTimePtr(start),
		EndDate:    mustTimePtr(end),
	})
	wstEmptyEvent := createEvent(t, svcCtx, &model.EventNews{
		Title:        "WST Empty Cover",
		TournamentId: wstEmptyTour.Id,
		GameType:     1,
		SourceType:   "official",
		SourceName:   "WST",
		Status:       model.EventNewsStatusUpcoming,
		Published:    true,
		SortTime:     mustTimePtr(start),
	})
	customTour := createTournament(t, svcCtx, &model.Tournament{
		Name:       "Club Open",
		SourceType: "manual",
		CoverImage: customCov,
		GameType:   3,
		Status:     model.EventNewsStatusLive,
		StartDate:  mustTimePtr(start),
		EndDate:    mustTimePtr(end),
	})
	customEvent := createEvent(t, svcCtx, &model.EventNews{
		Title:        "Club Open",
		TournamentId: customTour.Id,
		GameType:     3,
		SourceType:   "manual",
		SourceName:   "Club",
		CoverImage:   customCov,
		Status:       model.EventNewsStatusLive,
		Published:    true,
		SortTime:     mustTimePtr(start),
	})

	p1 := createPlayer(t, svcCtx, &model.Player{SourceType: "official", DisplayName: "Player One", Avatar: realAvatar})
	p2 := createPlayer(t, svcCtx, &model.Player{SourceType: "official", DisplayName: "Player Two", Avatar: ""})
	p3 := createPlayer(t, svcCtx, &model.Player{SourceType: "manual", DisplayName: "Club Player", Avatar: customAvt})
	p4 := createPlayer(t, svcCtx, &model.Player{SourceType: "manual", DisplayName: "Club Player 2", Avatar: "https://cdn.zhuifen.cn/wst/players/leak.png"})

	createMatch(t, svcCtx, &model.TournamentMatch{
		TournamentId: wstTour.Id,
		SourceType:   "official",
		RoundName:    "Final",
		Status:       model.EventNewsStatusLive,
		HomePlayerId: p1.Id,
		AwayPlayerId: p2.Id,
	})
	createMatch(t, svcCtx, &model.TournamentMatch{
		TournamentId: customTour.Id,
		SourceType:   "manual",
		RoundName:    "Final",
		Status:       model.EventNewsStatusLive,
		HomePlayerId: p3.Id,
		AwayPlayerId: p4.Id,
	})

	ctx := context.Background()
	listReq := &types.GetEventNewsListReq{Page: 1, PageSize: 20, Year: 2026, Status: -1}

	// 1. unauthorized (false): official events/players return fallback; custom non-WST preserved; WST leak replaced
	svcCtx.Config.WSTSync.MediaAuthorized = false
	listUnauth, err := NewGetEventNewsListLogic(ctx, svcCtx).GetEventNewsList(listReq)
	if err != nil || !listUnauth.Success {
		t.Fatalf("list unauthorized failed: resp=%#v err=%v", listUnauth, err)
	}
	if len(listUnauth.List) != 3 {
		t.Fatalf("expected 3 events in unauthorized list, got %d", len(listUnauth.List))
	}
	byID := map[int64]types.EventNewsInfo{}
	for _, it := range listUnauth.List {
		byID[it.Id] = it
	}
	if byID[wstEvent.Id].CoverImage != wantCover {
		t.Fatalf("wstEvent cover = %q, want %q", byID[wstEvent.Id].CoverImage, wantCover)
	}
	if byID[wstEmptyEvent.Id].CoverImage != wantCover {
		t.Fatalf("wstEmptyEvent cover = %q, want %q", byID[wstEmptyEvent.Id].CoverImage, wantCover)
	}
	if byID[customEvent.Id].CoverImage != customCov {
		t.Fatalf("customEvent cover = %q, want %q", byID[customEvent.Id].CoverImage, customCov)
	}

	viewUnauth, err := NewGetEventNewsViewLogic(ctx, svcCtx).GetEventNewsView(&types.GetEventNewsViewReq{EventId: wstEvent.Id})
	if err != nil || !viewUnauth.Success {
		t.Fatalf("view unauthorized failed: resp=%#v err=%v", viewUnauth, err)
	}
	if viewUnauth.EventNews.CoverImage != wantCover || viewUnauth.Tournament.CoverImage != wantCover {
		t.Fatalf("unexpected unauthorized view covers: event=%q tournament=%q", viewUnauth.EventNews.CoverImage, viewUnauth.Tournament.CoverImage)
	}
	if viewUnauth.Matches[0].HomePlayerAvatar != wantAvatar || viewUnauth.Matches[0].AwayPlayerAvatar != wantAvatar {
		t.Fatalf("unexpected unauthorized avatars: home=%q away=%q", viewUnauth.Matches[0].HomePlayerAvatar, viewUnauth.Matches[0].AwayPlayerAvatar)
	}

	customViewUnauth, err := NewGetEventNewsViewLogic(ctx, svcCtx).GetEventNewsView(&types.GetEventNewsViewReq{EventId: customEvent.Id})
	if err != nil || !customViewUnauth.Success {
		t.Fatalf("custom view unauthorized failed: resp=%#v err=%v", customViewUnauth, err)
	}
	if customViewUnauth.EventNews.CoverImage != customCov || customViewUnauth.Tournament.CoverImage != customCov {
		t.Fatalf("custom cover should stay untouched: event=%q tournament=%q", customViewUnauth.EventNews.CoverImage, customViewUnauth.Tournament.CoverImage)
	}
	if customViewUnauth.Matches[0].HomePlayerAvatar != customAvt || customViewUnauth.Matches[0].AwayPlayerAvatar != wantAvatar {
		t.Fatalf("unexpected custom avatars: home=%q away=%q", customViewUnauth.Matches[0].HomePlayerAvatar, customViewUnauth.Matches[0].AwayPlayerAvatar)
	}

	// 2. authorized (true) with SAME Redis & cache version: must NOT hit unauthorized cache
	svcCtx.Config.WSTSync.MediaAuthorized = true
	listAuth, err := NewGetEventNewsListLogic(ctx, svcCtx).GetEventNewsList(listReq)
	if err != nil || !listAuth.Success {
		t.Fatalf("list authorized failed: resp=%#v err=%v", listAuth, err)
	}
	authByID := map[int64]types.EventNewsInfo{}
	for _, it := range listAuth.List {
		authByID[it.Id] = it
	}
	if authByID[wstEvent.Id].CoverImage != realCover {
		t.Fatalf("expected authorized real cover %q, got %q", realCover, authByID[wstEvent.Id].CoverImage)
	}
	if authByID[wstEmptyEvent.Id].CoverImage != "" {
		t.Fatalf("expected authorized empty cover to stay empty, got %q", authByID[wstEmptyEvent.Id].CoverImage)
	}

	viewAuth, err := NewGetEventNewsViewLogic(ctx, svcCtx).GetEventNewsView(&types.GetEventNewsViewReq{EventId: wstEvent.Id})
	if err != nil || !viewAuth.Success {
		t.Fatalf("view authorized failed: resp=%#v err=%v", viewAuth, err)
	}
	if viewAuth.EventNews.CoverImage != realCover || viewAuth.Tournament.CoverImage != realCover {
		t.Fatalf("expected authorized real covers, got event=%q tournament=%q", viewAuth.EventNews.CoverImage, viewAuth.Tournament.CoverImage)
	}
	if viewAuth.Matches[0].HomePlayerAvatar != realAvatar || viewAuth.Matches[0].AwayPlayerAvatar != "" {
		t.Fatalf("expected authorized avatars (real/empty), got home=%q away=%q", viewAuth.Matches[0].HomePlayerAvatar, viewAuth.Matches[0].AwayPlayerAvatar)
	}

	// 3. flip back to unauthorized: must still return fallback (cache isolated in both directions)
	svcCtx.Config.WSTSync.MediaAuthorized = false
	viewUnauthAgain, err := NewGetEventNewsViewLogic(ctx, svcCtx).GetEventNewsView(&types.GetEventNewsViewReq{EventId: wstEvent.Id})
	if err != nil || !viewUnauthAgain.Success {
		t.Fatalf("view unauthorized again failed: resp=%#v err=%v", viewUnauthAgain, err)
	}
	if viewUnauthAgain.EventNews.CoverImage != wantCover || viewUnauthAgain.Matches[0].HomePlayerAvatar != wantAvatar {
		t.Fatalf("cache leaked authorized media into unauthorized response: %#v", viewUnauthAgain)
	}
}
