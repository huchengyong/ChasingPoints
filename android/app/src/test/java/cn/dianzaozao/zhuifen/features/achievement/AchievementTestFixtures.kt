package cn.dianzaozao.zhuifen.features.achievement

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import org.json.JSONArray
import org.json.JSONObject

/**
 * 荣誉墙、成就详情与称号的虚构夹具，字段与 `backend/chasing_points.api` 及 iOS `AchievementFixtures.swift` 一致。
 * 全部为假数据，不包含真实账号或对局。
 */
internal object AchievementTestFixtures {
    const val EARNED_AT = "2026-09-01 12:00:00"

    suspend fun makeRestoredSession(server: StubHttpServer): SessionStore {
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = store)
        session.restore()
        return session
    }

    fun makeGuestSession(server: StubHttpServer): SessionStore =
        server.makeSession(credentialStore = InMemoryCredentialStore())

    fun achievementJson(
        id: Long,
        key: String = "achievement",
        name: String = "成就",
        description: String = "完成目标即可永久点亮",
        icon: String = "/static/images/achievements/season_matches_20.png",
        category: String = "wins",
        gameType: Int = 0,
        rewardTitleName: String? = null,
        threshold: Int = 10,
        progress: Int = 0,
        unlocked: Boolean = false,
        unlockedAt: String? = null,
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("key", key)
        put("name", name)
        put("description", description)
        put("icon", icon)
        put("category", category)
        put("game_type", gameType)
        put("threshold", threshold)
        put("progress", progress)
        put("unlocked", unlocked)
        if (rewardTitleName != null) put("reward_title_name", rewardTitleName)
        if (unlockedAt != null) put("unlocked_at", unlockedAt)
    }

    fun honorItemJson(
        id: Long,
        name: String = "十胜起步",
        description: String = "完成 10 场有效对局",
        icon: String = "/static/images/achievements/season_matches_20.png",
        sourceType: String = "achievement",
        sourceRefId: Long = 0L,
        sourceRefName: String = "",
        rewardTitleName: String? = null,
        earnedAt: String = EARNED_AT,
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", "achievement")
        put("name", name)
        put("description", description)
        put("icon", icon)
        put("source_type", sourceType)
        put("earned_at", earnedAt)
        if (sourceRefId > 0L) put("source_ref_id", sourceRefId)
        if (sourceRefName.isNotEmpty()) put("source_ref_name", sourceRefName)
        if (rewardTitleName != null) put("reward_title_name", rewardTitleName)
    }

    fun titleInfoJson(
        id: Long,
        titleName: String = "胜场新星",
        source: String = "achievement",
        sourceType: String? = "achievement",
        sourceRefId: Long = 0L,
        sourceRefName: String = "",
        equipped: Boolean = false,
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("title_name", titleName)
        put("source", source)
        put("equipped", equipped)
        put("created_at", "2026-08-01 09:00:00")
        if (sourceType != null) put("source_type", sourceType)
        if (sourceRefId > 0L) put("source_ref_id", sourceRefId)
        if (sourceRefName.isNotEmpty()) put("source_ref_name", sourceRefName)
    }

    fun challengeJson(
        key: String,
        name: String = "赛季对局",
        description: String = "本赛季完成有效对局",
        threshold: Int = 20,
        progress: Int = 12,
        completed: Boolean = false,
    ): JSONObject = JSONObject().apply {
        put("key", key)
        put("name", name)
        put("description", description)
        put("threshold", threshold)
        put("progress", progress)
        put("completed", completed)
    }

    fun seasonJson(
        seasonId: Long = 3L,
        seasonName: String = "S3",
        gameType: Int = 3,
        challenges: List<JSONObject> = listOf(
            challengeJson(key = "season_matches_20"),
            challengeJson(
                key = "season_wins_10",
                name = "赛季胜场",
                threshold = 10,
                progress = 10,
                completed = true,
            ),
            challengeJson(
                key = "season_tournament_finish_1",
                name = "赛季赛事",
                threshold = 1,
                progress = 0,
            ),
        ),
    ): JSONObject = JSONObject().apply {
        put("season_id", seasonId)
        put("season_name", seasonName)
        put("start_date", "2026-07-01 00:00:00")
        put("end_date", "2026-09-30 23:59:59")
        put("status", 1)
        put("game_type", gameType)
        put("challenges", JSONArray(challenges))
    }

    fun summaryJson(
        universalUnlocked: Int = 3,
        universalTotal: Int = 9,
        specialtyUnlocked: Int = 2,
        specialtyTotal: Int = 4,
        seasonHonors: Int = 1,
        tournamentHonors: Int = 1,
    ): JSONObject = JSONObject().apply {
        put("career_unlocked", universalUnlocked + specialtyUnlocked)
        put("career_total", universalTotal + specialtyTotal)
        put("universal_unlocked", universalUnlocked)
        put("universal_total", universalTotal)
        put("specialty_game_type", 3)
        put("specialty_unlocked", specialtyUnlocked)
        put("specialty_total", specialtyTotal)
        put("season_honors", seasonHonors)
        put("tournament_honors", tournamentHonors)
    }

    fun defaultAchievementsJson(): List<JSONObject> = listOf(
        achievementJson(
            id = 1L,
            key = "wins_10",
            name = "十胜起步",
            description = "累计赢得 10 场有效对局",
            category = "wins",
            threshold = 10,
            progress = 8,
        ),
        achievementJson(
            id = 2L,
            key = "match_5",
            name = "五场起步",
            description = "完成 5 场有效对局",
            category = "match",
            threshold = 5,
            progress = 5,
            unlocked = true,
            unlockedAt = "2026-08-12 10:00:00",
        ),
        achievementJson(
            id = 3L,
            key = "streak_3",
            name = "三连胜",
            description = "取得一次三连胜",
            category = "streak",
            threshold = 3,
            progress = 1,
        ),
        achievementJson(
            id = 4L,
            key = "special_break_50",
            name = "单杆 50+",
            description = "单杆得分达到 50",
            icon = "",
            category = "special",
            gameType = 3,
            threshold = 1,
            progress = 0,
        ),
        achievementJson(
            id = 5L,
            key = "special_break_30",
            name = "单杆 30+",
            description = "单杆得分达到 30",
            icon = "",
            category = "special",
            gameType = 3,
            threshold = 1,
            progress = 1,
            unlocked = true,
            unlockedAt = "2026-09-02 21:30:00",
        ),
    )

    fun defaultHistoryJson(): JSONObject = JSONObject().apply {
        put("total", 2)
        put(
            "honors",
            JSONArray(
                listOf(
                    honorItemJson(
                        id = 10L,
                        name = "S3 冠军",
                        description = "S3 赛季排位第一",
                        sourceType = "season",
                        sourceRefId = 3L,
                        sourceRefName = "S3",
                    ),
                    honorItemJson(
                        id = 11L,
                        name = "城市杯四强",
                        description = "城市杯进入四强",
                        sourceType = "tournament",
                        sourceRefId = 9L,
                        sourceRefName = "城市杯",
                    ),
                ),
            ),
        )
        put("challenge_season", seasonJson())
        put(
            "challenge_records",
            JSONArray(
                listOf(
                    challengeJson(key = "season_matches_20"),
                    challengeJson(
                        key = "season_wins_10",
                        name = "赛季胜场",
                        threshold = 10,
                        progress = 10,
                        completed = true,
                    ),
                ),
            ),
        )
    }

    fun honorWallJson(
        success: Boolean = true,
        viewerScope: String = "self",
        seasonState: String = "active",
        userId: Long = 1L,
        nickname: String = "测试用户",
        equippedTitle: JSONObject? = titleInfoJson(
            id = 2L,
            titleName = "S3 冠军",
            source = "season",
            sourceType = "season",
            sourceRefId = 3L,
            sourceRefName = "S3",
            equipped = true,
        ),
        summary: JSONObject = summaryJson(),
        recentHonors: List<JSONObject> = listOf(
            honorItemJson(id = 20L, name = "十胜起步", rewardTitleName = "胜场新星"),
        ),
        careerAchievements: List<JSONObject> = defaultAchievementsJson(),
        currentSeason: JSONObject? = seasonJson(),
        history: JSONObject = defaultHistoryJson(),
    ): String = JSONObject().apply {
        put("success", success)
        put("season_state", seasonState)
        put("viewer_scope", viewerScope)
        put(
            "profile",
            JSONObject().apply {
                put("user_id", userId)
                put("nickname", nickname)
                put("avatar", "")
            },
        )
        put("equipped_title", equippedTitle ?: JSONObject.NULL)
        put("summary", summary)
        put("recent_honors", JSONArray(recentHonors))
        put("career_achievements", JSONArray(careerAchievements))
        put("current_season", currentSeason ?: JSONObject.NULL)
        put("history", history)
    }.toString()

    fun emptyHonorWallJson(): String = honorWallJson(
        seasonState = "not_started",
        equippedTitle = null,
        summary = summaryJson(
            universalUnlocked = 0,
            universalTotal = 0,
            specialtyUnlocked = 0,
            specialtyTotal = 0,
            seasonHonors = 0,
            tournamentHonors = 0,
        ),
        recentHonors = emptyList(),
        careerAchievements = emptyList(),
        currentSeason = null,
        history = JSONObject().apply {
            put("total", 0)
            put("honors", JSONArray())
            put("challenge_season", JSONObject.NULL)
            put("challenge_records", JSONArray())
        },
    )

    fun friendHonorWallJson(): String = honorWallJson(
        viewerScope = "friend",
        nickname = "好友甲",
        equippedTitle = null,
        recentHonors = listOf(honorItemJson(id = 30L, name = "五场起步", sourceType = "achievement")),
        careerAchievements = listOf(
            achievementJson(
                id = 2L,
                key = "match_5",
                name = "五场起步",
                description = "完成 5 场有效对局",
                category = "match",
                threshold = 5,
                progress = 5,
                unlocked = true,
                unlockedAt = "2026-08-12 10:00:00",
            ),
        ),
        currentSeason = null,
        history = JSONObject().apply {
            put("total", 1)
            put(
                "honors",
                JSONArray(
                    listOf(
                        honorItemJson(
                            id = 10L,
                            name = "S3 冠军",
                            sourceType = "season",
                            sourceRefId = 3L,
                            sourceRefName = "S3",
                        ),
                    ),
                ),
            )
            put("challenge_season", JSONObject.NULL)
            put("challenge_records", JSONArray())
        },
    )

    fun detailJson(achievement: JSONObject): String = JSONObject().apply {
        put("success", true)
        put("achievement", achievement)
    }.toString()

    fun missingDetailJson(): String = JSONObject().apply {
        put("success", false)
        put("achievement", JSONObject.NULL)
    }.toString()

    fun unlockedDetailJson(): String = detailJson(
        achievementJson(
            id = 7L,
            key = "wins_10",
            name = "十胜起步",
            description = "累计赢得 10 场有效对局",
            category = "wins",
            rewardTitleName = "胜场新星",
            threshold = 10,
            progress = 10,
            unlocked = true,
            unlockedAt = "2026-08-12 10:00:00",
        ),
    )

    fun lockedDetailJson(): String = detailJson(
        achievementJson(
            id = 8L,
            key = "streak_3",
            name = "三连胜",
            description = "取得一次三连胜",
            icon = "",
            category = "streak",
            threshold = 3,
            progress = 1,
        ),
    )

    fun defaultTitlesJson(): List<JSONObject> = listOf(
        titleInfoJson(
            id = 2L,
            titleName = "S3 冠军",
            source = "season",
            sourceType = "season",
            sourceRefId = 3L,
            sourceRefName = "S3",
            equipped = true,
        ),
        titleInfoJson(
            id = 3L,
            titleName = "城市杯四强",
            source = "tournament",
            sourceType = "tournament",
            sourceRefName = "城市杯",
        ),
    )

    fun titlesResponseJson(list: List<JSONObject> = defaultTitlesJson()): String = JSONObject().apply {
        put("success", true)
        put("list", JSONArray(list))
    }.toString()

    fun commonJson(message: String = "操作成功"): String = JSONObject().apply {
        put("success", true)
        put("message", message)
    }.toString()

    fun notificationJson(
        id: Long,
        type: String = "season_rollover",
        isRead: Boolean = false,
        createdAt: String = "2026-07-03 10:00:00",
        data: String = """{"from_season_name":"S3","to_season_id":0,"intermission":true}""",
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type)
        put("title", "赛季结算")
        put("content", "S3 已结算")
        put("data", data)
        put("is_read", isRead)
        put("created_at", createdAt)
    }

    fun notificationListJson(list: List<JSONObject>, unreadCount: Int = 1): String = JSONObject().apply {
        put("success", true)
        put("total", list.size)
        put("unread_count", unreadCount)
        put("list", JSONArray(list))
    }.toString()
}
