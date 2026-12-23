package cn.dianzaozao.zhuifen.core.network

import cn.dianzaozao.zhuifen.core.loopbackUrl
import cn.dianzaozao.zhuifen.core.startLoopbackMockWebServer
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class QiniuUploaderTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = startLoopbackMockWebServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun uploadSendsMultipartTokenKeyAndJpegWithoutAuthorization() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"key":"avatars/1/a.jpg","hash":"abc"}"""),
        )
        val uploader = QiniuUploader(okHttpClient = OkHttpClient())

        val returnedKey = uploader.upload(
            data = "jpeg-bytes".encodeToByteArray(),
            uploadUrl = server.loopbackUrl("/upload").toString(),
            token = "upload-token-123",
            key = "avatars/1/a.jpg",
        )

        assertEquals("avatars/1/a.jpg", returnedKey)
        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/upload", recorded.path)
        assertNull(recorded.getHeader("Authorization"))
        val contentType = recorded.getHeader("Content-Type").orEmpty()
        assertTrue(contentType.startsWith("multipart/form-data;"))

        val bodyText = recorded.body.readUtf8()
        assertTrue(bodyText.contains("""name="token""""))
        assertTrue(bodyText.contains("upload-token-123"))
        assertTrue(bodyText.contains("""name="key""""))
        assertTrue(bodyText.contains("avatars/1/a.jpg"))
        assertTrue(bodyText.contains("""name="file"; filename="a.jpg""""))
        assertTrue(bodyText.contains("Content-Type: image/jpeg"))
        assertTrue(bodyText.contains("jpeg-bytes"))
    }

    @Test
    fun uploadFallsBackToDefaultFilenameAndHandlesMissingKeyField() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"hash":"abc"}"""),
        )
        val uploader = QiniuUploader(okHttpClient = OkHttpClient())

        val returnedKey = uploader.upload(
            data = byteArrayOf(1, 2, 3),
            uploadUrl = server.loopbackUrl("/").toString(),
            token = "tok",
            key = "",
        )

        assertEquals("", returnedKey)
        val recorded = server.takeRequest()
        val bodyText = recorded.body.readUtf8()
        assertTrue(bodyText.contains("""name="file"; filename="avatar.jpg""""))
    }

    @Test
    fun uploadThrowsServerApiErrorOnNon2xxStatus() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody("""{"error":"internal error"}"""),
        )
        val uploader = QiniuUploader(okHttpClient = OkHttpClient())

        try {
            uploader.upload(
                data = "jpeg".encodeToByteArray(),
                uploadUrl = server.loopbackUrl("/upload").toString(),
                token = "tok",
                key = "avatars/1/a.jpg",
            )
            fail("期望抛出 ApiError")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.SERVER, error.kind)
            assertEquals(500, error.statusCode)
            assertEquals("上传失败", error.message)
        }
    }

    @Test
    fun uploadThrowsInvalidResponseApiErrorOnMalformedJson() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("not-json"),
        )
        val uploader = QiniuUploader(okHttpClient = OkHttpClient())

        try {
            uploader.upload(
                data = "jpeg".encodeToByteArray(),
                uploadUrl = server.loopbackUrl("/upload").toString(),
                token = "tok",
                key = "avatars/1/a.jpg",
            )
            fail("期望抛出 ApiError")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.INVALID_RESPONSE, error.kind)
            assertEquals(200, error.statusCode)
            assertEquals("上传结果解析失败", error.message)
        }
    }

    @Test
    fun uploadThrowsInvalidResponseOnInvalidUrl() = runTest {
        val uploader = QiniuUploader(okHttpClient = OkHttpClient())

        try {
            uploader.upload(
                data = "jpeg".encodeToByteArray(),
                uploadUrl = "not-a-valid-url",
                token = "tok",
                key = "avatars/1/a.jpg",
            )
            fail("期望抛出 ApiError")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.INVALID_RESPONSE, error.kind)
            assertEquals("上传失败", error.message)
        }
    }
}
