import Foundation

/// 斯诺克 V2 彩球拨盘的纯展示逻辑，逐条对应小程序 `utils/snooker-dial.js`：
/// 中心按钮跟随目标球。裁判逐杆记录，红球后外圈彩边直接展开；
/// 选手单向给对手记分，轻点红球 +1，记过红球后可按住红球展开彩边，
/// 滑到彩边上松手记分，在别处松手回到红球。
/// 六种彩球是贴在中心按钮边框上的彩边，从正上方起顺时针各占 60°：黄、绿、咖啡、蓝、粉、黑。
/// 彩边只在能选彩球时出现，其余时候隐藏。
/// 坐标以 pt 计，舞台 224×224，中心 (112, 112)，中心按钮 112。
enum SnookerDial {
    static let stageSize: Double = 224
    static let hubSize: Double = 112
    static let center = (x: 112.0, y: 112.0)
    static let segmentAngle: Double = 60
    /// 彩边宽度：平时、按下、展开、滑到。
    static let ringIdle: Double = 6
    static let ringPressed: Double = 13
    static let ringOpen: Double = 46
    static let ringActive: Double = 54

    static let paint: [UInt32] = [0, 0xD7263D, 0xF2C230, 0x1E8E4E, 0x8B5A2B, 0x1F6FD1, 0xF49AC1, 0x1A1A1A]
    /// 中心按钮上的绿色略深，保证白字 "+3" 对比度 ≥ 4.5:1。
    static let hubPaint: [UInt32] = [0, 0xD7263D, 0xF2C230, 0x1A7F45, 0x8B5A2B, 0x1F6FD1, 0xF49AC1, 0x1A1A1A]
    /// 黄球、粉球用深色字，其余用白字。
    static let ink: [UInt32] = [0, 0xFFFFFF, 0x231C0B, 0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0x231C0B, 0xFFFFFF]
    static let black: UInt32 = 0x1A1A1A

    struct Ball: Equatable, Identifiable {
        let value: Int
        let key: String
        let label: String
        /// 彩边展开：带分值、可点。
        let open: Bool
        /// 滑选时手指正停在这段彩边上。
        let active: Bool
        let hidden: Bool
        let paint: UInt32
        let ink: UInt32
        let accessibilityLabel: String

        var id: String { key }
        var disabled: Bool { !open }
    }

    /// 轻点中心按钮的结果：记目标球、收起彩边、记彩球没进，或不可点。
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
        /// 长按中心按钮可展开彩边。
        let canOpenColors: Bool
        /// 台面还有红球且还没记红球：先记红球才能选彩球。
        let needsRed: Bool
        /// 彩边已展开。
        let open: Bool
        let hub: Hub
        let balls: [Ball]
        /// 拨盘背后的光晕颜色；nil 表示无光晕（中心按钮为中性色时）。
        let glow: UInt32?
    }

    /// 彩边展开时分值文字的中心点。
    static func ballCenter(_ value: Int) -> (x: Double, y: Double) {
        let angle = (Double(value - 2) + 0.5) * segmentAngle * .pi / 180
        let radius = hubSize / 2 + ringOpen / 2
        return (center.x + radius * sin(angle), center.y - radius * cos(angle))
    }

    static func ringThickness(hidden: Bool = false, open: Bool, active: Bool, pressed: Bool) -> Double {
        if hidden { return 0 }
        if active { return ringActive }
        if open { return ringOpen }
        return pressed ? ringPressed : ringIdle
    }

    // MARK: - 单杆

    struct BreakBall: Equatable, Identifiable {
        let id: String
        let count: Int
        let paint: UInt32
        let ink: UInt32
    }

    /// 单杆的彩球展示：红球阶段一行、清彩一行，没有入袋的行不出现。
    static func breakRows(_ balls: [SnookerBreakBall]) -> [[BreakBall]] {
        [false, true].map { clearance in
            balls.filter { ($0.clearance ?? false) == clearance && $0.count > 0 && (1...7).contains($0.value) }
                .map { ball in
                    BreakBall(
                        id: "\(clearance ? "clearance" : "reds")-\(ball.value)",
                        count: ball.count,
                        paint: paint[ball.value],
                        ink: ink[ball.value]
                    )
                }
        }
        .filter { !$0.isEmpty }
    }

    // MARK: - 犯规扇面

    /// 以犯规按钮为圆心，向左展开半圈，从上到下各占 45°：4、5、6、7 分。
    static let foulPenalties = [4, 5, 6, 7]
    static let foulSegmentAngle: Double = 45
    static let foulButtonSize: Double = 52
    /// 两侧圆按钮与中心按钮底部对齐，圆心低于舞台中心的距离。
    static let sideButtonOffset: Double = (hubSize - foulButtonSize) / 2
    static let foulOpenRadius: Double = 86
    static let foulActiveRadius: Double = 95

    /// 滑选罚分：坐标以犯规按钮圆心为原点。在按钮上、按钮右侧、离得太远或低于最低罚分时返回 0。
    static func pickFoulPenalty(dx: Double, dy: Double, minimum: Int = 4) -> Int {
        let distance = hypot(dx, dy)
        guard distance > foulButtonSize / 2, distance <= pickMaxDistance else { return 0 }
        let angle = atan2(-dx, -dy) * 180 / .pi
        guard angle >= 0 else { return 0 }
        let value = foulPenalties[min(3, Int(angle / foulSegmentAngle))]
        return value >= minimum ? value : 0
    }

    /// 罚分文字中心点，相对犯规按钮圆心。
    static func foulLabelOffset(_ value: Int) -> (x: Double, y: Double) {
        let angle = (Double(value - 4) + 0.5) * foulSegmentAngle * .pi / 180
        let radius = (foulButtonSize / 2 + foulOpenRadius) / 2 + 3
        return (-radius * sin(angle), -radius * cos(angle))
    }

    /// 滑选时手指越过中心按钮边缘即选中，滑过头也算，太远视为取消。
    private static let pickMaxDistance: Double = 170

    /// 滑选：手指位置（舞台坐标）对应的彩球分值，在中心按钮上或离得太远时返回 0。
    static func pickBall(x: Double, y: Double) -> Int {
        let dx = x - center.x
        let dy = center.y - y
        let distance = hypot(dx, dy)
        guard distance > hubSize / 2, distance <= pickMaxDistance else { return 0 }
        let angle = (atan2(dx, dy) * 180 / .pi + 360).truncatingRemainder(dividingBy: 360)
        return Int(angle / segmentAngle) + 2
    }

    /// - Parameters:
    ///   - strikerLabel: 得分方文案（对手 / 选手1 / 选手2）。
    ///   - oneWay: 选手视角，只给对手记分，不要求逐杆记录。
    ///   - waiting: 选手视角，等对手记完最后一颗红球后的彩球，中心按钮不可点。
    ///   - colorsOpen: 选手视角下是否正按住红球展开彩边。
    ///   - activeBall: 滑选时手指所在的彩球分值，0 表示不在彩边上。
    static func view(
        state: SnookerV2State,
        strikerLabel: String,
        oneWay: Bool = false,
        waiting: Bool = false,
        colorsOpen: Bool = false,
        activeBall: Int = 0
    ) -> ViewState {
        let options = SnookerV2.potOptions(state)
        // 选手视角下，台面还有红球时中心按钮始终是红球，不论上一杆记了什么。
        let redStaysOn = oneWay && !options.isEmpty && state.redsRemaining > 0
            && ["red", "color_choice"].contains(state.ballOn)
        let needsRed = redStaysOn && state.ballOn == "red"
        let colourChoice = redStaysOn ? colorsOpen && !needsRed : state.ballOn == "color_choice" && !options.isEmpty
        let sliding = redStaysOn && colourChoice
        let target = waiting ? 0 : colourChoice ? (sliding ? activeBall : 0) : redStaysOn ? 1 : options.count == 1 ? options[0].value : 0
        let ended = options.isEmpty
        let canOpenColors = redStaysOn && !needsRed && !colourChoice
        let who = strikerLabel.isEmpty ? "击球方" : strikerLabel

        let balls = SnookerV2.balls.dropFirst().map { ball in
            Ball(
                value: ball.value,
                key: ball.key,
                label: ball.label,
                open: colourChoice,
                active: sliding && ball.value == activeBall,
                hidden: !colourChoice && !canOpenColors,
                paint: paint[ball.value],
                ink: ink[ball.value],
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
                accessibilityLabel: redStaysOn ? "收起彩边" : "彩球没进"
            )
        } else {
            let title = waiting ? "等待中" : colourChoice ? "任选彩球" : (state.phase == "ended" || state.status == 2 ? "本局结束" : "等待同步")
            hub = Hub(
                value: 0,
                action: .none,
                title: title,
                sub: "",
                paint: 0,
                ink: 0,
                accessibilityLabel: colourChoice ? "红球后任选彩球，轻点外圈彩边记分" : title
            )
        }

        let tip: String
        if waiting {
            tip = "等对手记完彩球"
        } else if sliding {
            tip = "滑到彩边上松手记分"
        } else if redStaysOn && !needsRed {
            tip = "轻点红球 +1，按住滑选彩球"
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
            // 选手两端界面相同，点按一律给对方加分，不标轮到谁。
            status: ended ? hub.title : (oneWay ? "" : "\(who)击球"),
            dot: ended || oneWay ? nil : (colourChoice && target == 0 ? 0xE0AE12 : paint[target]),
            tip: tip,
            canOpenColors: canOpenColors,
            needsRed: needsRed,
            open: colourChoice,
            hub: hub,
            balls: balls,
            glow: target != 0 ? hubPaint[target] : nil
        )
    }
}
