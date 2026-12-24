import Foundation
import XCTest
@testable import iOS

@MainActor
final class MatchQRCodeModelTests: XCTestCase {
    func testLoadRendersTheScannableImage() async throws {
        let server = MockHTTPServer()
        let session = makeQRCodeSession(server)
        server.stub("GET", "/api/match/qrcode", .json(ProfileFixtures.matchQRCode()))
        let model = MatchQRCodeModel(session: session)

        await model.load()

        guard case .ready(let image) = model.phase else {
            return XCTFail("期望二维码生成成功，实际为 \(model.phase)")
        }
        XCTAssertGreaterThan(image.size.width, 0)
        XCTAssertEqual(model.qrcodeData, "https://zhuifen.cn/invite?code=ABC123")
        XCTAssertNil(model.inviteCode)
        XCTAssertEqual(server.requestCount("/api/match/qrcode"), 1)
    }

    func testLoadExtractsInviteCodeFromEntryLink() async throws {
        let server = MockHTTPServer()
        let session = makeQRCodeSession(server)
        server.stub("GET", "/api/match/qrcode", .json(ProfileFixtures.matchQRCode(
            qrcodeData: "https://www.zhuifen.cn/go/?j=AbCdEf123456"
        )))
        let model = MatchQRCodeModel(session: session)

        await model.load()

        XCTAssertEqual(model.qrcodeData, "https://www.zhuifen.cn/go/?j=AbCdEf123456")
        XCTAssertEqual(model.inviteCode, "AbCdEf123456")
    }

    func testEmptyContentFails() async {
        let server = MockHTTPServer()
        let session = makeQRCodeSession(server)
        server.stub("GET", "/api/match/qrcode", .json(ProfileFixtures.matchQRCode(qrcodeData: "")))
        let model = MatchQRCodeModel(session: session)

        await model.load()

        XCTAssertEqual(model.phase, .failed)
    }

    func testRequestFailureFails() async {
        let server = MockHTTPServer()
        let session = makeQRCodeSession(server)
        server.stub("GET", "/api/match/qrcode", .raw("service down", status: 503))
        let model = MatchQRCodeModel(session: session)

        await model.load()

        XCTAssertEqual(model.phase, .failed)
    }

    func testResetDropsLateResultAndKeepsInitialPhase() async {
        let server = MockHTTPServer()
        let session = makeQRCodeSession(server)
        let gate = DispatchSemaphore(value: 0)
        server.stub("GET", "/api/match/qrcode") { _ in
            _ = gate.wait(timeout: .now() + 5)
            return .json(ProfileFixtures.matchQRCode())
        }
        let model = MatchQRCodeModel(session: session)

        let load = Task { await model.load() }
        await waitUntil { server.requestCount("/api/match/qrcode") == 1 }

        model.reset()
        gate.signal()
        await load.value

        XCTAssertEqual(model.phase, .loading, "关闭弹层后到达的二维码必须丢弃")
        XCTAssertEqual(model.qrcodeData, "")
        XCTAssertNil(model.inviteCode)
    }

    func testRetrySucceedsAfterFailure() async {
        let server = MockHTTPServer()
        let session = makeQRCodeSession(server)
        server.stub("GET", "/api/match/qrcode", .raw("service down", status: 503))
        let model = MatchQRCodeModel(session: session)

        await model.load()
        XCTAssertEqual(model.phase, .failed)

        server.stub("GET", "/api/match/qrcode", .json(ProfileFixtures.matchQRCode()))
        await model.load()

        if case .ready = model.phase {
            XCTAssertEqual(server.requestCount("/api/match/qrcode"), 2)
        } else {
            XCTFail("重试后应生成二维码，实际为 \(model.phase)")
        }
    }

    // MARK: - 占用状态（对应 `uniapp/tests/match-qr-lock.test.mjs`）

    func testScannedCodeIsHiddenAndReleaseShowsANewOne() async {
        let server = MockHTTPServer()
        let session = makeQRCodeSession(server)
        let counter = LockedCounter()
        server.stub("GET", "/api/match/qrcode") { _ in
            .json(ProfileFixtures.matchQRCode(inviteId: "invite-\(counter.next())"))
        }
        let clock = TestRealtimeClock()
        let model = MatchQRCodeModel(session: session, sleep: { try await clock.sleep($0) })
        await model.load()
        let firstId = "invite-\(counter.current)"

        model.handleInviteState(MatchInviteState(inviteId: "old", state: "locked", expiresInSeconds: 60))
        XCTAssertNotEqual(model.phase, .scanned, "旧码的推送不能影响当前这张")

        model.handleInviteState(MatchInviteState(inviteId: firstId, state: "locked", expiresInSeconds: 60))
        XCTAssertEqual(model.phase, .scanned)

        model.handleInviteState(MatchInviteState(inviteId: firstId, state: "released", expiresInSeconds: nil))
        await waitUntil { if case .ready = model.phase { return true } else { return false } }
        XCTAssertEqual(server.requestCount("/api/match/qrcode"), 2)
    }

    func testMissingRenewalsReplaceTheCodeAndClosingStopsWatching() async {
        let server = MockHTTPServer()
        let session = makeQRCodeSession(server)
        server.stub("GET", "/api/match/qrcode", .json(ProfileFixtures.matchQRCode()))
        let clock = TestRealtimeClock()
        let model = MatchQRCodeModel(session: session, sleep: { try await clock.sleep($0) })
        let locked = MatchInviteState(inviteId: "invite-1", state: "locked", expiresInSeconds: 60)
        await model.load()

        model.handleInviteState(locked)
        await waitUntil { clock.requestedDelays.count == 1 }
        model.handleInviteState(locked)
        await waitUntil { clock.requestedDelays.count == 2 && clock.pendingCount == 1 }
        XCTAssertEqual(clock.requestedDelays, [65, 65], "续期推送重新计时，并多等 5 秒")

        clock.releaseAll()
        await waitUntil { if case .ready = model.phase { return true } else { return false } }
        XCTAssertEqual(server.requestCount("/api/match/qrcode"), 2, "对手失联后换一张新码")

        model.handleInviteState(locked)
        await waitUntil { clock.pendingCount == 1 }
        model.reset()
        await waitUntil { clock.pendingCount == 0 }
        model.handleInviteState(locked)
        XCTAssertEqual(model.phase, .loading)
        XCTAssertEqual(server.requestCount("/api/match/qrcode"), 2)
    }

    private func makeQRCodeSession(_ server: MockHTTPServer) -> SessionStore {
        makeSessionStore(
            server,
            credentialStore: InMemoryCredentialStore(credentials: AuthFixtures.credentials())
        )
    }
}
