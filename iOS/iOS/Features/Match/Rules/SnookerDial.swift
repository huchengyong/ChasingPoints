import Foundation

/// 斯诺克 V2 彩球拨盘的纯展示逻辑，逐条对应小程序 `utils/snooker-dial.js`：
/// 中心按钮跟随目标球。裁判逐杆记录，红球后外圈彩球直接展开；
/// 选手单向给对手记分，轻点红球 +1，随时可按住红球展开彩球，
/// 滑到彩球上松手记分，在别处松手回到红球。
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
        /// 彩球展开：全尺寸、带分值、可点。
        let open: Bool
        /// 滑选时手指正停在这颗彩球上。
        let active: Bool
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

    /// 轻点中心按钮的结果：记目标球、收起彩球、记彩球没进，或不可点。
    enum HubAction: Equatable {
        case pot, close, miss, none
    }

    struct Hub: Equatable {
        /// 轻点记分的球值；0 表示中性按钮。
        let value: Int
        let action: HubAction
        let title: String
        let sub: String
        let paint: UInt32
        let ink: UInt32
        let accessibilityLabel: String

        var neutral: Bool { value == 0 }
        var disabled: Bool { action == .none }
    }

    struct ViewState: Equatable {
        let status: String
        /// 状态行圆点颜色；nil 表示不显示。0xE0AE12 表示任选彩球。
        let dot: UInt32?
        let tip: String
        /// 长按中心按钮可展开彩球。
        let canOpenColors: Bool
        let hub: Hub
        let balls: [Ball]
        /// 拨盘背后的光晕颜色；nil 表示无光晕（中心按钮为中性色时）。
        let glow: UInt32?
    }

    static func ballCenter(_ value: Int) -> (x: Double, y: Double) {
        let angle = angles[value - 2] * .pi / 180
        return (center.x + radius * sin(angle), center.y - radius * cos(angle))
    }

    /// 滑选时手指离中心多远才算选中彩球：越过中心按钮即可，滑过头也算，太远视为取消。
    private static let pickDistance: ClosedRange<Double> = 65...170

    /// 滑选：手指位置（舞台坐标）对应的彩球分值，不在任何彩球方向上时返回 0。
    static func pickBall(x: Double, y: Double) -> Int {
        let dx = x - center.x
        let dy = center.y - y
        let angle = atan2(dx, dy) * 180 / .pi
        guard pickDistance.contains(hypot(dx, dy)), abs(angle) <= 90,
              let nearest = angles.indices.min(by: { abs(angles[$0] - angle) < abs(angles[$1] - angle) })
        else { return 0 }
        return nearest + 2
    }

    /// - Parameters:
    ///   - strikerLabel: 得分方文案（对手 / 选手1 / 选手2）。
    ///   - oneWay: 选手视角，只给对手记分，不要求逐杆记录。
    ///   - colorsOpen: 选手视角下是否正按住红球展开彩球。
    ///   - activeBall: 滑选时手指所在的彩球分值，0 表示不在彩球上。
    static func view(
        state: SnookerV2State,
        strikerLabel: String,
        oneWay: Bool = false,
        colorsOpen: Bool = false,
        activeBall: Int = 0
    ) -> ViewState {
        let options = SnookerV2.potOptions(state)
        // 选手视角下，台面还有红球时中心按钮始终是红球，不论上一杆记了什么。
        let redStaysOn = oneWay && !options.isEmpty && state.redsRemaining > 0
            && ["red", "color_choice"].contains(state.ballOn)
        let colourChoice = redStaysOn ? colorsOpen : state.ballOn == "color_choice" && !options.isEmpty
        let sliding = redStaysOn && colourChoice
        let target = colourChoice ? (sliding ? activeBall : 0) : redStaysOn ? 1 : options.count == 1 ? options[0].value : 0
        let ended = options.isEmpty
        let who = strikerLabel.isEmpty ? "击球方" : strikerLabel

        let balls = SnookerV2.balls.dropFirst().map { ball in
            let point = ballCenter(ball.value)
            return Ball(
                value: ball.value,
                key: ball.key,
                label: ball.label,
                open: colourChoice,
                active: sliding && ball.value == activeBall,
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
            hub = Hub(
                value: target,
                action: .pot,
                title: ball.label,
                sub: "+\(String(target))",
                paint: hubPaint[target],
                ink: ink[target],
                accessibilityLabel: "\(ball.label)入袋，\(who)加 \(String(target)) 分"
            )
        } else if oneWay && colourChoice {
            // 展开后的中心按钮：按住滑选时表示松手取消；最后一颗红球之后表示彩球没进。
            hub = Hub(
                value: 0,
                action: redStaysOn ? .close : .miss,
                title: redStaysOn ? "取消" : "没进",
                sub: "",
                paint: 0,
                ink: 0,
                accessibilityLabel: redStaysOn ? "收起彩球" : "\(who)彩球没进，换我打"
            )
        } else {
            let title = colourChoice ? "任选彩球" : (state.phase == "ended" || state.status == 2 ? "本局结束" : "等待同步")
            hub = Hub(
                value: 0,
                action: .none,
                title: title,
                sub: "",
                paint: 0,
                ink: 0,
                accessibilityLabel: colourChoice ? "红球后任选彩球，轻点外圈彩球记分" : title
            )
        }

        let tip: String
        if sliding {
            tip = "滑到彩球上松手记分"
        } else if redStaysOn {
            tip = "轻点红球 +1，长按选彩球"
        } else if target == 1 {
            tip = "轻点红球 +1"
        } else if colourChoice {
            tip = "轻点进袋的彩球"
        } else if target != 0 {
            tip = "轻点记分"
        } else {
            tip = ""
        }

        return ViewState(
            status: ended ? hub.title : (oneWay ? "给\(who)记分" : "\(who)击球"),
            dot: ended ? nil : (colourChoice && target == 0 ? 0xE0AE12 : paint[target]),
            tip: tip,
            canOpenColors: redStaysOn && !colourChoice,
            hub: hub,
            balls: balls,
            glow: target != 0 ? hubPaint[target] : nil
        )
    }
}
