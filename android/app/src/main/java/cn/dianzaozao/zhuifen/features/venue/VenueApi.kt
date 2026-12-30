package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.serialization.Serializable

/** 球馆模块的请求门面：公开读取走 `optionalAuthRequest`，写入与逆地理走认证入口。 */
class VenueApi(
    private val session: SessionStore,
) {
    suspend fun list(page: Int, coordinate: Coordinate?): VenuePage {
        val path = ApiQuery.path(
            "/api/venue/list",
            mapOf(
                "page" to page,
                "page_size" to LIST_PAGE_SIZE,
                "latitude" to coordinate?.latitude,
                "longitude" to coordinate?.longitude,
            ),
        )
        val response: VenueListResponse = session.optionalAuthRequest(path)
        return VenuePage(items = response.list, total = response.total.toInt())
    }

    /** 附近球馆：列表页固定 radius 10000、limit 20；首页预览传 5000 / 3。 */
    suspend fun nearby(
        coordinate: Coordinate,
        radius: Int = NEARBY_RADIUS,
        limit: Int = NEARBY_LIMIT,
    ): VenuePage {
        val path = ApiQuery.path(
            "/api/venue/nearby",
            mapOf(
                "latitude" to coordinate.latitude,
                "longitude" to coordinate.longitude,
                "radius" to radius,
                "limit" to limit,
            ),
        )
        val response: VenueListResponse = session.optionalAuthRequest(path)
        return VenuePage(items = response.list, total = response.total.toInt())
    }

    suspend fun detail(id: Long, coordinate: Coordinate? = null): VenueDetailPayload {
        if (id <= 0L) {
            throw ApiError(message = "未找到球馆信息，请返回球馆列表后重试。", statusCode = 404)
        }
        val validCoord = coordinate?.takeIf {
            it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude != 0.0 && it.longitude != 0.0
        }
        val path = ApiQuery.path(
            "/api/venue/detail",
            mapOf(
                "venue_id" to id,
                "latitude" to validCoord?.latitude,
                "longitude" to validCoord?.longitude,
            ),
        )
        val response: VenueDetailResponse = session.optionalAuthRequest(path)
        val venue = response.venue
            ?: throw ApiError(message = "球馆不存在或已下线", statusCode = 404)
        return VenueDetailPayload(
            venue = venue,
            hasCheckedIn = response.hasCheckedIn ?: false,
            recentCheckins = response.recentCheckins.orEmpty(),
        )
    }

    suspend fun areas(parentId: Long): List<VenueAreaOption> {
        val path = ApiQuery.path("/api/venue/areas", mapOf("parent_id" to parentId))
        val response: VenueAreaResponse = session.optionalAuthRequest(path)
        return response.list
    }

    suspend fun create(payload: VenueSubmitPayload): VenueCreateResult {
        val response: VenueCreateResponse = session.authorizedPost(
            path = "/api/venue/create",
            body = payload,
        )
        return VenueCreateResult(venueId = response.venueId, message = response.message)
    }

    suspend fun reverseRegion(coordinate: Coordinate): VenueReverseRegion {
        val path = ApiQuery.path(
            "/api/venue/reverse-region",
            mapOf(
                "latitude" to coordinate.latitude,
                "longitude" to coordinate.longitude,
            ),
        )
        return session.authorizedRequest(path)
    }

    suspend fun checkin(venueId: Long, coordinate: Coordinate? = null): String {
        val response: VenueCheckinResponse = session.authorizedPost(
            path = "/api/venue/checkin",
            body = VenueCheckinBody(
                venueId = venueId,
                latitude = coordinate?.latitude,
                longitude = coordinate?.longitude,
            ),
        )
        return response.message
    }

    @Serializable
    private data class VenueListResponse(
        val total: Long = 0L,
        val list: List<VenueInfo> = emptyList(),
    )

    @Serializable
    private data class VenueDetailResponse(
        val venue: VenueInfo? = null,
        val hasCheckedIn: Boolean? = null,
        val recentCheckins: List<VenueRecentCheckin>? = null,
    )

    @Serializable
    private data class VenueAreaResponse(
        val list: List<VenueAreaOption> = emptyList(),
    )

    @Serializable
    private data class VenueCreateResponse(
        val venueId: Long = 0L,
        val message: String = "",
    )

    @Serializable
    private data class VenueCheckinResponse(
        val message: String = "",
    )

    @Serializable
    private data class VenueCheckinBody(
        val venueId: Long,
        val latitude: Double? = null,
        val longitude: Double? = null,
    )

    companion object {
        const val LIST_PAGE_SIZE: Int = 10
        const val NEARBY_RADIUS: Int = 10000
        const val NEARBY_LIMIT: Int = 20
    }
}
