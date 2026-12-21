package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearMatchResponse
import cn.dianzaozao.zhuifen.core.domain.GearMatchSide
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.realtime.awaitCondition
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/gear-match.test.mjs` 与 iOS `GearMatchRulesTests.swift`。 */
class GearMatchRulesTest {

    @Test
    fun onlyCompletedMatchesViewedByPlayerRequestGearRecord() {
        assertTrue(GearMatchRules.shouldShowMatchGear(status = 2, viewerRole = "player1"))
        assertTrue(GearMatchRules.shouldShowMatchGear(status = 2, viewerRole = "player2"))
        assertTrue(GearMatchRules.shouldShowMatchGear(status = 2, isPlayer1 = true))
        assertFalse(GearMatchRules.shouldShowMatchGear(status = 2, viewerRole = "referee"))
        assertFalse(GearMatchRules.shouldShowMatchGear(status = 2, viewerRole = "referee", isPlayer1 = true))
        assertFalse(GearMatchRules.shouldShowMatchGear(status = 2, viewerRole = "spectator"))
        assertFalse(GearMatchRules.shouldShowMatchGear(status = 2))
        assertFalse(GearMatchRules.shouldShowMatchGear(status = 1, viewerRole = "player1"))
        assertFalse(GearMatchRules.shouldShowMatchGear(status = 2, viewerRole = "player1", isSpectate = true))
        assertFalse(GearMatchRules.shouldShowMatchGear(status = null))
    }

    @Test
    fun refusalsThatMeanNothingToShowHideCard() {
        for (reason in listOf("not_participant", "not_completed", "not_found")) {
            assertTrue(GearMatchRules.isHiddenResponse(response(success = false, reason = reason)))
        }
        assertFalse(GearMatchRules.isHiddenResponse(response(success = false, reason = "")))
        assertFalse(GearMatchRules.isHiddenResponse(response(success = false, message = "读取本场用杆失败")))
        assertFalse(GearMatchRules.isHiddenResponse(response(success = true)))
        assertFalse(GearMatchRules.isHiddenResponse(null))
    }

    @Test
    fun unrecordedSideHasNoRowsAndRecordedSideListsFourSlotsInOrder() {
        assertEquals(GearMatchSideView(recorded = false, rows = emptyList()), GearMatchRules.describeSide(null))
        val empty = GearMatchRules.describeSide(side())
        assertFalse(empty.recorded)
        assertTrue(empty.rows.isEmpty())

        val data = side(
            recorded = true,
            cue = item(id = 1L, category = "cue", brand = "Alpha", model = "A-100", cueStyle = "pool"),
            tipProduct = product(id = 5L, brand = "Alpha", name = "A-Tip"),
            chalkProduct = product(id = 6L, brand = "", name = "球房巧克"),
            breakCue = item(id = 2L, category = "break_jump", brand = "Alpha", model = "A-Break", roles = listOf("break")),
        )
        val view = GearMatchRules.describeSide(data)
        assertTrue(view.recorded)
        assertEquals(
            listOf(
                listOf("cue", "球杆", "Alpha A-100"),
                listOf("tip", "皮头", "Alpha A-Tip"),
                listOf("chalk", "巧克", "球房巧克"),
                listOf("break", "冲杆", "Alpha A-Break"),
            ),
            view.rows.map { listOf(it.key, it.label, it.title) },
        )
        assertEquals("美式杆", view.rows[0].subtitle)

        val cueOnly = GearMatchRules.describeSide(side(recorded = true, cue = data.cue))
        assertEquals(listOf("cue"), cueOnly.rows.map { it.key })
    }

    @Test
    fun editDeadlineReadsAsMonthAndDayAcrossTimeZones() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val la = ZoneId.of("America/Los_Angeles")
        assertEquals("5月3日前可修改", GearMatchRules.formatEditDeadline("2026-05-03T12:00:00+08:00", zoneId = shanghai))
        assertEquals("12月31日前可修改", GearMatchRules.formatEditDeadline("2026-12-31T08:00:00+08:00", zoneId = shanghai))
        assertEquals("5月2日前可修改", GearMatchRules.formatEditDeadline("2026-05-03T12:00:00+08:00", zoneId = la))
        assertEquals("12月30日前可修改", GearMatchRules.formatEditDeadline("2026-12-31T08:00:00+08:00", zoneId = la))
        assertEquals("", GearMatchRules.formatEditDeadline(""))
        assertEquals("", GearMatchRules.formatEditDeadline("not a date"))
        assertEquals("", GearMatchRules.formatEditDeadline(null))
    }

    @Test
    fun editingNeedsServerFlagAndUnexpiredDeadline() {
        val deadlineText = "2026-05-03T00:00:00+08:00"
        val deadline = AppFormat.parseDateTime(deadlineText)!!
        val data = response(editable = true, deadline = deadlineText)

        assertTrue(GearMatchRules.canEdit(data, now = deadline.minusSeconds(1L)))
        assertFalse("到点即不可改", GearMatchRules.canEdit(data, now = deadline))
        assertFalse(GearMatchRules.canEdit(data, now = deadline.plusSeconds(1L)))

        val notEditable = response(editable = false, deadline = deadlineText)
        assertFalse(GearMatchRules.canEdit(notEditable, now = deadline.minusSeconds(1L)))
        assertFalse(GearMatchRules.canEdit(response(success = false), now = Instant.EPOCH))
        assertFalse(GearMatchRules.canEdit(null))
        assertTrue(
            GearMatchRules.canEdit(
                response(editable = true, deadline = ""),
                now = Instant.ofEpochSecond(123L),
            ),
        )
    }

    @Test
    fun draftStartsFromCurrentRecordAndSwitchingCuesPrefillsItsParts() {
        val data = side(
            recorded = true,
            cue = item(id = 1L, category = "cue"),
            tipProduct = product(id = 5L),
            chalkProduct = product(id = 6L),
            breakCue = item(id = 2L, category = "break_jump"),
        )
        val draft = GearMatchRules.draft(from = data)
        assertEquals(1L, draft.cueItemId)
        assertEquals(5L, draft.tipProduct?.id)
        assertEquals(6L, draft.chalkProduct?.id)
        assertEquals(2L, draft.breakItemId)

        val empty = GearMatchRules.draft(from = side())
        assertEquals(GearMatchDraft(cueItemId = 0L, tipProduct = null, chalkProduct = null, breakItemId = 0L), empty)

        val other = item(id = 9L, category = "cue", tip = product(id = 15L))
        val switched = GearMatchRules.applyCue(other, to = draft)
        assertEquals(9L, switched.cueItemId)
        assertEquals(15L, switched.tipProduct?.id)
        assertNull("新球杆没有巧克就清空，而不是沿用旧的", switched.chalkProduct)
        assertEquals("换球杆不影响冲杆", 2L, switched.breakItemId)

        val cleared = GearMatchRules.applyCue(null, to = draft)
        assertEquals(0L, cleared.cueItemId)
        assertNull(cleared.tipProduct)
    }

    @Test
    fun requestBodyCarriesIdsOnlyAndDropsBreakCueWhereThereIsNone() {
        val draft = GearMatchDraft(
            cueItemId = 1L,
            tipProduct = product(id = 5L),
            chalkProduct = null,
            breakItemId = 2L,
        )
        val payload = GearMatchRules.payload(matchId = 77L, draft = draft)
        assertEquals(77L, payload.matchId)
        assertEquals(1L, payload.cueItemId)
        assertEquals(5L, payload.tipProductId)
        assertEquals(0L, payload.chalkProductId)
        assertEquals(2L, payload.breakItemId)

        assertEquals(0L, GearMatchRules.payload(matchId = 77L, draft = draft, supportsBreak = false).breakItemId)
        assertTrue(GearMatchRules.isDraftEmpty(GearMatchRules.draft(from = null)))
        assertFalse(GearMatchRules.isDraftEmpty(draft))
        assertFalse(
            GearMatchRules.isDraftEmpty(
                GearMatchDraft(cueItemId = 0L, tipProduct = null, chalkProduct = product(id = 6L), breakItemId = 0L),
            ),
        )
    }

    @Test
    fun editorOptionsIncludeRetiredCuesButNeverDeletedOnesAndBreakNeedsRole() {
        val items = listOf(
            item(id = 1L, category = "cue", status = 1),
            item(id = 2L, category = "cue", status = 2),
            item(id = 3L, category = "cue", status = 3),
            item(id = 4L, category = "break_jump", status = 1, roles = listOf("break")),
            item(id = 5L, category = "break_jump", status = 2, roles = listOf("break", "jump")),
            item(id = 6L, category = "break_jump", status = 1, roles = listOf("jump")),
            item(id = 7L, category = "break_jump", status = 3, roles = listOf("break")),
        )

        assertEquals(listOf(1L, 2L), GearMatchRules.cueOptions(items).map { it.id })
        assertEquals(listOf(4L, 5L), GearMatchRules.breakOptions(items).map { it.id })
        assertEquals(0, GearMatchRules.cueOptions(emptyList()).size)
    }

    // 读取器：首次进入、重复读取、切号与迟到响应

    @Test
    fun firstReadReturnsResponseAndCarriesMatchId() = runBlocking(Dispatchers.Default) {
        val loader = GearMatchLoader(
            request = { matchId -> response(matchId = matchId) },
            readIdentity = { GearMatchLoader.Identity(userId = 1L, generation = 1) },
        )

        val result = loader.load(500L)

        assertFalse(result.stale)
        assertEquals(500L, result.response.matchId)
    }

    @Test
    fun onlyNewestOfTwoOverlappingReadsIsAccepted() = runBlocking(Dispatchers.Default) {
        val firstGate = CompletableDeferred<GearMatchResponse>()
        val secondGate = CompletableDeferred<GearMatchResponse>()
        val counter = AtomicInteger(0)
        val loader = GearMatchLoader(
            request = {
                if (counter.incrementAndGet() == 1) firstGate.await() else secondGate.await()
            },
            readIdentity = { GearMatchLoader.Identity(userId = 1L, generation = 1) },
        )

        val first = async { loader.load(500L) }
        awaitCondition { counter.get() == 1 }
        val second = async { loader.load(500L) }
        awaitCondition { counter.get() == 2 }

        secondGate.complete(response(matchId = 2L))
        firstGate.complete(response(matchId = 1L))

        val firstResult = first.await()
        val secondResult = second.await()
        assertTrue("较早的读取不能覆盖较新的结果", firstResult.stale)
        assertFalse(secondResult.stale)
        assertEquals(2L, secondResult.response.matchId)
    }

    @Test
    fun responseArrivingAfterAccountSwitchIsDropped() = runBlocking(Dispatchers.Default) {
        val gate = CompletableDeferred<GearMatchResponse>()
        val started = AtomicInteger(0)
        val identity = AtomicReference(GearMatchLoader.Identity(userId = 1L, generation = 1))
        val loader = GearMatchLoader(
            request = {
                started.incrementAndGet()
                gate.await()
            },
            readIdentity = { identity.get() },
        )

        val pending = async { loader.load(500L) }
        awaitCondition { started.get() == 1 }
        identity.set(GearMatchLoader.Identity(userId = 2L, generation = 2))
        gate.complete(response())

        val result = pending.await()
        assertTrue(result.stale)
    }

    @Test
    fun responseAfterAuthGenerationChangeOrCancelIsDropped() = runBlocking(Dispatchers.Default) {
        val gate = CompletableDeferred<GearMatchResponse>()
        val started = AtomicInteger(0)
        val identity = AtomicReference(GearMatchLoader.Identity(userId = 1L, generation = 1))
        val loader = GearMatchLoader(
            request = {
                started.incrementAndGet()
                gate.await()
            },
            readIdentity = { identity.get() },
        )

        val pending = async { loader.load(500L) }
        awaitCondition { started.get() == 1 }
        identity.set(GearMatchLoader.Identity(userId = 1L, generation = 9))
        gate.complete(response())
        assertTrue(pending.await().stale)

        val cancelGate = CompletableDeferred<GearMatchResponse>()
        val cancelStarted = AtomicInteger(0)
        val second = GearMatchLoader(
            request = {
                cancelStarted.incrementAndGet()
                cancelGate.await()
            },
            readIdentity = { GearMatchLoader.Identity(userId = 1L, generation = 1) },
        )
        val cancelled = async { second.load(500L) }
        awaitCondition { cancelStarted.get() == 1 }
        second.cancel()
        cancelGate.complete(response())
        assertTrue(cancelled.await().stale)
    }

    @Test
    fun failedReadThrowsSoCardCanShowRetryState() = runBlocking(Dispatchers.Default) {
        val loader = GearMatchLoader(
            request = { throw IOException("网络错误") },
            readIdentity = { GearMatchLoader.Identity(userId = 1L, generation = 1) },
        )

        try {
            loader.load(500L)
            fail("读取失败应抛错")
        } catch (error: IOException) {
            assertEquals("网络错误", error.message)
        }
    }

    // 夹具

    private fun item(
        id: Long,
        category: String,
        status: Int = 1,
        brand: String = "",
        model: String = "",
        cueStyle: String? = null,
        roles: List<String> = emptyList(),
        tip: GearProductInfo? = null,
        chalk: GearProductInfo? = null,
    ): GearItemInfo = GearItemInfo(
        id = id,
        category = category,
        status = status,
        unlisted = false,
        house = false,
        brandName = brand,
        modelName = model,
        cueStyle = cueStyle,
        roles = roles,
        product = null,
        tipProduct = tip,
        chalkProduct = chalk,
        createdAt = "2026-01-01 00:00:00",
    )

    private fun product(id: Long, brand: String = "", name: String = ""): GearProductInfo =
        GearProductInfo(
            id = id,
            category = "tip",
            brandId = 0L,
            brandName = brand,
            name = name,
            house = false,
        )

    private fun side(
        recorded: Boolean = false,
        cue: GearItemInfo? = null,
        tipProduct: GearProductInfo? = null,
        chalkProduct: GearProductInfo? = null,
        breakCue: GearItemInfo? = null,
    ): GearMatchSide = GearMatchSide(
        userId = 0L,
        recorded = recorded,
        cue = cue,
        tipProduct = tipProduct,
        chalkProduct = chalkProduct,
        breakCue = breakCue,
    )

    private fun response(
        success: Boolean = true,
        message: String = "",
        reason: String? = null,
        matchId: Long = 0L,
        editable: Boolean = false,
        deadline: String? = null,
    ): GearMatchResponse = GearMatchResponse(
        success = success,
        message = message,
        reason = reason,
        matchId = matchId,
        editable = editable,
        editDeadline = deadline,
    )
}
