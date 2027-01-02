package cn.dianzaozao.zhuifen.features.help

import kotlinx.serialization.Serializable

/** 投诉举报与意见反馈的分类与载荷，迁移自 `uniapp/utils/feedback-ticket.js` 与 iOS `FeedbackRules.swift`。 */
enum class FeedbackCategory(
    val rawValue: String,
    val label: String,
) {
    FEEDBACK("feedback", "意见反馈"),
    COMPLAINT("complaint", "投诉"),
    REPORT("report", "举报");

    companion object {
        /** 未知值回落到「意见反馈」。 */
        fun normalized(value: String): FeedbackCategory {
            val trimmed = value.trim()
            return entries.firstOrNull { it.rawValue == trimmed } ?: FEEDBACK
        }
    }
}

enum class FeedbackTargetType(val rawValue: String) {
    VENUE("venue"),
    USER("user"),
}

data class FeedbackTarget(
    val type: FeedbackTargetType,
    val id: Long,
) {
    companion object {
        fun venue(id: Long): FeedbackTarget? =
            if (id > 0L) FeedbackTarget(type = FeedbackTargetType.VENUE, id = id) else null

        fun user(id: Long): FeedbackTarget? =
            if (id > 0L) FeedbackTarget(type = FeedbackTargetType.USER, id = id) else null
    }
}

@Serializable
data class FeedbackTicketPayload(
    val source: String,
    val category: String,
    val content: String,
    val contact: String,
    val targetType: String? = null,
    val targetId: Long? = null,
)

object FeedbackRules {
    const val MAX_CONTENT_LENGTH: Int = 1000

    fun payload(
        category: FeedbackCategory,
        content: String,
        contact: String,
        target: FeedbackTarget? = null,
    ): FeedbackTicketPayload {
        val validTarget = target?.takeIf { it.id > 0L }
        return FeedbackTicketPayload(
            source = "app",
            category = category.rawValue,
            content = content.trim(),
            contact = contact.trim(),
            targetType = validTarget?.type?.rawValue,
            targetId = validTarget?.id,
        )
    }
}
