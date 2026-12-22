package cn.dianzaozao.zhuifen.features.rules

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 规则百科、规则详情与术语词典模型单测，1:1 对齐 iOS `RulesModelTests.swift`。 */
class RulesModelTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun categoryMetadataMatchesRulePages() {
        assertEquals(
            listOf("chinese_eight", "nine_ball", "snooker", "american_nine"),
            RuleCategory.ordered.map { it.key },
        )
        assertEquals(
            listOf("中式八球", "九球追分", "斯诺克", "美式九球"),
            RuleCategory.ordered.map { it.name },
        )
        assertEquals(
            listOf(
                "中国流行的花色球比赛",
                "9球制，必须按顺序击球",
                "22球制台球，得分制比赛",
                "赛局制九球，支持普胜、小金和大金",
            ),
            RuleCategory.ordered.map { it.desc },
        )
        assertEquals(listOf("⚫", "🟡", "🔴", "🟠"), RuleCategory.ordered.map { it.emoji })

        assertEquals("斯诺克", RuleCategory.label("snooker"))
        assertEquals("unknown", RuleCategory.label("unknown"))
        assertEquals("规则", RuleCategory.label("unknown", fallback = "规则"))
        assertEquals("规则", RuleCategory.label("   ", fallback = "规则"))
        assertEquals("", RuleCategory.label(""))
        assertEquals("🟠", RuleCategory.emoji("american_nine"))
        assertEquals("🎱", RuleCategory.emoji("unknown"))
    }

    @Test
    fun contentCategoryMapsAmericanNineToNineBall() {
        assertEquals("nine_ball", RuleCategory.contentCategory("american_nine"))
        assertEquals("chinese_eight", RuleCategory.contentCategory("chinese_eight"))
        assertEquals("nine_ball", RuleCategory.contentCategory("nine_ball"))
        assertEquals("snooker", RuleCategory.contentCategory("snooker"))
    }

    @Test
    fun sharedContentNoticeOnlyShowsForAmericanNine() {
        val session = makeGuestSession()
        val expectedNotice = "美式九球暂无单独规则，以下内容与九球追分相同"

        assertEquals(expectedNotice, RuleCategory.sharedContentNotice("american_nine"))
        assertNull(RuleCategory.sharedContentNotice("nine_ball"))
        assertNull(RuleCategory.sharedContentNotice("chinese_eight"))
        assertNull(RuleCategory.sharedContentNotice("snooker"))
        assertNull(RuleCategory.sharedContentNotice(""))

        assertEquals(expectedNotice, RuleDetailModel(session, category = "american_nine").categoryNotice)
        assertNull(RuleDetailModel(session, category = "nine_ball").categoryNotice)
        assertNull(RuleDetailModel(session, category = "chinese_eight").categoryNotice)
        assertNull(RuleDetailModel(session, category = "snooker").categoryNotice)
    }

    @Test
    fun glossaryFilterTrimsAndIgnoresCase() {
        val items = listOf(
            GlossaryItem(id = 1L, title = "开球", content = "Break Shot", category = "snooker"),
            GlossaryItem(id = 2L, title = "定杆", content = "击球后白球停在原位", category = ""),
            GlossaryItem(id = 3L, title = "Kick", content = "踢球犯规", category = "nine_ball"),
        )

        assertEquals(listOf(1L), GlossaryFilter.filter(items, keyword = "  break ").map { it.id })
        assertEquals(listOf(2L), GlossaryFilter.filter(items, keyword = "白球").map { it.id })
        assertEquals(listOf(3L), GlossaryFilter.filter(items, keyword = "kick").map { it.id })
        assertEquals(items, GlossaryFilter.filter(items, keyword = "   "))
        assertEquals(emptyList<GlossaryItem>(), GlossaryFilter.filter(items, keyword = "不存在"))
    }

    @Test
    fun searchModelLoadsResultsAndTrimsKeyword() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            "/api/rules/search",
            StubHttpServer.json("""{"success":true,"list":[${itemJson(id = 1L, title = "开球")}]}"""),
        )
        val model = RulesSearchModel(api = RulesApi(session))
        model.updateKeyword("  开球  ")

        model.search()

        assertEquals(
            RulesSearchModel.Phase.Loaded(
                listOf(RuleContentItem(id = 1L, title = "开球", content = "正文", sortOrder = 1)),
            ),
            model.phase,
        )
        assertEquals("开球", server.requests("/api/rules/search").first().query["keyword"])
    }

    @Test
    fun searchModelShowsEmptyState() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", "/api/rules/search", StubHttpServer.json("""{"success":true,"list":[]}"""))
        val model = RulesSearchModel(api = RulesApi(session))
        model.updateKeyword("无结果")

        model.search()

        assertEquals(RulesSearchModel.Phase.Empty, model.phase)
    }

    @Test
    fun searchModelFailureKeepsCategory() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", "/api/rules/search", StubHttpServer.raw("down", status = 503))
        val model = RulesSearchModel(api = RulesApi(session))
        model.updateKeyword("开球")

        model.search()

        val failed = model.phase as? RulesSearchModel.Phase.Failed
            ?: throw AssertionError("应进入失败态：${model.phase}")
        assertEquals(LoadFailure.Category.SERVER, failed.failure.category)
        assertEquals("服务暂时不可用，请稍后重试", failed.failure.message)
    }

    @Test
    fun searchModelOnlyAcceptsLatestRequest() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        val firstGate = CountDownLatch(1)
        val secondGate = CountDownLatch(1)
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/rules/search") { _ ->
            if (attempts.incrementAndGet() == 1) {
                firstGate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"list":[${itemJson(id = 1L, title = "旧")}]}""")
            } else {
                secondGate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"list":[${itemJson(id = 2L, title = "新")}]}""")
            }
        }
        val model = RulesSearchModel(api = RulesApi(session))

        model.updateKeyword("旧")
        val first = async { model.search() }
        waitUntil { server.requestCount("/api/rules/search") == 1 }

        model.updateKeyword("新")
        val second = async { model.search() }
        waitUntil { server.requestCount("/api/rules/search") == 2 }

        secondGate.countDown()
        second.await()
        assertEquals(
            RulesSearchModel.Phase.Loaded(
                listOf(RuleContentItem(id = 2L, title = "新", content = "正文", sortOrder = 1)),
            ),
            model.phase,
        )

        firstGate.countDown()
        first.await()
        assertEquals(
            RulesSearchModel.Phase.Loaded(
                listOf(RuleContentItem(id = 2L, title = "新", content = "正文", sortOrder = 1)),
            ),
            model.phase,
        )
    }

    @Test
    fun searchModelDropsResultAfterClear() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/rules/search") { _ ->
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json("""{"success":true,"list":[${itemJson(id = 1L, title = "开球")}]}""")
        }
        val model = RulesSearchModel(api = RulesApi(session))
        model.updateKeyword("开球")

        val task = async { model.search() }
        waitUntil { server.requestCount("/api/rules/search") == 1 }

        model.clear()
        gate.countDown()
        task.await()

        assertEquals(RulesSearchModel.Phase.Idle, model.phase)
        assertEquals("", model.keyword)
    }

    @Test
    fun detailModelLoadsSelectedTypeAndReusesLoadedTab() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", "/api/rules/content") { request ->
            val typeName = request.query["content_type"].orEmpty()
            StubHttpServer.json("""{"success":true,"list":[${itemJson(id = 1L, title = typeName)}]}""")
        }
        val model = RuleDetailModel(session = session, category = "snooker")

        model.select(RuleContentType.FOUL)
        assertEquals(RuleContentType.FOUL, model.type)
        assertEquals("foul", model.itemsFor(RuleContentType.FOUL)?.first()?.title)

        model.toggle(1L)
        assertEquals(1L, model.expandedId)

        model.select(RuleContentType.RULE)
        assertEquals("rule", model.itemsFor(RuleContentType.RULE)?.first()?.title)
        assertNull("切换 Tab 时收起展开项", model.expandedId)

        model.select(RuleContentType.FOUL)
        assertEquals(
            1,
            server.requests("/api/rules/content").count { it.query["content_type"] == "foul" },
        )
        assertEquals(
            1,
            server.requests("/api/rules/content").count { it.query["content_type"] == "rule" },
        )
    }

    @Test
    fun detailModelRequestsNineBallForAmericanNine() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", "/api/rules/content", StubHttpServer.json("""{"success":true,"list":[]}"""))
        val model = RuleDetailModel(session = session, category = "american_nine")

        model.select(RuleContentType.GLOSSARY)

        val request = server.requests("/api/rules/content").first()
        assertEquals("nine_ball", request.query["category"])
        assertEquals("glossary", request.query["content_type"])
    }

    @Test
    fun detailModelTogglesSingleExpandedItem() {
        val session = makeGuestSession()
        val model = RuleDetailModel(session = session, category = "snooker")

        model.toggle(1L)
        assertEquals(1L, model.expandedId)
        model.toggle(2L)
        assertEquals(2L, model.expandedId)
        model.toggle(2L)
        assertNull(model.expandedId)
    }

    @Test
    fun detailModelFailureCanRetryIntoLoadedState() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", "/api/rules/content", StubHttpServer.raw("service down", status = 503))
        val model = RuleDetailModel(session = session, category = "snooker")

        model.loadIfNeeded()
        assertEquals(LoadFailure.Category.SERVER, model.failureFor(RuleContentType.RULE)?.category)

        server.stub(
            "GET",
            "/api/rules/content",
            StubHttpServer.json("""{"success":true,"list":[${itemJson(id = 1L, title = "开球")}]}"""),
        )
        model.retry()

        assertEquals(listOf("开球"), model.itemsFor(RuleContentType.RULE)?.map { it.title })
    }

    @Test
    fun glossaryModelLoadsFiltersAndRetriesOnFailure() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", "/api/rules/glossary", StubHttpServer.raw("down", status = 503))
        val model = GlossaryModel(session = session)

        model.loadIfNeeded()
        assertTrue(model.phase is GlossaryModel.Phase.Failed)

        server.stub(
            "GET",
            "/api/rules/glossary",
            StubHttpServer.json(
                """{"success":true,"list":[{"id":1,"title":"开球","content":"Break Shot","category":"snooker"},{"id":2,"title":"定杆","content":"Stun","category":""}]}""",
            ),
        )
        model.retry()

        assertEquals(2, model.items.size)
        assertFalse(model.isFiltering)

        model.updateFilter("  break ")
        assertTrue(model.isFiltering)
        assertEquals(listOf(1L), model.filteredItems.map { it.id })
    }

    @Test
    fun preloadedRulesModelsSkipAutoLoadWithoutNetworkRequest() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        val searchModel = RulesSearchModel.preloaded(
            session = session,
            keyword = "开球",
            phase = RulesSearchModel.Phase.Loaded(
                listOf(RuleContentItem(id = 1L, title = "开球", content = "正文", sortOrder = 1)),
            ),
        )
        val detailModel = RuleDetailModel.preloaded(
            session = session,
            category = "snooker",
            items = listOf(RuleContentItem(id = 2L, title = "开球", content = "正文", sortOrder = 2)),
            expandedId = 2L,
        )
        val glossaryModel = GlossaryModel.preloaded(
            session = session,
            items = listOf(GlossaryItem(id = 3L, title = "定杆", content = "Stun", category = "snooker")),
        )

        detailModel.loadIfNeeded()
        glossaryModel.loadIfNeeded()

        assertEquals(0, server.requestCount("/api/rules/content"))
        assertEquals(0, server.requestCount("/api/rules/glossary"))
        assertEquals(0, server.requestCount("/api/rules/search"))
        assertEquals("开球", searchModel.keyword)
        assertEquals(2L, detailModel.expandedId)
        assertEquals(listOf(3L), glossaryModel.filteredItems.map { it.id })
    }

    private fun makeGuestSession(): SessionStore =
        server.makeSession(credentialStore = InMemoryCredentialStore())

    private fun itemJson(id: Long, title: String): String =
        """{"id":$id,"title":"$title","content":"正文","sort_order":1}"""
}
