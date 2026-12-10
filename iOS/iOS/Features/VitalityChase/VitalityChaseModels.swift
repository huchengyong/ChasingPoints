import Foundation

// MARK: - 概览聚合子段

/// `GET /api/user/overview` 中的活力摘要。
struct VitalityOverviewSummary: Decodable, Equatable {
    let gateEnabled: Bool
    let currentVitality: Int
    let maxVitality: Int
    let hasAvailableReviveCard: Bool
    let availableReviveCards: Int
    let checkinTodayDone: Bool
    let checkinStreakDays: Int
    let checkinTargetDays: Int
    let nextRefillAt: String?
}

/// `GET /api/user/overview` 中的追分值摘要。
struct ChasePointsOverviewSummary: Decodable, Equatable {
    let enabled: Bool
    let availablePoints: Int
    let pendingPoints: Int
    let frozen: Bool
    let frozenReason: String?
}

// MARK: - 活力值与复活卡

struct ReviveCardItem: Decodable, Equatable, Identifiable {
    let id: Int64
    let cardType: String
    let sourceKey: String
    let status: String
    let expiresAt: String
    let usedAt: String?
}

struct VitalityStatusResponse: Decodable, Equatable {
    let success: Bool
    let gateEnabled: Bool
    let currentVitality: Int
    let maxVitality: Int
    let nextRefillAt: String
    let isMember: Bool
    let memberDailyCardEnabled: Bool
    let memberDailyCardClaimed: Bool
    let hasAvailableReviveCard: Bool
    let availableReviveCards: Int
    let cards: [ReviveCardItem]
    let checkinTodayDone: Bool
    let checkinStreakDays: Int
    let checkinTargetDays: Int
    let checkinCardValidDays: Int
}

struct UseReviveCardRequest: Encodable, Equatable {
    let cardId: Int64?
}

struct UseReviveCardResponse: Decodable, Equatable {
    let success: Bool
    let message: String
    let currentVitality: Int
    let maxVitality: Int
    let usedCardId: Int64?
    let usedCardType: String?
}

struct ClaimMemberReviveCardResponse: Decodable, Equatable {
    let success: Bool
    let message: String
    let alreadyClaimed: Bool
    let card: ReviveCardItem?
}

struct DailyCheckinResponse: Decodable, Equatable {
    let success: Bool
    let message: String
    let alreadyCheckedIn: Bool
    let streakDays: Int
    let targetDays: Int
    let rewardGranted: Bool
    let card: ReviveCardItem?
}

struct VitalityLogItem: Decodable, Equatable, Identifiable {
    let id: Int64
    let bizType: String
    let changeAmount: Int
    let balanceAfter: Int
    let matchId: Int64?
    let remark: String
    let bizDate: String
    let createdAt: String
}

struct VitalityLogsResponse: Decodable, Equatable {
    let success: Bool
    let total: Int64
    let page: Int
    let pageSize: Int
    let list: [VitalityLogItem]
}

// MARK: - 追分值、凭证与兑换

struct ChasePointWatermarkItem: Decodable, Equatable, Identifiable {
    let gameType: Int
    let gameTypeName: String
    let baselineScore: Int
    let watermarkScore: Int
    let currentScore: Int
    let gap: Int

    var id: Int { gameType }
}

struct ChasePointsAccountResponse: Decodable, Equatable {
    let success: Bool
    let enabled: Bool
    let availablePoints: Int
    let pendingPoints: Int
    let frozen: Bool
    let frozenReason: String?
    let currentSeasonId: Int64?
    let currentSeasonName: String?
    let watermarks: [ChasePointWatermarkItem]
}

struct ChasePointLogItem: Decodable, Equatable, Identifiable {
    let id: Int64
    let bizType: String
    let availableChange: Int
    let pendingChange: Int
    let availableAfter: Int
    let pendingAfter: Int
    let matchId: Int64?
    let seasonId: Int64?
    let remark: String
    let bizDate: String
    let createdAt: String
}

struct ChasePointsLogsResponse: Decodable, Equatable {
    let success: Bool
    let total: Int64
    let page: Int
    let pageSize: Int
    let list: [ChasePointLogItem]
}

struct ReusableVoucherItem: Decodable, Equatable, Identifiable {
    let voucherId: Int64
    let venueId: Int64?
    let venueName: String
    let orderNo: String
    let imageUrls: [String]
    let status: String
    let createdAt: String

    var id: Int64 { voucherId }
}

struct ReusableVouchersResponse: Decodable, Equatable {
    let success: Bool
    let list: [ReusableVoucherItem]
}

struct SubmitChaseVoucherRequest: Encodable, Equatable {
    let matchId: Int64
    let reuseVoucherId: Int64?
    let venueId: Int64?
    let venueName: String?
    let orderNo: String?
    let orderStartAt: String?
    let orderEndAt: String?
    let imageUrls: [String]?
}

struct SubmitChaseVoucherResponse: Decodable, Equatable {
    let success: Bool
    let message: String
    let voucherId: Int64?
    let status: String?
    let suspicious: Bool?
}

struct ChaseRedeemTierItem: Decodable, Equatable, Identifiable {
    let code: String
    let name: String
    let pointsCost: Int
    let memberDays: Int
    let enabled: Bool

    var id: String { code }
}

struct ChaseRedeemTiersResponse: Decodable, Equatable {
    let success: Bool
    let availablePoints: Int
    let frozen: Bool
    let tiers: [ChaseRedeemTierItem]
}

struct RedeemChasePointsRequest: Encodable, Equatable {
    let tierCode: String
    let requestNo: String
}

struct RedeemChasePointsResponse: Decodable, Equatable {
    let success: Bool
    let message: String
    let redemptionId: Int64?
    let pointsCost: Int?
    let memberDays: Int?
    let availableAfter: Int
    let memberExpiresAfter: String?
}

struct ChaseRedemptionItem: Decodable, Equatable, Identifiable {
    let id: Int64
    let requestNo: String
    let tierCode: String
    let tierName: String
    let pointsCost: Int
    let memberDays: Int
    let memberExpiresBefore: String?
    let memberExpiresAfter: String
    let createdAt: String
}

struct ChaseRedemptionsResponse: Decodable, Equatable {
    let success: Bool
    let total: Int64
    let page: Int
    let pageSize: Int
    let list: [ChaseRedemptionItem]
}

// MARK: - 战报内嵌追分值详情

struct MatchChasePointsInfo: Decodable, Equatable {
    let points: Int
    let status: String
    let reasonCode: String?
    let chaseLineBefore: Int?
    let chaseLineAfter: Int?
    let uploadDeadlineAt: String?
    let voucherId: Int64?
    let venueName: String?
    let orderNo: String?
    let imageUrls: [String]?
    let rejectReason: String?
    let reviewedAt: String?
}
