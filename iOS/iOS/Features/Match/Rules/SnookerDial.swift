import Foundation

/// 斯诺克 V2 彩球拨盘的纯展示逻辑，逐条对应小程序 `utils/snooker-dial.js`：
/// 中心按钮跟随目标球，轻点为当前击球方记分；红球后外圈彩球展开供直接点选。
/// 坐标以 pt 计，舞台 300×202，中心 (150, 140)，外圈半径 112，彩球 50，中心按钮 104。
enum SnookerDial {
    static let stageWidth: Double = 300
    static let stageHeight: Double = 202
    static let ballSize: Double = 50
    static let hubSize: Double = 104
    static let center = (x: 150.0, y: 140.0)
    static let radius: Double = 112

    static let paint: [UInt32] = [0, 0xD7263D, 0xF2C230, 0x1E8E4E, 0x8B5A2B, 0x1F6FD1, 0xF49AC1, 0x1A1A1A]
    /// 中心按钮上的绿色略深，保证白字 "+3" 对比度 ≥ 4.5:1。
    static let hubPaint: [UInt32] = [0, 0xD7263D, 0xF2C230, 0x1A7F45, 0x8B5A2B, 0x1F6FD1, 0xF49AC1, 0x1A1A1A]
    /// 黄球、粉球用深色字，其余用白字。
    static let ink: [UInt32] = [0, 0xFFFFFF, 0x231C0B, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0x231C0B, 0xFFFFFF]
    static let black: UInt32 = 0x1A1A1A
    private static let angles: [Double] = [-72, -43.2, -14.4, 14.4, 43.2, 72]

    struct Ball: Equatable, Identifiable {
        let value: Int
        let key: String
        let label: String
        /// 红球后的任选彩球阶段：全尺寸、带分值、可点。
        let open: Bool
        let hidden: Bool
        let paint: UInt32
        let ink: UInt32
        /// 球心坐标。
        let x: Double
        let y: Double
        let accessibilityLabel: String

        var id: String { key }
        var disabled: Bool { !open }
    }

    struct Hub: Equatable {
        /// 轻点记分的球值；0 表示中心按钮不可点。
        let value: Int
        let title: String
        let sub: String
        let paint: UInt32
        let ink: UInt32
        let accessibilityLabel: String

        var neutral: Bool { value == 0 }
        var disabled: Bool { value == 0 }
    }

    struct ViewState: Equatable {
        let status: String
        /// 状态行圆点颜色；nil 表示不显示。0xE0AE12 表示任选彩球。
        let dot: UInt32?
        let tip: String
        let hub: Hub
        let balls: [Ball]
        let canMultiRed: Bool
        /// 拨盘背后的光晕颜色；nil 表示无光晕（中心按钮为中性色时）。
        let glow: UInt32?
    }

    static func ballCenter(_ value: Int) -> (x: Double, y: Double) {
        let angle = angles[value - 2] * .pi / 180
        return (center.x + radius * sin(angle), center.y - radius * cos(angle))
    }

    static func view(state: SnookerV2State, strikerLabel: String) -> ViewState {
        let options = SnookerV2.potOptions(state)
        let colourChoice = state.ballOn == "color_choice" && !options.isEmpty
        let target = !colourChoice && options.count == 1 ? options[0].value : 0
        let ended = options.isEmpty
        let who = strikerLabel.isEmpty ? "击球方" : strikerLabel

        let balls = SnookerV2.balls.dropFirst().map { ball in
            let point = ballCenter(ball.value)
            return Ball(
                value: ball.value,
                key: ball.key,
                label: ball.label,
                open: colourChoice,
                hidden: ended,
                paint: paint[ball.value],
                ink: ink[ball.value],
                x: point.x,
                y: point.y,
                accessibilityLabel: "\(ball.label)入袋，\(who)加 \(String(ball.value)) 分"
            )
        }

        let hub: Hub
        if target != 0, let ball = SnookerV2.balls.first(where: { $0.value == target }) {
            let multiRedHint = target == 1 && state.redsRemaining >= 2 ? "；长按记录一杆多颗红球" : ""
            hub = Hub(
                value: target,
                title: ball.label,
                sub: "+\(String(target))",
                paint: hubPaint[target],
                ink: ink[target],
                accessibilityLabel: "\(ball.label)入袋，\(who)加 \(String(target)) 分\(multiRedHint)"
            )
        } else {
            let title = colourChoice ? "任选彩球" : (state.phase == "ended" || state.status == 2 ? "本局结束" : "等待同步")
            hub = Hub(
                value: 0,
                title: title,
                sub: "",
                paint: 0,
                ink: 0,
                accessibilityLabel: colourChoice ? "红球后任选彩球，轻点外圈彩球记分" : title
            )
        }

        let tip: String
        if target == 1 {
            tip = state.redsRemaining >= 2 ? "轻点红球 +1 · 长按一杆多颗" : "轻点红球 +1"
        } else if colourChoice {
            tip = "轻点进袋的彩球"
        } else if target != 0 {
            tip = "轻点记分"
        } else {
            tip = ""
        }

        return ViewState(
            status: ended ? hub.title : "\(who)击球",
            dot: ended ? nil : (colourChoice ? 0xE0AE12 : paint[target]),
            tip: tip,
            hub: hub,
            balls: balls,
            canMultiRed: target == 1 && state.redsRemaining >= 2,
            glow: target != 0 ? hubPaint[target] : nil
        )
    }
}
