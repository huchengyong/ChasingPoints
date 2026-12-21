package cn.dianzaozao.zhuifen.features.stats

import org.json.JSONArray
import org.json.JSONObject

/** 竞技分析与表现分析的虚构夹具，字段与 `backend/chasing_points.api` 及 iOS `StatsFixtures.swift` 一致。 */
internal object StatsFixtures {
    fun gameTypeStatsJson(
        gameType: Int,
        name: String = "中式八球",
        totalMatches: Int = 42,
        wins: Int = 26,
        losses: Int = 16,
        winRate: Double = 61.9,
        highestScore: Int = 87,
    ): JSONObject = JSONObject()
        .put("game_type", gameType)
        .put("game_type_name", name)
        .put("total_matches", totalMatches)
        .put("wins", wins)
        .put("losses", losses)
        .put("win_rate", winRate)
        .put("highest_score", highestScore)

    fun trendPointJson(
        matchId: Long,
        date: String,
        winRate: Double = 50.0,
        rankScore: Int? = null,
        result: Int = 1,
    ): JSONObject = JSONObject()
        .put("match_id", matchId)
        .put("match_time", date)
        .put("win_rate", winRate)
        .put("result", result)
        .apply {
            if (rankScore != null) put("rank_score", rankScore)
        }

    fun highScoreJson(
        matchId: Long,
        score: Int,
        gameType: Int = 3,
        name: String = "中式八球",
        opponent: String = "阿杰",
        date: String,
    ): JSONObject = JSONObject()
        .put("match_id", matchId)
        .put("score", score)
        .put("game_type", gameType)
        .put("game_type_name", name)
        .put("opponent_name", opponent)
        .put("match_time", date)

    fun overviewJson(
        success: Boolean = true,
        byGameType: List<JSONObject>? = listOf(gameTypeStatsJson(gameType = 3)),
        recentTrend: List<JSONObject>? = listOf(
            trendPointJson(matchId = 1L, date = "2026-04-03", result = 1),
            trendPointJson(matchId = 2L, date = "2026-04-03", result = 1),
            trendPointJson(matchId = 3L, date = "2026-04-03", result = 2),
            trendPointJson(matchId = 4L, date = "2026-04-11", result = 2),
        ),
        rankScoreTrend: List<JSONObject>? = listOf(
            trendPointJson(matchId = 4L, date = "2026-04-11", rankScore = 1040, result = 2),
            trendPointJson(matchId = 3L, date = "2026-04-03", rankScore = 1055, result = 2),
            trendPointJson(matchId = 2L, date = "2026-04-02", rankScore = 1030, result = 1),
            trendPointJson(matchId = 1L, date = "2026-03-30", rankScore = 1000, result = 1),
        ),
        singleHighScores: List<JSONObject>? = listOf(
            highScoreJson(matchId = 1L, score = 87, date = "2026-04-08"),
            highScoreJson(matchId = 2L, score = 72, date = "2026-03-30"),
        ),
        duration: JSONObject? = JSONObject()
            .put("average_seconds", 125)
            .put("fastest_seconds", 40)
            .put("longest_seconds", 3720)
            .put("total_matches", 42),
        opponentStrength: List<JSONObject>? = listOf(
            JSONObject().put("rank_range", "高级(2001以上)").put("matches", 12).put("wins", 9).put("win_rate", 75),
            JSONObject().put("rank_range", "中级(1001-2000)").put("matches", 25).put("wins", 22).put("win_rate", 88),
            JSONObject().put("rank_range", "初级(0-1000)").put("matches", 5).put("wins", 1).put("win_rate", 20),
        ),
        availability: Map<String, Boolean>? = mapOf(
            "by_game_type" to true,
            "recent_trend" to true,
            "rank_score_trend" to true,
            "single_high_scores" to true,
            "duration" to true,
            "opponent_strength" to true,
        ),
    ): String = JSONObject()
        .put("success", success)
        .put("by_game_type", byGameType?.let { JSONArray(it) } ?: JSONObject.NULL)
        .put("recent_trend", recentTrend?.let { JSONArray(it) } ?: JSONObject.NULL)
        .put("rank_score_trend", rankScoreTrend?.let { JSONArray(it) } ?: JSONObject.NULL)
        .put("single_high_scores", singleHighScores?.let { JSONArray(it) } ?: JSONObject.NULL)
        .put("duration", duration ?: JSONObject.NULL)
        .put("opponent_strength", opponentStrength?.let { JSONArray(it) } ?: JSONObject.NULL)
        .put(
            "availability",
            availability?.let { map ->
                JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }
            } ?: JSONObject.NULL,
        )
        .apply {
            if (success) put("competitive_revision", 12)
        }
        .toString()

    // 表现分析夹具

    fun ratingJson(rating: Int, bound: String? = null): JSONObject = JSONObject()
        .put("rating", rating)
        .apply {
            if (bound != null) put("bound", bound)
        }

    fun summaryJson(
        wins: Int = 14,
        expectedWins: Double = 11.2,
        winsDiff: Double = 2.8,
        rating: JSONObject? = ratingJson(1720),
    ): JSONObject = JSONObject()
        .put("wins", wins)
        .put("expected_wins", expectedWins)
        .put("wins_diff", winsDiff)
        .put("rating", rating ?: JSONObject.NULL)

    fun monthPreviewJson(
        month: String = "2026-04",
        sampleCount: Int = 6,
        rating: JSONObject? = ratingJson(1678),
    ): JSONObject = JSONObject()
        .put("month", month)
        .put("sample_count", sampleCount)
        .put("rating", rating ?: JSONObject.NULL)

    fun matchItemJson(
        matchId: Long,
        opponentName: String = "老王",
        beforeScore: Int = 1800,
        winRate: Double = 23.5,
        playedAt: String = "2026-04-09 20:30:00",
    ): JSONObject = JSONObject()
        .put("match_id", matchId)
        .put("opponent_name", opponentName)
        .put("opponent_avatar", "")
        .put("opponent_before_score", beforeScore)
        .put("expected_win_rate", winRate)
        .put("played_at", playedAt)

    fun monthItemJson(
        month: String,
        sampleCount: Int,
        rating: JSONObject?,
        endRankScore: Int,
        incomplete: Boolean? = null,
    ): JSONObject = JSONObject()
        .put("month", month)
        .put("sample_count", sampleCount)
        .put("rating", rating ?: JSONObject.NULL)
        .put("end_rank_score", endRankScore)
        .apply {
            if (incomplete != null) put("incomplete", incomplete)
        }

    fun performanceJson(
        locked: Boolean = false,
        gameType: Int = 3,
        sampleCount: Int = 20,
        monthPreview: JSONObject? = null,
        summary: JSONObject? = null,
        bestWin: JSONObject? = null,
        worstLoss: JSONObject? = null,
        months: List<JSONObject>? = null,
    ): String = JSONObject()
        .put("success", true)
        .put("game_type", gameType)
        .put("locked", locked)
        .put("sample_count", sampleCount)
        .put("month_preview", monthPreview ?: JSONObject.NULL)
        .put("summary", summary ?: JSONObject.NULL)
        .put("best_win", bestWin ?: JSONObject.NULL)
        .put("worst_loss", worstLoss ?: JSONObject.NULL)
        .put("months", months?.let { JSONArray(it) } ?: JSONObject.NULL)
        .toString()

    fun defaultMonthsJson(): List<JSONObject> = listOf(
        monthItemJson(month = "2025-11", sampleCount = 0, rating = null, endRankScore = 0),
        monthItemJson(month = "2025-12", sampleCount = 8, rating = ratingJson(1500), endRankScore = 1480),
        monthItemJson(month = "2026-01", sampleCount = 6, rating = ratingJson(1700), endRankScore = 1620),
        monthItemJson(month = "2026-02", sampleCount = 2, rating = null, endRankScore = 1630),
        monthItemJson(
            month = "2026-03",
            sampleCount = 5,
            rating = ratingJson(1900, bound = "at_least"),
            endRankScore = 1700,
            incomplete = false,
        ),
        monthItemJson(month = "2026-04", sampleCount = 4, rating = ratingJson(1600), endRankScore = 1710),
    )
}
