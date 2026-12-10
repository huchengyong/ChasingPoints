import Foundation

// 对局记录的窄解码模型：只包含列表与战报用到的字段，实时计分字段不进入模型（战报说明整场认输所需的 `snooker_frame_end_reason` 除外）。
// 字段与 backend/chasing_points.api 对齐；服务端始终返回的数组按非可选解码，null 视为响应格式错误。

struct MatchListItem: Decodable, Identifiable, Equatable {
    let id: Int64
    let opponentId: Int64
    let gameType: Int
    let gameTypeName: String
    let opponentName: String
    let opponentAvatar: String
    let myScore: Int
    let opponentScore: Int
    let result: Int
    let matchTime: String
}

struct RefereeHistoryItem: Decodable, Identifiable, Equatable {
    let id: Int64
    let player1Id: Int64
    let player1Name: String
    let player1Avatar: String
    let player2Id: Int64
    let player2Name: String
    let player2Avatar: String
    let player1Score: Int
    let player2Score: Int
    let gameType: Int
    let gameTypeName: String
    let status: Int
    let statusText: String
    let endTime: String?
    let refereeDurationSeconds: Int64
}

/// `GET /api/match/current` 的窄解码结果，只用于执裁记录页的继续执裁入口。
struct RefereeOngoingMatch: Decodable, Equatable {
    let id: Int64
    let viewerRole: String?
    let gameType: Int
    let player1Id: Int64
    let player1Name: String
    let player1Avatar: String
    let player2Id: Int64
    let player2Name: String
    let player2Avatar: String
    let myScore: Int
    let opponentScore: Int

    var isRefereeView: Bool { viewerRole == "referee" }
}

/// 执裁记录页的「继续执裁」卡片数据；只采纳裁判视角。
struct OngoingRefereeMatch: Equatable {
    let matchId: Int64
    let player1Id: Int64
    let player1Name: String
    let player1Avatar: String
    let player2Id: Int64
    let player2Name: String
    let player2Avatar: String
    let player1Score: Int
    let player2Score: Int

    init?(ref: RefereeOngoingMatch?) {
        guard let ref, ref.isRefereeView else { return nil }
        matchId = ref.id
        player1Id = ref.player1Id
        player1Name = ref.player1Name
        player1Avatar = ref.player1Avatar
        player2Id = ref.player2Id
        player2Name = ref.player2Name
        player2Avatar = ref.player2Avatar
        // 裁判视角下服务端的 my_score / opponent_score 就是两名选手的比分。
        player1Score = ref.myScore
        player2Score = ref.opponentScore
    }
}

struct MatchRankDetail: Decodable, Equatable {
    let label: String
    let value: Int
}

struct MatchSummaryItem: Decodable, Equatable {
    let label: String
    let value: String
    let desc: String?
    let tone: String?
}

/// `GET /api/match/detail` 的战报数据，视角由服务端按当前用户决定（`my_*` 为本人）。
struct MatchReport: Decodable, Equatable {
    let id: Int64
    let gameType: Int
    let status: Int
    let viewerRole: String?
    /// `practice` / `ranked`；旧版服务端不返回。
    let matchMode: String?
    /// 排位规则版本，2 表示高光不计分。
    let rankRulesVersion: Int?
    /// 本场记录的特殊战绩次数。
    let achievements: [String: Int]?
    let visibility: String?
    let myName: String
    let myAvatar: String
    let myScore: Int
    let myWinRate: Double
    let myRankChange: Int
    let myRankDetails: [MatchRankDetail]?
    let opponentName: String
    let opponentAvatar: String
    let opponentScore: Int
    /// 本人视角的已结算结果（1 胜、2 负、3 平，未结算为 0）；旧版服务端不返回。
    let result: Int?
    let snookerFrameEndReason: String?
    let opponentWinRate: Double
    let opponentRankChange: Int
    let summaryHighlights: [MatchSummaryItem]?
    let summaryStats: [MatchSummaryItem]?
    let refereeBound: Bool?
    let refereeUserId: Int64?
    let refereeName: String?
    let refereeAvatar: String?
    let refereeDurationSeconds: Int64?
    let completionSource: String?
    /// 约球排位结算状态（`none` / `pending` / `settled` / `voided`）；旧版服务端不返回。
    let rankSettlementStatus: String?
    /// 排位结算生效时刻（北京时间 RFC3339），仅走过异议期的比赛有值。
    let rankSettlementDueAt: String?
    let createdAt: String
    // 赛果页、装备卡与「再来一局」用到的字段；旧版服务端不返回，全部可选。
    let durationSeconds: Int64?
    let isPlayer1: Bool?
    let player1Id: Int64?
    let player2Id: Int64?
    let opponentId: Int64?
    let completedByUserId: Int64?
    let myVipLevel: Int?
    let opponentVipLevel: Int?
    let myRankLevel: Int?
    let opponentRankLevel: Int?
    let myMaxScore: Int?
    let opponentMaxScore: Int?
    let scoreBreakdown: ChasingScoreBreakdown?
    var vitalityChange: Int? = nil
    var vitalityReason: String? = nil
    var chasePoints: MatchChasePointsInfo? = nil

    var isRefereeView: Bool { viewerRole == "referee" }

    /// 排位结算展示状态：待生效或已作废时不得把排位变化显示为 +0。
    var rankSettlement: MatchRankSettlement {
        switch rankSettlementStatus {
        case "pending": .pending(effectiveClock: MatchTimeFormatting.clock(rankSettlementDueAt))
        case "voided": .voided
        default: .counted
        }
    }

    /// 已结算结果优先：整场认输时胜方可能局分较少；缺少 `result` 时按最终比分判定。
    var outcome: MatchOutcome {
        result.flatMap { MatchOutcome(result: $0) } ?? MatchOutcome(myScore: myScore, opponentScore: opponentScore)
    }

    var isMatchConcession: Bool { snookerFrameEndReason == "match_concession" }
}

/// 战报的排位结算展示状态。已生效、无需延后与旧版服务端都按 `counted` 沿用普通排位展示。
enum MatchRankSettlement: Equatable {
    case counted
    /// 异议期内排位尚未生效；`effectiveClock` 为北京时间 `HH:mm`，无法解析时为 nil。
    case pending(effectiveClock: String?)
    /// 对方已提出异议，本场不计排位积分。
    case voided
}

struct MatchRewardItem: Decodable, Identifiable, Equatable {
    let achievementId: Int64
    let achievementName: String
    let description: String
    let icon: String
    let rewardTitleName: String?

    var id: Int64 { achievementId }

    private enum CodingKeys: String, CodingKey {
        case achievementId, achievementName, description, icon, rewardTitleName
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        achievementId = try c.decodeIfPresent(Int64.self, forKey: .achievementId) ?? 0
        achievementName = try c.decodeIfPresent(String.self, forKey: .achievementName) ?? ""
        description = try c.decodeIfPresent(String.self, forKey: .description) ?? ""
        icon = try c.decodeIfPresent(String.self, forKey: .icon) ?? ""
        rewardTitleName = try c.decodeIfPresent(String.self, forKey: .rewardTitleName)
    }

    /// 老数据缺少名称或描述时仍要能读，展示层用固定文案兜底。
    var displayName: String { achievementName.isEmpty ? "新成就" : achievementName }

    var displayDescription: String { description.isEmpty ? "这项成就已永久记录到荣誉墙" : description }

    /// 静态资源路径换成 CDN 地址；不认识的路径交给占位图标。
    var iconURL: URL? { CDNAsset.url(for: icon) }
}

/// `GET /api/match/reward-summary`：`pending` 表示仍在处理，`ready` 且列表为空表示本场无新解锁。
struct MatchRewardSummary: Decodable, Equatable {
    let status: String
    let list: [MatchRewardItem]
    let message: String?
}

enum MatchRewardState: Equatable {
    case hidden
    case pending
    case ready([MatchRewardItem])
}

extension MatchRewardSummary {
    var state: MatchRewardState {
        switch status {
        case "pending": .pending
        case "ready" where !list.isEmpty: .ready(list)
        default: .hidden
        }
    }
}

enum MatchOutcome: Equatable {
    case win
    case loss
    case draw

    /// 列表使用服务端 `result`（1 胜、2 负、3 平）；未知值不猜测胜负。
    init?(result: Int) {
        switch result {
        case 1: self = .win
        case 2: self = .loss
        case 3: self = .draw
        default: return nil
        }
    }

    /// 战报缺少已结算 `result`（旧版服务端或未结算）时的兜底，按最终比分判定。
    init(myScore: Int, opponentScore: Int) {
        if myScore > opponentScore {
            self = .win
        } else if myScore < opponentScore {
            self = .loss
        } else {
            self = .draw
        }
    }

    var title: String {
        switch self {
        case .win: "胜利"
        case .loss: "失败"
        case .draw: "平局"
        }
    }
}

enum MatchFormatting {
    static func gameTypeName(_ gameType: Int) -> String {
        switch gameType {
        case 1: "斯诺克"
        case 2: "九球追分"
        case 3: "中式八球"
        case 4: "美式九球"
        default: "台球"
        }
    }

    /// 九球追分按分计分，其余球种按局计分。
    static func scoreUnit(_ gameType: Int) -> String {
        gameType == 2 ? "分" : "局"
    }

    static func completionSourceLabel(_ source: String?) -> String {
        switch source {
        case "referee": "裁判结算"
        case "player_direct": "选手直接完成"
        case "player_confirmed": "双方确认完成"
        case "finish_timeout": "确认超时自动完成"
        default: "未知"
        }
    }

    /// 完成方式为空或 `unknown` 时不展示归因，避免把缺失数据说成具体结算方。
    static func hasReliableCompletionSource(_ source: String?) -> Bool {
        guard let source else { return false }
        return !source.isEmpty && source != "unknown"
    }

    static func duration(seconds: Int64?) -> String? {
        guard let seconds, seconds > 0 else { return nil }
        if seconds < 60 { return "\(seconds)秒" }
        let minutes = seconds / 60
        let remainSeconds = seconds % 60
        if minutes < 60 {
            return remainSeconds > 0 ? "\(minutes)分\(remainSeconds)秒" : "\(minutes)分钟"
        }
        let hours = minutes / 60
        let remainMinutes = minutes % 60
        return remainMinutes > 0 ? "\(hours)小时\(remainMinutes)分" : "\(hours)小时"
    }
}

/// 时间字段形如 `2026-10-09T20:30:00+08:00`；解析失败统一显示“时间待同步”，不显示错误时间。
enum MatchTimeFormatting {
    static let unavailableText = "时间待同步"

    static func parse(_ text: String?) -> Date? {
        guard let text, !text.isEmpty else { return nil }
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.date(from: text)
    }

    /// 北京时间 `HH:mm`；无法解析返回 nil，不显示错误时间。
    static func clock(_ text: String?) -> String? {
        guard let date = parse(text) else { return nil }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(identifier: "Asia/Shanghai")
        formatter.dateFormat = "HH:mm"
        return formatter.string(from: date)
    }

    /// 与 UniApp 列表的相对时间规则一致：一个月内用相对时间，之后显示日期。
    static func relative(_ text: String?, now: Date = Date()) -> String {
        guard let date = parse(text) else { return unavailableText }
        let seconds = Int(now.timeIntervalSince(date))
        if seconds < 60 { return "刚刚" }
        let minutes = seconds / 60
        if minutes < 60 { return "\(minutes)分钟前" }
        let hours = minutes / 60
        if hours < 24 { return "\(hours)小时前" }
        let days = hours / 24
        if days < 30 { return "\(days)天前" }
        return absolute(text)
    }

    static func absolute(_ text: String?) -> String {
        guard let date = parse(text) else { return unavailableText }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(identifier: "Asia/Shanghai")
        formatter.dateFormat = "yyyy-MM-dd HH:mm"
        return formatter.string(from: date)
    }
}
