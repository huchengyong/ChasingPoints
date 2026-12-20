package cn.dianzaozao.zhuifen.features.news

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

/** 赛讯模块测试夹具，对齐 `backend/chasing_points.api` 与 iOS `EventNewsFixtures.swift`。 */
internal object EventNewsTestFixtures {
    fun time(iso: String): Instant =
        AppFormat.parseDateTime(iso) ?: error("Invalid test timestamp: $iso")

    fun makeGuestSession(server: StubHttpServer): SessionStore =
        server.makeSession(credentialStore = InMemoryCredentialStore())

    suspend fun makeSignedInSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    fun eventNewsModel(
        id: Long = 1L,
        title: String = "",
        sourceType: String = "",
        sourceName: String = "",
        coverImage: String = "",
        summary: String = "",
        tournamentName: String = "",
        gameType: Int = 1,
        country: String = "",
        city: String = "",
        venue: String = "",
        startDate: String = "",
        endDate: String = "",
        startTime: String? = null,
        endTime: String? = null,
        status: Int = 0,
        currentRoundText: String = "",
        latestResultText: String = "",
        matchCount: Int = 0,
    ): EventNewsItem = EventNewsItem(
        id = id,
        title = title,
        sourceType = sourceType,
        sourceName = sourceName,
        coverImage = coverImage,
        summary = summary,
        tournamentName = tournamentName,
        gameType = gameType,
        country = country,
        city = city,
        venue = venue,
        startDate = startDate,
        endDate = endDate,
        startTime = startTime,
        endTime = endTime,
        status = status,
        currentRoundText = currentRoundText,
        latestResultText = latestResultText,
        matchCount = matchCount,
    )

    fun matchModel(
        id: Long = 1L,
        sourceType: String = "",
        roundName: String = "",
        roundOrder: Int = 0,
        matchOrder: Int = 0,
        startTime: String = "",
        status: Int = 0,
        bestOf: Int = 0,
        homePlayerName: String = "",
        homePlayerNameZh: String? = null,
        homePlayerFirstName: String? = null,
        homePlayerLastName: String? = null,
        homePlayerFlagEmoji: String? = null,
        homePlayerCountryCode: String? = null,
        homePlayerAvatar: String? = null,
        awayPlayerName: String = "",
        awayPlayerNameZh: String? = null,
        awayPlayerFirstName: String? = null,
        awayPlayerLastName: String? = null,
        awayPlayerFlagEmoji: String? = null,
        awayPlayerCountryCode: String? = null,
        awayPlayerAvatar: String? = null,
        homeScore: Int = 0,
        awayScore: Int = 0,
        winnerSide: Int = 0,
        isPlaceholder: Boolean = false,
    ): EventNewsMatchInfo = EventNewsMatchInfo(
        id = id,
        sourceType = sourceType,
        roundName = roundName,
        roundOrder = roundOrder,
        matchOrder = matchOrder,
        startTime = startTime,
        status = status,
        bestOf = bestOf,
        homePlayerName = homePlayerName,
        homePlayerNameZh = homePlayerNameZh,
        homePlayerFirstName = homePlayerFirstName,
        homePlayerLastName = homePlayerLastName,
        homePlayerFlagEmoji = homePlayerFlagEmoji,
        homePlayerCountryCode = homePlayerCountryCode,
        homePlayerAvatar = homePlayerAvatar,
        awayPlayerName = awayPlayerName,
        awayPlayerNameZh = awayPlayerNameZh,
        awayPlayerFirstName = awayPlayerFirstName,
        awayPlayerLastName = awayPlayerLastName,
        awayPlayerFlagEmoji = awayPlayerFlagEmoji,
        awayPlayerCountryCode = awayPlayerCountryCode,
        awayPlayerAvatar = awayPlayerAvatar,
        homeScore = homeScore,
        awayScore = awayScore,
        winnerSide = winnerSide,
        isPlaceholder = isPlaceholder,
    )

    fun eventNewsJson(
        id: Long = 18L,
        title: String = "斯诺克赛事",
        sourceType: String = "official",
        sourceName: String = "WST",
        coverImage: String = "",
        summary: String = "",
        tournamentName: String = "Tour Championship 2026",
        gameType: Int = 1,
        country: String = "China",
        city: String = "Shenzhen",
        venue: String = "",
        startDate: String = "2026-03-30",
        endDate: String = "2026-04-05",
        startTime: String? = null,
        endTime: String? = null,
        status: Int = 1,
        currentRoundText: String = "",
        latestResultText: String = "",
        matchCount: Int = 0,
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("source_type", sourceType)
        put("source_name", sourceName)
        put("source_url", "")
        put("cover_image", coverImage)
        put("summary", summary)
        put("content", "")
        put("description", "")
        put("tournament_id", 0)
        put("tournament_name", tournamentName)
        put("game_type", gameType)
        put("country", country)
        put("city", city)
        put("venue", venue)
        put("start_date", startDate)
        put("end_date", endDate)
        if (startTime != null) put("start_time", startTime)
        if (endTime != null) put("end_time", endTime)
        put("status", status)
        put("current_round_text", currentRoundText)
        put("latest_result_text", latestResultText)
        put("match_count", matchCount)
        put("sort_time", "")
        put("published", true)
        put("published_at", "")
        put("created_at", "")
        put("updated_at", "")
    }

    fun tournamentJson(
        id: Long = 3L,
        name: String = "赛事实体",
        coverImage: String = "",
        country: String = "China",
        city: String = "Shenzhen",
        venueName: String = "",
        startDate: String = "2026-03-30",
        endDate: String = "2026-04-05",
        startTime: String? = null,
        endTime: String? = null,
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("creator_id", 1)
        put("creator_name", "官方")
        put("name", name)
        put("description", "")
        put("cover_image", coverImage)
        put("game_type", 1)
        put("format", 1)
        put("max_players", 16)
        put("current_players", 16)
        put("status", 1)
        put("country", country)
        put("city", city)
        put("venue_name", venueName)
        put("start_date", startDate)
        put("end_date", endDate)
        if (startTime != null) put("start_time", startTime)
        if (endTime != null) put("end_time", endTime)
        put("created_at", "")
    }

    fun matchJson(
        id: Long = 88L,
        sourceType: String = "official",
        roundName: String = "Final",
        roundOrder: Int = 70,
        matchOrder: Int = 1,
        startTime: String = "2026-04-02T20:00:00+08:00",
        status: Int = 0,
        bestOf: Int = 19,
        homePlayerName: String = "Yuan Sijun",
        awayPlayerName: String = "Wu Yize",
        homeScore: Int = 0,
        awayScore: Int = 0,
        winnerSide: Int = 0,
        isPlaceholder: Boolean = false,
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("event_id", 18)
        put("tournament_id", 3)
        put("source_type", sourceType)
        put("source_match_id", "m-$id")
        put("round_name", roundName)
        put("round_order", roundOrder)
        put("match_order", matchOrder)
        put("start_time", startTime)
        put("status", status)
        put("best_of", bestOf)
        put("home_player_id", 101)
        put("home_player_name", homePlayerName)
        put("away_player_id", 102)
        put("away_player_name", awayPlayerName)
        put("home_score", homeScore)
        put("away_score", awayScore)
        put("winner_side", winnerSide)
        put("is_placeholder", isPlaceholder)
        put("created_at", "")
        put("updated_at", "")
    }

    fun listResponseJson(
        total: Int = 1,
        list: List<JSONObject> = listOf(eventNewsJson()),
    ): String = JSONObject().apply {
        put("success", true)
        put("total", total)
        put("list", JSONArray(list))
    }.toString()

    fun viewResponseJson(
        eventNews: JSONObject? = eventNewsJson(),
        tournament: JSONObject? = null,
        matches: List<JSONObject> = emptyList(),
    ): String = JSONObject().apply {
        put("success", true)
        put("event_news", eventNews ?: JSONObject.NULL)
        if (tournament != null) put("tournament", tournament)
        put("matches", JSONArray(matches))
    }.toString()
}
