package cn.dianzaozao.zhuifen.features.settings

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteAccountModelTest {

    private suspend fun restoredSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        assertNotNull(session.currentIdentity)
        return session
    }

    @Test
    fun twoStepFlowAndInputSanitization() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val model = DeleteAccountModel(session)

            model.open()
            assertEquals(DeleteAccountModel.Step.WARNING, model.step)
            assertTrue(model.hasBoundPhone)

            model.continueToVerify()
            assertEquals(DeleteAccountModel.Step.VERIFY, model.step)

            model.updatePhone("138-0000-0000999")
            model.updateSmsCode("12ab345678")
            assertEquals("13800000000", model.phone)
            assertEquals("123456", model.smsCode)

            assertTrue(model.close())
            assertEquals(DeleteAccountModel.Step.WARNING, model.step)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun phoneAndCodeValidationMessages() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val model = DeleteAccountModel(session)
            model.open()
            model.continueToVerify()

            model.updatePhone("123")
            assertEquals("请输入已绑定的完整手机号", model.sendSms())
            assertEquals(DeleteAccountModel.SubmitResult.Failure("请填写完整手机号和注销验证码"), model.submit())

            model.updatePhone("13800000000")
            model.updateSmsCode("123")
            assertEquals(DeleteAccountModel.SubmitResult.Failure("请填写完整手机号和注销验证码"), model.submit())

            assertEquals(0, server.requestCount("/api/auth/send-sms"))
            assertEquals(0, server.requestCount("/api/user/account/delete"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun sendSmsUsesDeleteAccountScene() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("POST", "/api/auth/send-sms", StubHttpServer.json(AuthFixtures.sendSmsResponseJson()))
            val model = DeleteAccountModel(session)
            model.updatePhone("13800000000")

            val message = model.sendSms()

            assertEquals("注销验证码已发送", message)
            val req = server.requests("/api/auth/send-sms").first()
            assertEquals("13800000000", req.bodyJson.getString("phone"))
            assertEquals("delete_account", req.bodyJson.getString("scene"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun successfulDeletionSendsConfirmTextAndClearsSession() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "POST",
                "/api/user/account/delete",
                StubHttpServer.json("""{"success":true,"message":"账号已注销"}"""),
            )
            val model = DeleteAccountModel(session)
            model.updatePhone("13800000000")
            model.updateSmsCode("123456")

            val result = model.submit()

            assertEquals(DeleteAccountModel.SubmitResult.Success, result)
            assertNull(session.user.value)
            assertNull(session.currentIdentity)
            assertNull(session.sessionExpiredNotice.value)
            val req = server.requests("/api/user/account/delete").first()
            assertEquals("注销账号", req.bodyJson.getString("confirm_text"))
            assertEquals("sms", req.bodyJson.getString("verify_type"))
            assertEquals("123456", req.bodyJson.getString("sms_code"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun failureStaysOnVerifyStepAndCanRetry() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "POST",
                "/api/user/account/delete",
                StubHttpServer.json("""{"success":false,"message":"注销验证失败"}"""),
            )
            val model = DeleteAccountModel(session)
            model.open()
            model.continueToVerify()
            model.updatePhone("13800000000")
            model.updateSmsCode("123456")

            val failure = model.submit()
            assertEquals(DeleteAccountModel.SubmitResult.Failure("注销验证失败"), failure)
            assertEquals(DeleteAccountModel.Step.VERIFY, model.step)
            assertNotNull(session.currentIdentity)

            server.stub(
                "POST",
                "/api/user/account/delete",
                StubHttpServer.json("""{"success":true,"message":"账号已注销"}"""),
            )
            val success = model.submit()
            assertEquals(DeleteAccountModel.SubmitResult.Success, success)
            assertNull(session.user.value)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun repeatedSubmitWhileSavingIsIgnoredAndCloseIsBlocked() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val gate = CountDownLatch(1)
            server.stub("POST", "/api/user/account/delete") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"message":"账号已注销"}""")
            }
            val model = DeleteAccountModel(session)
            model.open()
            model.continueToVerify()
            model.updatePhone("13800000000")
            model.updateSmsCode("123456")

            val first = async(Dispatchers.Default) { model.submit() }
            waitUntil { server.requestCount("/api/user/account/delete") == 1 }
            assertFalse(model.close())
            assertEquals(DeleteAccountModel.SubmitResult.Ignored, model.submit())

            gate.countDown()
            assertEquals(DeleteAccountModel.SubmitResult.Success, first.await())
            assertEquals(1, server.requestCount("/api/user/account/delete"))
        } finally {
            server.shutdown()
        }
    }
}
