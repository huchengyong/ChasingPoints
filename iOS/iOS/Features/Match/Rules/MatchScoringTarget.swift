import Foundation

/// 记分动作选项：type 为 normal / break_clear / continue_clear / small_gold / big_gold。
struct ScoringActionOption: Equatable {
    let type: String
    let score: Int
    let title: String
    let desc: String
    /// 按钮文字不带得分方时的读屏文案；空串表示直接读按钮文字。
    var accessibilityLabel = ""
}

/// 九球追分比分下方的最近一次得分；side：0 左、1 右、-1 居中的文字说明。
struct JiuqiuLastScore: Equatable {
    let side: Int
    let text: String
    let isFoul: Bool
}

/// 逐条对应小程序 `utils/match-scoring-target.js`：界面上的 1 / 2 号位与接口的选手 1 / 2 之间的换算和文案。
enum MatchScoringTarget {
    /// UI 的 1 / 2 号位只有 1 和 2，其他值一律当 2。
    private static func normalizedActor(_ actor: Int) -> Int {
        actor == 1 ? 1 : 2
    }

    /// 选手视角的 2 号位是接口的选手 1；裁判视角不换边。
    static func resolveMatchApiActor(viewerRole: String = "player1", isPlayer1: Bool = true, uiActor: Int = 2) -> Int {
        let actor = normalizedActor(uiActor)
        if viewerRole == "referee" || isPlayer1 { return actor }
        return actor == 1 ? 2 : 1
    }

    static func resolveScoringParticipantLabel(viewerRole: String = "player1", uiActor: Int = 2) -> String {
        let actor = normalizedActor(uiActor)
        if viewerRole == "referee" {
            return actor == 1 ? "选手1" : "选手2"
        }
        return actor == 1 ? "我方" : "对手"
    }

    static func buildRoundWinActionOptions(
        gameType: Int,
        viewerRole: String = "player1",
        uiActor: Int = 2
    ) -> [ScoringActionOption] {
        let label = resolveScoringParticipantLabel(viewerRole: viewerRole, uiActor: uiActor)
        if gameType == 4 {
            return [
                ScoringActionOption(type: "normal", score: 1, title: "\(label)普胜", desc: "本局计给\(label)"),
                ScoringActionOption(type: "small_gold", score: 1, title: "\(label)小金", desc: "\(label)金球直接制胜"),
                ScoringActionOption(type: "big_gold", score: 1, title: "\(label)大金", desc: "\(label)开球直接制胜"),
            ]
        }
        return [
            ScoringActionOption(type: "normal", score: 1, title: "\(label)普胜", desc: "本局计给\(label)"),
            ScoringActionOption(type: "break_clear", score: 1, title: "\(label)炸清", desc: "\(label)直接清台获胜"),
            ScoringActionOption(type: "continue_clear", score: 1, title: "\(label)接清", desc: "\(label)连续清台获胜"),
        ]
    }

    /// 九球追分的赢法与分值，服务端按同一张表校验。
    private static let jiuqiuWins: [(type: String, score: Int, title: String)] = [
        ("normal", 4, "普胜"),
        ("small_gold", 7, "小金"),
        ("big_gold", 10, "大金"),
    ]

    static func buildJiuqiuWinOptions(viewerRole: String = "player1", uiActor: Int = 2) -> [ScoringActionOption] {
        let label = resolveScoringParticipantLabel(viewerRole: viewerRole, uiActor: uiActor)
        return jiuqiuWins.map { win in
            ScoringActionOption(
                type: win.type,
                score: win.score,
                title: win.title,
                desc: "+\(win.score)",
                accessibilityLabel: "\(label)\(win.title)，加 \(win.score) 分"
            )
        }
    }

    /// 结束确认的处理结果不改变比分，只能用服务端的文字说明。
    private static let finishResultActions = ["finish_dispute", "finish_withdraw", "finish_expired"]

    /// 服务端的 actor 固定为选手 1 / 2：win 的 actor 是得分方；foul 的 actor 是犯规方，得分归另一方。
    static func resolveJiuqiuLastScore(
        lastAction: MatchLastAction?,
        isPlayer1: Bool = true,
        labels: [String] = ["我方", "对手"]
    ) -> JiuqiuLastScore? {
        guard let lastAction, let type = lastAction.actionType else { return nil }
        if finishResultActions.contains(type) {
            guard let text = lastAction.description, !text.isEmpty else { return nil }
            return JiuqiuLastScore(side: -1, text: text, isFoul: false)
        }
        guard let actor = lastAction.actor, (1...2).contains(actor),
              let score = lastAction.scoreChange, score > 0 else { return nil }
        let actorSide = actor == (isPlayer1 ? 1 : 2) ? 0 : 1
        switch type {
        case "win":
            let title = jiuqiuWins.first { $0.score == score }?.title
            return JiuqiuLastScore(side: actorSide, text: title.map { "\($0) +\(score)" } ?? "+\(score)", isFoul: false)
        case "foul":
            return JiuqiuLastScore(side: 1 - actorSide, text: "\(labels[actorSide])犯规 +\(score)", isFoul: true)
        default:
            return nil
        }
    }
}
