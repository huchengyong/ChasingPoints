package cn.dianzaozao.zhuifen.features.rules

import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import kotlinx.serialization.Serializable

/**
 * 规则百科内容项，字段与 `backend/chasing_points.api` 的 `RuleContentItem` 对齐。
 */
@Serializable
data class RuleContentItem(
    val id: Long = 0L,
    val title: String = "",
    val content: String = "",
    val sortOrder: Int = 0,
)

/**
 * 术语词典项，字段与 `backend/chasing_points.api` 的 `GlossaryItemInfo` 对齐。
 */
@Serializable
data class GlossaryItem(
    val id: Long = 0L,
    val title: String = "",
    val content: String = "",
    val category: String = "",
)

/**
 * 规则 / 犯规 / 术语，对应接口的 `content_type`。
 */
enum class RuleContentType(
    val rawValue: String,
    val label: String,
) {
    RULE("rule", "规则"),
    FOUL("foul", "犯规"),
    GLOSSARY("glossary", "术语"),
}

data class RuleCategoryEntry(
    val key: String,
    val name: String,
    val desc: String,
    val emoji: String,
)

/**
 * 规则百科的球种分类，与小程序及 iOS `RuleCategory` 保持一致。
 */
object RuleCategory {
    val ordered: List<RuleCategoryEntry> = listOf(
        RuleCategoryEntry(
            key = "chinese_eight",
            name = label("chinese_eight"),
            desc = "中国流行的花色球比赛",
            emoji = "⚫",
        ),
        RuleCategoryEntry(
            key = "nine_ball",
            name = label("nine_ball"),
            desc = "9球制，必须按顺序击球",
            emoji = "🟡",
        ),
        RuleCategoryEntry(
            key = "snooker",
            name = label("snooker"),
            desc = "22球制台球，得分制比赛",
            emoji = "🔴",
        ),
        RuleCategoryEntry(
            key = "american_nine",
            name = label("american_nine"),
            desc = "赛局制九球，支持普胜、小金和大金",
            emoji = "🟠",
        ),
    )

    /** 对应 `getRuleCategoryLabel`：查不到时返回 `fallback`，`fallback` 为空则返回 `category` 本身。 */
    fun label(category: String, fallback: String = ""): String {
        val trimmed = category.trim()
        if (trimmed.isEmpty()) return fallback
        val option = GameTypeCatalog.ordered.firstOrNull { it.key == trimmed }
        if (option != null) return option.label
        return fallback.ifEmpty { trimmed }
    }

    fun emoji(category: String): String =
        ordered.firstOrNull { it.key == category }?.emoji ?: "🎱"

    /** 美式九球没有单独的规则内容，读取时按九球追分取。 */
    fun contentCategory(category: String): String {
        val trimmed = category.trim()
        return if (trimmed == "american_nine") "nine_ball" else trimmed
    }

    /** 美式九球复用九球追分规则时在详情页展示说明文案。 */
    fun sharedContentNotice(category: String): String? =
        if (category.trim() == "american_nine") "美式九球暂无单独规则，以下内容与九球追分相同" else null
}

/**
 * 术语词典的本地过滤：标题或内容包含关键词，不区分大小写并去掉首尾空白。
 */
object GlossaryFilter {
    fun filter(items: List<GlossaryItem>, keyword: String): List<GlossaryItem> {
        val normalized = keyword.trim().lowercase()
        if (normalized.isEmpty()) return items
        return items.filter { item ->
            item.title.lowercase().contains(normalized) ||
                item.content.lowercase().contains(normalized)
        }
    }
}
