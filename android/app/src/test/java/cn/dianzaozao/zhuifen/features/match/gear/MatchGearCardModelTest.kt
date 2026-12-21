package cn.dianzaozao.zhuifen.features.match.gear

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.gear.GearApi
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「本场用杆」卡片状态模型测试：隐藏原因、失败隔离、身份防串写、编辑草稿与提交契约。
 */
class MatchGearCardModelTest {

    private suspend fun restoredSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun gearMatchJson(
        recorded: Boolean = true,
        supportsBreak: Boolean = true,
        editable: Boolean = true,
        editDeadline: String = "2030-05-03T00:00:00Z",
        cueId: Long = 10L,
        cueModel: String = "黑前节",
    ): String = JSONObject().apply {
        put("success", true)
        put("message", "")
        put("match_id", 88L)
        put("game_type", 3)
        put("supports_break", supportsBreak)
        put("has_opponent", true)
        put("editable", editable)
        put("edit_deadline", editDeadline)
        put(
            "me",
            JSONObject().apply {
                put("user_id", 1L)
                put("recorded", recorded)
                if (recorded) {
                    put(
                        "cue",
                        JSONObject().apply {
                            put("id", cueId)
                            put("category", "cue")
                            put("status", 1)
                            put("brand_name", "奥秘")
                            put("model_name", cueModel)
                        },
                    )
                    put(
                        "tip_product",
                        JSONObject().apply {
                            put("id", 201L)
                            put("category", "tip")
                            put("brand_name", "卡姆")
                            put("name", "黑标 M")
                        },
                    )
                }
            },
        )
        put(
            "opponent",
            JSONObject().apply {
                put("user_id", 2L)
                put("recorded", false)
            },
        )
    }.toString()

    private fun gearMineJson(): String = JSONObject().apply {
        put("success", true)
        put("max_items", 30)
        put(
            "items",
            JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("id", 10L)
                        put("category", "cue")
                        put("status", 1)
                        put("brand_name", "奥秘")
                        put("model_name", "黑前节")
                        put(
                            "tip_product",
                            JSONObject().apply {
                                put("id", 201L)
                                put("category", "tip")
                                put("brand_name", "卡姆")
                                put("name", "黑标 M")
                            },
                        )
                        put(
                            "chalk_product",
                            JSONObject().apply {
                                put("id", 301L)
                                put("category", "chalk")
                                put("brand_name", "TAOM")
                                put("name", "V10")
                            },
                        )
                    },
                )
                put(
                    JSONObject().apply {
                        put("id", 11L)
                        put("category", "cue")
                        put("status", 2) // 已退役但仍可选
                        put("brand_name", "野豹")
                        put("model_name", "旧杆")
                    },
                )
                put(
                    JSONObject().apply {
                        put("id", 12L)
                        put("category", "cue")
                        put("status", 3) // 已删除不可选
                        put("brand_name", "已删")
                        put("model_name", "杆")
                    },
                )
                put(
                    JSONObject().apply {
                        put("id", 20L)
                        put("category", "break_jump")
                        put("status", 1)
                        put("brand_name", "美兹")
                        put("model_name", "冲杆")
                        put("roles", JSONArray(listOf("break")))
                    },
                )
                put(
                    JSONObject().apply {
                        put("id", 21L)
                        put("category", "break_jump")
                        put("status", 1)
                        put("brand_name", "美兹")
                        put("model_name", "纯跳杆")
                        put("roles", JSONArray(listOf("jump")))
                    },
                )
            },
        )
        put("defaults", JSONArray())
    }.toString()

    @Test
    fun disabledOrGuestHidesWithoutNetworkRequest() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val disabledModel = MatchGearCardModel(session = session, matchId = 88L, enabled = false)
            disabledModel.load()
            assertEquals(MatchGearCardModel.Phase.Hidden, disabledModel.phase)
            assertEquals(0, server.requestCount("/api/gear/match"))

            val guestSession = server.makeSession(InMemoryCredentialStore(null))
            val guestModel = MatchGearCardModel(session = guestSession, matchId = 88L, enabled = true)
            guestModel.load()
            assertEquals(MatchGearCardModel.Phase.Hidden, guestModel.phase)
            assertEquals(0, server.requestCount("/api/gear/match"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun loadSuccessPopulatesReadyStateAndEditableWindow() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/gear/match", StubHttpServer.json(gearMatchJson()))
            val model = MatchGearCardModel(
                session = session,
                matchId = 88L,
                enabled = true,
                nowProvider = { Instant.parse("2030-05-01T12:00:00Z") },
            )

            model.load()

            assertTrue(model.phase is MatchGearCardModel.Phase.Ready)
            assertTrue(model.canEdit)
            assertTrue(model.responseSupportsBreak)
            assertTrue(model.deadlineText.endsWith("日前可修改"))
            assertEquals("88", server.requests("/api/gear/match").single().query["match_id"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun hiddenReasonBusinessErrorHidesCardQuietly() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            for (reason in listOf("not_participant", "not_completed", "not_found")) {
                server.stub(
                    "GET",
                    "/api/gear/match",
                    StubHttpServer.json(
                        JSONObject().apply {
                            put("success", false)
                            put("reason", reason)
                            put("message", "不可查看")
                        }.toString(),
                    ),
                )
                val model = MatchGearCardModel(session = session, matchId = 88L, enabled = true)
                model.load()
                assertEquals("reason=$reason 应隐藏卡片", MatchGearCardModel.Phase.Hidden, model.phase)
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun otherBusinessErrorAndNetworkErrorProduceFailedPhase() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/gear/match",
                StubHttpServer.json("""{"success":false,"reason":"rate_limited","message":"查询太频繁"}"""),
            )
            val model = MatchGearCardModel(session = session, matchId = 88L, enabled = true)
            model.load()
            assertEquals(MatchGearCardModel.Phase.Failed("查询太频繁"), model.phase)

            server.stub("GET", "/api/gear/match", StubHttpServer.raw("down", status = 503))
            model.load()
            assertEquals(
                MatchGearCardModel.Phase.Failed("本场用杆加载失败，请检查网络后重试"),
                model.phase,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun lateLoadResponseIsDroppedAfterCancelOrLogout() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            server.stub("GET", "/api/gear/match") {
                started.complete(Unit)
                runBlocking { gate.await() }
                StubHttpServer.json(gearMatchJson())
            }
            val model = MatchGearCardModel(session = session, matchId = 88L, enabled = true)

            val job = async { model.load() }
            started.await()
            model.cancel()
            gate.complete(Unit)
            job.await()

            assertEquals(MatchGearCardModel.Phase.Loading, model.phase)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun editorLoadsFilteredOptionsAndSavesPayload() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/gear/match", StubHttpServer.json(gearMatchJson(supportsBreak = false)))
            server.stub("GET", "/api/gear/mine", StubHttpServer.json(gearMineJson()))
            server.stub(
                "POST",
                "/api/gear/match/update",
                StubHttpServer.json(gearMatchJson(supportsBreak = false, cueId = 11L, cueModel = "旧杆")),
            )

            val model = MatchGearCardModel(session = session, matchId = 88L, enabled = true)
            model.load()
            model.openEditor()
            assertTrue(model.editor.visible)
            assertEquals(10L, model.editor.draft.cueItemId)
            assertEquals(201L, model.editor.draft.tipProduct?.id)

            model.loadItems()
            assertFalse(model.editor.itemsLoading)
            assertEquals(listOf(10L, 11L), model.cueOptions.map { it.id })
            assertEquals(listOf(20L), model.breakOptions.map { it.id })

            // 切换球杆会带出该杆皮头与巧克；选回 10L 预填 V10 巧克
            model.chooseCue(model.cueOptions.first { it.id == 10L })
            assertEquals(301L, model.editor.draft.chalkProduct?.id)
            // 再切到旧杆并手动挑皮头
            model.chooseCue(model.cueOptions.first { it.id == 11L })
            assertNull(model.editor.draft.tipProduct)
            model.setPart(GearProductInfo(id = 205L, category = "tip", brandName = "卡姆", name = "透明 S"), tip = true)
            model.chooseBreak(GearItemInfo(id = 20L, category = "break_jump"))

            val err = model.save()
            assertNull(err)
            assertFalse(model.editor.visible)
            val updated = (model.phase as MatchGearCardModel.Phase.Ready).data
            assertEquals(11L, updated.me?.cue?.id)

            // supportsBreak == false 时提交的 break_item_id 必须归零
            val body = server.requests("/api/gear/match/update").single().bodyJson
            assertEquals(88L, body.getLong("match_id"))
            assertEquals(11L, body.getLong("cue_item_id"))
            assertEquals(205L, body.getLong("tip_product_id"))
            assertEquals(0L, body.getLong("chalk_product_id"))
            assertEquals(0L, body.getLong("break_item_id"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun saveBusinessAndNetworkFailuresKeepEditorOpen() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/gear/match", StubHttpServer.json(gearMatchJson()))
            val model = MatchGearCardModel(
                session = session,
                matchId = 88L,
                enabled = true,
                api = GearApi(session),
            )
            model.load()
            model.openEditor()

            server.stub(
                "POST",
                "/api/gear/match/update",
                StubHttpServer.json("""{"success":false,"message":"已超过可修改期限"}"""),
            )
            assertEquals("已超过可修改期限", model.save())
            assertTrue(model.editor.visible)
            assertFalse(model.editor.saving)

            server.stub("POST", "/api/gear/match/update", StubHttpServer.raw("down", status = 503))
            assertEquals("保存失败，请重试", model.save())
            assertTrue(model.editor.visible)
            assertFalse(model.editor.saving)
        } finally {
            server.shutdown()
        }
    }
}
