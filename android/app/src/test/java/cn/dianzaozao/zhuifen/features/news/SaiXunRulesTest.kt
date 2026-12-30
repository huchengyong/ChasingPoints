package cn.dianzaozao.zhuifen.features.news

import cn.dianzaozao.zhuifen.R
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/saixun.test.mjs` 与 iOS `SaiXunRulesTests.swift`。 */
class SaiXunRulesTest {
    private fun time(iso: String): Instant = EventNewsTestFixtures.time(iso)

    @Test
    fun defaultEventCoverIsServedFromCdn() {
        assertEquals(
            "https://cdn.zhuifen.cn/static/images/default-event-cover.png",
            SaiXunRules.defaultEventCover,
        )
    }

    @Test
    fun formatEventDateRangePrefersDateOnlyOutput() {
        assertEquals("3月30日 - 4月5日", SaiXunRules.formatEventDateRange("2026-03-30", "2026-04-05"))
        assertEquals("3月30日", SaiXunRules.formatEventDateRange("2026-03-30", "2026-03-30"))
        assertEquals("日期待定", SaiXunRules.formatEventDateRange("", ""))
    }

    @Test
    fun formatEventTimeRangeReturnsEmptyStringWhenEventHasNoExplicitTime() {
        assertEquals(
            "",
            SaiXunRules.formatEventTimeRange(
                "",
                "",
                now = time("2026-04-01T12:00:00+08:00"),
                zoneId = SaiXunCalendar.shanghaiZoneId,
            ),
        )
        assertEquals(
            "今天 20:00 - 4月5日 20:00",
            SaiXunRules.formatEventTimeRange(
                "2026-04-01T20:00:00+08:00",
                "2026-04-05T20:00:00+08:00",
                now = time("2026-04-01T12:00:00+08:00"),
                zoneId = SaiXunCalendar.shanghaiZoneId,
            ),
        )
    }

    @Test
    fun normalizeSaiXunCardMapsSummaryAndFallsBackToDefaultCover() {
        val card = SaiXunRules.normalizeSaiXunCard(
            EventNewsTestFixtures.eventNewsModel(
                id = 7L,
                title = "斯诺克公开赛总决赛",
                sourceName = "WST",
                tournamentName = "Sportsbet.io Tour Championship 2026",
                gameType = 1,
                city = "曼彻斯特",
                venue = "Manchester Central",
                startDate = "2026-03-30",
                endDate = "2026-04-05",
                status = 1,
                currentRoundText = "Semi Finals",
                latestResultText = "今晚决出冠军",
                matchCount = 11,
            ),
            now = time("2026-04-01T12:00:00+08:00"),
        )

        assertEquals(7L, card.id)
        assertEquals("斯诺克巡回锦标赛 2026", card.title)
        assertEquals("今晚决出冠军", card.summary)
        assertEquals("进行中", card.statusText)
        assertEquals("3月30日 - 4月5日", card.dateText)
        assertEquals("", card.timeText)
        assertFalse(card.showTime)
        assertEquals("曼彻斯特 · Manchester Central", card.locationText)
        assertEquals("半决赛", card.currentRoundText)
        assertEquals("11 场比赛", card.matchCountText)
        assertEquals("WST", card.sourceText)
        assertEquals(SaiXunImageSource.Remote(SaiXunRules.defaultEventCover), card.coverImage)
    }

    @Test
    fun normalizeSaiXunCardKeepsMirroredCdnCoverUrl() {
        val cover = "https://cdn.example.com/wst/tournaments/tour-cover.png"
        val card = SaiXunRules.normalizeSaiXunCard(
            EventNewsTestFixtures.eventNewsModel(id = 8L, title = "Tour Championship 2026", coverImage = cover),
            now = time("2026-04-01T12:00:00+08:00"),
        )

        assertEquals(SaiXunImageSource.Remote(cover), card.coverImage)
    }

    @Test
    fun localizeTournamentTitleStripsSponsorPrefixAndKeepsYear() {
        assertEquals("斯诺克巡回锦标赛 2026", SaiXunRules.localizeTournamentTitle("Sportsbet.io Tour Championship 2026"))
        assertEquals("苏格兰公开赛 2025", SaiXunRules.localizeTournamentTitle("BetVictor Scottish Open 2025"))
        assertEquals("英国锦标赛 2025", SaiXunRules.localizeTournamentTitle("Victorian Plumbing UK Championship 2025"))
        assertEquals("冠中冠", SaiXunRules.localizeTournamentTitle("Sportsbet.io Champion of Champions"))
    }

    @Test
    fun localizeTournamentTitleTranslatesChampionshipLeaguePhasesAndFallsBack() {
        assertEquals(
            "冠军联赛 2025（第一阶段 / 第1周）",
            SaiXunRules.localizeTournamentTitle("BetVictor Championship League Snooker 2025 (Stage One/WK1)"),
        )
        assertEquals("冠军联赛第3组", SaiXunRules.localizeTournamentTitle("Championship League Group Three"))
        assertEquals("Unknown Cup 2025", SaiXunRules.localizeTournamentTitle("Unknown Cup 2025"))
    }

    @Test
    fun localizeTournamentTitleKeepsQualifierPhasesApartFromMainEvent() {
        assertEquals("北爱尔兰公开赛 2026", SaiXunRules.localizeTournamentTitle("BetVictor Northern Ireland Open 2026"))
        assertEquals(
            "北爱尔兰公开赛 2026 资格赛",
            SaiXunRules.localizeTournamentTitle("BetVictor Northern Ireland Open 2026 Qualifiers"),
        )
        assertEquals(
            "世界锦标赛 2026 资格赛",
            SaiXunRules.localizeTournamentTitle("Halo World Championship 2026 Qualifiers"),
        )
        assertEquals(
            "沙特阿拉伯斯诺克大师赛 2024 决赛阶段",
            SaiXunRules.localizeTournamentTitle("Saudi Arabia Snooker Masters 2024 Final Stages"),
        )
        assertEquals("深圳公开赛 2026", SaiXunRules.localizeTournamentTitle("Shenzhen Open 2026"))
        assertEquals(
            "世界斯诺克大师赛 2024",
            SaiXunRules.localizeTournamentTitle("Riyadh Season World Masters of Snooker 2024"),
        )
        assertEquals("世界混双赛 2024", SaiXunRules.localizeTournamentTitle("World Mixed Doubles 2024"))
        assertEquals(
            "亚洲及大洋洲 Q School 2026",
            SaiXunRules.localizeTournamentTitle("Asia-Oceania Q School 2026"),
        )
        assertEquals("Q School 2026 - 第2站", SaiXunRules.localizeTournamentTitle("Q School 2026 - Event 2"))
    }

    @Test
    fun localizeTournamentTitleCoversSponsoredChampionshipLeagueGroups() {
        assertEquals(
            "冠军联赛 2026（第7组）",
            SaiXunRules.localizeTournamentTitle("BetVictor Championship League Snooker Invitational 2026 (Group 7)"),
        )
        assertEquals(
            "冠军联赛 2026（胜者组）",
            SaiXunRules.localizeTournamentTitle("BetVictor Championship League Snooker Invitational 2026 (Winners Group)"),
        )
        assertEquals("冠军联赛第7组", SaiXunRules.localizeTournamentTitle("BetVictor Championship League Group 7"))
        assertEquals("冠军联赛胜者组", SaiXunRules.localizeTournamentTitle("BetVictor Championship League Winners Group"))
    }

    @Test
    fun standardizeRoundTextLocalizesWstRoundNames() {
        assertEquals("第1轮", SaiXunRules.standardizeRoundText("Round 1"))
        assertEquals("第2轮（保留赛）", SaiXunRules.standardizeRoundText("Round 2 (Held Over)"))
        assertEquals("四分之一决赛", SaiXunRules.standardizeRoundText("Quarter Finals"))
        assertEquals("16强", SaiXunRules.standardizeRoundText("Last 16"))
        assertEquals("联赛阶段（第二阶段 / 第2周）", SaiXunRules.standardizeRoundText("League Phase (STAGE TWO / WEEK 2)"))
        assertEquals("第一阶段 / 第2周", SaiXunRules.standardizeRoundText("Stage One/WK2"))
        assertEquals("小组赛", SaiXunRules.standardizeRoundText("小组赛"))
    }

    @Test
    fun standardizeRoundTextLocalizesGroupKnockoutLeagueAndPreQualifierRounds() {
        assertEquals("小组半决赛", SaiXunRules.standardizeRoundText("Group Semi Finals"))
        assertEquals("小组决赛", SaiXunRules.standardizeRoundText("Group Final"))
        assertEquals("半决赛", SaiXunRules.standardizeRoundText("Semi-Finals"))
        assertEquals("半决赛", SaiXunRules.standardizeRoundText("Semi Final"))
        assertEquals("四分之一决赛", SaiXunRules.standardizeRoundText("Quarter Final"))
        assertEquals("联赛阶段", SaiXunRules.standardizeRoundText("League Phase"))
        assertEquals("联赛阶段（第一阶段）", SaiXunRules.standardizeRoundText("League Phase (STAGE ONE)"))
        assertEquals("预资格赛", SaiXunRules.standardizeRoundText("Pre-Qualifier"))
        assertEquals("预资格赛", SaiXunRules.standardizeRoundText("Pre-Qualifier Round"))
        assertEquals("外卡赛", SaiXunRules.standardizeRoundText("Wildcard Round"))
        assertEquals("第1轮（保留赛）", SaiXunRules.standardizeRoundText("Round 1 (held over)"))
        assertEquals("第1轮（保留赛）", SaiXunRules.standardizeRoundText("Round 1/Heldover"))
        assertEquals("第3组", SaiXunRules.standardizeRoundText("Group 3"))
    }

    @Test
    fun localizeMatchPlayerNameTranslatesBracketPlaceholdersAndKeepsRealNames() {
        assertEquals("第7场胜者", SaiXunRules.localizeMatchPlayerName("Winner of Match 7"))
        assertEquals("第3场负者", SaiXunRules.localizeMatchPlayerName("Loser of Match 3"))
        assertEquals("半决赛1胜者", SaiXunRules.localizeMatchPlayerName("Winner Semi One"))
        assertEquals("半决赛2胜者", SaiXunRules.localizeMatchPlayerName("Winner Semi Two"))
        assertEquals("待定", SaiXunRules.localizeMatchPlayerName("TBC"))
        assertEquals("Mark Selby", SaiXunRules.localizeMatchPlayerName("Mark Selby"))
        assertEquals("", SaiXunRules.localizeMatchPlayerName(""))
    }

    @Test
    fun buildSaiXunDetailRoundsOrdersRoundsAndHidesAllPlaceholderRounds() {
        val rounds = SaiXunRules.buildSaiXunDetailRounds(
            listOf(
                EventNewsTestFixtures.matchModel(
                    id = 101L,
                    roundName = "Quarter Finals",
                    roundOrder = 2,
                    matchOrder = 2,
                    startTime = "2026-04-01T20:00:00+08:00",
                    status = 2,
                    bestOf = 19,
                    homePlayerName = "Neil Robertson",
                    homePlayerFirstName = "Neil",
                    homePlayerLastName = "Robertson",
                    homePlayerFlagEmoji = "🇦🇺",
                    homePlayerCountryCode = "au",
                    awayPlayerName = "Barry Hawkins",
                    awayPlayerFirstName = "Barry",
                    awayPlayerLastName = "Hawkins",
                    awayPlayerFlagEmoji = "🏴",
                    awayPlayerCountryCode = "gb-eng",
                    homeScore = 10,
                    awayScore = 8,
                    winnerSide = 1,
                ),
                EventNewsTestFixtures.matchModel(
                    id = 102L,
                    sourceType = "official",
                    roundName = "Semi Finals",
                    roundOrder = 3,
                    matchOrder = 1,
                    startTime = "2026-04-03T20:00:00+08:00",
                    status = 0,
                    bestOf = 19,
                    homePlayerName = "Judd Trump",
                    homePlayerAvatar = "https://cdn.example.com/wst/players/trump.png",
                    awayPlayerName = "待定",
                ),
                EventNewsTestFixtures.matchModel(
                    id = 103L,
                    roundName = "Final",
                    roundOrder = 4,
                    matchOrder = 1,
                    startTime = "2026-04-05T20:00:00+08:00",
                    isPlaceholder = true,
                ),
            ),
            now = time("2026-04-03T12:00:00+08:00"),
        )

        assertEquals(2, rounds.size)
        assertEquals("四分之一决赛", rounds[0].roundName)
        assertEquals("半决赛", rounds[1].roundName)
        assertEquals(
            SaiXunImageSource.Remote("https://cdn.example.com/wst/players/trump.png"),
            rounds[1].matches[0].homePlayerAvatar,
        )
        assertEquals(SaiXunRules.officialPlayerPlaceholder, rounds[1].matches[0].awayPlayerAvatar)

        val quarterFinal = rounds[0].matches[0]
        assertEquals("10 : 8", quarterFinal.scoreText)
        assertTrue(quarterFinal.showScore)
        assertEquals(10, quarterFinal.homeScore)
        assertEquals(8, quarterFinal.awayScore)
        assertEquals("19局10胜", quarterFinal.metaText)
        assertEquals("胜", quarterFinal.homeResultText)
        assertEquals("败", quarterFinal.awayResultText)
        assertEquals("Neil", quarterFinal.homePlayerFirstName)
        assertEquals("Robertson", quarterFinal.homePlayerLastName)
        assertEquals("🇦🇺", quarterFinal.homePlayerFlagEmoji)
        assertEquals("au", quarterFinal.homePlayerCountryCode)
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.EMOJI, "🇦🇺"), quarterFinal.homePlayerFlag)
        assertEquals("Barry", quarterFinal.awayPlayerFirstName)
        assertEquals("Hawkins", quarterFinal.awayPlayerLastName)
        assertEquals("", quarterFinal.awayPlayerFlagEmoji)
        assertEquals("gb-eng", quarterFinal.awayPlayerCountryCode)
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.IMAGE, "/static/flags/eng.png"), quarterFinal.awayPlayerFlag)

        assertFalse(rounds.any { it.roundName == "决赛" })
        assertNull(SaiXunRules.resolveSaiXunChampion(rounds))
    }

    @Test
    fun officialMatchesUseOfficialPlaceholderWhilePlatformOnesKeepAppAvatar() {
        fun rounds(sourceType: String): List<SaiXunRound> = SaiXunRules.buildSaiXunDetailRounds(
            listOf(
                EventNewsTestFixtures.matchModel(
                    id = 1L,
                    sourceType = sourceType,
                    roundName = "Round 1",
                    roundOrder = 1,
                    matchOrder = 1,
                    status = 2,
                ),
            ),
            now = Instant.now(),
        )

        val official = rounds("official")
        val platform = rounds("")

        assertEquals(SaiXunRules.officialPlayerPlaceholder, official[0].matches[0].homePlayerAvatar)
        assertEquals(SaiXunRules.officialPlayerPlaceholder, official[0].matches[0].awayPlayerAvatar)
        assertEquals(SaiXunRules.defaultPlayerAvatar, platform[0].matches[0].homePlayerAvatar)
        assertEquals(SaiXunRules.defaultPlayerAvatar, platform[0].matches[0].awayPlayerAvatar)
    }

    @Test
    fun overdueScheduledAndScoredMatchesResolveEffectiveStatuses() {
        val liveRounds = SaiXunRules.buildSaiXunDetailRounds(
            listOf(
                EventNewsTestFixtures.matchModel(
                    id = 201L,
                    roundName = "Semi Finals",
                    roundOrder = 3,
                    matchOrder = 1,
                    startTime = "2026-04-04T20:00:00+08:00",
                    homePlayerName = "John Higgins",
                    awayPlayerName = "Zhao Xintong",
                ),
            ),
            now = time("2026-04-04T20:53:00+08:00"),
        )
        assertEquals(1, liveRounds[0].matches[0].status)
        assertEquals("进行中", liveRounds[0].matches[0].statusText)

        val completedRounds = SaiXunRules.buildSaiXunDetailRounds(
            listOf(
                EventNewsTestFixtures.matchModel(
                    id = 202L,
                    roundName = "Quarter Finals",
                    roundOrder = 2,
                    matchOrder = 1,
                    startTime = "2026-04-04T18:00:00+08:00",
                    homePlayerName = "Neil Robertson",
                    awayPlayerName = "Barry Hawkins",
                    homeScore = 10,
                    awayScore = 8,
                    winnerSide = 1,
                ),
            ),
            now = time("2026-04-04T20:53:00+08:00"),
        )
        assertEquals(2, completedRounds[0].matches[0].status)
        assertEquals("已结束", completedRounds[0].matches[0].statusText)
        assertEquals("胜", completedRounds[0].matches[0].homeResultText)
        assertEquals("败", completedRounds[0].matches[0].awayResultText)
    }

    @Test
    fun staleOverdueMatchesMarkedCompletedAndGroupedByDay() {
        val rounds = SaiXunRules.buildSaiXunDetailRounds(
            listOf(
                EventNewsTestFixtures.matchModel(
                    id = 203L,
                    roundName = "Semi Finals",
                    roundOrder = 3,
                    matchOrder = 1,
                    startTime = "2026-04-03T20:00:00+08:00",
                    homePlayerName = "Neil Robertson",
                    awayPlayerName = "Judd Trump",
                ),
                EventNewsTestFixtures.matchModel(
                    id = 204L,
                    roundName = "Semi Finals",
                    roundOrder = 3,
                    matchOrder = 2,
                    startTime = "2026-04-04T20:00:00+08:00",
                    homePlayerName = "John Higgins",
                    awayPlayerName = "Zhao Xintong",
                ),
            ),
            now = time("2026-04-04T21:03:00+08:00"),
            zoneId = SaiXunCalendar.shanghaiZoneId,
        )

        val staleMatch = rounds[0].matches.first { it.id == 203L }
        val liveMatch = rounds[0].matches.first { it.id == 204L }
        assertEquals(listOf(203L, 204L), rounds[0].matches.map { it.id })
        assertEquals(1, liveMatch.status)
        assertTrue(liveMatch.isLive)
        assertFalse(liveMatch.showScore)
        assertEquals(2, staleMatch.status)
        assertFalse(staleMatch.showScore)
        assertEquals(
            listOf(listOf("4月3日 周五 · 昨天", "1"), listOf("4月4日 周六 · 今天", "1")),
            SaiXunRules.buildSaiXunScheduleDays(rounds[0].matches).map { listOf(it.label, it.matches.size.toString()) },
        )
    }

    @Test
    fun subdivisionFlagsNormalizeToLocalDrawableResourcesAndFilterBlackFlagEmoji() {
        assertEquals("", SaiXunRules.sanitizeFlagEmoji(""))
        assertEquals("🇦🇺", SaiXunRules.sanitizeFlagEmoji("🇦🇺"))
        assertEquals("🇨🇳", SaiXunRules.sanitizeFlagEmoji("🇨🇳"))
        assertEquals("", SaiXunRules.sanitizeFlagEmoji("🏴"))

        val englandFlag = String(intArrayOf(0x1F3F4, 0xE0067, 0xE0062, 0xE0065, 0xE006E, 0xE0067, 0xE007F), 0, 7)
        assertEquals("", SaiXunRules.sanitizeFlagEmoji(englandFlag))

        assertEquals(SaiXunFlag(SaiXunFlag.Kind.IMAGE, "/static/flags/eng.png"), SaiXunRules.resolvePlayerFlag("🏴", "gb-eng"))
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.IMAGE, "/static/flags/sco.png"), SaiXunRules.resolvePlayerFlag("🏴", "gb-sct"))
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.IMAGE, "/static/flags/wls.png"), SaiXunRules.resolvePlayerFlag("", "gb-wls"))
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.IMAGE, "/static/flags/nir.png"), SaiXunRules.resolvePlayerFlag("", "gb-nir"))
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.IMAGE, "/static/flags/eng.png"), SaiXunRules.resolvePlayerFlag("", "eng"))
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.IMAGE, "/static/flags/sco.png"), SaiXunRules.resolvePlayerFlag("", "sct"))
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.IMAGE, "/static/flags/wls.png"), SaiXunRules.resolvePlayerFlag("", "wls"))
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.IMAGE, "/static/flags/nir.png"), SaiXunRules.resolvePlayerFlag("", "nir"))
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.EMOJI, "🇨🇳"), SaiXunRules.resolvePlayerFlag("🇨🇳", "cn"))
        assertEquals(SaiXunFlag(SaiXunFlag.Kind.NONE, ""), SaiXunRules.resolvePlayerFlag("", "gb-xxx"))

        assertEquals(R.drawable.flag_eng, flagDrawableRes("/static/flags/eng.png"))
        assertEquals(R.drawable.flag_sco, flagDrawableRes("/static/flags/sco.png"))
        assertEquals(R.drawable.flag_wls, flagDrawableRes("/static/flags/wls.png"))
        assertEquals(R.drawable.flag_nir, flagDrawableRes("/static/flags/nir.png"))
        assertNull(flagDrawableRes("/static/flags/unknown.png"))
    }

    @Test
    fun placeholderNamesShowInChineseInScheduleAndHighlight() {
        val rounds = SaiXunRules.buildSaiXunDetailRounds(
            listOf(
                EventNewsTestFixtures.matchModel(
                    id = 1L,
                    roundName = "Group Final",
                    roundOrder = 0,
                    startTime = "2026-11-13T11:00:00+08:00",
                    homePlayerName = "Winner of Match 7",
                    awayPlayerName = "Winner of Match 8",
                ),
            ),
            now = time("2026-11-12T12:00:00+08:00"),
        )
        assertEquals("小组决赛", rounds[0].roundName)
        assertEquals("第7场胜者", rounds[0].matches[0].homePlayerName)
        assertEquals("第8场胜者", rounds[0].matches[0].awayPlayerName)

        val card = SaiXunRules.normalizeSaiXunCard(
            EventNewsTestFixtures.eventNewsModel(
                status = 0,
                currentRoundText = "Final",
                latestResultText = "Winner Semi One - Winner Semi Two",
            ),
            now = time("2026-11-12T12:00:00+08:00"),
        )
        assertEquals("半决赛1胜者 vs 半决赛2胜者", card.highlight?.primary)
    }

    @Test
    fun officialEventsWithoutCoverFallBackToWstDefaultCover() {
        assertEquals(
            "https://cdn.zhuifen.cn/static/images/wst-default-event-cover.png",
            SaiXunRules.officialDefaultEventCover,
        )

        val official = SaiXunRules.normalizeSaiXunCard(
            EventNewsTestFixtures.eventNewsModel(id = 47L, sourceType = "official"),
            now = time("2026-04-01T12:00:00+08:00"),
        )
        assertTrue(official.hasCover)
        assertFalse(official.hasCustomCover)
        assertEquals(SaiXunImageSource.Remote(SaiXunRules.officialDefaultEventCover), official.coverImage)

        val platform = SaiXunRules.normalizeSaiXunCard(
            EventNewsTestFixtures.eventNewsModel(id = 9L, sourceType = "platform"),
            now = time("2026-04-01T12:00:00+08:00"),
        )
        assertFalse(platform.hasCover)
        assertEquals(SaiXunImageSource.Remote(SaiXunRules.defaultEventCover), platform.coverImage)
    }

    @Test
    fun scheduleSplitsEndedLatestFirstAndUpcomingSoonestFirst() {
        val now = time("2026-11-12T12:00:00+08:00")
        val rounds = SaiXunRules.buildSaiXunDetailRounds(
            listOf(
                EventNewsTestFixtures.matchModel(id = 1L, roundName = "Group Semi Finals", startTime = "2026-11-10T05:00:00+08:00", status = 2, homeScore = 4, awayScore = 3, winnerSide = 1),
                EventNewsTestFixtures.matchModel(id = 2L, roundName = "Group Final", startTime = "2026-11-10T11:00:00+08:00", status = 2, homeScore = 2, awayScore = 6, winnerSide = 2),
                EventNewsTestFixtures.matchModel(id = 3L, roundName = "Group Semi Finals", startTime = "2026-11-12T11:00:00+08:00", status = 1, homeScore = 2, awayScore = 1),
                EventNewsTestFixtures.matchModel(id = 4L, roundName = "Group Semi Finals", startTime = "2026-11-13T05:00:00+08:00"),
                EventNewsTestFixtures.matchModel(id = 5L, roundName = "Group Semi Finals", startTime = "2026-11-11T06:00:00+08:00", status = 3),
                EventNewsTestFixtures.matchModel(id = 6L, roundName = "Final", startTime = "2026-11-16T05:00:00+08:00", homePlayerName = "Winner Semi One", awayPlayerName = "Winner Semi Two"),
                EventNewsTestFixtures.matchModel(id = 7L, roundName = "Semi-Finals"),
                EventNewsTestFixtures.matchModel(id = 8L, roundName = "Group Final", status = 2, homeScore = 6, awayScore = 0, winnerSide = 1),
            ),
            now = now,
            zoneId = SaiXunCalendar.shanghaiZoneId,
        )

        val tabs = SaiXunRules.buildSaiXunScheduleTabs(rounds)
        assertEquals(listOf("ended", "upcoming"), tabs.map { it.key })
        assertEquals(listOf("赛果", "赛程"), tabs.map { it.label })
        assertEquals(listOf(5L, 2L, 1L, 8L), tabs[0].matches.map { it.id })
        assertEquals(listOf(3L, 4L, 6L, 7L), tabs[1].matches.map { it.id })
        assertEquals(listOf("小组半决赛", "小组半决赛", "决赛", "半决赛"), tabs[1].matches.map { it.roundName })
        assertEquals(
            listOf(
                listOf("11月11日 周三 · 昨天", "5"),
                listOf("11月10日 周二", "2,1"),
                listOf("时间待定", "8"),
            ),
            SaiXunRules.buildSaiXunScheduleDays(tabs[0].matches).map {
                listOf(it.label, it.matches.joinToString(",") { m -> m.id.toString() })
            },
        )
    }

    @Test
    fun scheduleTabsDefaultToUpcomingAndRespectManualSelection() {
        val now = time("2026-11-12T12:00:00+08:00")
        val mixed = SaiXunRules.buildSaiXunScheduleTabs(
            SaiXunRules.buildSaiXunDetailRounds(
                listOf(
                    EventNewsTestFixtures.matchModel(id = 1L, roundName = "Final", startTime = "2026-11-10T05:00:00+08:00", status = 2, homeScore = 10, awayScore = 8, winnerSide = 1),
                    EventNewsTestFixtures.matchModel(id = 2L, roundName = "Final", startTime = "2026-11-13T05:00:00+08:00"),
                ),
                now = now,
            ),
        )
        assertTrue(SaiXunRules.shouldShowScheduleTabs(mixed))
        assertEquals("upcoming", SaiXunRules.resolveSaiXunScheduleTabKey(mixed, selectedKey = ""))
        assertEquals("ended", SaiXunRules.resolveSaiXunScheduleTabKey(mixed, selectedKey = "ended"))
        assertEquals("ended", SaiXunRules.resolveEffectiveScheduleTab(mixed, selectedKey = "ended").key)

        val finished = SaiXunRules.buildSaiXunScheduleTabs(
            SaiXunRules.buildSaiXunDetailRounds(
                listOf(
                    EventNewsTestFixtures.matchModel(id = 1L, roundName = "Final", startTime = "2026-11-10T05:00:00+08:00", status = 2, homeScore = 10, awayScore = 8, winnerSide = 1),
                ),
                now = now,
            ),
        )
        assertFalse(SaiXunRules.shouldShowScheduleTabs(finished))
        assertEquals("ended", SaiXunRules.resolveEffectiveScheduleTab(finished, selectedKey = "upcoming").key)
        assertEquals("ended", SaiXunRules.resolveSaiXunScheduleTabKey(emptyList(), selectedKey = ""))
    }

    @Test
    fun scheduleDaysRenderInBatchesAndHeldOverRoundsStayOrdered() {
        val matches = SaiXunRules.buildSaiXunDetailRounds(
            (0 until 70).map { index ->
                EventNewsTestFixtures.matchModel(
                    id = (index + 1).toLong(),
                    roundName = "Round 1",
                    startTime = "2026-11-${13 + index / 20}T10:00:00+08:00",
                )
            },
            now = time("2026-11-12T12:00:00+08:00"),
        )[0].matches

        assertEquals(30, SaiXunRules.schedulePageSize)
        assertEquals(30, SaiXunRules.buildSaiXunScheduleDays(matches).sumOf { it.matches.size })
        assertEquals(60, SaiXunRules.buildSaiXunScheduleDays(matches, limit = 60).sumOf { it.matches.size })
        assertEquals(70, SaiXunRules.buildSaiXunScheduleDays(matches, limit = 90).sumOf { it.matches.size })

        val heldOver = SaiXunRules.buildSaiXunDetailRounds(
            listOf(
                EventNewsTestFixtures.matchModel(id = 3L, roundName = "Round 2 (Held Over)", roundOrder = 0, matchOrder = 1, startTime = "2026-09-28T19:00:00+08:00", status = 2),
                EventNewsTestFixtures.matchModel(id = 1L, roundName = "Round 1 (Held Over)", roundOrder = 0, matchOrder = 1, startTime = "2026-09-28T09:30:00+08:00", status = 2),
                EventNewsTestFixtures.matchModel(id = 4L, roundName = "Round 3", roundOrder = 30, matchOrder = 1, startTime = "2026-09-29T14:00:00+08:00", status = 2),
            ),
            now = time("2026-10-17T12:00:00+08:00"),
            zoneId = SaiXunCalendar.shanghaiZoneId,
        )
        assertEquals(listOf("第1轮（保留赛）", "第2轮（保留赛）", "第3轮"), heldOver.map { it.roundName })
        assertEquals("09:30", heldOver[0].matches[0].clockText)
    }

    @Test
    fun formatBestOfAndCountdownAndCardHighlights() {
        assertEquals("9局5胜", SaiXunRules.formatBestOfText(9))
        assertEquals("35局18胜", SaiXunRules.formatBestOfText(35))
        assertEquals("共4局", SaiXunRules.formatBestOfText(4))
        assertEquals("", SaiXunRules.formatBestOfText(0))

        val now = time("2026-10-17T19:30:00+08:00")
        assertEquals("今天开赛", SaiXunRules.formatEventCountdownText("2026-10-17", now = now, zoneId = SaiXunCalendar.shanghaiZoneId))
        assertEquals("明天开赛", SaiXunRules.formatEventCountdownText("2026-10-18", now = now, zoneId = SaiXunCalendar.shanghaiZoneId))
        assertEquals("7天后开赛", SaiXunRules.formatEventCountdownText("2026-10-24", now = now, zoneId = SaiXunCalendar.shanghaiZoneId))
        assertEquals("12月1日开赛", SaiXunRules.formatEventCountdownText("2026-12-01", now = now, zoneId = SaiXunCalendar.shanghaiZoneId))
        assertEquals("即将开始", SaiXunRules.formatEventCountdownText("2026-10-10", now = now, zoneId = SaiXunCalendar.shanghaiZoneId))
        assertEquals("即将开始", SaiXunRules.formatEventCountdownText("", now = now, zoneId = SaiXunCalendar.shanghaiZoneId))

        val finished = SaiXunRules.normalizeSaiXunCard(
            EventNewsTestFixtures.eventNewsModel(
                id = 164L,
                tournamentName = "Shenzhen Open 2026",
                country = "China",
                city = "Shenzhen",
                startDate = "2026-09-28",
                endDate = "2026-10-04",
                status = 2,
                currentRoundText = "Final",
                latestResultText = "Yuan Sijun 5 - 10 Wu Yize",
            ),
            now = time("2026-10-17T12:00:00+08:00"),
        )
        assertEquals("深圳公开赛 2026", finished.title)
        assertEquals("Shenzhen Open 2026", finished.originalTitle)
        assertEquals(SaiXunStatusTone.ENDED, finished.statusTone)
        assertFalse(finished.isFeatured)
        assertEquals("9月28日 - 10月4日 · 中国 · Shenzhen", finished.metaText)
        assertEquals(
            SaiXunCardHighlight(SaiXunCardHighlight.Kind.CHAMPION, "冠军", "Wu Yize", "10 : 5 Yuan Sijun"),
            finished.highlight,
        )

        val qualifier = SaiXunRules.normalizeSaiXunCard(
            EventNewsTestFixtures.eventNewsModel(
                tournamentName = "BetVictor Scottish Open 2026 Qualifiers",
                status = 2,
                currentRoundText = "Round 2",
                latestResultText = "Liu Hongyu 4 - 3 Jimmy White",
            ),
            now = time("2026-10-17T12:00:00+08:00"),
        )
        assertNull(qualifier.highlight)

        val upcoming = SaiXunRules.normalizeSaiXunCard(
            EventNewsTestFixtures.eventNewsModel(
                tournamentName = "BetVictor Northern Ireland Open 2026",
                startDate = "2026-10-18",
                status = 0,
                currentRoundText = "Round 1",
                latestResultText = "Jack Lisowski - Huang Jiahao",
            ),
            now = time("2026-10-17T12:00:00+08:00"),
            zoneId = SaiXunCalendar.shanghaiZoneId,
        )
        assertTrue(upcoming.isFeatured)
        assertEquals("明天开赛", upcoming.statusLabel)
        assertEquals(
            SaiXunCardHighlight(SaiXunCardHighlight.Kind.UPCOMING, "第1轮", "Jack Lisowski vs Huang Jiahao", ""),
            upcoming.highlight,
        )

        val live = SaiXunRules.normalizeSaiXunCard(
            EventNewsTestFixtures.eventNewsModel(
                status = 1,
                currentRoundText = "Semi Finals",
                latestResultText = "Judd Trump 3 - 2 Mark Selby",
            ),
            now = time("2026-10-17T12:00:00+08:00"),
        )
        assertEquals("Judd Trump 3 : 2 Mark Selby", live.highlight?.primary)
    }

    @Test
    fun regionSectionsHeroStatsAndChampionChineseNames() {
        assertEquals(
            "北爱尔兰 · Belfast",
            SaiXunRules.buildEventRegionText(EventNewsTestFixtures.eventNewsModel(country = "Northern Ireland", city = "Belfast")),
        )
        assertEquals(
            "中国",
            SaiXunRules.buildEventRegionText(EventNewsTestFixtures.eventNewsModel(country = "中国", city = "中国")),
        )

        val sections = SaiXunRules.buildSaiXunListSections(
            listOf(
                EventNewsTestFixtures.eventNewsModel(id = 1L, startDate = "2026-10-12", status = 1),
                EventNewsTestFixtures.eventNewsModel(id = 2L, startDate = "2026-10-18", status = 0),
                EventNewsTestFixtures.eventNewsModel(id = 3L, startDate = "2026-11-02", status = 0),
                EventNewsTestFixtures.eventNewsModel(id = 4L, startDate = "2026-09-28", status = 2),
                EventNewsTestFixtures.eventNewsModel(id = 5L, startDate = "2026-09-07", status = 2),
                EventNewsTestFixtures.eventNewsModel(id = 6L, startDate = "2026-08-31", status = 2),
                EventNewsTestFixtures.eventNewsModel(id = 7L, startDate = "2026-08-01", status = 3),
            ),
        )
        assertEquals(listOf("进行中", "即将开始", "9月", "8月", "已取消"), sections.map { it.title })
        assertEquals(listOf("", "", "已结束", "已结束", ""), sections.map { it.caption })

        val display = SaiXunRules.resolveDisplaySections(sections, statusFilter = -1)
        assertEquals(listOf("", "", "已结束", "", ""), display.map { it.displayCaption })
        assertEquals(listOf(true, true, true, true, false), display.map { it.showCanceledCardBadge })

        val stats = SaiXunRules.buildSaiXunHeroStats(
            listOf(
                EventNewsTestFixtures.eventNewsModel(status = 1),
                EventNewsTestFixtures.eventNewsModel(status = 0),
                EventNewsTestFixtures.eventNewsModel(status = 1),
                EventNewsTestFixtures.eventNewsModel(status = 2),
            ),
        )
        assertEquals(SaiXunHeroStats(totalCount = 4, liveCount = 2, upcomingCount = 1), stats)

        val rounds = SaiXunRules.buildSaiXunDetailRounds(
            listOf(
                EventNewsTestFixtures.matchModel(
                    id = 1L,
                    roundName = "Final",
                    startTime = "2026-11-16T05:00:00+08:00",
                    status = 2,
                    homePlayerName = "Zhao Xintong",
                    homePlayerNameZh = " 赵心童 ",
                    awayPlayerName = "Mark Selby",
                    awayPlayerNameZh = "",
                    homeScore = 10,
                    awayScore = 8,
                    winnerSide = 1,
                ),
            ),
            now = time("2026-11-17T12:00:00+08:00"),
        )
        val champion = SaiXunRules.resolveSaiXunChampion(rounds)
        assertEquals("赵心童", champion?.name)
        assertEquals("Zhao Xintong", champion?.subName)
        assertEquals("Mark Selby", champion?.opponentName)
        assertEquals("10 : 8", champion?.scoreText)
    }

    @Test
    fun localizationTablesMatchMiniProgramEntryCounts() {
        assertEquals(15, SaiXunTables.roundNameAliases.size)
        assertEquals(10, SaiXunTables.ordinalWordNumbers.size)
        assertEquals(36, SaiXunTables.countryNameMap.size)
        assertEquals(27, SaiXunTables.tournamentSeriesTranslations.size)
        assertEquals(2, SaiXunTables.tournamentPhaseSuffixes.size)
        assertEquals(4, SaiXunTables.statusTones.size)
        assertEquals(7, SaiXunTables.weekdayLabels.size)
        assertEquals(3, SaiXunTables.subdivisionFlagImages.size)
        assertEquals(3, SaiXunTables.subdivisionLabels.size)
    }

    @Test
    fun scheduleTimesAndCountdownsConvertAcrossTimeZonesWhileDateOnlyDoesNotShift() {
        val utcMinus8 = ZoneOffset.ofHours(-8)
        val utc = ZoneOffset.UTC
        val laZone = ZoneId.of("America/Los_Angeles")
        val tokyoZone = ZoneId.of("Asia/Tokyo")

        val now = time("2026-11-28T21:00:00+08:00")
        val matches = listOf(
            EventNewsTestFixtures.matchModel(id = 1L, roundName = "Round 1", roundOrder = 10, matchOrder = 1, startTime = "2026-11-28T21:00:00+08:00"),
            EventNewsTestFixtures.matchModel(id = 2L, roundName = "Round 1", roundOrder = 10, matchOrder = 2, startTime = "2026-11-29T03:00:00+08:00"),
        )

        val pstRounds = SaiXunRules.buildSaiXunDetailRounds(matches, now = now, zoneId = utcMinus8)
        assertEquals("05:00", pstRounds[0].matches[0].clockText)
        assertEquals("2026-11-28", pstRounds[0].matches[0].dayKey)
        assertEquals("11月28日 周六 · 今天", pstRounds[0].matches[0].dayLabel)
        assertEquals("今天 05:00", pstRounds[0].matches[0].startTimeText)
        assertEquals("11:00", pstRounds[0].matches[1].clockText)
        assertEquals(
            "今天 05:00 - 今天 11:00",
            SaiXunRules.formatEventTimeRange("2026-11-28T21:00:00+08:00", "2026-11-29T03:00:00+08:00", now = now, zoneId = utcMinus8),
        )

        val utcRounds = SaiXunRules.buildSaiXunDetailRounds(matches, now = now, zoneId = utc)
        assertEquals("13:00", utcRounds[0].matches[0].clockText)
        assertEquals("19:00", utcRounds[0].matches[1].clockText)

        assertEquals("3月30日 - 4月5日", SaiXunRules.formatEventDateRange("2026-03-30", "2026-04-05", zoneId = utcMinus8))
        val sections = SaiXunRules.buildSaiXunListSections(
            listOf(EventNewsTestFixtures.eventNewsModel(id = 1L, startDate = "2026-09-01", status = 2)),
            zoneId = utcMinus8,
        )
        assertEquals(listOf("9月"), sections.map { it.title })

        val startTime = "2026-10-18T02:00:00.000+08:00"
        val countdownNow = AppFormat.parseDateTime("2026-10-17T22:00:00+08:00")!!
        assertEquals("今天开赛", SaiXunRules.formatEventCountdownText("2026-10-18", now = countdownNow, zoneId = laZone, startTime = startTime))
        assertEquals("明天开赛", SaiXunRules.formatEventCountdownText("2026-10-18", now = countdownNow, zoneId = tokyoZone, startTime = startTime))
    }

    @Test
    fun listCardMetaTextBuildsCleanMetadataWithoutCommas() {
        val chinaOpen = SaiXunRules.normalizeSaiXunCard(
            EventNewsTestFixtures.eventNewsModel(
                id = 2L,
                tournamentName = "中国公开赛",
                gameType = 1,
                city = "深圳",
                startDate = "2026-04-18",
                endDate = "2026-04-25",
                status = 0,
                matchCount = 1011,
            ),
            now = time("2026-04-01T12:00:00+08:00"),
        )
        assertEquals(
            "斯诺克 · 4月18日 - 4月25日 · 深圳 · 1011 场",
            SaiXunRules.listCardMetaText(chinaOpen, showGameType = true, includeMatchCount = true),
        )
        assertEquals(
            "4月18日 - 4月25日 · 深圳",
            SaiXunRules.listCardMetaText(chinaOpen, showGameType = false, includeMatchCount = false),
        )
    }
}
