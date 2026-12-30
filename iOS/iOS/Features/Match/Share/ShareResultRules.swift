import CoreGraphics
import Foundation

struct SharePosterBadge: Equatable {
    let text: String
    let tier: String
}

struct SharePosterCard: Equatable {
    let label: String
    let value: String
    let desc: String?
    let tone: String?
}

struct SharePosterPayload: Equatable {
    let gameTypeName: String
    let resultText: String
    let rankChangeLabel: String
    let myName: String
    let opponentName: String
    let myScore: Int
    let opponentScore: Int
    let matchTime: String
    let highlights: [SharePosterCard]
    let stats: [SharePosterCard]
    let myIdentity: MemberIdentity
    let myAvatar: String
    let opponentAvatar: String
    let opponentBadge: SharePosterBadge?
    let qrURL: String
    let qrCaption: String

    var isMember: Bool { myIdentity.showBadge }
    var headerExtra: CGFloat { isMember ? ShareResultRules.memberHeaderExtra : 0 }
    var statsTop: CGFloat { ShareResultRules.statsTop(highlightCount: highlights.count, headerExtra: headerExtra) }
    var height: CGFloat {
        ShareResultRules.posterHeight(
            highlightCount: highlights.count,
            statCount: stats.count,
            headerExtra: headerExtra
        )
    }
}

/// 战绩海报的布局与文案，逐条对应 `uniapp/utils/posterGenerator.js` 的 `drawMatchPoster`。
enum ShareResultRules {
    /// 会员模板在头部多出的高度，卡片下方所有内容整体下移。
    static let memberHeaderExtra: CGFloat = 124
    /// 分享者头像半径；对应 `POSTER_AVATAR_RADIUS`。
    static let memberAvatarRadius: CGFloat = 44
    static let headerTitle = "追分 · 对局战报"
    static let defaultResult = "已完赛"
    static let practiceLabel = "练习赛"
    static let myScoreLabel = "我的得分"
    static let opponentScoreLabel = "对手得分"
    static let highlightsTitle = "本场亮点"
    static let statsTitle = "本场数据"
    static let qrHint = "扫码进入追分"
    static let brand = "追分"
    static let matchQrCaption = "扫码查看这场比赛"
    static let homeQrCaption = "扫码打开追分"

    static func matchTimeText(_ matchTime: String) -> String {
        guard !matchTime.isEmpty else { return "对局时间 --" }
        let formatted = AppFormat.shortDateTime(matchTime)
        return "对局时间 \(formatted.isEmpty ? matchTime : formatted)"
    }

    static func rankChangeLabel(matchMode: String?, rankChange: Int) -> String {
        if matchMode == "practice" { return practiceLabel }
        if rankChange > 0 { return "排位 +\(rankChange)" }
        if rankChange < 0 { return "排位 \(rankChange)" }
        return "排位 ±0"
    }

    /// 文案里拼数字前先转字符串，避免系统区域给 Int 加千分位。
    static func scoreText(_ score: Int) -> String {
        String(score)
    }

    static func displayName(_ name: String, fallback: String) -> String {
        let value = name.isEmpty ? fallback : name
        return value.count > 7 ? "\(value.prefix(6))…" : value
    }

    /// 公开对局指向对局入口，私密或缺失（按私密处理）指向首页。
    static func resolvePosterQrTarget(visibility: String?, matchId: Int64) -> (url: String, caption: String) {
        guard visibility == "public", matchId > 0 else {
            return (EntryLink.buildLink(.home), homeQrCaption)
        }
        return (EntryLink.buildLink(.match(matchId: matchId)), matchQrCaption)
    }

    static func payload(from data: ShareResultData) -> SharePosterPayload {
        let gameTypeName = data.gameTypeName.isEmpty
            ? GameTypeCatalog.label(for: data.gameType)
            : data.gameTypeName
        let myIdentity = MemberIdentity.resolve(
            vipLevel: data.myVipLevel ?? 0,
            rankLevel: data.myRankLevel ?? 0
        )
        let opponent = MemberIdentity.resolve(
            vipLevel: data.opponentVipLevel ?? 0,
            rankLevel: data.opponentRankLevel ?? 0
        )
        let qr = resolvePosterQrTarget(visibility: data.visibility, matchId: data.matchId)
        return SharePosterPayload(
            gameTypeName: gameTypeName,
            resultText: data.result.isEmpty ? defaultResult : data.result,
            rankChangeLabel: rankChangeLabel(matchMode: data.matchMode, rankChange: data.rankChange),
            myName: displayName(data.myName, fallback: "我"),
            opponentName: displayName(data.opponentName, fallback: "对手"),
            myScore: data.myScore,
            opponentScore: data.opponentScore,
            matchTime: data.matchTime,
            highlights: cards(from: data.summaryHighlights, limit: 4),
            stats: cards(from: MatchResultPage.posterStats(data.summaryStats), limit: 6),
            myIdentity: myIdentity,
            myAvatar: data.myAvatar,
            opponentAvatar: data.opponentAvatar,
            opponentBadge: opponent.showBadge
                ? SharePosterBadge(text: opponent.badgeText, tier: opponent.tier)
                : nil,
            qrURL: qr.url,
            qrCaption: qr.caption
        )
    }

    /// 数据读取或解码失败时按小程序走降级海报，不把失败页展示给用户。
    static func fallbackPayload(date: Date = Date()) -> SharePosterPayload {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "zh_CN")
        formatter.dateFormat = "yyyy/M/d"
        return SharePosterPayload(
            gameTypeName: "中式八球",
            resultText: defaultResult,
            rankChangeLabel: rankChangeLabel(matchMode: nil, rankChange: 0),
            myName: "我",
            opponentName: "对手",
            myScore: 0,
            opponentScore: 0,
            matchTime: formatter.string(from: date),
            highlights: [],
            stats: [],
            myIdentity: MemberIdentity.resolve(vipLevel: 0, rankLevel: 0),
            myAvatar: "",
            opponentAvatar: "",
            opponentBadge: nil,
            qrURL: EntryLink.buildLink(.home),
            qrCaption: homeQrCaption
        )
    }

    /// 没有亮点时整段不画，数据区顶到亮点的位置。
    static func statsTop(highlightCount: Int, headerExtra: CGFloat = 0) -> CGFloat {
        let rows = (highlightCount + 1) / 2
        return 572 + headerExtra + (rows > 0 ? 56 + CGFloat(rows * 170) + 20 : 0)
    }

    static func posterHeight(highlightCount: Int, statCount: Int, headerExtra: CGFloat = 0) -> CGFloat {
        let rows = (statCount + 1) / 2
        return statsTop(highlightCount: highlightCount, headerExtra: headerExtra)
            + (rows > 0 ? 56 + CGFloat(rows * 170) : 0)
            + 240
    }

    /// 整行都没有说明时文字下移居中，卡片下半截不留空；同一行保持对齐。
    static func cardTextShift(index: Int, in cards: [SharePosterCard]) -> CGFloat {
        let start = index / 2 * 2
        return cards[start..<min(start + 2, cards.count)].contains { $0.desc != nil } ? 0 : 12
    }

    private static func cards(from items: [MatchSummaryItem]?, limit: Int) -> [SharePosterCard] {
        Array((items ?? []).prefix(limit)).map { item in
            SharePosterCard(
                label: item.label.isEmpty ? "--" : item.label,
                value: item.value.isEmpty ? "--" : item.value,
                desc: item.desc.flatMap { $0.isEmpty ? nil : $0 },
                tone: item.tone
            )
        }
    }
}
