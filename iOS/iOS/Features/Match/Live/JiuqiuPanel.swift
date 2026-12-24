import SwiftUI

/// 九球追分记分区，点一下记一次。选手视角中心是 9 号球（普胜），左右半环是小金和大金，都记到对手；
/// 右下角的犯规记到我方。裁判视角两位选手并排，各自一列。
/// 对应小程序 `playing.vue` 的 `data-nine-panel` 与 Android `JiuqiuPanel`。
struct JiuqiuPanel: View {
    @ObservedObject var model: LiveMatchModel
    let palette: AppPalette

    /// 每次记分加一，用来触发轻震。
    @State private var scoreTaps = 0

    fileprivate static let ringSize: CGFloat = 216
    fileprivate static let hubSize: CGFloat = 117
    /// 中心球与半环之间的缝。
    fileprivate static let hubGap: CGFloat = 5
    private static let foulSize: CGFloat = 66
    /// 圆环与犯规按钮互不重叠所需的宽度；更窄的屏幕整体缩小。
    private static let dialWidth: CGFloat = 327

    /// 9 号球的黄、小金浅金、大金深金；亮暗主题同色，文字固定用 `AppTheme.onPrimary`。
    static func paint(_ type: String) -> Color {
        switch type {
        case "small_gold": Color(hex: 0xF8E6A8)
        case "big_gold": AppTheme.primary
        default: Color(hex: 0xF2C230)
        }
    }

    var body: some View {
        VStack(spacing: 8) {
            if model.isReferee {
                refereeColumns
            } else {
                playerDial
            }
            if model.viewerUi.showUndoButton {
                undoButton
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14))
        .overlay { RoundedRectangle(cornerRadius: 14).stroke(palette.border) }
        .sensoryFeedback(.impact(weight: .light), trigger: scoreTaps)
    }

    /// 提交中的点按不会记分，也不震动。
    private func record(_ action: @escaping () async -> Void) {
        guard !model.isSyncing else { return }
        scoreTaps += 1
        Task { await action() }
    }

    private func recordWin(_ option: ScoringActionOption, winner: Int) {
        record { await model.addRoundWin(winType: option.type, score: option.score, winnerActor: winner) }
    }

    // MARK: - 选手视角

    private var playerDial: some View {
        GeometryReader { proxy in
            ZStack(alignment: .bottomTrailing) {
                ring.frame(maxWidth: .infinity)
                playerFoulButton
            }
            .overlay(alignment: .topLeading) {
                Text("记到对手")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
            }
            .frame(width: max(proxy.size.width, Self.dialWidth))
            .scaleEffect(min(proxy.size.width / Self.dialWidth, 1), anchor: .topLeading)
        }
        .frame(height: Self.ringSize)
    }

    private var ring: some View {
        ZStack {
            ForEach(model.jiuqiuWinOptions, id: \.type) { option in
                switch option.type {
                case "normal": hubButton(option)
                default: halfButton(option, isLeft: option.type == "small_gold")
                }
            }
        }
        .frame(width: Self.ringSize, height: Self.ringSize)
    }

    private func halfButton(_ option: ScoringActionOption, isLeft: Bool) -> some View {
        let shape = JiuqiuHalfRing(isLeft: isLeft)
        // 文字落在半环最宽处的正中。
        let labelOffset = (Self.ringSize + Self.hubSize) / 4 + Self.hubGap / 2
        return Button {
            recordWin(option, winner: 2)
        } label: {
            shape
                .fill(Self.paint(option.type))
                .overlay {
                    winLabel(option, size: 16)
                        .offset(x: isLeft ? -labelOffset : labelOffset)
                }
                .contentShape(shape)
                .contentShape(.accessibility, shape)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(option.accessibilityLabel)
    }

    /// 白色球面加黄色环带的 9 号球。
    private func hubButton(_ option: ScoringActionOption) -> some View {
        Button {
            recordWin(option, winner: 2)
        } label: {
            winLabel(option, size: 22)
                .frame(width: Self.hubSize, height: 71)
                .background(Self.paint(option.type))
                .frame(width: Self.hubSize, height: Self.hubSize)
                .background(Color(hex: 0xFFFDF6))
                .clipShape(Circle())
                .overlay { Circle().stroke(Color(hex: 0xE0C878), lineWidth: 1) }
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(option.accessibilityLabel)
    }

    private func winLabel(_ option: ScoringActionOption, size: CGFloat) -> some View {
        VStack(spacing: 1) {
            Text(option.title)
            Text(option.desc)
        }
        .font(.system(size: size, weight: .bold))
        .foregroundStyle(AppTheme.onPrimary)
    }

    private var playerFoulButton: some View {
        Button {
            record { await model.foul(actor: 2) }
        } label: {
            VStack(spacing: 1) {
                Text("对手犯规")
                Text("我方 +1")
            }
            .font(.system(size: 12, weight: .bold))
            .foregroundStyle(palette.danger)
            .frame(width: Self.foulSize, height: Self.foulSize)
            .background(AppTheme.danger.opacity(0.10), in: Circle())
            .overlay { Circle().stroke(palette.danger.opacity(0.35), lineWidth: 1) }
            .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("对手犯规，我方加 1 分")
    }

    // MARK: - 裁判视角

    private var refereeColumns: some View {
        HStack(alignment: .top, spacing: 10) {
            ForEach(model.refereeJiuqiuGroups) { group in
                VStack(spacing: 8) {
                    Text(group.label)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(palette.textPrimary)
                    winTile(group.options[0], winner: group.actor, layout: AnyLayout(HStackLayout(spacing: 6)))
                    HStack(spacing: 8) {
                        ForEach(group.options.dropFirst(), id: \.type) { option in
                            winTile(option, winner: group.actor, layout: AnyLayout(VStackLayout(spacing: 1)))
                        }
                    }
                    Button {
                        record { await model.foul(actor: group.actor) }
                    } label: {
                        tile(AppTheme.danger.opacity(0.10), border: palette.danger.opacity(0.35)) {
                            Text("犯规 · 对方 +1")
                                .foregroundStyle(palette.danger)
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("\(group.label)犯规，\(group.foulScoringLabel)加 1 分")
                }
                .frame(maxWidth: .infinity)
            }
        }
    }

    private func winTile(_ option: ScoringActionOption, winner: Int, layout: AnyLayout) -> some View {
        Button {
            recordWin(option, winner: winner)
        } label: {
            tile(Self.paint(option.type)) {
                layout {
                    Text(option.title)
                    Text(option.desc)
                }
                .foregroundStyle(AppTheme.onPrimary)
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(option.accessibilityLabel)
    }

    private func tile<Content: View>(
        _ fill: Color,
        border: Color = .clear,
        @ViewBuilder content: () -> Content
    ) -> some View {
        content()
            .font(.system(size: 15, weight: .bold))
            .lineLimit(1)
            .minimumScaleFactor(0.8)
            .frame(maxWidth: .infinity)
            .frame(height: 58)
            .background(fill, in: RoundedRectangle(cornerRadius: 12))
            .overlay { RoundedRectangle(cornerRadius: 12).stroke(border) }
            .contentShape(Rectangle())
    }

    // MARK: - 撤销

    private var undoButton: some View {
        Button {
            Task { await model.undo() }
        } label: {
            Label("撤销上一次", systemImage: "arrow.uturn.backward")
                .font(.system(size: 15))
                .foregroundStyle(palette.textSecondary)
                .padding(.horizontal, 16)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        // 还没有记分时占住位置，记分后卡片高度不变。
        .opacity(model.hasJiuqiuScore ? 1 : 0)
        .disabled(!model.hasJiuqiuScore)
        .accessibilityHidden(!model.hasJiuqiuScore)
    }
}

/// 一侧的半环，与另一侧之间留 4pt 的直缝。
private struct JiuqiuHalfRing: Shape {
    let isLeft: Bool

    func path(in rect: CGRect) -> Path {
        let center = CGPoint(x: rect.midX, y: rect.midY)
        let outer = rect.width / 2
        let inner = JiuqiuPanel.hubSize / 2 + JiuqiuPanel.hubGap
        // 内外两段弧的端点都离中线 2pt。
        let outerTrim = Angle(radians: asin(2 / outer))
        let innerTrim = Angle(radians: asin(2 / inner))
        let start = Angle.degrees(isLeft ? 90 : -90)
        let end = start + .degrees(180)
        var path = Path()
        path.addArc(center: center, radius: outer, startAngle: start + outerTrim, endAngle: end - outerTrim, clockwise: false)
        path.addArc(center: center, radius: inner, startAngle: end - innerTrim, endAngle: start + innerTrim, clockwise: true)
        path.closeSubpath()
        return path
    }
}
