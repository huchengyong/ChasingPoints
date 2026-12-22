package cn.dianzaozao.zhuifen.features.vitalitychase

import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.serialization.Serializable

/**
 * 活力值、复活卡、追分值与开台凭证接口门面，1:1 复刻 `iOS/iOS/Features/VitalityChase/VitalityChaseAPI.swift`。
 */
class VitalityChaseApi(
    private val session: SessionStore,
) {
    // MARK: - 活力值

    suspend fun fetchVitalityStatus(): VitalityStatusResponse =
        session.authorizedRequest("/api/vitality/status")

    suspend fun useReviveCard(cardId: Long? = null): UseReviveCardResponse =
        session.authorizedPost("/api/vitality/revive", UseReviveCardRequest(cardId = cardId))

    suspend fun claimMemberReviveCard(): ClaimMemberReviveCardResponse =
        session.authorizedPost("/api/vitality/claim-member-card", EmptyRequestBody())

    suspend fun dailyCheckin(): DailyCheckinResponse =
        session.authorizedPost("/api/vitality/checkin", EmptyRequestBody())

    suspend fun fetchVitalityLogs(page: Int = 1, pageSize: Int = 20): VitalityLogsResponse {
        val path = ApiQuery.path(
            "/api/vitality/logs",
            mapOf("page" to page, "page_size" to pageSize),
        )
        return session.authorizedRequest(path)
    }

    // MARK: - 追分值与凭证

    suspend fun fetchChasePointsAccount(): ChasePointsAccountResponse =
        session.authorizedRequest("/api/chase-points/account")

    suspend fun fetchChasePointsLogs(page: Int = 1, pageSize: Int = 20): ChasePointsLogsResponse {
        val path = ApiQuery.path(
            "/api/chase-points/logs",
            mapOf("page" to page, "page_size" to pageSize),
        )
        return session.authorizedRequest(path)
    }

    suspend fun fetchReusableVouchers(
        matchId: Long,
        venueId: Long? = null,
        venueName: String? = null,
    ): ReusableVouchersResponse {
        val params = linkedMapOf<String, Any?>("match_id" to matchId)
        if (venueId != null && venueId > 0L) {
            params["venue_id"] = venueId
        }
        val trimmedVenue = venueName?.trim().orEmpty()
        if (trimmedVenue.isNotEmpty()) {
            params["venue_name"] = trimmedVenue
        }
        val path = ApiQuery.path("/api/chase-points/vouchers/reusable", params)
        return session.authorizedRequest(path)
    }

    suspend fun submitVoucher(request: SubmitChaseVoucherRequest): SubmitChaseVoucherResponse =
        session.authorizedPost("/api/chase-points/vouchers", request)

    suspend fun fetchRedeemTiers(): ChaseRedeemTiersResponse =
        session.authorizedRequest("/api/chase-points/redeem/tiers")

    suspend fun redeemChasePoints(request: RedeemChasePointsRequest): RedeemChasePointsResponse =
        session.authorizedPost("/api/chase-points/redeem", request)

    suspend fun fetchRedemptions(page: Int = 1, pageSize: Int = 20): ChaseRedemptionsResponse {
        val path = ApiQuery.path(
            "/api/chase-points/redemptions",
            mapOf("page" to page, "page_size" to pageSize),
        )
        return session.authorizedRequest(path)
    }

    // MARK: - 七牛上传凭证

    suspend fun fetchVoucherUploadToken(fileExt: String = "jpg"): VoucherUploadTokenResponse {
        val path = ApiQuery.path(
            "/api/user/upload-token",
            mapOf("file_ext" to fileExt, "scene" to "table_voucher"),
        )
        return session.authorizedRequest(path)
    }

    @Serializable
    private class EmptyRequestBody
}
