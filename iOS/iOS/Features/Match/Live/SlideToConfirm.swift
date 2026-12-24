import SwiftUI

/// 逐条对应小程序 `utils/slide-to-confirm.js`：从左端滑块拖到轨道终点并松手才算完成。
enum SlideToConfirm {
    static let completeRatio = 0.98

    static func progress(deltaX: CGFloat, maxTrack: CGFloat) -> Double {
        guard deltaX.isFinite, maxTrack.isFinite, maxTrack > 0 else { return 0 }
        let clamped = min(max(deltaX, 0), maxTrack)
        return Double(clamped / maxTrack)
    }

    /// 允许 1–2px 误差。
    static func isComplete(deltaX: CGFloat, maxTrack: CGFloat) -> Bool {
        progress(deltaX: deltaX, maxTrack: maxTrack) >= completeRatio
    }

    static func shouldCommitOnRelease(deltaX: CGFloat, maxTrack: CGFloat) -> Bool {
        isComplete(deltaX: deltaX, maxTrack: maxTrack)
    }
}

/// 滑动确认控件；VoiceOver 下整块作为按钮，双击即完成确认。
struct SlideToConfirmView: View {
    /// 认输不是主操作，用中性色与金色的结束滑块区分：轨道是凹槽，滑块像一颗有高光的球嵌在里面；按住滑块时轻震一下，滑到底时再震一下提示松手即生效。
    enum Style {
        case finish, concede
    }

    let label: String
    let accessibilityLabelText: String
    var isEnabled = true
    var style = Style.finish
    let onCommit: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @State private var dragOffset: CGFloat = 0
    @GestureState private var isPressed = false

    private var trackHeight: CGFloat { style == .concede ? 56 : 52 }
    private var thumbInset: CGFloat { style == .concede ? 4 : 0 }
    private var thumbSize: CGFloat { trackHeight - thumbInset * 2 }

    var body: some View {
        let palette = AppTheme.palette(for: colorScheme)

        GeometryReader { proxy in
            let maxTrack = max(0, proxy.size.width - thumbSize - thumbInset * 2)
            let progress = SlideToConfirm.progress(deltaX: dragOffset, maxTrack: maxTrack)
            ZStack(alignment: .leading) {
                track
                Capsule().stroke(palette.border)
                Text(label)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.textSecondary)
                    .frame(maxWidth: .infinity)
                    .padding(.leading, thumbSize)
                    .opacity(style == .concede ? 1 - progress : 1)
                thumb
                    .frame(width: thumbSize, height: thumbSize)
                    .overlay {
                        Image(systemName: "arrow.right")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(style == .concede && colorScheme == .light ? Color.white : AppTheme.onPrimary)
                    }
                    .offset(x: thumbInset + min(max(dragOffset, 0), maxTrack))
                    .gesture(
                        // 距离取 0：手指按下还没移动就算按住。
                        DragGesture(minimumDistance: 0)
                            .updating($isPressed) { _, pressed, _ in pressed = isEnabled }
                            .onChanged { value in
                                guard isEnabled else { return }
                                dragOffset = min(max(value.translation.width, 0), maxTrack)
                            }
                            .onEnded { _ in
                                guard isEnabled else { return }
                                if SlideToConfirm.shouldCommitOnRelease(deltaX: dragOffset, maxTrack: maxTrack) {
                                    onCommit()
                                }
                                withAnimation(.easeOut(duration: 0.18)) { dragOffset = 0 }
                            }
                    )
            }
            .sensoryFeedback(trigger: progress >= SlideToConfirm.completeRatio) { _, atEnd in
                style == .concede && atEnd ? .impact(weight: .medium) : nil
            }
            .sensoryFeedback(trigger: isPressed) { _, pressed in
                style == .concede && pressed ? .impact(weight: .light) : nil
            }
        }
        .frame(height: trackHeight)
        .opacity(isEnabled ? 1 : 0.5)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibilityLabelText)
        .accessibilityAddTraits(.isButton)
        .accessibilityAction {
            guard isEnabled else { return }
            onCommit()
        }
    }

    @ViewBuilder
    private var track: some View {
        if style == .concede {
            let dark = colorScheme == .dark
            Capsule()
                .fill(
                    LinearGradient(
                        colors: dark ? [Color(hex: 0x0B0804), Color(hex: 0x221B0E)] : [Color(hex: 0xE8DFC8), Color(hex: 0xF8F4EA)],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    .shadow(.inner(color: dark ? .black.opacity(0.6) : Color(hex: 0x231C0B, opacity: 0.16), radius: 3, y: 3))
                    .shadow(.drop(color: dark ? Color(hex: 0xFFF7E1, opacity: 0.08) : .white.opacity(0.9), radius: 0, y: 1))
                )
        } else {
            Capsule().fill(AppTheme.palette(for: colorScheme).subtle)
        }
    }

    @ViewBuilder
    private var thumb: some View {
        if style == .concede {
            let dark = colorScheme == .dark
            Circle()
                .fill(
                    RadialGradient(
                        stops: dark
                            ? [.init(color: .white, location: 0), .init(color: Color(hex: 0xF6EBCB), location: 0.46), .init(color: Color(hex: 0xCDB982), location: 1)]
                            : [.init(color: Color(hex: 0x75633B), location: 0), .init(color: Color(hex: 0x3A2E14), location: 0.44), .init(color: Color(hex: 0x171106), location: 1)],
                        center: UnitPoint(x: 0.36, y: 0.22),
                        startRadius: 0,
                        endRadius: thumbSize
                    )
                    .shadow(.inner(color: dark ? .white.opacity(0.9) : Color(hex: 0xFFF7E1, opacity: 0.42), radius: 1, y: 1.5))
                    .shadow(.inner(color: dark ? Color(hex: 0x6E561C, opacity: 0.38) : .black.opacity(0.42), radius: 2.5, y: -3))
                    .shadow(.drop(color: dark ? .black.opacity(0.6) : Color(hex: 0x231C0B, opacity: 0.36), radius: 2.5, y: 2))
                )
        } else {
            Circle().fill(AppTheme.primary)
        }
    }
}
