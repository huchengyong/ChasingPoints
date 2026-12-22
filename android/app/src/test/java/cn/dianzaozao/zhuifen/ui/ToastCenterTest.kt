package cn.dianzaozao.zhuifen.ui

import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ToastCenterTest {

    @Test
    fun toastAutoDismissesAfterDuration() = runTest {
        val center = ToastCenter(scope = this, durationMs = 2_000L)

        center.show("已保存")
        assertEquals("已保存", center.message.value)

        advanceTimeBy(1_999L)
        runCurrent()
        assertEquals("已保存", center.message.value)

        advanceTimeBy(1L)
        runCurrent()
        assertNull(center.message.value)
    }

    @Test
    fun blankMessagesAreIgnored() = runTest {
        val center = ToastCenter(scope = this, durationMs = 2_000L)

        center.show("")
        center.show("   ")
        center.show("\n\t")
        assertNull(center.message.value)

        center.show("有内容")
        center.show("   \n\t  ")
        assertEquals("有内容", center.message.value)

        center.dismiss()
    }

    @Test
    fun newToastReplacesOldAndResetsTimer() = runTest {
        val center = ToastCenter(scope = this, durationMs = 1_500L)

        center.show("第一条")
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals("第一条", center.message.value)

        center.show("第二条")
        assertEquals("第二条", center.message.value)

        // 第一条的原定 1500ms 到达时，不能清掉第二条。
        advanceTimeBy(600L)
        runCurrent()
        assertEquals("第二条", center.message.value)

        // 第二条满 1500ms 后自动消失。
        advanceTimeBy(900L)
        runCurrent()
        assertNull(center.message.value)
    }

    @Test
    fun dismissClearsImmediatelyAndCancelsTimer() = runTest {
        val center = ToastCenter(scope = this, durationMs = 10_000L)

        center.show("稍后消失")
        assertEquals("稍后消失", center.message.value)

        center.dismiss()
        assertNull(center.message.value)

        advanceTimeBy(10_000L)
        runCurrent()
        assertNull(center.message.value)
    }
}
