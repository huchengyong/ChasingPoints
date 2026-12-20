package cn.dianzaozao.zhuifen.features.profile

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class AvatarUploadModelTest {
    private lateinit var server: StubHttpServer

    private data class UploadCall(
        val data: ByteArray,
        val uploadUrl: String,
        val token: String,
        val key: String,
    )

    private class FakeQiniuUploader(
        private val handler: suspend (UploadCall) -> String = { it.key },
    ) : QiniuUploading {
        val calls = CopyOnWriteArrayList<UploadCall>()

        override suspend fun upload(
            data: ByteArray,
            uploadUrl: String,
            token: String,
            key: String,
        ): String {
            val call = UploadCall(data = data, uploadUrl = uploadUrl, token = token, key = key)
            calls.add(call)
            return handler(call)
        }
    }

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun emptyUploadUrlFallsBackToDefaultQiniuHost() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        stubToken(uploadUrl = "")
        val avatar = "https://cdn.example.com/avatars/1/a.jpg"
        server.stub(
            "POST",
            "/api/user/profile",
            StubHttpServer.json(AuthFixtures.updateProfileResponseJson(nickname = "测试用户", avatar = avatar)),
        )
        val uploader = FakeQiniuUploader { "avatars/1/a.jpg" }
        val model = AvatarUploadModel(session = session, uploader = uploader)

        val message = model.uploadPreparedJpeg("jpeg".encodeToByteArray())

        assertEquals("头像更新成功", message)
        assertEquals(1, uploader.calls.size)
        assertEquals(SettingsProfileRules.defaultQiniuUploadUrl, uploader.calls.first().uploadUrl)
        assertEquals("https://up-z2.qiniup.com", SettingsProfileRules.defaultQiniuUploadUrl)
        assertFalse(model.isUploading.value)
    }

    @Test
    fun emptyTokenFailsWithoutUpdatingProfile() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        stubToken(token = "")
        val uploader = FakeQiniuUploader()
        val model = AvatarUploadModel(session = session, uploader = uploader)

        val message = model.uploadPreparedJpeg("jpeg".encodeToByteArray())

        assertEquals("头像上传失败", message)
        assertEquals(0, uploader.calls.size)
        assertEquals(0, server.requestCount("/api/user/profile"))
    }

    @Test
    fun uploadServerErrorFailsWithoutUpdatingProfile() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        stubToken()
        val uploader = FakeQiniuUploader {
            throw ApiError(message = "上传失败", statusCode = 500, kind = ApiError.Kind.SERVER)
        }
        val model = AvatarUploadModel(session = session, uploader = uploader)

        val message = model.uploadPreparedJpeg("jpeg".encodeToByteArray())

        assertEquals("上传失败", message)
        assertEquals(1, uploader.calls.size)
        assertEquals(0, server.requestCount("/api/user/profile"))
    }

    @Test
    fun emptyDomainFailsWithoutUpdatingProfile() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        stubToken(domain = "")
        val uploader = FakeQiniuUploader { "avatars/1/a.jpg" }
        val model = AvatarUploadModel(session = session, uploader = uploader)

        val message = model.uploadPreparedJpeg("jpeg".encodeToByteArray())

        assertEquals("头像地址生成失败", message)
        assertEquals(0, server.requestCount("/api/user/profile"))
    }

    @Test
    fun fullSuccessWritesAvatarBackToSession() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        val avatar = "https://cdn.example.com/avatars/1/a.jpg"
        stubToken(key = "avatars/1/a.jpg")
        server.stub(
            "POST",
            "/api/user/profile",
            StubHttpServer.json(AuthFixtures.updateProfileResponseJson(nickname = "测试用户", avatar = avatar)),
        )
        val uploader = FakeQiniuUploader { "avatars/1/a.jpg" }
        val model = AvatarUploadModel(session = session, uploader = uploader)

        val message = model.uploadPreparedJpeg("jpeg".encodeToByteArray())

        assertEquals("头像更新成功", message)
        assertEquals(avatar, session.user.value?.avatar)
        val update = server.requests("/api/user/profile").first()
        assertEquals("测试用户", update.bodyJson.getString("nickname"))
        assertEquals(avatar, update.bodyJson.getString("avatar"))
    }

    @Test
    fun avatarUploadSubmitsEmptyNicknameInsteadOfFallbackPlaceholder() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession(userJson = AuthFixtures.userInfoJson(nickname = ""))
        val avatar = "https://cdn.example.com/avatars/1/empty-nick.jpg"
        stubToken(key = "avatars/1/empty-nick.jpg")
        server.stub(
            "POST",
            "/api/user/profile",
            StubHttpServer.json(AuthFixtures.updateProfileResponseJson(nickname = "", avatar = avatar)),
        )
        val uploader = FakeQiniuUploader { "avatars/1/empty-nick.jpg" }
        val model = AvatarUploadModel(session = session, uploader = uploader)

        val message = model.uploadPreparedJpeg("jpeg".encodeToByteArray())

        assertEquals("头像更新成功", message)
        val update = server.requests("/api/user/profile").first()
        assertEquals("", update.bodyJson.getString("nickname"))
        assertEquals(avatar, update.bodyJson.getString("avatar"))
    }

    @Test
    fun logoutDuringUploadSkipsProfileUpdate() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        stubToken()
        val uploadStarted = CompletableDeferred<Unit>()
        val resumeUpload = CompletableDeferred<String>()
        val uploader = FakeQiniuUploader {
            uploadStarted.complete(Unit)
            resumeUpload.await()
        }
        val model = AvatarUploadModel(session = session, uploader = uploader)

        val uploadTask = async { model.uploadPreparedJpeg("jpeg".encodeToByteArray()) }
        uploadStarted.await()

        session.logout()
        resumeUpload.complete("avatars/1/a.jpg")

        val message = uploadTask.await()

        assertNull(message)
        assertEquals(0, server.requestCount("/api/user/profile"))
        assertNull(session.user.value)
        assertFalse(model.isUploading.value)
    }

    @Test
    fun accountSwitchDuringUploadDiscardsStaleResult() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession(userJson = AuthFixtures.userInfoJson(id = 1L, nickname = "旧用户"))
        stubToken(key = "avatars/1/old.jpg")
        val uploadStarted = CompletableDeferred<Unit>()
        val resumeUpload = CompletableDeferred<String>()
        val uploader = FakeQiniuUploader {
            uploadStarted.complete(Unit)
            resumeUpload.await()
        }
        val model = AvatarUploadModel(
            session = session,
            uploader = uploader,
            now = { Instant.parse("2026-04-09T08:20:00Z") },
        )

        val uploadTask = async { model.uploadPreparedJpeg("jpeg".encodeToByteArray()) }
        uploadStarted.await()

        server.stub(
            "POST",
            "/api/auth/login",
            StubHttpServer.json(
                AuthFixtures.loginResponseJson(
                    userJson = AuthFixtures.userInfoJson(id = 2L, nickname = "新用户", avatar = ""),
                ),
            ),
        )
        session.login(phone = AuthFixtures.PHONE, code = "123456")
        resumeUpload.complete("avatars/1/old.jpg")

        val message = uploadTask.await()

        assertNull(message)
        assertEquals(0, server.requestCount("/api/user/profile"))
        assertEquals(2L, session.user.value?.id)
        assertEquals("", session.user.value?.avatar)
    }

    @Test
    fun invalidImageDataReturnsFailureWithoutNetworkCalls() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        val uploader = FakeQiniuUploader()
        val model = AvatarUploadModel(
            session = session,
            uploader = uploader,
            imageProcessor = { null },
        )

        val message = model.upload("corrupt".encodeToByteArray())

        assertEquals("头像上传失败", message)
        assertEquals(0, server.requestCount("/api/user/upload-token"))
        assertEquals(0, uploader.calls.size)
        assertEquals(0, server.requestCount("/api/user/profile"))
    }

    @Test
    fun uploadGeneratesObjectKeyWhenServerOmitsKey() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession(userJson = AuthFixtures.userInfoJson(id = 18L, nickname = "测试用户"))
        stubToken(key = "")
        val uploader = FakeQiniuUploader { call -> call.key }
        server.stub("POST", "/api/user/profile") { req ->
            val submittedAvatar = req.bodyJson.getString("avatar")
            StubHttpServer.json(
                AuthFixtures.updateProfileResponseJson(id = 18L, nickname = "测试用户", avatar = submittedAvatar),
            )
        }
        val fixedNow = Instant.parse("2026-04-09T08:20:00Z")
        val model = AvatarUploadModel(
            session = session,
            uploader = uploader,
            imageProcessor = { it },
            now = { fixedNow },
        )

        val message = model.upload("valid-jpeg".encodeToByteArray())

        assertEquals("头像更新成功", message)
        val call = uploader.calls.first()
        assertEquals(true, call.key.startsWith("avatars/18/"))
        assertEquals(true, call.key.contains("1775722800000.jpg"))
        waitUntil { session.user.value?.avatar?.endsWith(call.key) == true }
    }

    private suspend fun makeRestoredSession(
        userJson: String = AuthFixtures.userInfoJson(),
    ): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson(userJson)))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun stubToken(
        uploadUrl: String = "https://upload.test/",
        token: String = "upload-token",
        key: String = "",
        domain: String = "https://cdn.example.com/",
    ) {
        val body = JSONObject()
            .put("success", true)
            .put("message", "")
            .put("upload_token", token)
            .put("key", key)
            .put("upload_url", uploadUrl)
            .put("domain", domain)
            .toString()
        server.stub("GET", "/api/user/upload-token", StubHttpServer.json(body))
    }
}
