import SwiftUI

/// 斯诺克 V2 彩球拨盘：中心按钮跟随目标球，轻点记分；选手按住红球滑选彩球，
/// 裁判在红球后直接看到展开的彩边。对应小程序 `playing.vue` 的 `data-snooker-dial`。
struct SnookerDialPanel: View {
    @ObservedObject var model: LiveMatchModel
    let palette: AppPalette
    let colorScheme: ColorScheme

    private static let stageSpace = "snookerDialStage"
    private static let foulSpace = "snookerFoulButton"

    private enum HubTouch: Equatable {
        case idle, pressing, held
    }

    /// 手势被系统打断时会自动回到 idle，据此收起彩边且不记分。
    @GestureState private var hubTouch = HubTouch.idle
    /// 能选彩球时由 `pressAndSlide` 接管整次触摸。
    @GestureState private var isHubPressed = false
    /// 本次按住已触发长按或拖动：松手不再算轻点，彩边被局面推进收起后也不再展开。
    @State private var hubPressHandled = false
    @State private var hubLongPress: Task<Void, Never>?
    @GestureState private var isFoulPressed = false
    /// 本次按住已展开过罚分：松手不再提示，扇面被局面推进收起后也不再展开。
    @State private var foulPressHandled = false
    @State private var foulLongPress: Task<Void, Never>?
    /// 每次在拨盘上记分加一，用来触发轻震。
    @State private var scoreTaps = 0

    private var view: SnookerDial.ViewState { model.snookerDialView }

    var body: some View {
        VStack(spacing: 8) {
            if !view.status.isEmpty {
                status
            }
            alerts
            if model.canRecordSnookerStroke {
                stage
                    .opacity(model.isSnookerFoulFanOpen ? 0.3 : 1)
                    .frame(maxWidth: .infinity)
                    .overlay(alignment: .trailing) {
                        if !model.isReferee { foulControl.offset(y: SnookerDial.sideButtonOffset) }
                    }
                    .animation(.easeOut(duration: 0.15), value: model.isSnookerFoulFanOpen)
                    // 罚分扇面会略微越过舞台底边，盖在提示文字上面。
                    .zIndex(1)
            }
            Text(model.snookerDialTip)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .frame(minHeight: 18)
            if model.canRecordSnookerStroke && model.snookerShotState.freeBallAvailable {
                Button {
                    model.startSnookerV2FreeBall()
                } label: {
                    Text("记录自由球")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(palette.brandStrong)
                        .frame(maxWidth: .infinity)
                        .frame(height: 48)
                        .background(palette.brandTint, in: RoundedRectangle(cornerRadius: 12))
                        .overlay {
                            RoundedRectangle(cornerRadius: 12)
                                .strokeBorder(AppTheme.primary, style: StrokeStyle(lineWidth: 1, dash: [4, 3]))
                        }
                }
                .buttonStyle(.plain)
            }
            if model.canRecordSnookerStroke && model.isReferee {
                HStack(spacing: 10) {
                    visitButton("上手结束", danger: false) {
                        countScoreTap()
                        Task { await model.snookerV2NoScore() }
                    }
                    visitButton("记录犯规", danger: true) { model.toggleSnookerFoulEditor() }
                }
            }
            // 认输滑块出现时，撤销移到底部与它并排。
            if model.viewerUi.showUndoButton && !model.canConcedeSnookerFrame {
                Button {
                    Task { await model.undo() }
                } label: {
                    Label("撤销上一杆", systemImage: "arrow.uturn.backward")
                        .font(.system(size: 15))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.horizontal, 16)
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity)
        .background {
            ZStack {
                palette.card
                if let glow = glowColor {
                    EllipticalGradient(colors: [glow, .clear], center: UnitPoint(x: 0.5, y: 0.52), startRadiusFraction: 0, endRadiusFraction: 0.5)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 14))
        }
        .overlay { RoundedRectangle(cornerRadius: 14).stroke(palette.border) }
        .animation(.easeOut(duration: 0.15), value: view)
    }

    // MARK: - 状态行

    private var status: some View {
        HStack(spacing: 8) {
            if let dot = view.dot {
                Circle()
                    .fill(Color(hex: dot))
                    .frame(width: 12, height: 12)
                    .overlay { Circle().stroke(palette.textPrimary.opacity(colorScheme == .dark ? 0.35 : 0.2), lineWidth: 1) }
                    .accessibilityHidden(true)
            }
            Text(view.status)
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.textPrimary)
        }
        .frame(minHeight: 26)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.updatesFrequently)
    }

    /// 自由球、手中球与连续 Miss 警告以小标签显示在击球方下方。
    @ViewBuilder
    private var alerts: some View {
        let state = model.snookerV2State
        let items: [(String, Bool)] = [
            state.freeBallAvailable ? ("已宣告自由球", false) : nil,
            state.cueBallInHand ? ("母球 D 区手中球", false) : nil,
            state.missWarningActive ? ("连续 Miss 警告", true) : nil,
        ].compactMap { $0 }
        if !items.isEmpty {
            HStack(spacing: 6) {
                ForEach(items, id: \.0) { text, danger in
                    Text(text)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(danger ? palette.danger : palette.brandStrong)
                        .padding(.horizontal, 10)
                        .frame(height: 22)
                        .background(
                            danger ? palette.danger.opacity(0.14) : AppTheme.primary.opacity(0.18),
                            in: Capsule()
                        )
                }
            }
        }
    }

    // MARK: - 拨盘

    private var stage: some View {
        ZStack(alignment: .topLeading) {
            ForEach(view.balls) { ball in
                segmentButton(ball)
            }
            hubButton
                .position(x: SnookerDial.center.x, y: SnookerDial.center.y)
        }
        .frame(width: SnookerDial.stageSize, height: SnookerDial.stageSize)
        .coordinateSpace(name: Self.stageSpace)
        .onChange(of: hubTouch) { _, touch in
            if touch == .idle { model.closeSnookerDialColors() }
        }
        .onChange(of: isHubPressed) { _, pressed in
            guard !pressed else { return }
            hubLongPress?.cancel()
            hubLongPress = nil
            hubPressHandled = false
            model.closeSnookerDialColors()
        }
        // 记分轻震，长按展开稍重，滑到每段彩边再轻震一下。
        .sensoryFeedback(.impact(weight: .light), trigger: scoreTaps)
        .sensoryFeedback(trigger: model.isSnookerDialColorsOpen) { _, open in
            open ? .impact(weight: .medium) : nil
        }
        .sensoryFeedback(trigger: model.snookerDialActiveBall) { _, ball in
            ball == 0 ? nil : .selection
        }
    }

    /// 提交中的点按不会记分，也不震动。
    private func countScoreTap() {
        if !model.isSyncing { scoreTaps += 1 }
    }

    private func countHubTap() {
        if [.pot, .miss].contains(view.hub.action) { countScoreTap() }
    }

    private func tapHub() {
        countHubTap()
        Task { await model.tapSnookerDialHub() }
    }

    /// 长按但不能展开彩边：除了提示先记红球，其余等同轻点，也要震动。
    private func holdHub() {
        if !view.needsRed { countHubTap() }
        Task { await model.holdSnookerDialHub() }
    }

    /// 按住红球展开彩边，手指滑到彩边上松手记分，在别处松手取消。
    private var holdAndSlide: some Gesture {
        LongPressGesture(minimumDuration: 0.35)
            .sequenced(before: DragGesture(minimumDistance: 0, coordinateSpace: .named(Self.stageSpace)))
            .updating($hubTouch) { value, touch, _ in
                switch value {
                case .first: touch = .pressing
                case .second: touch = .held
                }
            }
            .onChanged { value in
                guard case let .second(_, drag) = value else { return }
                guard let drag else {
                    if !model.openSnookerDialColors() { holdHub() }
                    return
                }
                model.slideSnookerDial(x: drag.location.x, y: drag.location.y)
            }
            .onEnded { _ in releaseSlide() }
    }

    /// 能选彩球时一拖就展开，不用等长按。手指一碰到就接管，否则竖向拖动会被页面滚动抢走。
    private var pressAndSlide: some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .named(Self.stageSpace))
            .updating($isHubPressed) { _, pressed, _ in pressed = true }
            .onChanged { drag in
                if hubLongPress == nil {
                    hubLongPress = Task {
                        try? await Task.sleep(for: .seconds(0.35))
                        if !Task.isCancelled { openHubColors() }
                    }
                }
                if Self.isDrag(drag) { openHubColors() }
                model.slideSnookerDial(x: drag.location.x, y: drag.location.y)
            }
            .onEnded { _ in
                hubLongPress?.cancel()
                if hubPressHandled { releaseSlide() } else { tapHub() }
            }
    }

    /// 移动不超过 10pt 视为轻点时的抖动。
    private static func isDrag(_ drag: DragGesture.Value) -> Bool {
        hypot(drag.translation.width, drag.translation.height) > 10
    }

    /// 每次按住只展开一次。
    private func openHubColors() {
        guard !hubPressHandled else { return }
        hubPressHandled = true
        model.openSnookerDialColors()
    }

    private func releaseSlide() {
        let value = model.releaseSnookerDial()
        guard value != 0, let ball = SnookerV2.balls.first(where: { $0.value == value }) else { return }
        countScoreTap()
        Task { await model.potSnookerV2Ball(ball) }
    }

    /// 是否由 `pressAndSlide` 接管；按住期间保持不变，否则会打断正在进行的触摸。
    private var ownsHubTouch: Bool {
        isHubPressed || (view.canOpenColors && hubTouch == .idle)
    }

    private var hubPressed: Bool {
        (hubTouch == .pressing || (isHubPressed && !hubPressHandled)) && !view.hub.disabled
    }

    private func segmentButton(_ ball: SnookerDial.Ball) -> some View {
        let shape = SnookerRingSegment(
            index: ball.value - 2,
            thickness: SnookerDial.ringThickness(hidden: ball.hidden, open: ball.open, active: ball.active, pressed: hubPressed)
        )
        let label = SnookerDial.ballCenter(ball.value)
        return Button {
            countScoreTap()
            Task { await model.tapSnookerDialBall(ball.value) }
        } label: {
            shape
                .fill(Color(hex: ball.paint))
                .overlay {
                    // 暗色卡片上给黑色彩边描浅边。
                    if colorScheme == .dark && ball.paint == SnookerDial.black {
                        shape.stroke(palette.textPrimary.opacity(0.45), lineWidth: 1)
                    }
                }
                .overlay {
                    Text(String(ball.value))
                        .font(.system(size: 17, weight: .bold))
                        .foregroundStyle(Color(hex: ball.ink))
                        .opacity(ball.open ? 1 : 0)
                        .position(x: label.x, y: label.y)
                }
                .contentShape(shape)
                .contentShape(.accessibility, shape)
                .opacity(ball.hidden ? 0 : 1)
        }
        .buttonStyle(.plain)
        // 不用 .disabled：它会把收起的彩边调暗；收起时只拦截点击，模型也会忽略。
        .allowsHitTesting(!ball.disabled)
        .accessibilityLabel(ball.accessibilityLabel)
        .accessibilityHidden(ball.hidden || ball.disabled)
        .animation(.easeOut(duration: 0.15), value: hubPressed)
    }

    /// 中心按钮：点按记目标球，选手按住红球滑选彩球；按住手势同时驱动按下时的彩边变宽。
    private var hubButton: some View {
        let hub = view.hub
        return VStack(spacing: 4) {
            Text(hub.title)
                .font(.system(size: hub.neutral ? 16 : 22, weight: .bold))
            if !hub.sub.isEmpty {
                Text(hub.sub)
                    .font(.system(size: 14, weight: .semibold).monospacedDigit())
            }
        }
        .modifier(SnookerHubFace(hub: hub, palette: palette))
        // 彩边收起时按在彩边上等同按中心按钮。
        .contentShape(Circle().inset(by: view.canOpenColors ? -SnookerDial.ringIdle : 0))
        // 两套手势同一时刻只启用一套：iOS 18 上只靠外层手势屏蔽内层时，拖动后松手仍会多算一次轻点。
        .gesture(TapGesture().onEnded { tapHub() }, including: ownsHubTouch ? .subviews : .all)
        .gesture(holdAndSlide, including: ownsHubTouch ? .subviews : .all)
        .gesture(pressAndSlide, including: ownsHubTouch ? .all : .subviews)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(hub.accessibilityLabel)
        .accessibilityAddTraits(hub.disabled ? [] : .isButton)
        .accessibilityAction {
            tapHub()
        }
        .accessibilityActions {
            if view.canOpenColors {
                Button("选彩球") { model.openSnookerDialColors() }
            }
        }
    }

    // MARK: - 犯规

    /// 红球右侧的犯规按钮：按住向左展开 4～7 分，滑到罚分上松手记录，在别处松手取消。
    private var foulControl: some View {
        ZStack {
            ForEach(SnookerDial.foulPenalties, id: \.self) { value in
                foulSegment(value)
            }
            sideFace("犯规", color: palette.danger, fill: AppTheme.danger.opacity(0.10), border: palette.danger.opacity(0.35))
                .background(palette.card, in: Circle())
                .contentShape(Circle())
                .gesture(pressAndSlideFoul)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("犯规")
                .accessibilityAddTraits(.isButton)
                .accessibilityAction { model.hintSnookerFoul() }
                .accessibilityActions {
                    ForEach(SnookerDial.foulPenalties.filter { $0 >= model.snookerPlayerFoulMinimum }, id: \.self) { value in
                        Button("犯规 \(String(value)) 分") { recordFoul(value) }
                    }
                }
        }
        .frame(width: SnookerDial.foulButtonSize, height: SnookerDial.foulButtonSize)
        .coordinateSpace(name: Self.foulSpace)
        .onChange(of: isFoulPressed) { _, pressed in
            guard !pressed else { return }
            foulLongPress?.cancel()
            foulLongPress = nil
            foulPressHandled = false
            model.closeSnookerFoulFan()
        }
        .sensoryFeedback(trigger: model.isSnookerFoulFanOpen) { _, open in
            open ? .impact(weight: .medium) : nil
        }
        .sensoryFeedback(trigger: model.snookerFoulFanPenalty) { _, value in
            value == 0 ? nil : .selection
        }
        .animation(.easeOut(duration: 0.15), value: model.snookerFoulFanPenalty)
    }

    /// 同红球：一拖就展开罚分，按住不动稍后也展开；轻点只提示用法。
    private var pressAndSlideFoul: some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .named(Self.foulSpace))
            .updating($isFoulPressed) { _, pressed, _ in pressed = true }
            .onChanged { drag in
                if foulLongPress == nil {
                    foulLongPress = Task {
                        try? await Task.sleep(for: .seconds(0.35))
                        if !Task.isCancelled { openFoulFan() }
                    }
                }
                if Self.isDrag(drag) { openFoulFan() }
                let center = SnookerDial.foulButtonSize / 2
                model.slideSnookerFoul(dx: drag.location.x - center, dy: drag.location.y - center)
            }
            .onEnded { drag in
                foulLongPress?.cancel()
                if foulPressHandled {
                    let penalty = model.releaseSnookerFoul()
                    if penalty > 0 { recordFoul(penalty) }
                } else if !Self.isDrag(drag) {
                    model.hintSnookerFoul()
                }
            }
    }

    /// 每次按住只展开一次；上一笔还在提交时先不展开，继续拖动会再试。
    private func openFoulFan() {
        if !foulPressHandled { foulPressHandled = model.openSnookerFoulFan() }
    }

    private func recordFoul(_ penalty: Int) {
        countScoreTap()
        Task { await model.recordSnookerFoul(penalty: penalty) }
    }

    private func foulSegment(_ value: Int) -> some View {
        let open = model.isSnookerFoulFanOpen
        let active = open && model.snookerFoulFanPenalty == value
        let shape = SnookerFoulSegment(
            index: value - 4,
            radius: open ? (active ? SnookerDial.foulActiveRadius : SnookerDial.foulOpenRadius) : SnookerDial.foulButtonSize / 2
        )
        let label = SnookerDial.foulLabelOffset(value)
        return shape
            .fill(palette.card)
            .overlay { shape.fill(active ? palette.danger : AppTheme.danger.opacity(0.2)) }
            .overlay {
                Text(String(value))
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(active ? (colorScheme == .dark ? AppTheme.onPrimary : .white) : palette.danger)
                    .offset(x: label.x, y: label.y)
            }
            .opacity(open ? (value < model.snookerPlayerFoulMinimum ? 0.4 : 1) : 0)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }

    private func sideFace(_ title: String, color: Color, fill: Color, border: Color) -> some View {
        Text(title)
            .font(.system(size: 14, weight: .semibold))
            .foregroundStyle(color)
            .frame(width: SnookerDial.foulButtonSize, height: SnookerDial.foulButtonSize)
            .background(fill, in: Circle())
            .overlay { Circle().stroke(border, lineWidth: 1) }
    }

    private var glowColor: Color? {
        guard let glow = view.glow else { return nil }
        if glow == SnookerDial.black {
            return palette.textPrimary.opacity(colorScheme == .dark ? 0.06 : 0.05)
        }
        return Color(hex: glow, opacity: 0.10)
    }

    private func visitButton(_ title: String, danger: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(danger ? palette.danger : palette.textPrimary)
                .frame(maxWidth: .infinity)
                .frame(height: 52)
                .background(danger ? AppTheme.danger.opacity(0.10) : palette.subtle, in: RoundedRectangle(cornerRadius: 12))
                .overlay {
                    RoundedRectangle(cornerRadius: 12)
                        .stroke(danger ? palette.danger.opacity(0.35) : palette.border)
                }
        }
        .buttonStyle(.plain)
    }
}

/// 中心按钮外观：彩色时外圈留缝 + 同色细环，按住时环变粗；中性色（任选彩球 / 本局结束）无环。
private struct SnookerHubFace: ViewModifier {
    let hub: SnookerDial.Hub
    let palette: AppPalette

    func body(content: Content) -> some View {
        let size = SnookerDial.hubSize
        return content
            .foregroundStyle(hub.neutral ? palette.textPrimary : Color(hex: hub.ink))
            .frame(width: size, height: size)
            .background(hub.neutral ? palette.subtle : Color(hex: hub.paint), in: Circle())
            .overlay {
                if hub.neutral {
                    Circle().stroke(palette.border, lineWidth: 1)
                }
            }
    }
}

/// 贴在中心按钮边框上的一段彩边：占 60°，两侧各留 1° 间隔。
private struct SnookerRingSegment: Shape {
    let index: Int
    var thickness: Double

    var animatableData: Double {
        get { thickness }
        set { thickness = newValue }
    }

    func path(in rect: CGRect) -> Path {
        let center = CGPoint(x: rect.midX, y: rect.midY)
        let inner = SnookerDial.hubSize / 2
        let start = Angle.degrees(Double(index) * SnookerDial.segmentAngle - 89)
        let end = Angle.degrees(Double(index + 1) * SnookerDial.segmentAngle - 91)
        var path = Path()
        path.addArc(center: center, radius: inner + thickness, startAngle: start, endAngle: end, clockwise: false)
        path.addArc(center: center, radius: inner, startAngle: end, endAngle: start, clockwise: true)
        path.closeSubpath()
        return path
    }
}

/// 犯规扇面的一段：占 45°，两侧各留 1° 间隔，圆心是犯规按钮，画出按钮外框之外。
private struct SnookerFoulSegment: Shape {
    let index: Int
    var radius: Double

    var animatableData: Double {
        get { radius }
        set { radius = newValue }
    }

    func path(in rect: CGRect) -> Path {
        let center = CGPoint(x: rect.midX, y: rect.midY)
        // 从正上方起逆时针展开。
        let start = Angle.degrees(-91 - Double(index) * SnookerDial.foulSegmentAngle)
        let end = Angle.degrees(-89 - Double(index + 1) * SnookerDial.foulSegmentAngle)
        var path = Path()
        path.move(to: center)
        path.addArc(center: center, radius: radius, startAngle: start, endAngle: end, clockwise: true)
        path.closeSubpath()
        return path
    }
}

/// 裁判的犯规记录底部弹层：标明犯规方与得分方；低于目标球分值的罚分不可选。
struct SnookerFoulSheet: View {
    @ObservedObject var model: LiveMatchModel
    @Environment(\.colorScheme) private var colorScheme
    /// 每次确认犯规加一，用来触发轻震。
    @State private var scoreTaps = 0

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }

    /// 罚分低于目标球分值时只提示、不记分，也不震动。
    private func submit() {
        if !model.isSyncing && model.snookerFoulPenalty >= model.snookerFoulMinimumPenalty { scoreTaps += 1 }
        Task { await model.submitSnookerV2Foul() }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("\(model.snookerFoulActorLabel)犯规")
                        .font(.system(size: 20, weight: .bold))
                        .foregroundStyle(palette.danger)
                    Text("罚分加给\(model.snookerFoulScorerLabel)")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textSecondary)
                }

                if model.snookerFoulState.ballOn == "color_choice" {
                    field("本杆目标彩球") {
                        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
                            ForEach(model.snookerColorOptions) { ball in
                                sheetChip(ball.label, active: model.snookerFoulBallOnValue == ball.value, ball: ball.value) {
                                    model.selectSnookerFoulBallOnValue(ball.value)
                                }
                            }
                        }
                    }
                }

                field("罚分") {
                    HStack(spacing: 8) {
                        ForEach([4, 5, 6, 7], id: \.self) { value in
                            sheetChip("\(String(value)) 分", active: model.snookerFoulPenalty == value) {
                                model.setSnookerFoulPenalty(value)
                            }
                            .disabled(value < model.snookerFoulMinimumPenalty)
                            .opacity(value < model.snookerFoulMinimumPenalty ? 0.4 : 1)
                        }
                    }
                }

                if model.snookerV2State.redsRemaining > 0 {
                    HStack {
                        Text("犯规时离台红球")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundStyle(palette.textSecondary)
                        Spacer()
                        stepButton("minus", label: "离台红球减 1", disabled: model.snookerFoulRedsRemoved <= 0) {
                            model.adjustSnookerFoulReds(-1)
                        }
                        Text(String(model.snookerFoulRedsRemoved))
                            .font(.system(size: 18, weight: .semibold).monospacedDigit())
                            .foregroundStyle(palette.textPrimary)
                            .frame(minWidth: 32)
                        stepButton("plus", label: "离台红球加 1", disabled: model.snookerFoulRedsRemoved >= model.snookerV2State.redsRemaining) {
                            model.adjustSnookerFoulReds(1)
                        }
                    }
                }

                field("犯规后") {
                    VStack(spacing: 8) {
                        ForEach(model.snookerFoulResolutions, id: \.value) { item in
                            sheetChip(item.label, active: model.snookerFoulResolution == item.value, leading: true) {
                                model.selectSnookerFoulResolution(item.value)
                            }
                        }
                    }
                }

                VStack(spacing: 8) {
                    sheetToggle("Foul and a Miss", isOn: model.snookerFoulAndMiss) { model.toggleSnookerFoulAndMiss() }
                    if model.snookerFoulResolution == "offender_replays_original" && model.snookerFoulAndMiss {
                        sheetToggle("具备整球直线条件", isOn: model.snookerMissSequenceEligible) { model.toggleSnookerMissSequenceEligible() }
                    }
                    if model.snookerFoulResolution == "incoming_plays" {
                        sheetToggle("宣告自由球", isOn: model.snookerFreeBallAwarded) { model.toggleSnookerFreeBallAwarded() }
                    }
                    if model.snookerFoulResolution != "offender_replays_original" {
                        sheetToggle("母球D区手中球", isOn: model.snookerFoulCueBallInHand) { model.toggleSnookerFoulCueBallInHand() }
                    }
                }

                HStack(spacing: 8) {
                    Button {
                        model.closeSnookerFoulEditor()
                    } label: {
                        Text("取消")
                            .font(.system(size: 16, weight: .medium))
                            .foregroundStyle(palette.textPrimary)
                            .frame(maxWidth: .infinity)
                            .frame(height: 48)
                            .background(palette.subtle, in: RoundedRectangle(cornerRadius: 12))
                            .overlay { RoundedRectangle(cornerRadius: 12).stroke(palette.border) }
                    }
                    .buttonStyle(.plain)
                    Button {
                        submit()
                    } label: {
                        Text("确认 · \(model.snookerFoulScorerLabel) +\(String(model.snookerFoulPenalty))")
                            .font(.system(size: 16, weight: .semibold).monospacedDigit())
                            .foregroundStyle(colorScheme == .dark ? AppTheme.onPrimary : .white)
                            .frame(maxWidth: .infinity)
                            .frame(height: 48)
                            .background(palette.danger, in: RoundedRectangle(cornerRadius: 12))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 24)
            .padding(.bottom, 16)
        }
        .background(palette.card)
        .sensoryFeedback(.impact(weight: .light), trigger: scoreTaps)
    }

    private func field<Content: View>(_ label: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(label)
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(palette.textSecondary)
            content()
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(label)
    }

    private func sheetChip(
        _ title: String,
        active: Bool,
        ball: Int = 0,
        leading: Bool = false,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 8) {
                if ball > 0 {
                    Circle()
                        .fill(Color(hex: SnookerDial.paint[ball]))
                        .frame(width: 14, height: 14)
                        .overlay {
                            Circle().stroke(palette.textPrimary.opacity(colorScheme == .dark && ball != 7 ? 0 : 0.3), lineWidth: 1)
                        }
                        .accessibilityHidden(true)
                }
                Text(title)
                    .font(.system(size: 15, weight: active ? .semibold : .regular))
                    .monospacedDigit()
                if leading { Spacer(minLength: 0) }
            }
            .foregroundStyle(palette.textPrimary)
            .padding(.horizontal, 12)
            .frame(maxWidth: .infinity, minHeight: 44)
            .background(active ? palette.brandTint : palette.subtle, in: RoundedRectangle(cornerRadius: 10))
            .overlay {
                RoundedRectangle(cornerRadius: 10)
                    .stroke(active ? AppTheme.primary : palette.border, lineWidth: 1)
            }
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    private func sheetToggle(_ title: String, isOn: Bool, action: @escaping () -> Void) -> some View {
        Toggle(isOn: Binding(get: { isOn }, set: { _ in action() })) {
            Text(title)
                .font(.system(size: 15))
                .foregroundStyle(palette.textPrimary)
        }
        .tint(AppTheme.primary)
        .padding(.horizontal, 12)
        .frame(minHeight: 44)
        .background(palette.subtle, in: RoundedRectangle(cornerRadius: 10))
        .overlay { RoundedRectangle(cornerRadius: 10).stroke(palette.border) }
    }

    private func stepButton(_ symbol: String, label: String, disabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.textPrimary)
                .frame(width: 44, height: 40)
                .background(palette.subtle, in: RoundedRectangle(cornerRadius: 10))
                .overlay { RoundedRectangle(cornerRadius: 10).stroke(palette.border) }
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.4 : 1)
        .accessibilityLabel(label)
    }
}
