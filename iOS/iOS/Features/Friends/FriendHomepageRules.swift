import Foundation

// 迁移自 `uniapp/utils/friend-homepage.js` 的纯规则。
struct FriendHomepageSummary: Equatable {
    let hasMatches: Bool
    let heroTitle: String
    let heroDesc: String
    let totalMatchesText: String
    let recordText: String
    let recentMatchText: String
    let emptyTitle: String
    let emptyDesc: String
    let battleSectionTitle: String
    let hiddenTitle: String
}

enum FriendHomepageRules {
    static let battleSectionTitle = "对方战绩"
    static let hiddenTitle = "对方已隐藏战绩"

    static func summary(
        totalMatches: Int,
        totalWins: Int,
        lastMatchAt: String,
        hidden: Bool = false,
        now: Date = Date()
    ) -> FriendHomepageSummary {
        if hidden {
            return FriendHomepageSummary(
                hasMatches: false,
                heroTitle: "",
                heroDesc: "",
                totalMatchesText: "",
                recordText: "",
                recentMatchText: "",
                emptyTitle: "",
                emptyDesc: "",
                battleSectionTitle: battleSectionTitle,
                hiddenTitle: hiddenTitle
            )
        }
        let matches = max(0, totalMatches)
        let wins = max(0, totalWins)
        let relativeTime = lastMatchAt.isEmpty ? "" : AppFormat.relativeTime(lastMatchAt, now: now)
        let recentMatchLabel = relativeTime.isEmpty ? "暂无记录" : relativeTime
        let hasMatches = matches > 0

        return FriendHomepageSummary(
            hasMatches: hasMatches,
            heroTitle: "",
            heroDesc: "",
            totalMatchesText: "真实对局 \(String(matches)) 场",
            recordText: "累计胜场 \(String(wins)) 场",
            recentMatchText: "最近更新 \(recentMatchLabel)",
            emptyTitle: hasMatches ? "" : "暂无战绩",
            emptyDesc: "",
            battleSectionTitle: battleSectionTitle,
            hiddenTitle: hiddenTitle
        )
    }
}
