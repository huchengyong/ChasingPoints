package cn.dianzaozao.zhuifen.features.profile

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsProfileRulesTest {
    @Test
    fun formatSettingsPhoneKeepsPrefixAndMasksMainlandNumber() {
        assertEquals("+86 188****5657", SettingsProfileRules.formatSettingsPhone("188****5657"))
        assertEquals("+86 138****8000", SettingsProfileRules.formatSettingsPhone("13800138000"))
        assertEquals("", SettingsProfileRules.formatSettingsPhone(""))
        assertEquals("+86 138****8000", SettingsProfileRules.formatSettingsPhone("+86 138****8000"))
        assertEquals("+852 12345678", SettingsProfileRules.formatSettingsPhone("+852 12345678"))
    }

    @Test
    fun buildQiniuAvatarObjectKeyScopesByUserAndDate() {
        val timestamp = Instant.parse("2026-04-09T08:20:00Z")
        val key = SettingsProfileRules.buildQiniuAvatarObjectKey(
            userId = 18L,
            filePath = "/tmp/avatar.png",
            timestamp = timestamp,
            zoneId = ZoneOffset.UTC,
        )

        assertTrue(key.startsWith("avatars/18/20260409/"))
        assertTrue(key.endsWith(".png"))
        assertTrue(key.contains("1775722800000"))
    }

    @Test
    fun normalizeQiniuUploadResultJoinsDomainAndKey() {
        assertEquals(
            "https://cdn.example.com/avatars/18/20260409/a.png",
            SettingsProfileRules.normalizeQiniuUploadResult(
                domain = "https://cdn.example.com/",
                key = "/avatars/18/20260409/a.png",
            ),
        )
        assertEquals("", SettingsProfileRules.normalizeQiniuUploadResult(domain = "", key = "a"))
        assertEquals("", SettingsProfileRules.normalizeQiniuUploadResult(domain = "https://cdn", key = ""))
    }

    @Test
    fun avatarCompressionKeepsLongestEdgeWithinLimit() {
        assertEquals(512, SettingsProfileRules.avatarImageMaxEdge)
        assertEquals(80, SettingsProfileRules.avatarImageQuality)

        assertEquals(
            SettingsProfileRules.AvatarDimensions(width = 512, height = 256),
            SettingsProfileRules.getAvatarCompressionDimensions(width = 2400, height = 1200),
        )
        assertEquals(
            SettingsProfileRules.AvatarDimensions(width = 256, height = 512),
            SettingsProfileRules.getAvatarCompressionDimensions(width = 1200, height = 2400),
        )
        assertEquals(
            SettingsProfileRules.AvatarDimensions(width = 400, height = 400),
            SettingsProfileRules.getAvatarCompressionDimensions(width = 400, height = 400),
        )
        assertEquals(
            SettingsProfileRules.AvatarDimensions(width = 512, height = 512),
            SettingsProfileRules.getAvatarCompressionDimensions(width = 0, height = 0),
        )
    }

    @Test
    fun fileExtensionFallsBackToJpg() {
        assertEquals(".png", SettingsProfileRules.getFileExtensionFromPath("/tmp/a.PNG?x=1"))
        assertEquals(".jpg", SettingsProfileRules.getFileExtensionFromPath("/tmp/avatar"))
        assertEquals(".jpg", SettingsProfileRules.getFileExtensionFromPath("/tmp/avatar."))
        assertEquals(".gz", SettingsProfileRules.getFileExtensionFromPath("/tmp/avatar.tar.gz"))
    }
}
