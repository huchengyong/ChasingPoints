package cn.dianzaozao.zhuifen.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTypeCatalogTest {
    @Test
    fun optionsUseAgreedDisplayOrder() {
        assertEquals(listOf(3, 2, 1, 4), GameTypeCatalog.ordered.map { it.value })
        assertEquals(listOf("中式八球", "九球追分", "斯诺克", "美式九球"), GameTypeCatalog.ordered.map { it.label })
        assertEquals(
            listOf("chinese_eight", "nine_ball", "snooker", "american_nine"),
            GameTypeCatalog.ordered.map { it.key },
        )
    }

    @Test
    fun labelKeyAndValueMappingsStayAligned() {
        assertEquals("中式八球", GameTypeCatalog.label(3))
        assertEquals("九球追分", GameTypeCatalog.label(2))
        assertEquals("斯诺克", GameTypeCatalog.label(1))
        assertEquals("美式九球", GameTypeCatalog.label(4))

        assertEquals("chinese_eight", GameTypeCatalog.key(3))
        assertEquals("nine_ball", GameTypeCatalog.key(2))
        assertEquals("snooker", GameTypeCatalog.key(1))
        assertEquals("american_nine", GameTypeCatalog.key(4))

        assertEquals(3, GameTypeCatalog.valueForKey("chinese_eight"))
        assertEquals(2, GameTypeCatalog.valueForKey("nine_ball"))
        assertEquals(1, GameTypeCatalog.valueForKey("snooker"))
        assertEquals(4, GameTypeCatalog.valueForKey("american_nine"))
    }

    @Test
    fun helpersFallBackForUnknownTypes() {
        assertEquals("未知球种", GameTypeCatalog.label(99, fallback = "未知球种"))
        assertEquals("台球", GameTypeCatalog.label(0))
        assertNull(GameTypeCatalog.key(99))
        assertNull(GameTypeCatalog.valueForKey("unknown"))
        assertTrue(GameTypeCatalog.isSupported(3))
        assertFalse(GameTypeCatalog.isSupported(0))
    }
}
