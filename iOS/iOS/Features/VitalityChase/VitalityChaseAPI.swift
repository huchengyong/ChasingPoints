import Foundation

struct VoucherUploadTokenResponse: Decodable {
    let success: Bool?
    let message: String?
    let uploadToken: String?
    let key: String?
    let uploadUrl: String?
    let domain: String?
}

@MainActor
struct VitalityChaseAPI {
    let session: SessionStore

    // MARK: - 活力值

    func fetchVitalityStatus() async throws -> VitalityStatusResponse {
        try await session.authorizedRequest("/api/vitality/status")
    }

    func useReviveCard(cardId: Int64? = nil) async throws -> UseReviveCardResponse {
        try await session.authorizedPost("/api/vitality/revive", body: UseReviveCardRequest(cardId: cardId))
    }

    func claimMemberReviveCard() async throws -> ClaimMemberReviveCardResponse {
        try await session.authorizedPost("/api/vitality/claim-member-card", body: EmptyRequestBody())
    }

    func dailyCheckin() async throws -> DailyCheckinResponse {
        try await session.authorizedPost("/api/vitality/checkin", body: EmptyRequestBody())
    }

    func fetchVitalityLogs(page: Int = 1, pageSize: Int = 20) async throws -> VitalityLogsResponse {
        let path = APIQuery.path("/api/vitality/logs", ["page": page, "page_size": pageSize])
        return try await session.authorizedRequest(path)
    }

    // MARK: - 追分值与凭证

    func fetchChasePointsAccount() async throws -> ChasePointsAccountResponse {
        try await session.authorizedRequest("/api/chase-points/account")
    }

    func fetchChasePointsLogs(page: Int = 1, pageSize: Int = 20) async throws -> ChasePointsLogsResponse {
        let path = APIQuery.path("/api/chase-points/logs", ["page": page, "page_size": pageSize])
        return try await session.authorizedRequest(path)
    }

    func fetchReusableVouchers(matchId: Int64, venueId: Int64? = nil, venueName: String? = nil) async throws -> ReusableVouchersResponse {
        var params: [String: CustomStringConvertible?] = ["match_id": matchId]
        if let venueId, venueId > 0 {
            params["venue_id"] = venueId
        }
        if let venueName {
            let trimmed = venueName.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty {
                params["venue_name"] = trimmed
            }
        }
        let path = APIQuery.path("/api/chase-points/vouchers/reusable", params)
        return try await session.authorizedRequest(path)
    }

    func submitVoucher(_ request: SubmitChaseVoucherRequest) async throws -> SubmitChaseVoucherResponse {
        try await session.authorizedPost("/api/chase-points/vouchers", body: request)
    }

    func fetchRedeemTiers() async throws -> ChaseRedeemTiersResponse {
        try await session.authorizedRequest("/api/chase-points/redeem/tiers")
    }

    func redeemChasePoints(_ request: RedeemChasePointsRequest) async throws -> RedeemChasePointsResponse {
        try await session.authorizedPost("/api/chase-points/redeem", body: request)
    }

    func fetchRedemptions(page: Int = 1, pageSize: Int = 20) async throws -> ChaseRedemptionsResponse {
        let path = APIQuery.path("/api/chase-points/redemptions", ["page": page, "page_size": pageSize])
        return try await session.authorizedRequest(path)
    }

    // MARK: - 七牛上传凭证

    func fetchVoucherUploadToken(fileExt: String = "jpg") async throws -> VoucherUploadTokenResponse {
        let path = APIQuery.path("/api/user/upload-token", [
            "file_ext": fileExt,
            "scene": "table_voucher"
        ])
        return try await session.authorizedRequest(path)
    }
}

private struct EmptyRequestBody: Encodable {}
