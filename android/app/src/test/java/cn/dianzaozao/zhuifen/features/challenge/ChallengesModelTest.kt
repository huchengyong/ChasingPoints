package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 约球三分栏列表模型单测，1:1 对齐 iOS `ChallengesModelTests.swift`。 */
class ChallengesModelTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeModel(
        tab: ChallengeTab = ChallengeTab.RECEIVED,
        okHttpClient: OkHttpClient = StubHttpServer.testOkHttpClient(),
    ): Triple<ChallengesModel, ActivityStore, SessionStore> {
        server.stub(
            "GET",
            "/api/challenge/summary",
            StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = "2026-08-25 12:00:00")),
        )
        val (session, activity) = ChallengeFixtures.makeRestoredSessionAndActivity(
            server = server,
            okHttpClient = okHttpClient,
        )
        val model = ChallengesModel(session = session, activity = activity, initialTab = tab)
        return Triple(model, activity, session)
    }

    private fun received(id: Long, fromUserId: Long = 18L): JSONObject =
        ChallengeFixtures.challengeJson(id = id, fromUserId = fromUserId, toUserId = 1L)

    private fun sent(id: Long, status: Int = 0): JSONObject =
        ChallengeFixtures.challengeJson(id = id, status = status, fromUserId = 1L, toUserId = 29L)

    private fun receivedInfo(id: Long): ChallengeInfo = ChallengeFixtures.decodeChallenge(received(id = id))
    private fun sentInfo(id: Long): ChallengeInfo = ChallengeFixtures.decodeChallenge(sent(id = id))

    @Test
    fun firstAppearLoadsPendingAndReadsServerTime() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub(
            "GET",
            "/api/challenge/pending",
            StubHttpServer.json(ChallengeFixtures.pendingListJson(listOf(received(1L), sent(2L)))),
        )

        model.onAppear()

        assertEquals(ChallengesModel.Phase.Loaded, model.phase)
        assertEquals(listOf(1L), model.items.map { it.id })
        assertEquals(1, model.receivedCount)
        assertEquals("2026-08-25 12:00:00", model.serverTime)
        assertEquals(1, server.requestCount("/api/challenge/pending"))
        assertEquals("收到分栏不应读取历史", 0, server.requestCount("/api/challenge/history"))
    }

    @Test
    fun tabsFilterActiveItemsAndLoadHistoryOnDemand() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub(
            "GET",
            "/api/challenge/pending",
            StubHttpServer.json(
                ChallengeFixtures.pendingListJson(
                    listOf(
                        received(1L),
                        sent(2L),
                        sent(3L, status = 1),
                        ChallengeFixtures.challengeJson(id = 4L, status = 6, matchId = 88L, fromUserId = 1L, toUserId = 29L),
                        ChallengeFixtures.challengeJson(id = 5L, status = 1, fromUserId = 18L, toUserId = 1L),
                        sent(6L, status = 2),
                    ),
                ),
            ),
        )
        server.stub(
            "GET",
            "/api/challenge/history",
            StubHttpServer.json(
                ChallengeFixtures.historyListJson(
                    listOf(ChallengeFixtures.challengeJson(id = 7L, status = 2, fromUserId = 1L, toUserId = 29L)),
                ),
            ),
        )

        model.onAppear()
        assertEquals(listOf(1L), model.items.map { it.id })

        model.switchTab(ChallengeTab.SENT)
        assertEquals(listOf(2L, 3L, 4L, 5L), model.items.map { it.id })

        model.switchTab(ChallengeTab.HISTORY)
        assertEquals(listOf(7L), model.items.map { it.id })
        assertEquals(1, server.requestCount("/api/challenge/history"))

        model.switchTab(ChallengeTab.RECEIVED)
        model.switchTab(ChallengeTab.HISTORY)
        assertEquals("历史已读过且未标脏时不重复读取", 1, server.requestCount("/api/challenge/history"))
    }

    @Test
    fun historyFirstLoadFailureShowsFailureInsteadOfEmpty() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel(tab = ChallengeTab.HISTORY)
        server.stub("GET", "/api/challenge/pending", StubHttpServer.json(ChallengeFixtures.pendingListJson(emptyList())))
        server.stub("GET", "/api/challenge/history", StubHttpServer.raw("down", status = 503))

        model.onAppear()

        assertTrue("历史首读失败应进入失败态：${model.phase}", model.phase is ChallengesModel.Phase.Failed)
        assertTrue(model.items.isEmpty())
    }

    @Test
    fun historyRefreshFailureKeepsListAndCursor() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel(tab = ChallengeTab.HISTORY)
        server.stub("GET", "/api/challenge/pending", StubHttpServer.json(ChallengeFixtures.pendingListJson(emptyList())))
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/challenge/history") { _ ->
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.json(ChallengeFixtures.historyListJson(listOf(sent(9L, status = 2)), nextBeforeId = 9L))
            } else {
                StubHttpServer.raw("down", status = 503)
            }
        }

        model.onAppear()
        assertEquals(1, model.items.size)
        assertTrue(model.hasMoreHistory)

        model.retry()

        assertEquals(ChallengesModel.Phase.Loaded, model.phase)
        assertEquals(1, model.items.size)
        assertTrue("刷新失败不能丢弃已有游标", model.hasMoreHistory)
        assertNotNull(model.refreshError)
    }

    @Test
    fun loadMoreHistoryAppendsNextPageWithBeforeId() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel(tab = ChallengeTab.HISTORY)
        server.stub("GET", "/api/challenge/pending", StubHttpServer.json(ChallengeFixtures.pendingListJson(emptyList())))
        server.stub("GET", "/api/challenge/history") { request ->
            if (request.query["before_id"] == "11") {
                StubHttpServer.json(ChallengeFixtures.historyListJson(listOf(sent(5L, status = 2))))
            } else {
                StubHttpServer.json(
                    ChallengeFixtures.historyListJson(
                        listOf(sent(12L, status = 2), sent(11L, status = 2)),
                        nextBeforeId = 11L,
                    ),
                )
            }
        }

        model.onAppear()
        assertTrue(model.hasMoreHistory)

        model.loadMoreHistory()

        assertEquals(listOf(12L, 11L, 5L), model.items.map { it.id })
        assertFalse(model.hasMoreHistory)
        assertEquals(listOf(null, "11"), server.requests("/api/challenge/history").map { it.query["before_id"] })
    }

    @Test
    fun loadMoreHistoryFailureKeepsCursorAndShowsError() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel(tab = ChallengeTab.HISTORY)
        server.stub("GET", "/api/challenge/pending", StubHttpServer.json(ChallengeFixtures.pendingListJson(emptyList())))
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/challenge/history") { _ ->
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.json(
                    ChallengeFixtures.historyListJson(
                        listOf(sent(12L, status = 2), sent(11L, status = 2)),
                        nextBeforeId = 11L,
                    ),
                )
            } else {
                StubHttpServer.raw("down", status = 503)
            }
        }
        model.onAppear()

        model.loadMoreHistory()

        assertEquals(2, model.items.size)
        assertTrue(model.hasMoreHistory)
        assertNotNull(model.historyLoadMoreError)
        assertFalse(model.isLoadingMoreHistory)
    }

    @Test
    fun acceptNavigatesToWaitingAndMarksActivityDirty() = runBlocking(Dispatchers.Default) {
        val (model, activity, _) = makeModel()
        server.stub("GET", "/api/challenge/pending", StubHttpServer.json(ChallengeFixtures.pendingListJson(listOf(received(7L)))))
        server.stub("POST", "/api/challenge/accept", StubHttpServer.json(ChallengeFixtures.acceptResponseJson(challengeId = 7L)))
        model.onAppear()
        val dirtyBefore = activity.state.value.dirtySeq
        val item = model.items.first()

        model.accept(item)

        assertEquals(ChallengesModel.Navigation.Waiting(7L), model.navigation)
        assertEquals("已接受，双方进入后正式开局", model.feedback)
        assertTrue(activity.state.value.dirtySeq > dirtyBefore)
        assertNull(model.prompt)
    }

    @Test
    fun acceptNeedConfirmCloseOwnPromptResendsWithFlag() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub("GET", "/api/challenge/pending", StubHttpServer.json(ChallengeFixtures.pendingListJson(listOf(received(7L)))))
        val attempts = AtomicInteger(0)
        server.stub("POST", "/api/challenge/accept") { _ ->
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.json(
                    ChallengeFixtures.businessFailureJson("接受后会自动关闭已发出的邀请", needConfirmCloseOwn = true),
                )
            } else {
                StubHttpServer.json(ChallengeFixtures.acceptResponseJson(challengeId = 7L))
            }
        }
        model.onAppear()
        val item = model.items.first()

        model.accept(item)
        assertEquals(ChallengesModel.Prompt.CloseOwn(item), model.prompt)

        model.accept(item, confirmCloseOwn = true)

        assertEquals(2, server.requestCount("/api/challenge/accept"))
        assertTrue(server.requests("/api/challenge/accept").last().bodyJson.getBoolean("confirm_close_own_pending"))
        assertEquals(ChallengesModel.Navigation.Waiting(7L), model.navigation)
    }

    @Test
    fun acceptTypeConflictOpensPrompt() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub("GET", "/api/challenge/pending", StubHttpServer.json(ChallengeFixtures.pendingListJson(listOf(received(7L)))))
        server.stub(
            "POST",
            "/api/challenge/accept",
            StubHttpServer.json(
                ChallengeFixtures.businessFailureJson(
                    message = "你们发起的约球类型不同，不能直接匹配",
                    typeConflict = true,
                ),
            ),
        )
        model.onAppear()
        val item = model.items.first()

        model.accept(item)

        assertEquals(ChallengesModel.Prompt.TypeConflict("你们发起的约球类型不同，不能直接匹配"), model.prompt)
        assertNull(model.navigation)
    }

    @Test
    fun rejectAndCancelFeedBackAndMarkDirty() = runBlocking(Dispatchers.Default) {
        val (model, activity, _) = makeModel()
        server.stub(
            "GET",
            "/api/challenge/pending",
            StubHttpServer.json(ChallengeFixtures.pendingListJson(listOf(received(7L), sent(8L)))),
        )
        server.stub("POST", "/api/challenge/reject", StubHttpServer.json(ChallengeFixtures.actionResponseJson()))
        server.stub("POST", "/api/challenge/cancel", StubHttpServer.json(ChallengeFixtures.actionResponseJson()))
        model.onAppear()
        val dirtyBefore = activity.state.value.dirtySeq
        val incoming = model.items.first()

        model.reject(incoming)
        assertEquals("已拒绝", model.feedback)

        model.cancel(sentInfo(8L))
        assertEquals("约球已取消", model.feedback)
        assertTrue(activity.state.value.dirtySeq > dirtyBefore)
    }

    @Test
    fun abandonWhenOpponentWaitingCallsAbandonEndpoint() = runBlocking(Dispatchers.Default) {
        val (model, activity, _) = makeModel(tab = ChallengeTab.SENT)
        server.stub(
            "GET",
            "/api/challenge/pending",
            StubHttpServer.json(
                ChallengeFixtures.pendingListJson(
                    listOf(
                        ChallengeFixtures.challengeJson(
                            id = 15L,
                            status = 1,
                            fromUserId = 1L,
                            toUserId = 29L,
                            waitingUserId = 29L,
                        ),
                    ),
                ),
            ),
        )
        server.stub("POST", "/api/challenge/abandon", StubHttpServer.json(ChallengeFixtures.actionResponseJson()))
        model.onAppear()
        val item = model.items.first()
        val dirtyBefore = activity.state.value.dirtySeq

        assertTrue(model.isOpponentWaiting(item))
        model.abandon(item)

        assertEquals(1, server.requestCount("/api/challenge/abandon"))
        assertEquals("本次约球已结束", model.feedback)
        assertTrue(activity.state.value.dirtySeq > dirtyBefore)
    }

    @Test
    fun rematchBuildsComposeTargetFromOpponentAndMode() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        val item = ChallengeFixtures.decodeChallenge(
            ChallengeFixtures.challengeJson(
                id = 9L,
                status = 4,
                fromUserId = 1L,
                toUserId = 29L,
                toNickname = "球友B",
                toAvatar = "avatar-b",
                gameType = 2,
                matchMode = "practice",
            ),
        )

        model.rematch(item)

        assertEquals(
            ChallengesModel.Navigation.Compose(
                ChallengeComposeTarget(
                    userId = 29L,
                    nickname = "球友B",
                    avatar = "avatar-b",
                    gameType = 2,
                    matchMode = "practice",
                ),
            ),
            model.navigation,
        )
    }

    @Test
    fun signOutClearsListsAndStopsRequests() = runBlocking(Dispatchers.Default) {
        val (model, _, session) = makeModel()
        server.stub("GET", "/api/challenge/pending", StubHttpServer.json(ChallengeFixtures.pendingListJson(listOf(received(7L)))))
        model.onAppear()
        assertEquals(1, model.items.size)
        val requestsBefore = server.requestCount("/api/challenge/pending")

        session.logout()
        model.onAppear()

        assertTrue(model.items.isEmpty())
        assertEquals(0, model.receivedCount)
        assertEquals(ChallengesModel.Phase.Empty, model.phase)
        assertEquals(requestsBefore, server.requestCount("/api/challenge/pending"))
    }

    @Test
    fun writeDuringHistoryLoadWinsOverStaleResponse() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel(tab = ChallengeTab.HISTORY)
        server.stub("GET", "/api/challenge/pending", StubHttpServer.json(ChallengeFixtures.pendingListJson(listOf(received(1L)))))
        server.stub("POST", "/api/challenge/accept", StubHttpServer.json(ChallengeFixtures.acceptResponseJson(challengeId = 1L)))
        val gate = CountDownLatch(1)
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/challenge/history") { _ ->
            if (attempts.incrementAndGet() == 1) {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(ChallengeFixtures.historyListJson(listOf(sent(9L, status = 2))))
            } else {
                StubHttpServer.json(ChallengeFixtures.historyListJson(listOf(sent(10L, status = 2))))
            }
        }

        val switching = async { model.switchTab(ChallengeTab.HISTORY) }
        waitUntil { server.requestCount("/api/challenge/history") == 1 }
        model.accept(receivedInfo(1L))
        gate.countDown()
        switching.await()

        assertEquals("读取期间发生的写入后，旧响应不得覆盖新数据", listOf(10L), model.items.map { it.id })
    }

    @Test
    fun canceledHistoryLoadDoesNotShowFailureAndCanReload() = runBlocking(Dispatchers.Default) {
        val cancelNextHistory = AtomicBoolean(true)
        val client = StubHttpServer.testOkHttpClient().newBuilder()
            .addInterceptor(
                Interceptor { chain ->
                    if (chain.request().url.encodedPath == "/api/challenge/history" &&
                        cancelNextHistory.compareAndSet(true, false)
                    ) {
                        chain.call().cancel()
                        throw IOException("canceled")
                    }
                    chain.proceed(chain.request())
                },
            )
            .build()
        val (model, _, _) = makeModel(tab = ChallengeTab.HISTORY, okHttpClient = client)

        model.switchTab(ChallengeTab.HISTORY)

        assertNull("取消不是失败", model.historyFailure)
        assertNull("取消不写刷新提示", model.historyRefreshError)
        assertFalse("取消后必须复位加载标记", model.historyLoading)
        assertEquals(ChallengesModel.Phase.Empty, model.phase)

        server.stub(
            "GET",
            "/api/challenge/history",
            StubHttpServer.json(ChallengeFixtures.historyListJson(listOf(sent(11L, status = 2)))),
        )
        model.switchTab(ChallengeTab.HISTORY)

        assertNull(model.historyFailure)
        assertEquals("取消后重新读取应正常加载", listOf(11L), model.items.map { it.id })
        assertEquals(ChallengesModel.Phase.Loaded, model.phase)
    }

    @Test
    fun canceledActiveLoadDoesNotShowFailureAndCanReload() = runBlocking(Dispatchers.Default) {
        val cancelNextPending = AtomicBoolean(true)
        val client = StubHttpServer.testOkHttpClient().newBuilder()
            .addInterceptor(
                Interceptor { chain ->
                    if (chain.request().url.encodedPath == "/api/challenge/pending" &&
                        cancelNextPending.compareAndSet(true, false)
                    ) {
                        chain.call().cancel()
                        throw IOException("canceled")
                    }
                    chain.proceed(chain.request())
                },
            )
            .build()
        val (model, _, _) = makeModel(okHttpClient = client)

        model.onAppear()

        assertNull("取消不是失败", model.activeFailure)
        assertNull("取消不写刷新提示", model.activeRefreshError)
        assertFalse("取消后必须复位加载标记", model.activeLoading)
        assertEquals(ChallengesModel.Phase.Empty, model.phase)

        server.stub(
            "GET",
            "/api/challenge/pending",
            StubHttpServer.json(ChallengeFixtures.pendingListJson(listOf(received(1L)))),
        )
        model.retry()

        assertNull(model.activeFailure)
        assertEquals("取消后重新读取应正常加载", listOf(1L), model.items.map { it.id })
        assertEquals(ChallengesModel.Phase.Loaded, model.phase)
    }

    @Test
    fun preloadedModelSkipsAutoLoadWithoutNetworkRequest() = runBlocking(Dispatchers.Default) {
        val (session, activity) = ChallengeFixtures.makeRestoredSessionAndActivity(server)
        val model = ChallengesModel.preloaded(
            session = session,
            activity = activity,
            initialTab = ChallengeTab.RECEIVED,
            activeItems = listOf(receivedInfo(7L)),
            serverTime = "2026-08-25T12:00:00+08:00",
        )

        model.onAppear()

        assertEquals(0, server.requestCount("/api/challenge/pending"))
        assertEquals(0, server.requestCount("/api/challenge/history"))
        assertEquals(ChallengesModel.Phase.Loaded, model.phase)
        assertEquals(listOf(7L), model.items.map { it.id })
    }
}
