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
        assertEquals("更新日期：2026年12月22日", document.updatedAt)
        assertEquals(8, document.sections.size)
        assertEquals("一、总则", document.sections.first().title)
        assertTrue(document.sections.all { it.paragraphs.isNotEmpty() })
        val fullText = document.sections.flatMap { it.paragraphs }.joinToString("\n")
        assertTrue(fullText.contains("上海点早早互联网络科技有限公司"))
        assertTrue(fullText.contains("service@dianzaozao.com"))
    }

    @Test
    fun privacyPolicyMatchesPageStructure() {
        val document = AgreementContent.privacyPolicy

        assertEquals("隐私政策", document.navigationTitle)
        assertEquals("追分隐私政策", document.title)
        assertEquals("更新日期：2026年12月30日", document.updatedAt)
        assertEquals(9, document.sections.size)
        assertEquals("引言", document.sections.first().title)
        assertTrue(document.sections.all { it.title.isNotBlank() && it.paragraphs.isNotEmpty() })
        val fullText = document.sections.flatMap { it.paragraphs }.joinToString("\n")
        assertTrue(fullText.contains("上海点早早互联网络科技有限公司"))
        assertTrue(fullText.contains("位置权限"))
        assertTrue(fullText.contains("核对您是否到店"))
        assertTrue(fullText.contains("保存为该球馆的坐标"))
        assertTrue(fullText.contains("相机权限"))
        assertTrue(fullText.contains("相册权限"))
        assertTrue(fullText.contains("阿里云短信服务"))
        assertTrue(fullText.contains("七牛云对象存储/CDN"))
        assertTrue(fullText.contains("设置 → 注销账号"))
        assertTrue(fullText.contains("service@dianzaozao.com"))
    }

    /** 清单里列出的第三方必须同时写在隐私政策里，避免两边对不上。 */
    @Test
    fun everySharedThirdPartyIsDisclosedInPrivacyPolicy() {
        val policy = AgreementContent.privacyPolicy.sections.flatMap { it.paragraphs }.joinToString("\n")
        val listed = AgreementContent.thirdPartySharingList.sections.map { it.title }

        assertEquals(
            listOf("阿里云短信服务", "七牛云对象存储/CDN", "第三方 SDK"),
            listed.map { it.substringBefore("（") },
        )
        listed.dropLast(1).forEach { title ->
            assertTrue(title, policy.contains(title.substringBefore("（")))
        }
    }

    /** 每一项都要说明目的和场景，这是应用商店对清单的要求。 */
    @Test
    fun everyListItemStatesPurposeAndScene() {
        val collected = AgreementContent.collectedInfoList.sections
        val shared = AgreementContent.thirdPartySharingList.sections.dropLast(1)

        (collected + shared).forEach { section ->
            assertTrue(section.title, section.paragraphs.any { it.startsWith("使用目的：") })
            assertTrue(section.title, section.paragraphs.any { it.startsWith("使用场景：") })
        }
        assertTrue(shared.all { section -> section.paragraphs.any { it.startsWith("共享方式：") } })
    }

    @Test
    fun everyParagraphIsNonEmpty() {
        for (
            document in listOf(
                AgreementContent.userAgreement,
                AgreementContent.privacyPolicy,
                AgreementContent.collectedInfoList,
                AgreementContent.thirdPartySharingList,
            )
        ) {
            for (section in document.sections) {
                assertTrue(section.paragraphs.all { it.trim().isNotEmpty() })
            }
        }
    }
}
