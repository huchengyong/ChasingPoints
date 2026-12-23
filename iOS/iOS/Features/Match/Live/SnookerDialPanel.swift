import SwiftUI

/// 斯诺克 V2 彩球拨盘：中心按钮跟随目标球，轻点记分；选手按住红球滑选彩球，
/// 裁判在红球后直接看到展开的彩球。对应小程序 `playing.vue` 的 `data-snooker-dial`。
struct SnookerDialPanel: View {
    @ObservedObject var model: LiveMatchModel
    let palette: AppPalette
    let colorScheme: ColorScheme

    private static let stageSpace = "snookerDialStage"

    private enum HubTouch: Equatable {
        case idle, pressing, held
    }

    /// 手势被系统打断时会自动回到 idle，据此收起彩球且不记分。
    @GestureState private var hubTouch = HubTouch.idle

    private var view: SnookerDial.ViewState { model.snookerDialView }

    var body: some View {
        VStack(spacing: 8) {
            status
            alerts
            if model.canRecordSnookerStroke {
                stage
            }
            Text(model.canRecordSnookerStroke ? view.tip : model.snookerV2BallOnLabel)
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
            if model.canRecordSnookerStroke {
                HStack(spacing: 10) {
                    if model.isReferee {
                        visitButton("上手结束", danger: false) { Task { await model.snookerV2NoScore() } }
                    } else {
                        visitButton("换我打", danger: false) { Task { await model.snookerV2NoScore() } }
                            .disabled(!model.canRecordSnookerMiss)
                            .opacity(model.canRecordSnookerMiss ? 1 : 0.4)
                            .accessibilityLabel("对手没进球，换我打")
                    }
                    visitButton(model.isReferee ? "记录犯规" : "我方犯规", danger: true) { model.toggleSnookerFoulEditor() }
                }
            }
            if model.viewerUi.showUndoButton {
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

    /// 两条导轨：外圈细线经过彩球中心，内圈点线贴近中心按钮，弧度 ±80°。
    private func guideArc(radius: Double) -> Path {
        Path { path in
            path.addArc(
                center: CGPoint(x: SnookerDial.center.x, y: SnookerDial.center.y),
                radius: radius,
                startAngle: .degrees(-170),
                endAngle: .degrees(-10),
                clockwise: false
            )
        }
    }

    private var stage: some View {
        ZStack(alignment: .topLeading) {
            guideArc(radius: SnookerDial.radius)
                .stroke(palette.textPrimary.opacity(0.14), lineWidth: 1)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
            guideArc(radius: SnookerDial.radius - 12)
                .stroke(palette.textPrimary.opacity(0.22), style: StrokeStyle(lineWidth: 6, dash: [1, 5]))
                .allowsHitTesting(false)
                .accessibilityHidden(true)
            ForEach(view.balls) { ball in
                ballButton(ball)
                    .position(x: ball.x, y: ball.y)
                    .zIndex(ball.active ? 1 : 0)
            }
            hubButton
                .position(x: SnookerDial.center.x, y: SnookerDial.center.y)
        }
        .frame(width: SnookerDial.stageWidth, height: SnookerDial.stageHeight)
        .coordinateSpace(name: Self.stageSpace)
        .onChange(of: hubTouch) { _, touch in
            if touch == .idle { model.closeSnookerDialColors() }
        }
    }

    /// 按住红球展开彩球，手指滑到彩球上松手记分，在别处松手取消。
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
                    if !model.openSnookerDialColors() {
                        Task { await model.tapSnookerDialHub() }
                    }
                    return
                }
                model.slideSnookerDial(x: drag.location.x, y: drag.location.y)
            }
            .onEnded { _ in
                let value = model.releaseSnookerDial()
                guard value != 0, let ball = SnookerV2.balls.first(where: { $0.value == value }) else { return }
                Task { await model.potSnookerV2Ball(ball) }
            }
    }

    private func ballButton(_ ball: SnookerDial.Ball) -> some View {
        Button {
            Task { await model.tapSnookerDialBall(ball.value) }
        } label: {
            Text(ball.open ? String(ball.value) : "")
                .font(.system(size: 18, weight: .bold))
                .foregroundStyle(Color(hex: ball.ink))
                .frame(width: SnookerDial.ballSize, height: SnookerDial.ballSize)
                .background(Color(hex: ball.paint), in: Circle())
                .overlay { Circle().stroke(ballEdge(ball), lineWidth: 1) }
                .scaleEffect(ball.active ? 1.3 : ball.open ? 1 : 0.44)
                .opacity(ball.hidden ? 0 : 1)
        }
        .buttonStyle(.plain)
        // 不用 .disabled：它会把收起的小彩球调暗；收起时只拦截点击，模型也会忽略。
        .allowsHitTesting(!ball.disabled)
        .accessibilityLabel(ball.accessibilityLabel)
        .accessibilityHidden(ball.hidden || ball.disabled)
    }

    /// 亮色下每颗小球描细边，避免黄、粉球在白底上发虚；暗色下只给黑球描浅边。
    private func ballEdge(_ ball: SnookerDial.Ball) -> Color {
        if colorScheme == .dark {
            return ball.paint == SnookerDial.black ? palette.textPrimary.opacity(0.45) : .clear
        }
        return palette.textPrimary.opacity(0.15)
    }

    /// 中心按钮：点按记目标球，选手按住红球滑选彩球；按住手势同时驱动按下时的外环变粗。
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
        .modifier(SnookerHubFace(hub: hub, pressed: hubTouch == .pressing && !hub.disabled, palette: palette))
        .contentShape(Circle())
        .onTapGesture {
            Task { await model.tapSnookerDialHub() }
        }
        .gesture(holdAndSlide)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(hub.accessibilityLabel)
        .accessibilityAddTraits(hub.disabled ? [] : .isButton)
        .accessibilityAction {
            Task { await model.tapSnookerDialHub() }
        }
        .accessibilityActions {
            if view.canOpenColors {
                Button("选彩球") { model.openSnookerDialColors() }
            }
        }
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
    let pressed: Bool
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
            .background {
                if !hub.neutral {
                    Circle()
                        .stroke(edge.opacity(pressed ? 0.9 : 0.7), lineWidth: pressed ? 4 : 1)
                        .frame(width: size + (pressed ? 14 : 10), height: size + (pressed ? 14 : 10))
                    Circle()
                        .fill(edge.opacity(pressed ? 0.12 : 0.08))
                        .frame(width: size + (pressed ? 32 : 28), height: size + (pressed ? 32 : 28))
                }
            }
            .animation(.easeOut(duration: 0.15), value: pressed)
    }

    private var edge: Color {
        hub.paint == SnookerDial.black ? palette.textPrimary : Color(hex: hub.paint)
    }
}

/// 犯规记录底部弹层：标明犯规方与得分方；低于目标球分值的罚分不可选。
struct SnookerFoulSheet: View {
    @ObservedObject var model: LiveMatchModel
    @Environment(\.colorScheme) private var colorScheme

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }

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
                        Task { await model.submitSnookerV2Foul() }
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
