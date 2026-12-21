package cn.dianzaozao.zhuifen.features.profile

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** 设置/编辑资料页的纯规则，1:1 对应 iOS `SettingsProfileRules.swift` 与小程序 `utils/settings-profile.js`。 */
object SettingsProfileRules {
    const val avatarImageMaxEdge: Int = 512
    const val avatarImageQuality: Int = 80
    const val defaultQiniuUploadUrl: String = "https://up-z2.qiniup.com"

    data class AvatarDimensions(
        val width: Int,
        val height: Int,
    )

    private val ELEVEN_DIGITS_REGEX = Regex("^\\d{11}$")
    private val MASKED_MAINLAND_REGEX = Regex("^\\d{3}\\*{4}\\d{4}$")
    private val DATE_SEGMENT_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)

    fun formatSettingsPhone(phone: String = ""): String {
        val value = phone.trim()
        if (value.isEmpty()) return ""

        if (ELEVEN_DIGITS_REGEX.matches(value)) {
            return "+86 ${value.take(3)}****${value.takeLast(4)}"
        }
        if (MASKED_MAINLAND_REGEX.matches(value)) {
            return "+86 $value"
        }
        if (value.startsWith("+86 ") || value.startsWith("+")) return value
        return "+86 $value"
    }

    fun getFileExtensionFromPath(filePath: String = ""): String {
        val value = filePath.substringBefore('?')
        val dotIndex = value.lastIndexOf('.')
        if (dotIndex < 0) return ".jpg"
        val ext = value.substring(dotIndex).lowercase(Locale.US)
        val body = ext.drop(1)
        if (body.isEmpty() || !body.all { it in 'a'..'z' || it in '0'..'9' }) {
            return ".jpg"
        }
        return ext
    }

    fun buildQiniuAvatarObjectKey(
        userId: Long = 0L,
        filePath: String = "",
        timestamp: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dateSegment = DATE_SEGMENT_FORMATTER.format(timestamp.atZone(zoneId))
        val milliseconds = timestamp.toEpochMilli()
        val ext = getFileExtensionFromPath(filePath)
        return "avatars/$userId/$dateSegment/$milliseconds$ext"
    }

    fun normalizeQiniuUploadResult(domain: String = "", key: String = ""): String {
        val normalizedDomain = domain.trim().trimEnd('/')
        val normalizedKey = key.trim().trimStart('/')
        if (normalizedDomain.isEmpty() || normalizedKey.isEmpty()) return ""
        return "$normalizedDomain/$normalizedKey"
    }

    fun getAvatarCompressionDimensions(
        width: Int = 0,
        height: Int = 0,
        maxEdge: Int = avatarImageMaxEdge,
    ): AvatarDimensions {
        val normalizedMaxEdge = if (maxEdge > 0) maxEdge else avatarImageMaxEdge
        if (width <= 0 || height <= 0) {
            return AvatarDimensions(width = normalizedMaxEdge, height = normalizedMaxEdge)
        }

        val longestEdge = max(width, height)
        if (longestEdge <= normalizedMaxEdge) {
            return AvatarDimensions(width = width, height = height)
        }

        val scale = normalizedMaxEdge.toDouble() / longestEdge.toDouble()
        return AvatarDimensions(
            width = max(1, (width.toDouble() * scale).roundToInt()),
            height = max(1, (height.toDouble() * scale).roundToInt()),
        )
    }
}
