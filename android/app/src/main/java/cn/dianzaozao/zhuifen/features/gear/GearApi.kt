package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.domain.GearBrandInfo
import cn.dianzaozao.zhuifen.core.domain.GearBrandsResponse
import cn.dianzaozao.zhuifen.core.domain.GearCommonResponse
import cn.dianzaozao.zhuifen.core.domain.GearCreateRequest
import cn.dianzaozao.zhuifen.core.domain.GearDeleteRequest
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearItemResponse
import cn.dianzaozao.zhuifen.core.domain.GearMatchPayload
import cn.dianzaozao.zhuifen.core.domain.GearMatchResponse
import cn.dianzaozao.zhuifen.core.domain.GearMineResponse
import cn.dianzaozao.zhuifen.core.domain.GearProductsResponse
import cn.dianzaozao.zhuifen.core.domain.GearSetDefaultRequest
import cn.dianzaozao.zhuifen.core.domain.GearUpdateRequest
import cn.dianzaozao.zhuifen.core.domain.GearUserResponse
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore

/** 写操作结果：message 用于 toast；身份已变化时不提示也不回写。 */
data class GearWriteOutcome(
    val succeeded: Boolean,
    val message: String?,
) {
    companion object {
        val STALE = GearWriteOutcome(succeeded = false, message = null)
        fun success(message: String? = null): GearWriteOutcome = GearWriteOutcome(succeeded = true, message = message)
        fun failure(message: String): GearWriteOutcome = GearWriteOutcome(succeeded = false, message = message)
    }
}

/** 装备接口门面，全部经由 `SessionStore` 的认证请求。 */
class GearApi(
    private val session: SessionStore,
) {
    suspend fun brands(category: GearCategory): List<GearBrandInfo> {
        val path = ApiQuery.path("/api/gear/catalog/brands", mapOf("category" to category.rawValue))
        val response: GearBrandsResponse = session.authorizedRequest(path)
        return response.list
    }

    suspend fun products(
        category: GearCategory,
        brandId: Long = 0L,
        keyword: String = "",
        house: Boolean = false,
        page: Int = 1,
        pageSize: Int = PAGE_SIZE,
    ): GearProductsResponse {
        // 空值不拼进查询串，避免后端把空字符串当成筛选条件。
        val query = linkedMapOf<String, Any?>(
            "category" to category.rawValue,
            "page" to page,
            "page_size" to pageSize,
        )
        if (brandId > 0L) query["brand_id"] = brandId
        val trimmed = keyword.trim()
        if (trimmed.isNotEmpty()) query["keyword"] = trimmed
        if (house) query["house"] = "true"
        return session.authorizedRequest(ApiQuery.path("/api/gear/catalog/products", query))
    }

    suspend fun mine(): GearMineResponse = session.authorizedRequest("/api/gear/mine")

    suspend fun create(request: GearCreateRequest): GearItemInfo? {
        val response: GearItemResponse = session.authorizedPost("/api/gear/item/create", body = request)
        return response.item
    }

    suspend fun update(request: GearUpdateRequest): GearItemInfo? {
        val response: GearItemResponse = session.authorizedPost("/api/gear/item/update", body = request)
        return response.item
    }

    suspend fun delete(itemId: Long) {
        session.authorizedPost<GearDeleteRequest, GearCommonResponse>(
            "/api/gear/item/delete",
            body = GearDeleteRequest(itemId = itemId),
        )
    }

    suspend fun setDefault(gameType: Int, slot: GearSlot, itemId: Long) {
        session.authorizedPost<GearSetDefaultRequest, GearCommonResponse>(
            "/api/gear/default/set",
            body = GearSetDefaultRequest(gameType = gameType, slot = slot.rawValue, itemId = itemId),
        )
    }

    suspend fun userGear(userId: Long): GearUserResponse =
        session.authorizedRequest(ApiQuery.path("/api/gear/user", mapOf("user_id" to userId)))

    suspend fun match(matchId: Long): GearMatchResponse =
        session.authorizedRequest(ApiQuery.path("/api/gear/match", mapOf("match_id" to matchId)))

    suspend fun updateMatch(payload: GearMatchPayload): GearMatchResponse =
        session.authorizedPost("/api/gear/match/update", body = payload)

    companion object {
        const val PAGE_SIZE = 20
    }
}
