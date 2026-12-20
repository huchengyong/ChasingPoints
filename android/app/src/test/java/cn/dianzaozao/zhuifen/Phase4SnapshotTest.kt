package cn.dianzaozao.zhuifen

import androidx.compose.ui.test.junit4.createComposeRule
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.app.NotificationInfo
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.challenge.ChallengeComposeModel
import cn.dianzaozao.zhuifen.features.challenge.ChallengeComposeScreen
import cn.dianzaozao.zhuifen.features.challenge.ChallengeWaitingModel
import cn.dianzaozao.zhuifen.features.challenge.ChallengeWaitingScreen
import cn.dianzaozao.zhuifen.features.challenge.ChallengesModel
import cn.dianzaozao.zhuifen.features.challenge.ChallengesScreen
import cn.dianzaozao.zhuifen.features.friends.AddFriendModel
import cn.dianzaozao.zhuifen.features.friends.AddFriendScreen
import cn.dianzaozao.zhuifen.features.friends.BlacklistModel
import cn.dianzaozao.zhuifen.features.friends.BlacklistScreen
import cn.dianzaozao.zhuifen.features.friends.FriendBlacklistItem
import cn.dianzaozao.zhuifen.features.friends.FriendHomepageData
import cn.dianzaozao.zhuifen.features.friends.FriendHomepageModel
import cn.dianzaozao.zhuifen.features.friends.FriendHomepageScreen
import cn.dianzaozao.zhuifen.features.friends.FriendInfo
import cn.dianzaozao.zhuifen.features.friends.FriendListModel
import cn.dianzaozao.zhuifen.features.friends.FriendListScreen
import cn.dianzaozao.zhuifen.features.friends.FriendRequestInfo
import cn.dianzaozao.zhuifen.features.friends.FriendRequestsModel
import cn.dianzaozao.zhuifen.features.friends.FriendRequestsScreen
import cn.dianzaozao.zhuifen.features.friends.SearchUserItem
import cn.dianzaozao.zhuifen.features.h2h.H2HOpponent
import cn.dianzaozao.zhuifen.features.h2h.H2HStats
import cn.dianzaozao.zhuifen.features.match.history.MatchListItem
import cn.dianzaozao.zhuifen.features.messages.MessageCenterModel
import cn.dianzaozao.zhuifen.features.messages.MessageCenterScreen
import cn.dianzaozao.zhuifen.features.opponents.OpponentRecord
import cn.dianzaozao.zhuifen.features.pkreport.PKReportModel
import cn.dianzaozao.zhuifen.features.pkreport.PKReportScreen
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 4 全部 10 个页面的亮 / 暗双主题 JVM 快照测试，生成 20 张 PNG 至 `app/build/outputs/snapshots/`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class Phase4SnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")
    private val fixedNow: Instant = Instant.parse("2026-12-10T10:00:00Z")
    private val fixedServerTime: String = "2026-12-10T18:00:00+08:00"

    private fun newToastScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private fun restoredSession(
        server: StubHttpServer,
        userId: Long = 8801L,
        nickname: String = "阿追",
    ): SessionStore {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json(
                AuthFixtures.userInfoResponseJson(
                    AuthFixtures.userInfoJson(id = userId, nickname = nickname),
                ),
            ),
        )
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        runBlocking { session.restore() }
        assertNotNull(session.currentIdentity)
        return session
    }

    @Test
    fun messageCenterSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val activity = ActivityStore(session = session)
            val notifications = listOf(
                NotificationInfo(
                    id = 9101L,
                    type = "achievement_unlocked",
                    title = "解锁成就「中式八球百胜」",
                    content = "恭喜在中式八球累计达成 100 场胜利，同时获得称号「八球宗师」。",
                    data = """{"achievement_id":1003}""",
                    isRead = false,
                    createdAt = "2026-12-10T17:35:00+08:00",
                ),
                NotificationInfo(
                    id = 9102L,
                    type = "season_rollover",
                    title = "2026 秋季赛季已结算",
                    content = "你上赛季中式八球最终排名第 4 名，点击查看完整赛季报告。",
                    data = """{"season_id":6,"game_type":3}""",
                    isRead = false,
                    createdAt = "2026-12-10T12:00:00+08:00",
                ),
                NotificationInfo(
                    id = 9103L,
                    type = "match_finish",
                    title = "与林峰的对局已结算",
                    content = "中式八球排位赛 7 : 5 获胜，排位分 +18。",
                    data = """{"match_id":3021}""",
                    isRead = true,
                    createdAt = "2026-12-09T21:15:00+08:00",
                ),
            )
            val model = MessageCenterModel.preloaded(
                session = session,
                activity = activity,
                items = notifications,
                unreadCount = 2,
                pendingFriendRequestCount = 3,
                receivedChallengeCount = 1,
                now = fixedNow,
            )

            captureLightAndDarkSnapshots(composeRule, "MessageCenter") {
                MessageCenterScreen(
                    session = session,
                    activity = activity,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun friendListSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val activity = ActivityStore(session = session)
            val friends = listOf(
                FriendInfo(
                    id = 1L,
                    userId = 9002L,
                    nickname = "林峰",
                    avatar = "",
                    rankLevel = 6,
                    rankName = "王者",
                    vipLevel = 2,
                    createdAt = "2026-08-12T10:00:00+08:00",
                ),
                FriendInfo(
                    id = 2L,
                    userId = 9003L,
                    nickname = "斯诺克阿明",
                    avatar = "",
                    rankLevel = 5,
                    rankName = "钻石",
                    vipLevel = 1,
                    createdAt = "2026-09-05T15:30:00+08:00",
                ),
                FriendInfo(
                    id = 3L,
                    userId = 9004L,
                    nickname = "白球老周",
                    avatar = "",
                    rankLevel = 4,
                    rankName = "铂金",
                    vipLevel = 0,
                    createdAt = "2026-10-20T19:45:00+08:00",
                ),
            )
            val model = FriendListModel.preloaded(
                session = session,
                activity = activity,
                items = friends,
                pendingCount = 2,
            )

            captureLightAndDarkSnapshots(composeRule, "FriendList") {
                FriendListScreen(
                    session = session,
                    activity = activity,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun friendRequestsSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val activity = ActivityStore(session = session)
            val requests = listOf(
                FriendRequestInfo(
                    id = 201L,
                    fromUserId = 9010L,
                    nickname = "中八阿凯",
                    avatar = "",
                    message = "昨晚在星轨球房一起打过，加个好友常约！",
                    status = 0,
                    createdAt = "2026-12-10T16:45:00+08:00",
                ),
                FriendRequestInfo(
                    id = 202L,
                    fromUserId = 9011L,
                    nickname = "清台小陈",
                    avatar = "",
                    message = "周末约一场斯诺克排位赛",
                    status = 0,
                    createdAt = "2026-12-10T11:20:00+08:00",
                ),
                FriendRequestInfo(
                    id = 203L,
                    fromUserId = 9002L,
                    nickname = "林峰",
                    avatar = "",
                    message = "互相切磋一下",
                    status = 1,
                    createdAt = "2026-12-08T20:00:00+08:00",
                ),
            )
            val model = FriendRequestsModel.preloaded(
                session = session,
                activity = activity,
                items = requests,
                now = { fixedNow },
            )

            captureLightAndDarkSnapshots(composeRule, "FriendRequests") {
                FriendRequestsScreen(
                    session = session,
                    activity = activity,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun addFriendSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val results = listOf(
                SearchUserItem(
                    userId = 9012L,
                    nickname = "南山小李",
                    avatar = "",
                    rankName = "黄金",
                    isFriend = false,
                    hasPendingRequest = false,
                ),
                SearchUserItem(
                    userId = 9013L,
                    nickname = "南山台球王",
                    avatar = "",
                    rankName = "铂金",
                    isFriend = false,
                    hasPendingRequest = true,
                ),
                SearchUserItem(
                    userId = 9002L,
                    nickname = "林峰",
                    avatar = "",
                    rankName = "王者",
                    isFriend = true,
                    hasPendingRequest = false,
                ),
            )
            val model = AddFriendModel.preloaded(
                session = session,
                keyword = "南山",
                results = results,
            )

            captureLightAndDarkSnapshots(composeRule, "AddFriend") {
                AddFriendScreen(
                    session = session,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun friendHomepageSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val target = FriendHomepageTarget(
                userId = 9002L,
                name = "林峰",
                avatar = "",
                rankName = "王者",
                vipLevel = 2,
                rankLevel = 6,
            )
            val data = FriendHomepageData(
                totalMatches = 48,
                totalWins = 34,
                lastMatchAt = "2026-12-10T15:30:00+08:00",
                hidden = false,
                opponents = listOf(
                    OpponentRecord(
                        id = 8801L,
                        name = "阿追",
                        avatar = "",
                        totalMatches = 12,
                        wins = 5,
                        losses = 7,
                        winRate = 41.7,
                        lastMatchAt = "2026-12-09T20:30:00+08:00",
                    ),
                    OpponentRecord(
                        id = 9003L,
                        name = "斯诺克阿明",
                        avatar = "",
                        totalMatches = 9,
                        wins = 6,
                        losses = 3,
                        winRate = 66.7,
                        lastMatchAt = "2026-12-06T19:00:00+08:00",
                    ),
                ),
            )
            val model = FriendHomepageModel.preloaded(
                session = session,
                target = target,
                data = data,
                now = { fixedNow },
            )

            captureLightAndDarkSnapshots(composeRule, "FriendHomepage") {
                FriendHomepageScreen(
                    session = session,
                    target = target,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun blacklistSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val items = listOf(
                FriendBlacklistItem(
                    userId = 9088L,
                    nickname = "陌生球友A",
                    avatar = "",
                    createdAt = "2026-12-01T14:20:00+08:00",
                ),
                FriendBlacklistItem(
                    userId = 9089L,
                    nickname = "路人选手B",
                    avatar = "",
                    createdAt = "2026-11-18T22:10:00+08:00",
                ),
            )
            val model = BlacklistModel.preloaded(
                session = session,
                items = items,
                now = { fixedNow },
            )

            captureLightAndDarkSnapshots(composeRule, "Blacklist") {
                BlacklistScreen(
                    session = session,
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun challengesSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val activity = ActivityStore(session = session)
            val activeItems = listOf(
                ChallengeInfo(
                    id = 601L,
                    fromUserId = 9002L,
                    fromNickname = "林峰",
                    fromAvatar = "",
                    fromVipLevel = 2,
                    toUserId = 8801L,
                    toNickname = "阿追",
                    toAvatar = "",
                    toVipLevel = 1,
                    gameType = 3,
                    matchMode = "ranked",
                    message = "今晚 8 点星轨球房中式八球排位，来一局？",
                    status = 0,
                    scheduledStartAt = "2026-12-10T20:00:00+08:00",
                    scheduledEndAt = "2026-12-10T22:00:00+08:00",
                    expiresAt = "2026-12-10T22:00:00+08:00",
                    createdAt = "2026-12-10T16:30:00+08:00",
                ),
                ChallengeInfo(
                    id = 602L,
                    fromUserId = 9003L,
                    fromNickname = "斯诺克阿明",
                    fromAvatar = "",
                    fromVipLevel = 1,
                    toUserId = 8801L,
                    toNickname = "阿追",
                    toAvatar = "",
                    gameType = 1,
                    matchMode = "practice",
                    message = "明晚练两局斯诺克长台",
                    status = 1,
                    waitingUserId = 9003L,
                    scheduledStartAt = "2026-12-11T19:00:00+08:00",
                    scheduledEndAt = "2026-12-11T21:00:00+08:00",
                    expiresAt = "2026-12-11T21:00:00+08:00",
                    createdAt = "2026-12-10T14:00:00+08:00",
                ),
            )
            val model = ChallengesModel.preloaded(
                session = session,
                activity = activity,
                initialTab = ChallengeTab.RECEIVED,
                activeItems = activeItems,
                serverTime = fixedServerTime,
                zoneId = shanghai,
            )

            captureLightAndDarkSnapshots(composeRule, "Challenges") {
                ChallengesScreen(
                    session = session,
                    activity = activity,
                    initialTab = ChallengeTab.RECEIVED,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun challengeComposeSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val activity = ActivityStore(session = session)
            val target = ChallengeComposeTarget(
                userId = 9002L,
                nickname = "林峰",
                avatar = "",
                gameType = 3,
                matchMode = "ranked",
            )
            val model = ChallengeComposeModel.preloaded(
                session = session,
                activity = activity,
                target = target,
                gameType = 3,
                matchMode = "ranked",
                message = "今晚 8 点老地方星轨球房见，抢 7 局！",
                serverTime = fixedServerTime,
                scheduledStartAt = "2026-12-10T20:00:00+08:00",
                scheduledEndAt = "2026-12-10T22:00:00+08:00",
                vitalityGateEnabled = true,
                zoneId = shanghai,
            )

            captureLightAndDarkSnapshots(composeRule, "ChallengeCompose") {
                ChallengeComposeScreen(
                    session = session,
                    activity = activity,
                    target = target,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun challengeWaitingSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val activity = ActivityStore(session = session)
            val challenge = ChallengeInfo(
                id = 602L,
                fromUserId = 9002L,
                fromNickname = "林峰",
                fromAvatar = "",
                fromVipLevel = 2,
                toUserId = 8801L,
                toNickname = "阿追",
                toAvatar = "",
                toVipLevel = 1,
                gameType = 3,
                matchMode = "ranked",
                message = "球台已开好，等你进场开球",
                status = 1,
                waitingUserId = 9002L,
                scheduledStartAt = "2026-12-10T20:00:00+08:00",
                scheduledEndAt = "2026-12-10T22:00:00+08:00",
                expiresAt = "2026-12-10T22:00:00+08:00",
                createdAt = "2026-12-10T16:30:00+08:00",
            )
            val model = ChallengeWaitingModel.preloaded(
                session = session,
                activity = activity,
                challengeId = 602L,
                challenge = challenge,
                serverTime = fixedServerTime,
                zoneId = shanghai,
            )

            captureLightAndDarkSnapshots(composeRule, "ChallengeWaiting") {
                ChallengeWaitingScreen(
                    session = session,
                    activity = activity,
                    challengeId = 602L,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun pkReportSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val target = FriendHomepageTarget(
                userId = 9002L,
                name = "林峰",
                avatar = "",
                rankName = "王者",
                vipLevel = 2,
                rankLevel = 6,
            )
            val stats = H2HStats(
                totalMatches = 12,
                myWins = 7,
                opponentWins = 5,
                winRate = 58.33,
                avgScoreDiff = 1.8,
                maxWinStreak = 3,
            )
            val history = listOf(
                MatchListItem(
                    id = 3021L,
                    opponentId = 9002L,
                    gameType = 3,
                    gameTypeName = "中式八球",
                    opponentName = "林峰",
                    opponentAvatar = "",
                    myScore = 7,
                    opponentScore = 5,
                    result = 1,
                    matchTime = "2026-12-09T20:30:00+08:00",
                ),
                MatchListItem(
                    id = 3018L,
                    opponentId = 9002L,
                    gameType = 3,
                    gameTypeName = "中式八球",
                    opponentName = "林峰",
                    opponentAvatar = "",
                    myScore = 7,
                    opponentScore = 4,
                    result = 1,
                    matchTime = "2026-12-06T21:00:00+08:00",
                ),
                MatchListItem(
                    id = 3012L,
                    opponentId = 9002L,
                    gameType = 3,
                    gameTypeName = "中式八球",
                    opponentName = "林峰",
                    opponentAvatar = "",
                    myScore = 4,
                    opponentScore = 7,
                    result = 2,
                    matchTime = "2026-12-02T19:40:00+08:00",
                ),
                MatchListItem(
                    id = 3008L,
                    opponentId = 9002L,
                    gameType = 3,
                    gameTypeName = "中式八球",
                    opponentName = "林峰",
                    opponentAvatar = "",
                    myScore = 7,
                    opponentScore = 6,
                    result = 1,
                    matchTime = "2026-11-28T20:15:00+08:00",
                ),
                MatchListItem(
                    id = 3002L,
                    opponentId = 9002L,
                    gameType = 3,
                    gameTypeName = "中式八球",
                    opponentName = "林峰",
                    opponentAvatar = "",
                    myScore = 7,
                    opponentScore = 5,
                    result = 1,
                    matchTime = "2026-11-22T18:50:00+08:00",
                ),
            )
            val model = PKReportModel.preloaded(
                session = session,
                target = target,
                stats = stats,
                history = history,
                opponent = H2HOpponent(id = 9002L, name = "林峰", avatar = ""),
                now = { fixedNow },
                zoneId = { shanghai },
            )

            captureLightAndDarkSnapshots(composeRule, "PKReport") {
                PKReportScreen(
                    session = session,
                    target = target,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }
}
