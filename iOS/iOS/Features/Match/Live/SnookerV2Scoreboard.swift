import SwiftUI

/// 斯诺克 V2 选手视角记分牌：顶部局数 / 局分 / 同步状态，头像和昵称在上，本局大比分居中；
/// 当前击球方用金色短条标出，本杆进的球画在其下方，底部是台面剩余分数与剩余红球。
/// 九球追分共用同一张记分牌：左上角是分差，大比分是整场总分，下方是最近一次得分。
/// 中式八球与美式九球也用它：左上角是第几局，中间是赛制，大比分是赢下的局数，下方是上一局的胜法。
/// 对应小程序 `playing.vue` 的 `snooker-board` 与 Android `SnookerV2Scoreboard`。
struct SnookerV2Scoreboard<FinishPanel: View>: View {
    @ObservedObject var model: LiveMatchModel
    let palette: AppPalette
    @ViewBuilder let finishPanel: () -> FinishPanel

    private static var breakBallSize: CGFloat { 18 }
    private static var breakRowSpacing: CGFloat { 3 }
    private static var syncedDot: Color { Color(hex: 0x18B05B) }

    var body: some View {
        let side = model.snookerV2StrikerSide
        let isSnooker = model.isSnookerV2Layout
        VStack(spacing: 0) {
            topRow

            HStack(spacing: 0) {
                name(
                    model.myInfo.nickname.isEmpty ? "我" : model.myInfo.nickname,
                    info: model.myInfo,
                    tag: model.viewerUi.leftIdentity,
                    mine: !model.isReferee && !model.isSpectator,
                    active: !isSnooker || side == 0
                )
                Spacer().frame(width: 28)
                name(
                    model.opponentInfo.nickname.isEmpty ? "对手" : model.opponentInfo.nickname,
                    info: model.opponentInfo,
                    tag: model.viewerUi.rightIdentity,
                    mine: false,
                    active: !isSnooker || side == 1
                )
            }
            .padding(.top, 14)

            HStack(spacing: 0) {
                bigScore(
                    isSnooker ? model.currentFrameMyScore : model.myScore,
                    label: isSnooker ? "\(model.viewerUi.leftIdentity) 本局" : model.viewerUi.leftIdentity,
                    active: !isSnooker || side == 0
                )
                Text(":")
                    .font(.system(size: 30, weight: .medium))
                    .foregroundStyle(palette.textMuted)
                    .frame(width: 28)
                    .padding(.bottom, 6)
                    .accessibilityHidden(true)
                bigScore(
                    isSnooker ? model.currentFrameOpponentScore : model.opponentScore,
                    label: isSnooker ? "\(model.viewerUi.rightIdentity) 本局" : model.viewerUi.rightIdentity,
                    active: !isSnooker || side == 1
                )
            }
            .padding(.top, 6)

            if isSnooker {
                snookerDetail(side)
            } else {
                lastScoreRow
            }

            if model.refereeBound {
                HStack(spacing: 6) {
                    MemberAvatarView(
                        avatar: model.refereeAvatar,
                        userId: model.refereeUserId,
                        size: 20,
                        showBadge: false
                    )
                    Text("本场裁判：\(model.refereeName.isEmpty ? "裁判" : model.refereeName)")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                    Spacer(minLength: 0)
                }
                .padding(.top, 10)
            }

            if model.showFinishConfirmPanel {
                finishPanel()
                    .padding(.top, 10)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 14)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 16))
        .overlay { RoundedRectangle(cornerRadius: 16).stroke(palette.border) }
    }

    @ViewBuilder
    private func snookerDetail(_ side: Int) -> some View {
        HStack(spacing: 0) {
            strikerBar(visible: side == 0)
            Spacer().frame(width: 28)
            strikerBar(visible: side == 1)
        }
        .frame(height: 3)
        .padding(.top, 10)

        // 固定留出两行高度，进球和清彩时下面的拨盘不跳动。
        HStack(alignment: .top, spacing: 0) {
            breakBalls(visible: side == 0)
            Spacer().frame(width: 28)
            breakBalls(visible: side == 1)
        }
        .frame(height: Self.breakBallSize * 2 + Self.breakRowSpacing, alignment: .top)
        .padding(.top, 8)

        Rectangle()
            .fill(palette.border)
            .frame(height: 1)
            .padding(.vertical, 14)

        HStack {
            if model.currentFrameStarted {
                HStack(spacing: 6) {
                    stat("剩余分数", value: model.snookerRemainingPoints)
                    if model.isSnookerOverScored {
                        Text("已超分")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(palette.danger)
                            .padding(.horizontal, 7)
                            .frame(height: 18)
                            .background(palette.danger.opacity(0.14), in: Capsule())
                    }
                }
                .accessibilityElement(children: .combine)
            }
            Spacer()
            stat("剩余红球", value: model.snookerV2State.redsRemaining)
        }
    }

    /// 最近一次得分或上一局胜法放在得分方比分下方；固定留出一行高度，记分后下面的按钮不跳动。
    private var lastScoreRow: some View {
        let last = model.boardLastScore
        return ZStack {
            if let last, last.side == -1 {
                Text(last.text)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
            }
            HStack(spacing: 28) {
                ForEach(0..<2, id: \.self) { side in
                    ZStack {
                        if let last, last.side == side {
                            Text(last.text)
                                .font(.system(size: 13, weight: .bold).monospacedDigit())
                                .foregroundStyle(last.isFoul ? palette.danger : AppTheme.onPrimary)
                                .padding(.horizontal, 10)
                                .frame(height: 24)
                                .background(last.isFoul ? palette.danger.opacity(0.14) : WinDialPanel.paint("normal"), in: Capsule())
                                .fixedSize()
                                .accessibilityLabel("\(side == 0 ? model.viewerUi.leftIdentity : model.viewerUi.rightIdentity) \(last.text)")
                        }
                    }
                    .frame(maxWidth: .infinity)
                }
            }
        }
        .frame(height: 24)
        .padding(.top, 8)
    }

    /// 左右两栏等宽，局分或赛制始终居中。
    private var topRow: some View {
        ZStack {
            HStack {
                if model.isSnookerV2Layout || model.isPoolLayout {
                    Text(model.currentRoundText)
                        .foregroundStyle(palette.textSecondary)
                } else {
                    stat("分差", value: abs(model.myScore - model.opponentScore))
                }
                Spacer()
                HStack(spacing: 6) {
                    Circle()
                        .fill(model.isSyncing ? AppTheme.warning : model.isConnected ? Self.syncedDot : palette.danger)
                        .frame(width: 7, height: 7)
                        .accessibilityHidden(true)
                    Text(model.isSyncing ? "同步中" : model.isConnected ? "已同步" : "未连接")
                        .foregroundStyle(palette.textSecondary)
                }
            }
            if model.isSnookerV2Layout {
                Text("局分 \(String(model.myScore)) : \(String(model.opponentScore))")
                    .font(.system(size: 13, weight: .semibold).monospacedDigit())
                    .foregroundStyle(palette.textPrimary)
            } else if model.isPoolFormatVisible {
                formatTitle
            }
        }
        .font(.system(size: 13))
        .lineLimit(1)
    }

    /// 中式八球与美式九球的赛制：首局开始前由发起方点按修改，之后只读。
    @ViewBuilder
    private var formatTitle: some View {
        let label = Text(model.matchFormatLabel)
            .font(.system(size: 13, weight: .semibold).monospacedDigit())
            .foregroundStyle(palette.textPrimary)
        if model.canChangeMatchFormat {
            Button {
                model.toggleFormatEditor()
            } label: {
                HStack(spacing: 2) {
                    label
                    Image(systemName: "chevron.right")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                }
                .padding(.leading, 12)
                .padding(.trailing, 8)
                .frame(height: 26)
                .background(palette.subtle, in: Capsule())
                .overlay { Capsule().stroke(palette.border) }
                .frame(height: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            // 触控高 44pt，只占一行文字的高度，与只读时的卡片等高。
            .padding(.vertical, -14)
            .accessibilityLabel("对局赛制：\(model.matchFormatLabel)，修改")
        } else {
            label
        }
    }

    private func name(
        _ text: String,
        info: LiveMatchPlayerInfo,
        tag: String,
        mine: Bool,
        active: Bool
    ) -> some View {
        VStack(spacing: 8) {
            MemberAvatarView(
                avatar: info.avatar,
                userId: info.userId,
                vipLevel: info.vipLevel,
                rankLevel: info.rankLevel,
                size: 48,
                fitFrame: true,
                badgeBelow: true
            )
            .accessibilityHidden(true)
            HStack(spacing: 6) {
                Text(text)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(active ? palette.textPrimary : palette.textSecondary)
                    .lineLimit(1)
                    .truncationMode(.tail)
                Text(tag)
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(mine ? palette.brandStrong : palette.textSecondary)
                    .padding(.horizontal, 7)
                    .frame(height: 18)
                    .background(mine ? AppTheme.primary.opacity(0.18) : palette.subtle, in: Capsule())
                    .fixedSize()
            }
        }
        .frame(maxWidth: .infinity)
    }

    /// 斜体窄体大比分，对应设计稿 `font: 900 64px 'Helvetica Neue'; skew(-10deg) scaleX(.82)`。
    private func bigScore(_ score: Int, label: String, active: Bool) -> some View {
        Text(String(score))
            .font(.system(size: 64, weight: .black).width(.condensed).monospacedDigit())
            .foregroundStyle(active ? palette.textPrimary : palette.textSecondary)
            .lineLimit(1)
            .fixedSize()
            // 系统字体没有窄体斜体，按设计稿手动右斜 10°（tan10° ≈ 0.176），再平移回中心。
            .transformEffect(CGAffineTransform(a: 1, b: 0, c: -0.176, d: 1, tx: 6, ty: 0))
            .padding(.trailing, 3)
            .frame(maxWidth: .infinity)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("\(label) \(String(score)) \(model.isPoolLayout ? "局" : "分")")
    }

    private func strikerBar(visible: Bool) -> some View {
        ZStack {
            if visible {
                RoundedRectangle(cornerRadius: 2)
                    .fill(AppTheme.primary)
                    .frame(width: 22, height: 3)
            }
        }
        .frame(maxWidth: .infinity)
    }

    /// 单杆：每种球一颗，中间写入袋数。
    private func breakBalls(visible: Bool) -> some View {
        let rows = visible ? SnookerDial.breakRows(model.snookerV2State.breakBalls) : []
        return VStack(spacing: Self.breakRowSpacing) {
            ForEach(rows.indices, id: \.self) { index in
                HStack(spacing: 2) {
                    ForEach(rows[index]) { ball in
                        Text(String(ball.count))
                            .font(.system(size: 11, weight: .bold).monospacedDigit())
                            .foregroundStyle(Color(hex: ball.ink))
                            .frame(width: Self.breakBallSize, height: Self.breakBallSize)
                            .background(Color(hex: ball.paint), in: Circle())
                            .overlay { Circle().stroke(.white.opacity(0.24), lineWidth: 0.5) }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("单杆 \(String(model.snookerV2State.currentBreak)) 分")
        .accessibilityHidden(rows.isEmpty)
    }

    private func stat(_ label: String, value: Int) -> some View {
        HStack(spacing: 6) {
            Text(label)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            Text(String(value))
                .font(.system(size: 15, weight: .semibold).monospacedDigit())
                .foregroundStyle(palette.textPrimary)
        }
    }
}
