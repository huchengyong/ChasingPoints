package cn.dianzaozao.zhuifen.features.rules

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.serialization.Serializable

/**
 * 规则百科的读取入口，全部为访客可读接口。
 */
class RulesApi(
    private val session: SessionStore,
) {
    suspend fun content(category: String, type: RuleContentType): List<RuleContentItem> {
        val normalizedCategory = category.trim()
        if (normalizedCategory.isEmpty()) return emptyList()
        val path = ApiQuery.path(
            path = "/api/rules/content",
            items = mapOf(
                "category" to normalizedCategory,
                "content_type" to type.rawValue,
            ),
        )
        val response: RuleContentListResponse = session.optionalAuthRequest(path)
        return response.list.orEmpty()
    }

    suspend fun glossary(): List<GlossaryItem> {
        val response: GlossaryListResponse = session.optionalAuthRequest("/api/rules/glossary")
        return response.list.orEmpty().map { dto ->
            GlossaryItem(
                id = dto.id,
                title = dto.title.orEmpty(),
                content = dto.content.orEmpty(),
                category = dto.category.orEmpty(),
            )
        }
    }

    suspend fun search(keyword: String): List<RuleContentItem> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return emptyList()
        val path = ApiQuery.path(
            path = "/api/rules/search",
            items = mapOf("keyword" to trimmed),
        )
        val response: RuleContentListResponse = session.optionalAuthRequest(path)
        return response.list.orEmpty()
    }

    @Serializable
    private data class RuleContentListResponse(
        val list: List<RuleContentItem>? = null,
    )

    @Serializable
    private data class GlossaryItemDto(
        val id: Long = 0L,
        val title: String? = null,
        val content: String? = null,
        val category: String? = null,
    )

    @Serializable
    private data class GlossaryListResponse(
        val list: List<GlossaryItemDto>? = null,
    )
}
