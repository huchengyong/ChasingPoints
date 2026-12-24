import SwiftUI
import XCTest
@testable import iOS

/// 实时计分页关键状态的亮 / 暗快照；只断言能渲染，不做像素比对。
@MainActor
final class LiveMatchSnapshotTests: XCTestCase {
    private let size = CGSize(width: 393, height: 852)

    private func poolWin(_ actor: Int, _ description: String) -> [String: Any] {
        ["last_action": ["action_type": "win", "actor": actor, "score_change": 1, "description": description]]
    }

    func testEightBallPlayerSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(viewerRole: "player1", canFinish: false, extra: poolWin(2, "对手炸清，赢下本局")))
        let model = try await render("live-eight-ball-player", server: server)
        XCTAssertEqual(model.boardLastScore?.text, "炸清")
    }

    func testEightBallUnscoredAndFormatEditorSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(myScore: 0, opponentScore: 0, canFinish: false, extra: ["last_action": NSNull(), "current_round": 1]))
        let session = await makeRestoredAccountSession(server)
        let model = LiveMatchModel(session: session, matchId: 88)
        await model.start()
        XCTAssertTrue(model.showCancelUnscoredButton)
        try await render(name: "live-eight-ball-unscored", session: session, model: model)

        // 页面关闭会停掉模型，编辑卡片各用一个。
        for format in [PoolMatchFormat.free, PoolMatchFormat.raceTo] {
            let editing = LiveMatchModel(session: session, matchId: 88)
            await editing.start()
            editing.toggleFormatEditor()
            editing.selectFormatMode(format)
            XCTAssertTrue(editing.isPoolFormatEditorVisible)
            try await render(name: "live-eight-ball-format-\(format)", session: session, model: editing)
        }
    }

    func testEightBallFreeFormatSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(extra: ["match_format": "free", "target_wins": 0]))
        let model = try await render("live-eight-ball-free", server: server)
        XCTAssertEqual(model.matchFormatLabel, "自由局数")
    }

    func testEightBallLegacyFormatSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(extra: ["match_format": "legacy", "target_wins": 0]))
        let model = try await render("live-eight-ball-legacy", server: server)
        XCTAssertFalse(model.isPoolFormatVisible)
    }

    func testEightBallLastFrameSnapshot() async throws {
        for (role, tapped) in [("player1", 2), ("referee", 0)] {
            let server = MockHTTPServer()
            stubDetail(server, detailJSON(
                viewerRole: role,
                myScore: 4,
                opponentScore: 6,
                canFinish: false,
                refereeBound: role == "referee",
                extra: ["match_mode": role == "referee" ? "ranked" : "practice"]
            ))
            let session = await makeRestoredAccountSession(server)
            let model = LiveMatchModel(session: session, matchId: 88)
            await model.start()
            let options = role == "referee" ? model.refereeWinGroups[1].options : model.winDialOptions
            await model.tapWin(options[tapped], actor: 2)
            XCTAssertEqual(model.lastFrameScoreText, "4 : 7")
            try await render(name: "live-eight-ball-last-frame-\(role)", session: session, model: model)
        }
    }

    func testEightBallReadonlySnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(canScore: false, canUndo: false, canFinish: false, refereeBound: true))
        let model = try await render("live-eight-ball-readonly", server: server)
        XCTAssertFalse(model.isWinDialVisible)
    }

    func testEightBallRefereeSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            viewerRole: "referee",
            canScore: true,
            canUndo: true,
            canFinish: false,
            refereeBound: true
        ))
        let model = try await render("live-eight-ball-referee", server: server)
        XCTAssertEqual(model.lastAction?.description, "选手1赢下本局", "裁判视角最近操作由服务端按角色生成")
    }

    func testAmericanNinePlayerSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 4, viewerRole: "player1", canFinish: false, extra: poolWin(1, "我方大金，赢下本局")))
        try await render("live-american-nine-player", server: server)
    }

    func testAmericanNineRefereeSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            gameType: 4,
            viewerRole: "referee",
            canFinish: false,
            refereeBound: true,
            extra: poolWin(2, "选手2小金，赢下本局")
        ))
        let model = try await render("live-american-nine-referee", server: server)
        XCTAssertEqual(model.boardLastScore?.text, "小金")
    }

    func testNineBallPlayerSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            gameType: 2,
            myScore: 23,
            opponentScore: 18,
            extra: ["last_action": ["action_type": "win", "actor": 2, "score_change": 7, "description": "对手小金，得7分"]]
        ))
        let model = try await render("live-nine-ball-player", server: server)
        XCTAssertEqual(model.boardLastScore?.text, "小金 +7")
    }

    func testNineBallUnscoredSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 2, myScore: 0, opponentScore: 0, canFinish: false, extra: ["last_action": NSNull()]))
        let model = try await render("live-nine-ball-unscored", server: server)
        XCTAssertFalse(model.hasRecordedWin)
    }

    func testNineBallRefereeSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            gameType: 2,
            viewerRole: "referee",
            myScore: 128,
            opponentScore: 107,
            refereeBound: true,
            extra: ["last_action": ["action_type": "foul", "actor": 1, "score_change": 1, "description": "选手1犯规，选手2得1分"]]
        ))
        let model = try await render("live-nine-ball-referee", server: server)
        XCTAssertEqual(model.refereeWinGroups.map(\.label), ["选手1", "选手2"])
        XCTAssertEqual(model.boardLastScore?.text, "选手1犯规 +1")
    }

    func testSnookerV1Snapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, extra: snookerV1Extra()))
        try await render("live-snooker-v1", server: server)
    }

    func testSnookerV2RedsSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, extra: snookerV2Extra(striker: 2)))
        let model = try await render("live-snooker-v2-reds", server: server)
        XCTAssertTrue(model.canRecordSnookerStroke)
        XCTAssertTrue(model.canRecordSnookerMiss)
    }

    func testSnookerV2WaitingLastColorSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red", striker: 1, redsRemaining: 0)))
        let model = try await render("live-snooker-v2-waiting-last-color", server: server)
        XCTAssertTrue(model.snookerDialView.hub.disabled)
    }

    func testSnookerV2OpenColorsSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red", striker: 2)))
        let session = await makeRestoredAccountSession(server)
        let model = LiveMatchModel(session: session, matchId: 88)
        await model.start()
        XCTAssertTrue(model.openSnookerDialColors())
        let blue = SnookerDial.ballCenter(5)
        model.slideSnookerDial(x: blue.x, y: blue.y)

        try await render(name: "live-snooker-v2-open-colors", session: session, model: model)
    }

    func testSnookerV2FoulFanSnapshot() async throws {
        let server = MockHTTPServer()
        var detail = detailJSON(gameType: 1, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red", striker: 2, redsRemaining: 2))
        detail["current_frame_opponent_score"] = 61
        stubDetail(server, detail)
        let session = await makeRestoredAccountSession(server)
        let model = LiveMatchModel(session: session, matchId: 88)
        await model.start()
        XCTAssertTrue(model.canConcedeSnookerFrame)
        model.openSnookerFoulFan()
        model.slideSnookerFoul(dx: -60, dy: 20)

        try await render(name: "live-snooker-v2-foul-fan", session: session, model: model)
    }

    func testSnookerV2ConcedeFrameSnapshot() async throws {
        var detail = detailJSON(gameType: 1, myScore: 0, opponentScore: 0, canFinish: false, extra: snookerV2Extra(ballOn: "pink", phase: "colors", striker: 2, redsRemaining: 0))
        detail["snooker_format"] = "free"
        detail["current_round"] = 1
        detail["current_frame_my_score"] = 12
        detail["current_frame_opponent_score"] = 64
        let server = MockHTTPServer()
        stubDetail(server, detail)
        let sliding = try await render("live-snooker-v2-concede-slider", server: server)
        XCTAssertTrue(sliding.canConcedeSnookerFrame)

        var next = detailJSON(gameType: 1, myScore: 0, opponentScore: 1, canUndo: false, extra: snookerV2Extra(redsRemaining: 15))
        next["snooker_format"] = "free"
        next["server_revision"] = 1000
        next["current_round"] = 2
        next["current_frame_my_score"] = 0
        next["current_frame_opponent_score"] = 0
        next["snooker_break_balls"] = [[String: Any]]()
        server.stub("POST", "/api/match/snooker/frame-action", .json(["success": true, "server_revision": 1000, "snapshot": next]))
        // 页面关闭会清掉倒计时，亮、暗各用一个模型；倒计时停在 1.5 秒处、渲染期间不结束。
        for scheme in [ColorScheme.light, .dark] {
            let session = await makeRestoredAccountSession(server)
            let model = LiveMatchModel(
                session: session,
                matchId: 88,
                now: { Date().addingTimeInterval(-1.5) },
                sleep: { _ in try await Task.sleep(for: .seconds(60)) }
            )
            await model.start()
            await model.concedeSnookerFrame()
            XCTAssertTrue(model.showConcedeUndo)
            try await render(name: "live-snooker-v2-concede-undo", session: session, model: model, schemes: [scheme])
        }
    }

    func testSnookerV2ColorsSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, extra: snookerV2Extra(
            ballOn: "blue",
            phase: "colors",
            redsRemaining: 0,
            freeBallAvailable: true
        )))
        let model = try await render("live-snooker-v2-colors", server: server)
        XCTAssertTrue(model.canRecordSnookerStroke)
        XCTAssertFalse(model.canRecordSnookerMiss)
    }

    func testSnookerV2ConcessionSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            gameType: 1,
            viewerRole: "player2",
            isPlayer1: false,
            extra: snookerV2Extra(pendingConcessionActor: 1, pendingConcessionScope: "frame")
        ))
        try await render("live-snooker-v2-concession", server: server)
    }

    func testSnookerV2RefereeSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, viewerRole: "referee", refereeBound: true, extra: snookerV2Extra()))
        let session = await makeRestoredAccountSession(server)
        let model = LiveMatchModel(session: session, matchId: 88)
        await model.start()
        XCTAssertTrue(model.canRecordSnookerStroke)
        XCTAssertTrue(model.canRecordSnookerMiss)
        model.toggleSnookerFoulEditor()
        XCTAssertTrue(model.isSnookerFoulEditorShown)

        try await render(name: "live-snooker-v2-referee", session: session, model: model)
    }

    func testSnookerFormatEditorSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, extra: snookerV2Extra()))
        let session = await makeRestoredAccountSession(server)
        let model = LiveMatchModel(session: session, matchId: 88)
        await model.start()
        model.toggleSnookerFormatEditor()
        XCTAssertTrue(model.isSnookerFormatEditorShown)

        try await render(name: "live-snooker-format-editor", session: session, model: model)
    }

    func testSpectatorSnapshot() async throws {
        let server = MockHTTPServer()
        server.stub("GET", "/api/public/match/detail", .json(["success": true, "match": publicDetailJSON()]))
        try await render("live-spectator", server: server, entry: .spectator)
    }

    func testFinishCountdownSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            canScore: false,
            canUndo: false,
            canFinish: false,
            canWithdrawFinish: true,
            finishState: "pending_confirmation",
            finishRequestedBy: 1,
            remainingSeconds: 20
        ))
        try await render("live-finish-countdown", server: server)
    }

    func testFinishConfirmDialogSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            canScore: false,
            canUndo: false,
            canFinish: false,
            canConfirmFinish: true,
            canDisputeFinish: true,
            finishState: "pending_confirmation",
            finishRequestedBy: 2,
            remainingSeconds: 20
        ))
        try await render("live-finish-confirm-dialog", server: server)
    }

    func testRefereeQRCodeSnapshot() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(viewerRole: "player1"))
        server.stub("GET", "/api/match/referee/qrcode", .json([
            "success": true,
            "qrcode_data": "https://chasingpoints.example.com/referee/scan?token=fixture",
            "expires_in_seconds": 600,
        ]))
        let session = await makeRestoredAccountSession(server)
        let model = LiveMatchModel(session: session, matchId: 88)
        await model.start()
        await model.openRefereeQRCode()

        try await render(name: "live-referee-qrcode", session: session, model: model)
    }

    func testLoadErrorSnapshot() async throws {
        let server = MockHTTPServer()
        server.stub("GET", "/api/match/detail", .json(["success": false, "message": "对局不存在"], status: 404))
        try await render("live-load-error", server: server)
    }

    // MARK: - 渲染

    @discardableResult
    private func render(
        _ name: String,
        server: MockHTTPServer,
        entry: LiveMatchEntry = .automatic
    ) async throws -> LiveMatchModel {
        let session = await makeRestoredAccountSession(server)
        let model = LiveMatchModel(session: session, matchId: 88, entry: entry)
        await model.start()
        try await render(name: name, session: session, model: model)
        return model
    }

    private func render(
        name: String,
        session: SessionStore,
        model: LiveMatchModel,
        schemes: [ColorScheme] = [.light, .dark]
    ) async throws {
        let navigator = AppNavigator()
        let toast = ToastCenter()
        let activity = ActivityStore(session: session)
        for scheme in schemes {
            let image = try renderSnapshot(name, colorScheme: scheme, size: size) {
                NavigationStack {
                    LiveMatchView(session: session, matchId: 88, model: model)
                }
                .environmentObject(session)
                .environmentObject(navigator)
                .environmentObject(activity)
                .environmentObject(toast)
            }
            XCTAssertEqual(image.size, size)
        }
    }

    // MARK: - 夹具

    private func stubDetail(_ server: MockHTTPServer, _ json: [String: Any]) {
        server.stub("GET", "/api/match/detail", .json(["success": true, "match": json]))
    }

    private func detailJSON(
        gameType: Int = 3,
        viewerRole: String = "player1",
        isPlayer1: Bool = true,
        myScore: Int = 3,
        opponentScore: Int = 1,
        canScore: Bool = true,
        canUndo: Bool = true,
        canFinish: Bool = true,
        canRequestFinish: Bool = false,
        canConfirmFinish: Bool = false,
        canDisputeFinish: Bool = false,
        canWithdrawFinish: Bool = false,
        finishState: String = "none",
        finishRequestedBy: Int64 = 0,
        remainingSeconds: Int? = nil,
        refereeBound: Bool = false,
        extra: [String: Any] = [:]
    ) -> [String: Any] {
        // 后端「最近操作」按 viewerRole 生成：裁判与观战看到的是选手1/选手2。
        let lastActionDescription = (viewerRole == "player1" || viewerRole == "player2")
            ? "我方赢下本局"
            : "选手1赢下本局"
        var json: [String: Any] = [
            "id": 88,
            "challenge_id": 0,
            "game_type": gameType,
            "match_mode": "ranked",
            "status": 1,
            "server_revision": 7,
            "is_player1": isPlayer1,
            "viewer_role": viewerRole,
            "referee_bound": refereeBound,
            "referee_name": refereeBound ? "裁判小李" : "",
            "can_score": canScore,
            "can_undo": canUndo,
            "can_finish": canFinish,
            "can_request_finish": canRequestFinish,
            "can_confirm_finish": canConfirmFinish,
            "can_dispute_finish": canDisputeFinish,
            "can_withdraw_finish": canWithdrawFinish,
            "finish_state": finishState,
            "finish_requested_by": finishRequestedBy,
            "my_score": myScore,
            "opponent_score": opponentScore,
            "current_frame_started": true,
            "current_frame_my_score": 1,
            "current_frame_opponent_score": 0,
            "current_round": 4,
            "match_format": "race_to",
            "target_wins": 7,
            "can_change_match_format": viewerRole == "player1" && myScore + opponentScore == 0,
            "my_name": "我",
            "opponent_name": "对手",
            "my_win_rate": 55,
            "opponent_win_rate": 45,
            "duration_seconds": 1280,
            "last_action": ["action_type": "win", "actor": 1, "score_change": 1, "description": lastActionDescription],
        ]
        if let remainingSeconds {
            json["finish_request_remaining_seconds"] = remainingSeconds
        }
        json.merge(extra) { _, new in new }
        return json
    }

    private func snookerV1Extra() -> [String: Any] {
        [
            "snooker_rules_version": 1,
            "snooker_format": "race_to",
            "snooker_target_wins": 3,
            "best_of_frames": 5,
            "can_change_snooker_format": false,
            "red_ball_count": 8,
            "snooker_clearance_started": false,
            "snooker_cleared_colors": [],
            "snooker_expected_clearance_score": 0,
            "snooker_clearance_completed": false,
        ]
    }

    /// 清彩时给出每种球都有的一杆，检查最宽的一行放得下。
    private static func breakBalls(clearing: Bool) -> [[String: Any]] {
        guard clearing else { return [["value": 1, "count": 5], ["value": 7, "count": 1]] }
        return [(1, 15), (2, 1), (3, 1), (4, 2), (5, 3), (6, 4), (7, 4)].map { ["value": $0.0, "count": $0.1] }
            + [2, 3, 4].map { ["value": $0, "count": 1, "clearance": true] }
    }

    private func snookerV2Extra(
        ballOn: String = "red",
        phase: String = "reds",
        striker: Int = 1,
        redsRemaining: Int = 9,
        freeBallAvailable: Bool = false,
        cueBallInHand: Bool = false,
        missWarning: Bool = false,
        respottedBlackPending: Bool = false,
        pendingConcessionActor: Int = 0,
        pendingConcessionScope: String = ""
    ) -> [String: Any] {
        [
            "snooker_rules_version": 2,
            "snooker_format": "race_to",
            "snooker_target_wins": 3,
            "best_of_frames": 5,
            "can_change_snooker_format": true,
            "starting_actor": 1,
            "snooker_phase": phase,
            "snooker_ball_on": ballOn,
            "snooker_striker": striker,
            "snooker_visit_no": 3,
            "snooker_current_break": 12,
            "snooker_break_balls": Self.breakBalls(clearing: phase == "colors"),
            "snooker_reds_remaining": redsRemaining,
            "snooker_free_ball_available": freeBallAvailable,
            "snooker_cue_ball_in_hand": cueBallInHand,
            "snooker_miss_warning_active": missWarning,
            "snooker_respotted_black_pending": respottedBlackPending,
            "snooker_pending_concession_actor": pendingConcessionActor,
            "snooker_pending_concession_scope": pendingConcessionScope,
            "red_ball_count": 0,
            "snooker_clearance_started": phase == "colors",
            "snooker_cleared_colors": phase == "colors" ? [2, 3, 4] : [],
            "snooker_expected_clearance_score": phase == "colors" ? 5 : 0,
            "snooker_clearance_completed": false,
            // 一方有段位头像框，一方只有会员标识，两种头像尺寸都要能看清。
            "my_vip_level": 2,
            "my_rank_level": 5,
            "opponent_vip_level": 1,
        ]
    }

    private func publicDetailJSON() -> [String: Any] {
        [
            "id": 88,
            "game_type": 3,
            "status": 1,
            "server_revision": 7,
            "player1_id": 11,
            "player1_name": "选手甲",
            "player2_id": 12,
            "player2_name": "选手乙",
            "player1_score": 3,
            "player2_score": 1,
            "current_frame_started": true,
            "current_round": 4,
            "match_format": "race_to",
            "target_wins": 7,
            "duration_seconds": 1280,
        ]
    }
}
