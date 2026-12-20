package cn.dianzaozao.zhuifen.features.season

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import org.json.JSONArray
import org.json.JSONObject

/** 赛季接口与换季提醒的测试夹具，字段与 `backend/chasing_points.api` 及 iOS `SeasonFixtures.swift` 对齐。 */
internal object SeasonFixtures {
    suspend fun makeSignedInSession(server: StubHttpServer): SessionStore {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json(
                AuthFixtures.userInfoResponseJson(
                    AuthFixtures.userInfoJson(id = 42L, nickname = "老王"),
                ),
            ),
        )
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(store)
        session.restore()
        return session
    }

    fun makeGuestSession(server: StubHttpServer): SessionStore =
        server.makeSession(InMemoryCredentialStore())

    fun seasonObj(
        id: Long = 2L,
        name: String = "S3",
        startDate: String = "2026-07-01",
        endDate: String = "2026-09-30",
        startAt: String = "2026-07-01T00:00:00+08:00",
        endAtExclusive: String = "2026-10-01T00:00:00+08:00",
        status: Int = 1,
        qualifyMinMatches: Int = 0,
        qualifyMinOpponents: Int = 0,
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("start_date", startDate)
        .put("end_date", endDate)
        .put("start_at", startAt)
        .put("end_at_exclusive", endAtExclusive)
        .put("status", status)
        .put("rank_reset_ratio", 1.0)
        .put("qualify_min_matches", qualifyMinMatches)
        .put("qualify_min_opponents", qualifyMinOpponents)

    fun recordObj(
        seasonId: Long = 2L,
        seasonName: String = "S3",
        startRankScore: Int = 1250,
        endRankScore: Int = 1310,
        peakRankScore: Int = 1320,
        matchesPlayed: Int = 8,
        wins: Int = 6,
        finalRank: Int = 3,
        distinctOpponents: Int = 5,
        qualified: Boolean = true,
    ): JSONObject = JSONObject()
        .put("season_id", seasonId)
        .put("season_name", seasonName)
        .put("start_rank_score", startRankScore)
        .put("end_rank_score", endRankScore)
        .put("peak_rank_score", peakRankScore)
        .put("matches_played", matchesPlayed)
        .put("wins", wins)
        .put("final_rank", finalRank)
        .put("distinct_opponents", distinctOpponents)
        .put("qualified", qualified)

    fun leaderboardItemObj(
        rank: Int,
        userId: Long,
        nickname: String = "球友",
        avatar: String = "",
        rankScore: Int = 1400,
        peakScore: Int = 1450,
        matchesPlayed: Int = 10,
        wins: Int = 7,
        qualified: Boolean? = true,
    ): JSONObject = JSONObject()
        .put("rank", rank)
        .put("user_id", userId)
        .put("nickname", nickname)
        .put("avatar", avatar)
        .put("rank_score", rankScore)
        .put("peak_score", peakScore)
        .put("matches_played", matchesPlayed)
        .put("wins", wins)
        .apply {
            if (qualified != null) {
                put("qualified", qualified)
            }
        }

    fun currentJson(
        seasonState: String = "active",
        season: JSONObject? = seasonObj(),
    ): String = JSONObject()
        .put("success", true)
        .put("season_state", seasonState)
        .put("season", season ?: JSONObject.NULL)
        .toString()

    fun leaderboardJson(
        total: Long = 1L,
        list: List<JSONObject> = listOf(leaderboardItemObj(rank = 1, userId = 7L)),
    ): String = JSONObject()
        .put("success", true)
        .put("season", seasonObj())
        .put("total", total)
        .put("list", JSONArray(list))
        .toString()

    fun overviewJson(
        seasonState: String = "active",
        season: JSONObject? = seasonObj(),
        record: JSONObject? = recordObj(),
        myRank: Int = 3,
        leaderboard: List<JSONObject> = listOf(leaderboardItemObj(rank = 1, userId = 7L)),
        availability: Map<String, Boolean> = emptyMap(),
    ): String {
        val availObj = JSONObject()
        for ((k, v) in availability) {
            availObj.put(k, v)
        }
        return JSONObject()
            .put("success", true)
            .put("season_state", seasonState)
            .put("season", season ?: JSONObject.NULL)
            .put("record", record ?: JSONObject.NULL)
            .put("my_rank", myRank)
            .put("leaderboard", JSONArray(leaderboard))
            .put("competitive_revision", 1)
            .put("availability", availObj)
            .toString()
    }

    fun reportJson(
        record: JSONObject? = recordObj(),
        rankTrend: List<Int> = listOf(1250, 1280, 1310),
        winRateByType: Map<String, Int> = mapOf("1" to 2, "3" to 6),
        topAchievements: List<JSONObject> = emptyList(),
    ): String {
        val winRateObj = JSONObject()
        for ((k, v) in winRateByType) {
            winRateObj.put(k, v)
        }
        val reportObj = JSONObject()
            .put("record", record ?: JSONObject.NULL)
            .put("rank_trend", JSONArray(rankTrend))
            .put("win_rate_by_type", winRateObj)
            .put("top_achievements", JSONArray(topAchievements))
        return JSONObject()
            .put("success", true)
            .put("report", reportObj)
            .toString()
    }

    val emptyReportJson: String = JSONObject()
        .put("success", true)
        .put("report", JSONObject.NULL)
        .toString()

    fun historyItemObj(
        season: JSONObject? = seasonObj(id = 2L, name = "S2", status = 2),
        record: JSONObject? = recordObj(seasonId = 2L, seasonName = "S2", finalRank = 3),
    ): JSONObject = JSONObject()
        .put("season", season ?: JSONObject.NULL)
        .put("record", record ?: JSONObject.NULL)

    fun historyJson(
        total: Long = 1L,
        list: List<JSONObject> = listOf(historyItemObj()),
    ): String = JSONObject()
        .put("success", true)
        .put("total", total)
        .put("list", JSONArray(list))
        .toString()

    fun achievementObj(): JSONObject = JSONObject()
        .put("id", 5L)
        .put("key", "season_wins_10")
        .put("name", "赛季十胜")
        .put("description", "单赛季赢下 10 场")
        .put("icon", "")
        .put("category", "season")
        .put("game_type", 3)
        .put("threshold", 10)
        .put("progress", 10)
        .put("unlocked", true)
        .put("unlocked_at", "2026-09-20 12:00:00")

    fun rolloverNotificationObj(
        id: Long = 1L,
        type: String = "season_rollover",
        title: String = "S3 已结算",
        content: String = "赛季已归档",
        data: String = """{"from_season_name":"S3","to_season_id":0,"intermission":true,"challenge_archived_count":3,"challenge_completed_count":2,"season_title_count":1}""",
        isRead: Boolean = false,
        createdAt: String = "2026-10-01 00:00:00",
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("type", type)
        .put("title", title)
        .put("content", content)
        .put("data", data)
        .put("is_read", isRead)
        .put("created_at", createdAt)

    fun notificationListJson(notifications: List<JSONObject>): String = JSONObject()
        .put("success", true)
        .put("total", notifications.size.toLong())
        .put("unread_count", notifications.count { !it.optBoolean("is_read", false) })
        .put("list", JSONArray(notifications))
        .toString()

    fun commonSuccessJson(): String = JSONObject()
        .put("success", true)
        .put("message", "ok")
        .toString()
}
