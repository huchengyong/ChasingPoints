import Combine
import SwiftUI
import UIKit

/// 「出示我的匹配二维码」弹层的读取状态。
@MainActor
final class MatchQRCodeModel: ObservableObject {
    enum Phase: Equatable {
        case loading
        case failed
        case ready(UIImage)
        /// 对手已扫码，正在确认页选择。
        case scanned
    }

    @Published private(set) var phase: Phase = .loading
    @Published private(set) var qrcodeData = ""

    /// 从二维码链接中提取的 12 位匹配码，方便对方无法扫码时手动输入。
    var inviteCode: String? { MatchScan.extractInviteCode(from: qrcodeData) }

    /// 多等几秒，避免续期推送稍有延迟就误判对手离开。
    private static let releaseGrace: TimeInterval = 5

    private let session: SessionStore
    private let sleep: (TimeInterval) async throws -> Void
    private var requestToken = 0
    private var inviteId = ""
    private var releaseTimer: Task<Void, Never>?

    init(
        session: SessionStore,
        sleep: @escaping (TimeInterval) async throws -> Void = { try await Task.sleep(for: .seconds($0)) }
    ) {
        self.session = session
        self.sleep = sleep
    }

    /// 只认当前这张码的推送，旧码的迟到消息直接忽略。
    func handleInviteState(_ state: MatchInviteState) {
        guard !inviteId.isEmpty, state.inviteId == inviteId else { return }
        if state.state == "released" {
            Task { await load() }
            return
        }
        guard state.state == "locked" else { return }
        phase = .scanned
        releaseTimer?.cancel()
        releaseTimer = Task { [weak self, sleep] in
            guard (try? await sleep((state.expiresInSeconds ?? 0) + Self.releaseGrace)) != nil,
                  !Task.isCancelled else { return }
            // 对手失联：换一张新码。另起任务，避免 load 取消自己。
            Task { await self?.load() }
        }
    }

    private func stopTracking() {
        inviteId = ""
        releaseTimer?.cancel()
        releaseTimer = nil
    }

    /// 读取二维码：弹层关闭或身份变化后到达的结果一律丢弃。
    func load() async {
        requestToken += 1
        let token = requestToken
        let requestOwner = session.identity
        stopTracking()
        phase = .loading
        qrcodeData = ""

        do {
            let code = try await ProfileAPI(session: session).matchQRCode()
            guard token == requestToken, session.identity == requestOwner else { return }
            guard let image = QRCodeImage.make(content: code.qrcodeData, size: 240) else {
                phase = .failed
                return
            }
            qrcodeData = code.qrcodeData
            inviteId = code.inviteId ?? ""
            phase = .ready(image)
        } catch {
            guard token == requestToken, session.identity == requestOwner else { return }
            qrcodeData = ""
            phase = .failed
        }
    }

    /// 关闭弹层：作废在途结果并清掉已生成的二维码。
    func reset() {
        requestToken += 1
        stopTracking()
        qrcodeData = ""
        phase = .loading
    }
}

struct MatchQRCodeSheet: View {
    @EnvironmentObject private var activity: ActivityStore
    @Environment(\.dismiss) private var dismiss
    @StateObject private var model: MatchQRCodeModel
    @State private var initialMatchId: Int64 = 0

    /// 对手开局后由打开弹层的页面关闭弹层并进入对局。
    private let onMatchStarted: (Int64) -> Void

    init(session: SessionStore, onMatchStarted: @escaping (Int64) -> Void) {
        self.onMatchStarted = onMatchStarted
        _model = StateObject(wrappedValue: MatchQRCodeModel(session: session))
    }

    var body: some View {
        MatchQRCodeContent(model: model) { close() }
            .presentationDetents([.fraction(0.72), .large])
            .task { await model.load() }
            .onAppear { initialMatchId = activity.currentMatch?.id ?? 0 }
            .onReceive(activity.matchInviteStates) { model.handleInviteState($0) }
            .onChange(of: activity.currentMatch?.id) { _, matchId in
                guard let matchId, matchId > 0, matchId != initialMatchId else { return }
                onMatchStarted(matchId)
            }
            .onDisappear { model.reset() }
    }

    private func close() {
        model.reset()
        dismiss()
    }
}

struct MatchQRCodeContent: View {
    @ObservedObject var model: MatchQRCodeModel
    let onClose: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @State private var copied = false

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }
    private var hasInviteCode: Bool {
        guard let inviteCode = model.inviteCode else { return false }
        return !inviteCode.isEmpty
    }
    private var copyableCode: String? {
        if let inviteCode = model.inviteCode, !inviteCode.isEmpty { return inviteCode }
        let raw = model.qrcodeData.trimmingCharacters(in: .whitespacesAndNewlines)
        return raw.isEmpty ? nil : raw
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(alignment: .top, spacing: 10) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("出示我的匹配二维码")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(palette.textPrimary)
                    Text("请让对手使用发起对局扫码或输入匹配码识别")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                Spacer(minLength: 8)
                Button(action: onClose) {
                    Image(systemName: "xmark")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 32, height: 32)
                        .background(palette.subtle, in: Circle())
                        .frame(width: 44, height: 44)
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }

            ZStack {
                RoundedRectangle(cornerRadius: 12).fill(palette.subtle)
                switch model.phase {
                case .loading:
                    VStack(spacing: 10) {
                        ProgressView()
                        Text("二维码生成中…")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                    }
                case .failed:
                    VStack(spacing: 10) {
                        Text("二维码加载失败")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.danger)
                        reloadButton("重试")
                    }
                case .scanned:
                    VStack(spacing: 10) {
                        Text("已被扫描，等待对方选择")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textPrimary)
                        reloadButton("换一个码")
                    }
                case .ready(let image):
                    // 二维码必须保持白底黑码，暗色主题下也一样，否则扫不出来。
                    Image(uiImage: image)
                        .interpolation(.none)
                        .resizable()
                        .frame(width: 240, height: 240)
                        .padding(8)
                        .background(Color.white, in: RoundedRectangle(cornerRadius: 8))
                        .accessibilityLabel("我的匹配二维码")
                }
            }
            .frame(maxWidth: .infinity)
            .frame(minHeight: 240)
            .padding(.vertical, 14)

            if case .ready = model.phase, let copyableCode {
                HStack(spacing: 10) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(hasInviteCode ? "匹配码" : "二维码内容")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textMuted)
                        Text(copyableCode)
                            .font(.system(size: 15, weight: .bold, design: .monospaced))
                            .foregroundStyle(palette.textPrimary)
                            .lineLimit(1)
                            .truncationMode(.middle)
                            .accessibilityIdentifier("match_qr_invite_code")
                    }
                    Spacer(minLength: 8)
                    Button {
                        UIPasteboard.general.string = copyableCode
                        copied = true
                    } label: {
                        Text(copied ? "已复制" : "复制")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(copied ? palette.success : palette.brandStrong)
                            .padding(.horizontal, 12)
                            .frame(height: 32)
                            .background(
                                (copied ? palette.success.opacity(0.14) : palette.brandTint),
                                in: Capsule()
                            )
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(hasInviteCode ? "复制匹配码" : "复制二维码内容")
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(palette.subtle, in: RoundedRectangle(cornerRadius: 12))
                .overlay {
                    RoundedRectangle(cornerRadius: 12).stroke(palette.border, lineWidth: 1)
                }
            }
        }
        .padding(16)
        .background(palette.card)
        .onChange(of: model.qrcodeData) { _, _ in
            copied = false
        }
    }

    private func reloadButton(_ title: String) -> some View {
        Button {
            Task { await model.load() }
        } label: {
            Text(title)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.brandStrong)
                .padding(.horizontal, 14)
                .frame(height: 34)
                .background(palette.brandTint, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}
