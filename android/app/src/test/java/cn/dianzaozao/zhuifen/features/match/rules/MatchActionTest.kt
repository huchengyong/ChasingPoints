package cn.dianzaozao.zhuifen.features.match.rules

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/match-action.test.mjs` 与 iOS `MatchActionTests.swift`。 */
class MatchActionTest {

    @Test
    fun buildMatchActionPayloadAppendsClientActionIdAndBaseRevisionToWritePayloads() {
        val payload = MatchAction.buildPayload(
            payload = mapOf(
                "match_id" to MatchActionValue.IntValue(18),
                "actor" to MatchActionValue.IntValue(2),
                "score" to MatchActionValue.IntValue(7),
            ),
            baseRevision = 12,
            createActionId = { "action-123" },
        )

        assertEquals(
            mapOf(
                "match_id" to MatchActionValue.IntValue(18),
                "actor" to MatchActionValue.IntValue(2),
                "score" to MatchActionValue.IntValue(7),
                "client_action_id" to MatchActionValue.StringValue("action-123"),
                "base_revision" to MatchActionValue.IntValue(12),
            ),
            payload,
        )
    }

    @Test
    fun buildMatchActionPayloadFallsBackToRevision0WhenClientHasNotSyncedYet() {
        val payload = MatchAction.buildPayload(
            payload = mapOf("match_id" to MatchActionValue.IntValue(19)),
            baseRevision = null,
            createActionId = { "action-456" },
        )

        assertEquals(MatchActionValue.StringValue("action-456"), payload["client_action_id"])
        assertEquals(MatchActionValue.IntValue(0), payload["base_revision"])
    }

    @Test
    fun createActionIdKeepsExpectedShapeAndStaysUnique() {
        val now = Instant.ofEpochSecond(1_800_000_000L)
        val first = MatchAction.createActionId(now = now)
        val second = MatchAction.createActionId(now = now)
        assertTrue(first.startsWith("ma_"))
        assertEquals(4, first.split('_').size)
        assertNotEquals(first, second)
    }
}
