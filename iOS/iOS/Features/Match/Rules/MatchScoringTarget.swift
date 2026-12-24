import Foundation

/// 记分动作选项：type 为 normal / break_clear / continue_clear / small_gold / big_gold。
struct ScoringActionOption: Equatable {
    let type: String
    let score: Int
    let title: String
    /// 按钮第二行的分值；中式八球与美式九球每局只记一胜，不带分值。
    var desc = ""
    /// 按钮文字不带得分方，读屏文案单独给出。
    let accessibilityLabel: String
}

/// 记分牌比分下方的最近一次得分或上一局胜法；side：0 左、1 右、-1 居中的文字说明。
struct BoardLastScore: Equatable {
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

    /// 中式八球与美式九球每局只记一胜，三种胜法只说明这一局怎么赢的，服务端按同一组胜法校验。
    private static func poolWins(_ gameType: Int) -> [(type: String, title: String)] {
        switch gameType {
        case 3: [("normal", "普胜"), ("continue_clear", "接清"), ("break_clear", "炸清")]
        case 4: [("normal", "普胜"), ("small_gold", "小金"), ("big_gold", "大金")]
        default: []
        }
    }

    static func buildPoolWinOptions(gameType: Int, viewerRole: String = "player1", uiActor: Int = 2) -> [ScoringActionOption] {
        let label = resolveScoringParticipantLabel(viewerRole: viewerRole, uiActor: uiActor)
        return poolWins(gameType).map { win in
            ScoringActionOption(
                type: win.type,
                score: 1,
                title: win.title,
                accessibilityLabel: "\(label)\(win.title)，赢下本局"
            )
        }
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

    private static func finishNote(_ action: MatchLastAction) -> BoardLastScore? {
        guard let type = action.actionType, finishResultActions.contains(type),
              let text = action.description, !text.isEmpty else { return nil }
        return BoardLastScore(side: -1, text: text, isFoul: false)
    }

    /// 服务端的 actor 固定为选手 1 / 2：win 的 actor 是得分方；foul 的 actor 是犯规方，得分归另一方。
    static func resolveJiuqiuLastScore(
        lastAction: MatchLastAction?,
        isPlayer1: Bool = true,
        labels: [String] = ["我方", "对手"]
    ) -> BoardLastScore? {
        guard let lastAction, let type = lastAction.actionType else { return nil }
        if let note = finishNote(lastAction) { return note }
        guard let actor = lastAction.actor, (1...2).contains(actor),
              let score = lastAction.scoreChange, score > 0 else { return nil }
        let actorSide = actor == (isPlayer1 ? 1 : 2) ? 0 : 1
        switch type {
        case "win":
            let title = jiuqiuWins.first { $0.score == score }?.title
            return BoardLastScore(side: actorSide, text: title.map { "\($0) +\(score)" } ?? "+\(score)", isFoul: false)
        case "foul":
            return BoardLastScore(side: 1 - actorSide, text: "\(labels[actorSide])犯规 +\(score)", isFoul: true)
        default:
            return nil
        }
    }

    /// 中式八球与美式九球比分下方的上一局胜法；服务端只在描述里给出特殊胜法。
    static func resolvePoolLastWin(gameType: Int, lastAction: MatchLastAction?, isPlayer1: Bool = true) -> BoardLastScore? {
        guard let lastAction else { return nil }
        guard lastAction.actionType == "win", let actor = lastAction.actor, (1...2).contains(actor) else {
            return finishNote(lastAction)
        }
        let wins = poolWins(gameType)
        let description = lastAction.description ?? ""
        guard let win = wins.first(where: { $0.type != "normal" && description.contains($0.title) }) ?? wins.first else { return nil }
        return BoardLastScore(side: actor == (isPlayer1 ? 1 : 2) ? 0 : 1, text: win.title, isFoul: false)
    }
}
