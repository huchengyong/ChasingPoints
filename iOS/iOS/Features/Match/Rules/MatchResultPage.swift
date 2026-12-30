import Foundation

/// 赛果页奖励区的展示模型；`state == .hidden` 时整块不渲染。
struct MatchRewardView: Equatable {
    let state: MatchRewardState
    let message: String
    let shouldRetry: Bool

    var visible: Bool {
        if case .hidden = state { return false }
        return true
    }

    var rewards: [MatchRewardItem] {
        if case .ready(let items) = state { return items }
        return []
    }
}

/// 逐条对应小程序 `utils/match-result-page.js` 以及 `matchResult.vue` 的赛果页规则。
enum MatchResultPage {
    static let rewardMaxAttempts = 3
    static let rewardRetryDelayMilliseconds = 800
    static let rewardMessageFallback = "本场荣誉奖励仍在处理中"

    /// 已结算结果优先：整场认输时胜方可能局分较少；旧响应缺少 `result` 时按比分判断。
    static func outcome(result: Int?, myScore: Int, opponentScore: Int) -> MatchOutcome {
        if let settled = result.flatMap({ MatchOutcome(result: $0) }) { return settled }
        return MatchOutcome(myScore: myScore, opponentScore: opponentScore)
    }

    /// 九球追分「得分构成」卡片对选手与裁判均可见（裁判视角采用中立文案，不受个人亮点开关隐藏）。
    static func chasingScoreView(for report: MatchReport) -> ChasingScoreView? {
        guard report.gameType == 2 else { return nil }
        return ChasingScore.resolveView(
            report.scoreBreakdown,
            swap: report.isPlayer1 == false,
            neutral: report.isRefereeView
        )
    }

    /// 赛果页比分下方摘要；整场认输按认输事件说明，避免局分方向与胜负相反时出现误导文案。
    static func scoreSummaryText(
        isReferee: Bool,
        outcome: MatchOutcome,
        gameType: Int,
        myScore: Int,
        opponentScore: Int,
        isMatchConcession: Bool
    ) -> String {
        if isReferee { return gameType == 2 ? "本场最终比分" : "本场最终局数" }
        if outcome == .draw { return gameType == 2 ? "双方比分持平" : "双方局数持平" }
        if isMatchConcession {
            return outcome == .win ? "对手整场认输，本场获胜" : "整场认输，本场告负"
        }
        let gap = abs(myScore - opponentScore)
        let unit = MatchFormatting.scoreUnit(gameType)
        if outcome == .win {
            guard myScore > opponentScore, gap > 0 else { return "本场获胜" }
            return "领先 \(String(gap)) \(unit)收下对局"
        }
        guard myScore < opponentScore, gap > 0 else { return "本场告负" }
        return "落后 \(String(gap)) \(unit)结束对局"
    }

    /// 荣誉墙只支持四个球种，缺失或不支持时回落到中式八球。
    static func honorWallGameType(_ gameType: Int?) -> Int {
        guard let gameType, GameTypeCatalog.isSupported(gameType) else { return 3 }
        return gameType
    }

    private static let timeStatLabels: Set<String> = ["结束时间", "记录时间"]
    /// 顶部已展示双方胜率、分差和时间，「本场数据」不再重复。
    private static let heroStatLabels = timeStatLabels.union(["我的胜率", "对手胜率", "本场分差"])
    /// 只有这些数据的说明补充了标签没有的信息，其余说明只是复述标签。
    private static let explainedStatLabels: Set<String> = ["我的特殊胜局", "总得分", "我的最高单杆", "对手最高单杆"]

    /// 「本场数据」要展示的行：去掉顶部和「本场亮点」已有的内容；为空时整块不渲染。
    static func statRows(stats: [MatchSummaryItem]?, highlights: [MatchSummaryItem]?) -> [MatchSummaryItem] {
        let highlightLabels = Set((highlights ?? []).map(\.label))
        return (stats ?? [])
            .filter { !heroStatLabels.contains($0.label) && !highlightLabels.contains($0.label) }
            .map(keepingUsefulDesc)
    }

    /// 战绩海报的「本场数据」：顶部已有对局时间，不再放时间卡；说明的取舍与战报页一致。
    static func posterStats(_ stats: [MatchSummaryItem]?) -> [MatchSummaryItem] {
        (stats ?? [])
            .filter { !timeStatLabels.contains($0.label) }
            .map(keepingUsefulDesc)
    }

    private static func keepingUsefulDesc(_ item: MatchSummaryItem) -> MatchSummaryItem {
        MatchSummaryItem(
            label: item.label,
            value: item.value,
            desc: explainedStatLabels.contains(item.label) ? item.desc : nil,
            tone: item.tone
        )
    }

    static func resolveRewardSummary(
        _ summary: MatchRewardSummary,
        attempt: Int = 1,
        maxAttempts: Int = rewardMaxAttempts
    ) -> MatchRewardView {
        let status = summary.status.lowercased()
        let message = summary.message ?? ""

        if status == "pending" {
            return MatchRewardView(
                state: .pending,
                message: message.isEmpty ? rewardMessageFallback : message,
                shouldRetry: attempt < maxAttempts
            )
        }

        if status == "ready", !summary.list.isEmpty {
            return MatchRewardView(
                state: .ready(summary.list),
                message: "本场首次解锁 \(String(summary.list.count)) 项荣誉",
                shouldRetry: false
            )
        }

        if status == "ready" {
            return MatchRewardView(state: .hidden, message: "", shouldRetry: false)
        }

        return MatchRewardView(
            state: .hidden,
            message: message.isEmpty ? "奖励摘要暂时不可用" : message,
            shouldRetry: false
        )
    }

    /// 赛果页的「结束方式」只对排位赛展示，练习赛无法区分手动与达标结束。
    static func makeFinishInput(_ report: MatchReport) -> FinishMatchDetailInput {
        FinishMatchDetailInput(
            matchMode: report.matchMode,
            completionSource: report.completionSource,
            player1Id: report.player1Id ?? 0,
            player2Id: report.player2Id ?? 0,
            completedByUserId: report.completedByUserId,
            viewerRole: report.viewerRole,
            isPlayer1: report.isPlayer1 ?? false,
            opponentName: report.opponentName
        )
    }

    /// 与服务端时间一致的结束时刻：接口只给开始时间，已完成且有时长时按「开始 + 时长」还原。
    static func endTime(_ report: MatchReport) -> Date? {
        guard report.status == 2, let seconds = report.durationSeconds, seconds > 0 else { return nil }
        guard let start = AppFormat.parseDateTime(report.createdAt) else { return nil }
        return start.addingTimeInterval(TimeInterval(seconds))
    }

    /// 结束时间缺失时回落到开始时间；都不可用时显示“刚刚结束”。
    static func relativeTimeText(_ report: MatchReport) -> String {
        if let end = endTime(report) {
            return AppFormat.relativeTime(isoString(end))
        }
        let relative = AppFormat.relativeTime(report.createdAt)
        return relative.isEmpty ? "刚刚结束" : relative
    }

    static func fullTimeText(_ report: MatchReport) -> String {
        if let end = endTime(report) {
            return AppFormat.dateTime(isoString(end))
        }
        let full = AppFormat.dateTime(report.createdAt)
        return full.isEmpty ? "时间待同步" : full
    }

    static func timeMetaLabel(_ report: MatchReport) -> String {
        endTime(report) == nil ? "开始时间" : "结束时间"
    }

    private static func isoString(_ date: Date) -> String {
        AppFormat.formatISO8601(date)
    }
}
