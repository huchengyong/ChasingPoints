package cn.dianzaozao.zhuifen.features.agreement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgreementDocumentTest {
    @Test
    fun userAgreementMatchesPageStructure() {
        val document = AgreementContent.userAgreement

        assertEquals("用户协议", document.navigationTitle)
        assertEquals("追分用户服务协议", document.title)
        assertEquals("更新日期：2024年12月1日", document.updatedAt)
        assertEquals(8, document.sections.size)
        assertEquals("一、总则", document.sections.first().title)
        assertTrue(document.sections.all { it.paragraphs.isNotEmpty() })
    }

    @Test
    fun privacyPolicyMatchesPageStructure() {
        val document = AgreementContent.privacyPolicy

        assertEquals("隐私政策", document.navigationTitle)
        assertEquals("追分隐私政策", document.title)
        assertEquals("更新日期：2024年12月1日", document.updatedAt)
        assertEquals(9, document.sections.size)
        assertEquals("引言", document.sections.first().title)
        assertTrue(document.sections.all { it.title.isNotBlank() && it.paragraphs.isNotEmpty() })
    }

    @Test
    fun everyParagraphIsNonEmpty() {
        for (document in listOf(AgreementContent.userAgreement, AgreementContent.privacyPolicy)) {
            for (section in document.sections) {
                assertTrue(section.paragraphs.all { it.trim().isNotEmpty() })
            }
        }
    }
}
