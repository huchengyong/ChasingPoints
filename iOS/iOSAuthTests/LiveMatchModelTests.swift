import XCTest
@testable import iOS

/// 逐条对应 `uniapp/subPages/match/playing.vue` 的页面模型行为；规则本身已在 Rules 测试中覆盖。
@MainActor
final class LiveMatchModelTests: XCTestCase {
    /// 替身实时通道：记录连接与可见性，并允许测试直接推消息。
    private final class FakeLiveChannel: LiveMatchChannel {
        var isConnected = true
        var openCalls: [(matchId: Int64, allowAnonymous: Bool)] = []
        var syncRequests = 0
        var activeValues: [Bool] = []
        var closeCount = 0
        private var handlers: [UUID: (RealtimeMessage) -> Void] = [:]

        func openLive(matchId: Int64, allowAnonymous: Bool) async throws {
            openCalls.append((matchId, allowAnonymous))
        }

        func requestLiveSync() async {
            syncRequests += 1
        }

        func setLiveActive(_ active: Bool) {
            activeValues.append(active)
        }

        func closeLive() {
            closeCount += 1
            isConnected = false
        }

        func observeLive(_ handler: @escaping (RealtimeMessage) -> Void) -> UUID {
            let token = UUID()
            handlers[token] = handler
            return token
        }

        func stopObservingLive(_ token: UUID) {
            handlers[token] = nil
        }

        func send(_ type: String, _ object: [String: Any]) {
            let data = (try? JSONSerialization.data(withJSONObject: object)) ?? Data()
            let message = RealtimeMessage(type: type, payload: data)
            handlers.values.forEach { $0(message) }
        }

        var observerCount: Int { handlers.count }
    }

    private final class CallCounter: @unchecked Sendable {
        private let lock = NSLock()
        private var value = 0
        func increment() {
            lock.lock()
            value += 1
            lock.unlock()
        }
        var count: Int {
            lock.lock()
            defer { lock.unlock() }
            return value
        }
    }

    private final class DelayRecorder: @unchecked Sendable {
        private let lock = NSLock()
        private(set) var delays: [TimeInterval] = []
        func record(_ value: TimeInterval) {
            lock.lock()
            delays.append(value)
            lock.unlock()
        }
    }

    // MARK: - 夹具

    private func detailJSON(
        id: Int64 = 88,
        viewerRole: String = "player1",
        isPlayer1: Bool = true,
        gameType: Int = 3,
        status: Int = 1,
        revision: Int64 = 5,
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
        myScore: Int = 0,
        opponentScore: Int = 0,
        frameStarted: Bool = true,
        frameMy: Int = 0,
        frameOpponent: Int = 0,
        currentRound: Int = 1,
        challengeId: Int64 = 0,
        matchMode: String = "ranked",
        matchFormat: String = "legacy",
        targetWins: Int = 0,
        canChangeMatchFormat: Bool = false,
        refereeBound: Bool = false,
        extra: [String: Any] = [:]
    ) -> [String: Any] {
        var json: [String: Any] = [
            "id": id,
            "challenge_id": challengeId,
            "game_type": gameType,
            "match_mode": matchMode,
            "status": status,
            "server_revision": revision,
            "is_player1": isPlayer1,
            "viewer_role": viewerRole,
            "referee_bound": refereeBound,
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
            "current_frame_started": frameStarted,
            "current_frame_my_score": frameMy,
            "current_frame_opponent_score": frameOpponent,
            "current_round": currentRound,
            "match_format": matchFormat,
            "target_wins": targetWins,
            "can_change_match_format": canChangeMatchFormat,
            "my_name": "我",
            "opponent_name": "对手",
            "my_win_rate": 55,
            "opponent_win_rate": 45,
            "duration_seconds": 65,
        ]
        if let remainingSeconds {
            json["finish_request_remaining_seconds"] = remainingSeconds
        }
        json.merge(extra) { _, new in new }
        return json
    }

    private func publicDetailJSON(
        id: Int64 = 88,
        gameType: Int = 3,
        status: Int = 1,
        revision: Int64 = 5,
        player1Score: Int = 2,
        player2Score: Int = 1
    ) -> [String: Any] {
        [
            "id": id,
            "game_type": gameType,
            "status": status,
            "server_revision": revision,
            "player1_id": 11,
            "player1_name": "选手甲",
            "player1_avatar": "",
            "player2_id": 12,
            "player2_name": "选手乙",
            "player2_avatar": "",
            "player1_score": player1Score,
            "player2_score": player2Score,
            "current_frame_started": true,
            "current_round": 2,
            "total_rounds": 3,
            "duration_seconds": 120,
        ]
    }

    private func stubDetail(_ server: MockHTTPServer, _ json: [String: Any]) {
        server.stub("GET", "/api/match/detail", .json(["success": true, "match": json]))
    }

    private func stubPublic(_ server: MockHTTPServer, _ json: [String: Any]) {
        server.stub("GET", "/api/public/match/detail", .json(["success": true, "match": json]))
    }

    private func makeModel(
        server: MockHTTPServer,
        entry: LiveMatchEntry = .automatic,
        channel: FakeLiveChannel? = nil,
        now: @escaping () -> Date = Date.init,
        sleep: @escaping (TimeInterval) async throws -> Void = { _ in },
        onSettled: @escaping () -> Void = {},
        onRankInvalidated: @escaping () -> Void = {}
    ) async -> (LiveMatchModel, SessionStore) {
        let session = await makeRestoredAccountSession(server)
        let model = LiveMatchModel(
            session: session,
            matchId: 88,
            entry: entry,
            channel: channel ?? FakeLiveChannel(),
            now: now,
            sleep: sleep,
            onMatchSettled: onSettled,
            onRankInvalidated: onRankInvalidated
        )
        return (model, session)
    }

    // MARK: - 入口

    func testParticipantLoadsDetailAndConnectsChannel() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(myScore: 2, opponentScore: 1, frameMy: 1, frameOpponent: 0))
        let channel = FakeLiveChannel()
        let (model, session) = await makeModel(server: server, channel: channel)

        await model.start()

        XCTAssertEqual(model.phase, .ready)
        XCTAssertEqual(model.gameType, 3)
        XCTAssertEqual(model.gameTypeName, "中式八球")
        XCTAssertEqual(model.myScore, 2)
        XCTAssertEqual(model.opponentScore, 1)
        XCTAssertEqual(model.currentFrameMyScore, 1)
        XCTAssertEqual(model.serverRevision, 5)
        XCTAssertEqual(model.durationText, "1分钟")
        XCTAssertEqual(channel.openCalls.count, 1)
        XCTAssertEqual(channel.openCalls.first?.allowAnonymous, false)
        XCTAssertTrue(model.isConnected)
        XCTAssertNotNil(session.identity)
    }

    func testSpectatorEntryReadsPublicDetailAndIsReadOnly() async {
        let server = MockHTTPServer()
        stubPublic(server, publicDetailJSON())
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, entry: .spectator, channel: channel)

        await model.start()

        XCTAssertEqual(model.phase, .ready)
        XCTAssertEqual(model.viewerRole, "spectator")
        XCTAssertTrue(model.isSpectator)
        XCTAssertEqual(model.myScore, 2)
        XCTAssertEqual(model.opponentScore, 1)
        XCTAssertEqual(model.myInfo.nickname, "选手甲")
        XCTAssertEqual(model.opponentInfo.nickname, "选手乙")
        XCTAssertFalse(model.viewerUi.showActionPanel)
        XCTAssertEqual(model.readonlyTitle, "当前为只读观赛")
        XCTAssertEqual(channel.openCalls.first?.allowAnonymous, true)
        XCTAssertEqual(server.requestCount("/api/match/current"), 0, "观赛不查当前对局")
    }

    func testSignedInNonParticipantFallsBackToPublicDetail() async {
        let server = MockHTTPServer()
        server.stub("GET", "/api/match/detail", .json(["success": false, "match": NSNull()]))
        stubPublic(server, publicDetailJSON())
        let (model, _) = await makeModel(server: server)

        await model.start()

        XCTAssertEqual(model.phase, .ready)
        XCTAssertEqual(model.viewerRole, "spectator")
        XCTAssertEqual(model.myScore, 2)
        XCTAssertEqual(server.requestCount("/api/public/match/detail"), 1)
    }

    func testCompletedMatchLeavesForHistoryWithoutConnecting() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(status: 2))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)

        await model.start()

        XCTAssertEqual(model.destination, .matchHistory)
        XCTAssertEqual(channel.openCalls.count, 0)
    }

    func testLoadFailureShowsMessageAndRetryRecovers() async {
        let server = MockHTTPServer()
        server.stub("GET", "/api/match/detail", .json(["success": false, "message": "对局不存在"], status: 404))
        let (model, _) = await makeModel(server: server)

        await model.start()
        guard case .failed(let message) = model.phase else {
            return XCTFail("期望加载失败")
        }
        XCTAssertFalse(message.isEmpty)
        XCTAssertTrue(model.menuOptions.isEmpty, "对局没读到时不给操作")

        stubDetail(server, detailJSON())
        await model.retry()
        XCTAssertEqual(model.phase, .ready)
    }

    // MARK: - 修订号

    func testStalePushIsDroppedAndNewerPushApplies() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(revision: 5, myScore: 1, opponentScore: 0))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 3,
            "player1_score": 9,
            "player2_score": 9,
        ])
        XCTAssertEqual(model.myScore, 1, "旧修订不能覆盖新状态")
        XCTAssertEqual(model.serverRevision, 5)

        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 6,
            "player1_score": 2,
            "player2_score": 1,
        ])
        XCTAssertEqual(model.myScore, 2)
        XCTAssertEqual(model.serverRevision, 6)
    }

    func testWriteResponseAheadOfPushWinsAndPushAheadOfResponseWins() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(revision: 5))
        server.stub("POST", "/api/match/round/end", .json([
            "success": true,
            "server_revision": 6,
            "my_score": 1,
            "opponent_score": 0,
        ]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        await model.addRoundWin(winType: "normal")
        XCTAssertEqual(model.myScore, 1)
        XCTAssertEqual(model.serverRevision, 6)

        // 先到的写响应不能被随后到达的旧推送改回去。
        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 5,
            "player1_score": 0,
            "player2_score": 0,
        ])
        XCTAssertEqual(model.myScore, 1)

        // 推送先到新修订时，旧写响应同样被丢弃。
        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 8,
            "player1_score": 3,
            "player2_score": 0,
            "current_frame_player1_score": 0,
            "current_frame_player2_score": 0,
        ])
        XCTAssertEqual(model.myScore, 3)
        XCTAssertEqual(model.serverRevision, 8)
    }

    func testScoreUpdateSwapsSidesForPlayerTwo() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(viewerRole: "player2", isPlayer1: false))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 6,
            "player1_score": 3,
            "player2_score": 1,
            // 后端推送里的 my_score / opponent_score 恒为选手1视角。
            "my_score": 3,
            "opponent_score": 1,
            "current_frame_player1_score": 2,
            "current_frame_player2_score": 0,
        ])

        XCTAssertEqual(model.myScore, 1)
        XCTAssertEqual(model.opponentScore, 3)
        XCTAssertEqual(model.currentFrameMyScore, 0)
        XCTAssertEqual(model.currentFrameOpponentScore, 2)
    }

    func testRoundEndToastUsesViewerPerspective() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(viewerRole: "player2", isPlayer1: false, gameType: 1, extra: snookerV1Extra()))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        // 后端 actor 相对选手1：选手2 看到的是对手赢得本局。
        channel.send(WSMessageType.roundEnd, [
            "server_revision": 6,
            "player1_score": 3,
            "player2_score": 1,
            "winner": 1,
            "actor": "me",
        ])

        XCTAssertEqual(model.toastMessage, "对手赢得本局")
    }

    func testARecordedFrameShowsOnTheBoardWithoutAPopUp() async {
        for gameType in [2, 3, 4] {
            for viewerRole in ["player1", "referee"] {
                let server = MockHTTPServer()
                stubDetail(server, detailJSON(viewerRole: viewerRole, gameType: gameType))
                let channel = FakeLiveChannel()
                let (model, _) = await makeModel(server: server, channel: channel)
                await model.start()

                channel.send(WSMessageType.roundEnd, [
                    "server_revision": 6,
                    "player1_score": 0,
                    "player2_score": 1,
                    "winner": 2,
                    "actor": "opponent",
                ])

                XCTAssertEqual(model.opponentScore, 1)
                XCTAssertNil(model.toastMessage)
                model.stop()
            }
        }
    }

    // MARK: - 写锁与失败提示

    func testDuplicateTapWhileWriteInFlightIsIgnored() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        server.stub("POST", "/api/match/round/end", .json(["success": true, "server_revision": 6]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        let first = Task { await model.addRoundWin(winType: "normal") }
        await Task.yield()
        await model.addRoundWin(winType: "normal")
        await first.value

        XCTAssertEqual(server.requestCount("/api/match/round/end"), 1)
    }

    func testWriteWithoutScorePermissionOnlyShowsHint() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(canScore: false))
        let (model, _) = await makeModel(server: server)
        await model.start()

        await model.addRoundWin(winType: "normal")

        XCTAssertEqual(model.toastMessage, "当前只有裁判可以记分")
        XCTAssertEqual(server.requestCount("/api/match/round/end"), 0)
    }

    func testFailedWriteShowsServerMessage() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        server.stub("POST", "/api/match/round/end", .json([
            "success": false,
            "message": "比分已更新，请重试",
        ]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        await model.addRoundWin(winType: "normal")

        XCTAssertEqual(model.toastMessage, "比分已更新，请重试")
    }

    func testWritePayloadCarriesIdempotencyAndRevision() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(revision: 12))
        server.stub("POST", "/api/match/round/end", .json(["success": true, "server_revision": 13]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        await model.addRoundWin(winType: "break_clear", score: 1, winnerActor: 2)

        let body = try? XCTUnwrap(server.requests("/api/match/round/end").first).bodyJSON
        XCTAssertEqual((body?["match_id"] as? NSNumber)?.intValue, 88)
        XCTAssertEqual((body?["base_revision"] as? NSNumber)?.intValue, 12)
        XCTAssertEqual(body?["win_type"] as? String, "break_clear")
        XCTAssertEqual((body?["winner"] as? NSNumber)?.intValue, 2)
        XCTAssertFalse((body?["client_action_id"] as? String ?? "").isEmpty)
    }

    func testUndoRequestsSyncAndShowsResultMessage() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        server.stub("POST", "/api/match/undo", .json([
            "success": true,
            "server_revision": 6,
            "message": "已撤销上一步",
        ]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        await model.undo()

        await waitUntil { channel.syncRequests == 1 }
        XCTAssertEqual(model.toastMessage, "已撤销上一步")
    }

    // MARK: - 赛制

    func testSavingMatchFormatSendsOnlyRevisionAndUpdatesState() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(canChangeMatchFormat: true))
        server.stub("POST", "/api/match/format", .json([
            "success": true,
            "snapshot": [
                "game_type": 3,
                "server_revision": 6,
                "match_format": "race_to",
                "target_wins": 7,
                "can_change_match_format": true,
            ],
        ]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        model.toggleFormatEditor()
        model.selectFormatMode(PoolMatchFormat.raceTo)
        model.setDraftTargetWins(7)
        await model.saveMatchFormat()

        XCTAssertEqual(model.matchFormat, PoolMatchFormat.raceTo)
        XCTAssertEqual(model.targetWins, 7)
        XCTAssertEqual(model.matchFormatLabel, "抢 7")
        XCTAssertFalse(model.isFormatEditorShown)
        XCTAssertNil(model.toastMessage, "记分牌上已经是新赛制")
        XCTAssertEqual(model.serverRevision, 6)

        let request = try XCTUnwrap(server.requests("/api/match/format").first)
        XCTAssertNil(request.bodyJSON["client_action_id"], "赛制接口不带幂等键")
        XCTAssertEqual((request.bodyJSON["base_revision"] as? NSNumber)?.intValue, 5)
        XCTAssertEqual((request.bodyJSON["target_wins"] as? NSNumber)?.intValue, 7)
        XCTAssertEqual(request.bodyJSON["match_format"] as? String, "race_to")
    }

    func testFormatSaveFailureKeepsEditorAndShowsInlineError() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(canChangeMatchFormat: true))
        server.stub("POST", "/api/match/format", .json([
            "success": false,
            "message": "比分已变化，请重新核对",
        ]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        model.toggleFormatEditor()
        await model.saveMatchFormat()

        XCTAssertTrue(model.isFormatEditorShown)
        XCTAssertEqual(model.formatError, "比分已变化，请重新核对")
    }

    // MARK: - 结束流程

    func testRequestFinishShowsExactCopyThenSubmits() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(canRequestFinish: true))
        server.stub("POST", "/api/match/finish/request", .json(["success": true, "server_revision": 6]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        model.requestFinish()
        let confirm = model.confirm
        XCTAssertEqual(confirm?.title, "发起结束确认")
        XCTAssertEqual(confirm?.confirmTitle, "发起结束")
        XCTAssertEqual(confirm?.message, "比分将冻结，对手需在30秒内确认；期间你可撤销，无人处理则按当前比分自动结束，之后不能再提出异议。")

        model.acceptConfirm()
        await waitUntil { server.requestCount("/api/match/finish/request") == 1 }
        XCTAssertEqual(model.toastMessage, "已发起结束，等待对方确认")
    }

    func testResponderSeesDialogAndSwipeConfirmSubmitsConfirm() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            canConfirmFinish: true,
            canDisputeFinish: true,
            finishState: "pending_confirmation",
            finishRequestedBy: 99,
            remainingSeconds: 30
        ))
        server.stub("POST", "/api/match/finish/confirm", .json([
            "success": true,
            "server_revision": 6,
            "snapshot": ["status": 2, "server_revision": 6],
        ]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        XCTAssertTrue(model.showFinishConfirmDialog)
        XCTAssertEqual(model.finishConfirmView.title, "对手申请结束对局")
        XCTAssertEqual(model.finishSecondsLeft, 30)

        await model.commitSlide()

        XCTAssertEqual(server.requestCount("/api/match/finish/confirm"), 1)
        XCTAssertEqual(model.destination, .result(88))
        XCTAssertEqual(model.toastMessage, "已确认结束并完成结算")
    }

    /// 结束状态推送把确认能力与倒计时放在 `snapshot` 里，只读顶层会让对手端看不见确认弹层。
    func testFinishPushReadsNestedSnapshot() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        channel.send(WSMessageType.matchFinishRequest, [
            "server_revision": 6,
            "finish_state": "pending_confirmation",
            "finish_requested_by": 99,
            "snapshot": [
                "server_revision": 6,
                "status": 1,
                "finish_state": "pending_confirmation",
                "finish_requested_by": 99,
                "finish_request_remaining_seconds": 30,
                "can_confirm_finish": true,
                "can_dispute_finish": true,
                "player1_score": 3,
                "player2_score": 1,
            ],
        ])

        XCTAssertTrue(model.showFinishConfirmDialog)
        XCTAssertEqual(model.finishSecondsLeft, 30)
        XCTAssertEqual(model.myScore, 3)
    }

    func testDisputeFinishOnlySubmitsDispute() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            canConfirmFinish: true,
            canDisputeFinish: true,
            finishState: "pending_confirmation",
            finishRequestedBy: 99,
            remainingSeconds: 30
        ))
        server.stub("POST", "/api/match/finish/dispute", .json(["success": true, "server_revision": 6]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        await model.disputeFinish()

        XCTAssertEqual(server.requestCount("/api/match/finish/dispute"), 1)
        XCTAssertEqual(model.toastMessage, "已提出异议，对局继续")
    }

    func testRequesterSeesPanelAndCanWithdraw() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            canRequestFinish: true,
            canWithdrawFinish: true,
            finishState: "pending_confirmation",
            finishRequestedBy: 1,
            remainingSeconds: 20
        ))
        server.stub("POST", "/api/match/finish/withdraw", .json(["success": true, "server_revision": 6]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        XCTAssertFalse(model.showFinishConfirmDialog)
        XCTAssertTrue(model.showFinishConfirmPanel)
        XCTAssertTrue(model.finishConfirmView.showWithdraw)

        await model.withdrawFinish()
        XCTAssertEqual(server.requestCount("/api/match/finish/withdraw"), 1)
        XCTAssertEqual(model.toastMessage, "已撤销结束，对局继续")
    }

    func testRefereeFinishShowsFinalScoreAndSettlementCopy() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            viewerRole: "referee",
            isPlayer1: true,
            canFinish: true,
            myScore: 2,
            opponentScore: 1
        ))
        server.stub("POST", "/api/match/finish", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        model.finishMatch()
        XCTAssertEqual(model.confirm?.title, "确认最终比分并完成结算")
        XCTAssertEqual(model.confirm?.message, "双方最终比分：2 : 1\n\n完成后立即结算且无需选手确认")
        XCTAssertEqual(model.confirm?.confirmTitle, "确认完成")
        XCTAssertEqual(model.confirm?.cancelTitle, "继续记分")

        model.acceptConfirm()
        await waitUntil { model.destination == .result(88) }
        XCTAssertEqual(server.requestCount("/api/match/finish"), 1)
    }

    func testPlayerFinishAsksForConfirmationBeforeEnding() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(canFinish: true))
        server.stub("POST", "/api/match/finish", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        model.finishMatch()
        XCTAssertEqual(model.confirm?.title, "确认结束")
        XCTAssertEqual(model.confirm?.message, "当前比分：0 : 0\n\n确认后将立即结算并结束本场对局，操作不可撤销。")
        XCTAssertNil(server.requests("/api/match/finish").first)

        model.cancelConfirm()
        XCTAssertNil(model.confirm)
        XCTAssertEqual(server.requestCount("/api/match/finish"), 0)
    }

    func testFreePoolMatchCannotFinishBeforeFirstRound() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(canFinish: true, matchFormat: PoolMatchFormat.free))
        let (model, _) = await makeModel(server: server)
        await model.start()

        model.finishMatch()

        XCTAssertNil(model.confirm)
    }

    func testCountdownSettlesWithFreshReadAfterGrace() async {
        var current = Date(timeIntervalSince1970: 1_000)
        let recorder = DelayRecorder()
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            finishState: "pending_confirmation",
            finishRequestedBy: 99,
            remainingSeconds: 1
        ))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(
            server: server,
            channel: channel,
            now: { current },
            sleep: { recorder.record($0) }
        )
        await model.start()

        XCTAssertEqual(model.finishSecondsLeft, 1)
        // 宽限期满回源，服务端确认倒计时已归零。
        stubDetail(server, detailJSON(
            finishState: "pending_confirmation",
            finishRequestedBy: 99,
            remainingSeconds: 0
        ))
        current = current.addingTimeInterval(2)
        model.tick()
        await waitUntil { server.requestCount("/api/match/detail") == 2 }

        XCTAssertEqual(recorder.delays.first ?? 0, 3, accuracy: 0.001)
        XCTAssertEqual(model.finishSecondsLeft, 0)
    }

    // MARK: - 下一局

    func testNextRoundSettlesCurrentFrameThenStartsNext() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(frameStarted: true, frameMy: 3, frameOpponent: 1))
        server.stub("POST", "/api/match/round/end", .json(["success": true, "server_revision": 6]))
        server.stub("POST", "/api/match/round/start", .json([
            "success": true,
            "server_revision": 7,
            "round_no": 2,
        ]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        model.requestNextRound()
        XCTAssertEqual(model.confirm?.title, "开始下一局")
        XCTAssertEqual(model.confirm?.message, "将按当前局比分 3 : 1 自动判定我方赢下本局，并开始下一局。")

        model.acceptConfirm()
        await waitUntil { model.toastMessage == "第2局开始" }

        XCTAssertEqual(server.requestCount("/api/match/round/end"), 1)
        XCTAssertEqual(server.requestCount("/api/match/round/start"), 1)
    }

    // MARK: - 消息与结算

    func testMatchEndNavigatesToResultOnlyOnce() async {
        let settled = CallCounter()
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(status: 1, revision: 5))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel, onSettled: { settled.increment() })
        await model.start()

        channel.send(WSMessageType.matchEnd, [
            "server_revision": 6,
            "status": 2,
            "match_mode": "ranked",
            "player1_score": 2,
            "player2_score": 1,
        ])
        XCTAssertEqual(model.destination, .result(88))
        XCTAssertEqual(settled.count, 1)
        model.consumeDestination()

        channel.send(WSMessageType.matchEnd, [
            "server_revision": 7,
            "status": 2,
            "player1_score": 2,
            "player2_score": 1,
        ])
        XCTAssertNil(model.destination, "赛果只跳一次")
        XCTAssertEqual(settled.count, 2, "重复结束消息仍刷新活动数据")
    }

    func testRankInvalidationOnlyForDecisiveRankedParticipant() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        let invalidated = CallCounter()
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(
            server: server,
            channel: channel,
            onRankInvalidated: { invalidated.increment() }
        )
        await model.start()

        channel.send(WSMessageType.matchEnd, [
            "server_revision": 6,
            "status": 2,
            "match_mode": "ranked",
            "player1_score": 2,
            "player2_score": 1,
        ])
        XCTAssertEqual(invalidated.count, 1)

        channel.send(WSMessageType.matchEnd, [
            "server_revision": 7,
            "status": 2,
            "match_mode": "ranked",
            "player1_score": 2,
            "player2_score": 2,
        ])
        XCTAssertEqual(invalidated.count, 1, "平局不失效段位")
    }

    func testSyncWithCompletedStatusNavigatesToResult() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(revision: 5))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        channel.send(WSMessageType.sync, [
            "server_revision": 6,
            "status": 2,
            "match_mode": "practice",
            "player1_score": 1,
            "player2_score": 0,
        ])

        XCTAssertEqual(model.destination, .result(88))
    }

    func testRoleChangedReloadsCapabilitiesAndRequestsSync() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(viewerRole: "player1", canScore: false))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        XCTAssertFalse(model.viewerUi.showActionPanel)

        stubDetail(server, detailJSON(viewerRole: "referee", canScore: true, canUndo: true))
        channel.send(WSMessageType.matchRoleChanged, [:])

        await waitUntil { model.viewerRole == "referee" }
        XCTAssertTrue(model.viewerUi.showActionPanel)
        XCTAssertEqual(model.viewerUi.leftIdentity, "选手1")
        XCTAssertEqual(channel.syncRequests, 1)
        XCTAssertEqual(model.toastMessage, "你已接管本场记分")
    }

    // MARK: - 生命周期

    func testVisibilityTogglesChannelAndReloadsOnReturn() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        model.setVisible(false)
        XCTAssertEqual(channel.activeValues, [false])

        model.setVisible(true)
        await waitUntil { server.requestCount("/api/match/detail") == 2 }
        XCTAssertEqual(channel.activeValues, [false, true])
        XCTAssertEqual(channel.syncRequests, 1)
    }

    func testIdentityChangeStopsChannelAndDropsLateMessages() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(myScore: 2))
        let channel = FakeLiveChannel()
        let (model, session) = await makeModel(server: server, channel: channel)
        await model.start()
        XCTAssertEqual(channel.observerCount, 1)

        session.logout()
        model.handleIdentityChange()

        XCTAssertEqual(model.phase, .failed("登录状态已变更，请返回重试"))
        XCTAssertEqual(channel.observerCount, 0)
        XCTAssertGreaterThanOrEqual(channel.closeCount, 1)

        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 6,
            "player1_score": 9,
            "player2_score": 9,
        ])
        XCTAssertEqual(model.myScore, 2, "身份变化后的推送不得回写")
    }

    func testStopClosesChannelAndStopsObserving() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        model.stop()

        XCTAssertEqual(channel.closeCount, 1)
        XCTAssertEqual(channel.observerCount, 0)
    }

    // MARK: - 裁判二维码

    func testRefereeQRCodeLoadsImageAndClosesCleanly() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        server.stub("GET", "/api/match/referee/qrcode", .json([
            "success": true,
            "qrcode_data": "https://example.test/referee?token=secret",
            "expires_in_seconds": 120,
        ]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        await model.openRefereeQRCode()

        XCTAssertTrue(model.isRefereeQRCodePresented)
        XCTAssertFalse(model.refereeQRCodeContent.isEmpty)
        XCTAssertNotNil(model.refereeQRCodeImage)

        model.closeRefereeQRCode()
        XCTAssertFalse(model.isRefereeQRCodePresented)
        XCTAssertTrue(model.refereeQRCodeContent.isEmpty)
        XCTAssertNil(model.refereeQRCodeImage)
    }

    func testRefereeQRCodeFailureShowsRefreshHint() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        server.stub("GET", "/api/match/referee/qrcode", .json([
            "success": false,
            "message": "生成裁判码失败，请点击刷新",
        ]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        await model.openRefereeQRCode()

        XCTAssertEqual(model.refereeQRCodeError, "生成裁判码失败，请点击刷新")
        XCTAssertNil(model.refereeQRCodeImage)
    }

    func testLateRefereeQRCodeResultIsDroppedAfterClose() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        server.stub("GET", "/api/match/referee/qrcode") { _ in
            Thread.sleep(forTimeInterval: 0.2)
            return .json(["success": true, "qrcode_data": "late-token"])
        }
        let (model, _) = await makeModel(server: server)
        await model.start()

        let task = Task { await model.openRefereeQRCode() }
        try? await Task.sleep(for: .milliseconds(50))
        model.closeRefereeQRCode()
        await task.value

        XCTAssertFalse(model.isRefereeQRCodePresented)
        XCTAssertTrue(model.refereeQRCodeContent.isEmpty)
        XCTAssertNil(model.refereeQRCodeImage)
    }

    // MARK: - 返回与菜单

    func testBackAsksForConfirmationWithExactCopy() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        let (model, _) = await makeModel(server: server)
        await model.start()

        model.requestBack()
        XCTAssertEqual(model.confirm?.title, "暂时离开对局")
        XCTAssertEqual(model.confirm?.message, "离开页面不会结束对局或判负，可随时返回继续。")
        XCTAssertEqual(model.confirm?.confirmTitle, "离开")
        XCTAssertEqual(model.confirm?.cancelTitle, "继续对局")

        model.acceptConfirm()
        XCTAssertTrue(model.shouldDismiss)
    }

    func testLegacySnookerMenuEndsTheMatchUnlessChallengeSlider() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, extra: snookerV1Extra()))
        let (model, _) = await makeModel(server: server)
        await model.start()
        XCTAssertEqual(model.menuOptions.map(\.title), ["结束对局"])

        stubDetail(server, detailJSON(gameType: 1, challengeId: 7, extra: snookerV1Extra()))
        await model.retry()
        XCTAssertTrue(model.menuOptions.isEmpty)
        XCTAssertTrue(model.isChallengeMatchFinishSlider)
    }

    // MARK: - 中式八球与美式九球

    /// 抢 7 局、进行中；默认排位、无裁判。
    private func poolJSON(
        viewerRole: String = "player1",
        isPlayer1: Bool = true,
        gameType: Int = 3,
        my: Int = 3,
        opponent: Int = 4,
        matchMode: String = "ranked",
        matchFormat: String = PoolMatchFormat.raceTo,
        targetWins: Int = 7,
        canScore: Bool = true,
        extra: [String: Any] = [:]
    ) -> [String: Any] {
        detailJSON(
            viewerRole: viewerRole,
            isPlayer1: isPlayer1,
            gameType: gameType,
            canScore: canScore,
            canFinish: false,
            myScore: my,
            opponentScore: opponent,
            matchMode: matchMode,
            matchFormat: matchFormat,
            targetWins: targetWins,
            refereeBound: viewerRole == "referee",
            extra: extra
        )
    }

    /// 练习赛 4 : 6，对手再赢一局就结束。
    private var lastFrameJSON: [String: Any] { poolJSON(my: 4, opponent: 6, matchMode: "practice") }

    private let settledResponse: [String: Any] = [
        "success": true,
        "server_revision": 6,
        "snapshot": ["id": 88, "status": 2, "server_revision": 6, "my_score": 4, "opponent_score": 7],
    ]

    func testPoolPlayerRecordsTheOpponentFromBothSidesWithoutAPopUp() async throws {
        for gameType in [3, 4] {
            for isPlayer1 in [true, false] {
                let server = MockHTTPServer()
                stubDetail(server, poolJSON(viewerRole: isPlayer1 ? "player1" : "player2", isPlayer1: isPlayer1, gameType: gameType))
                server.stub("POST", "/api/match/round/end", .json(["success": true, "server_revision": 6]))
                let (model, _) = await makeModel(server: server)
                await model.start()
                XCTAssertTrue(model.isBoardLayout)
                XCTAssertTrue(model.isWinDialVisible)

                await model.tapWin(model.winDialOptions[2], actor: 2)

                let body = try XCTUnwrap(server.requests("/api/match/round/end").first).bodyJSON
                XCTAssertEqual(body["win_type"] as? String, gameType == 3 ? "break_clear" : "big_gold")
                XCTAssertEqual((body["score"] as? NSNumber)?.intValue, 1)
                XCTAssertEqual((body["winner"] as? NSNumber)?.intValue, isPlayer1 ? 2 : 1, "服务端的 actor 1 固定是选手1")
                XCTAssertNil(model.lastFrameWin)
                XCTAssertNil(model.toastMessage)
                model.stop()
            }
        }
    }

    func testAFrameThatWouldEndTheMatchAtOnceWaitsForTheSlide() async throws {
        let server = MockHTTPServer()
        stubDetail(server, lastFrameJSON)
        server.stub("POST", "/api/match/round/end", .json(settledResponse))
        let settled = CallCounter()
        let (model, _) = await makeModel(server: server, onSettled: { settled.increment() })
        await model.start()

        await model.tapWin(model.winDialOptions[0], actor: 2)
        XCTAssertEqual(server.requestCount("/api/match/round/end"), 0)
        XCTAssertEqual(model.lastFrameWin?.option.type, "normal")
        XCTAssertEqual(model.lastFrameScoreText, "4 : 7")

        await model.tapWin(model.winDialOptions[2], actor: 2)
        XCTAssertEqual(server.requestCount("/api/match/round/end"), 0, "改选胜法仍然要滑动")
        XCTAssertEqual(model.lastFrameWin?.option.type, "break_clear")

        await model.commitLastFrame()
        let body = try XCTUnwrap(server.requests("/api/match/round/end").first).bodyJSON
        XCTAssertEqual(server.requestCount("/api/match/round/end"), 1)
        XCTAssertEqual(body["win_type"] as? String, "break_clear")
        XCTAssertEqual((body["base_revision"] as? NSNumber)?.intValue, 5)
        XCTAssertEqual(model.destination, .result(88))
        XCTAssertEqual(settled.count, 1)
        XCTAssertNil(model.lastFrameWin)

        await model.commitLastFrame()
        XCTAssertEqual(server.requestCount("/api/match/round/end"), 1, "没有待确认的一局时不提交")
    }

    func testCancelUndoOrAChangeFromTheOtherPhoneDropsTheWaitingLastFrame() async {
        let drops: [(LiveMatchModel, FakeLiveChannel, MockHTTPServer) async -> Void] = [
            { model, _, _ in model.cancelLastFrame() },
            { model, _, _ in await model.undo() },
            { _, channel, _ in
                channel.send(WSMessageType.scoreUpdate, ["server_revision": 6, "player1_score": 4, "player2_score": 5])
            },
            // 裁判接管不改变修订号，选手随即只读。
            { [self] model, channel, server in
                stubDetail(server, poolJSON(my: 4, opponent: 6, matchMode: "practice", canScore: false, extra: ["referee_bound": true]))
                channel.send(WSMessageType.matchRoleChanged, [:])
                await waitUntil { !model.viewerUi.showActionPanel }
            },
        ]
        for drop in drops {
            let server = MockHTTPServer()
            stubDetail(server, lastFrameJSON)
            server.stub("POST", "/api/match/undo", .json(["success": false, "message": "没有可撤销的操作"]))
            let channel = FakeLiveChannel()
            let (model, _) = await makeModel(server: server, channel: channel)
            await model.start()
            await model.tapWin(model.winDialOptions[0], actor: 2)
            XCTAssertNotNil(model.lastFrameWin)

            await drop(model, channel, server)

            XCTAssertNil(model.lastFrameWin)
            XCTAssertEqual(server.requestCount("/api/match/round/end"), 0)
            model.stop()
        }
    }

    func testARankedMatchWithoutARefereeKeepsTheThirtySecondConfirmation() async {
        let server = MockHTTPServer()
        stubDetail(server, poolJSON(my: 4, opponent: 6))
        server.stub("POST", "/api/match/round/end", .json([
            "success": true,
            "server_revision": 6,
            "snapshot": [
                "id": 88, "status": 1, "server_revision": 6, "my_score": 4, "opponent_score": 7,
                "can_score": false, "can_undo": false, "can_withdraw_finish": true,
                "finish_state": "pending_confirmation", "finish_requested_by": 1, "finish_request_remaining_seconds": 30,
            ],
        ]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        await model.tapWin(model.winDialOptions[0], actor: 2)

        XCTAssertNil(model.lastFrameWin)
        XCTAssertEqual(server.requestCount("/api/match/round/end"), 1)
        XCTAssertEqual(model.viewerUi.showFinishWithdrawButton, true)
        XCTAssertFalse(model.isWinDialVisible)
        XCTAssertNil(model.destination)
    }

    func testThePoolRefereeSlidesOnlyForTheFrameThatWinsTheRace() async throws {
        let server = MockHTTPServer()
        stubDetail(server, poolJSON(viewerRole: "referee", my: 4, opponent: 6))
        server.stub("POST", "/api/match/round/end", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeModel(server: server)
        await model.start()
        XCTAssertEqual(model.refereeWinGroups.map(\.label), ["选手1", "选手2"])

        await model.tapWin(model.refereeWinGroups[1].options[0], actor: 2)
        XCTAssertEqual(model.lastFrameScoreText, "4 : 7")
        XCTAssertEqual(server.requestCount("/api/match/round/end"), 0)

        // 改记另一位选手：没到终点，直接记分。
        await model.tapWin(model.refereeWinGroups[0].options[1], actor: 1)
        let body = try XCTUnwrap(server.requests("/api/match/round/end").first).bodyJSON
        XCTAssertEqual((body["winner"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual(body["win_type"] as? String, "continue_clear")
        XCTAssertNil(model.lastFrameWin)
    }

    func testPoolMenuGivesUpOnlyARaceAndOnlyWhoeverMayScore() async {
        let cases: [([String: Any], [String])] = [
            (poolJSON(), ["邀请裁判", "认输整场比赛"]),
            (poolJSON(my: 0, opponent: 0), ["邀请裁判", "认输整场比赛"]),
            (poolJSON(matchFormat: PoolMatchFormat.free, targetWins: 0), ["邀请裁判"]),
            (poolJSON(viewerRole: "referee"), ["选手1认输整场比赛", "选手2认输整场比赛"]),
            (poolJSON(canScore: false, extra: ["referee_bound": true]), []),
        ]
        for (json, titles) in cases {
            let server = MockHTTPServer()
            stubDetail(server, json)
            let (model, _) = await makeModel(server: server)
            XCTAssertTrue(model.menuOptions.isEmpty, "还没读到对局时不给操作")
            await model.start()
            XCTAssertEqual(model.menuOptions.map(\.title), titles)
            XCTAssertEqual(model.menuOptions.filter(\.isDestructive).map(\.title), titles.filter { $0.contains("认输") })
            model.stop()
        }
    }

    func testGivingUpAPoolMatchStatesTheFinalScoreFirst() async throws {
        let cases: [(viewerRole: String, isPlayer1: Bool, menuIndex: Int, title: String, message: String, actor: Int)] = [
            ("player1", true, 1, "认输整场比赛", "最终比分记为 3 : 7，本场比赛将立即结束，按负场结算，不可撤销。", 1),
            ("player2", false, 1, "认输整场比赛", "最终比分记为 3 : 7，本场比赛将立即结束，按负场结算，不可撤销。", 2),
            ("referee", true, 0, "选手1认输整场比赛", "最终比分记为 3 : 7，本场比赛将立即结束，选手1按负场结算，不可撤销。", 1),
            ("referee", true, 1, "选手2认输整场比赛", "最终比分记为 7 : 4，本场比赛将立即结束，选手2按负场结算，不可撤销。", 2),
        ]
        for item in cases {
            let server = MockHTTPServer()
            stubDetail(server, poolJSON(viewerRole: item.viewerRole, isPlayer1: item.isPlayer1))
            server.stub("POST", "/api/match/concede", .json(settledResponse))
            let (model, _) = await makeModel(server: server)
            await model.start()

            model.selectMenu(model.menuOptions[item.menuIndex])
            XCTAssertEqual(model.confirm?.title, item.title)
            XCTAssertEqual(model.confirm?.message, item.message)
            XCTAssertEqual(model.confirm?.confirmTitle, "确认认输")
            model.cancelConfirm()
            XCTAssertEqual(server.requestCount("/api/match/concede"), 0)

            model.selectMenu(model.menuOptions[item.menuIndex])
            model.acceptConfirm()
            await waitUntil { model.destination == .result(88) }
            let body = try XCTUnwrap(server.requests("/api/match/concede").first).bodyJSON
            XCTAssertEqual((body["actor"] as? NSNumber)?.intValue, item.actor)
            XCTAssertEqual((body["base_revision"] as? NSNumber)?.intValue, 5)
            XCTAssertFalse((body["client_action_id"] as? String ?? "").isEmpty)
            model.stop()
        }
    }

    func testGivingUpIsNotSentWhenTheScoreChangedBehindTheDialog() async {
        let server = MockHTTPServer()
        stubDetail(server, poolJSON())
        server.stub("POST", "/api/match/concede", .json(settledResponse))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        model.selectMenu(model.menuOptions[1])
        channel.send(WSMessageType.scoreUpdate, ["server_revision": 6, "player1_score": 4, "player2_score": 4])
        model.acceptConfirm()

        await waitUntil { model.toastMessage == "比分已更新，请重试" }
        XCTAssertEqual(server.requestCount("/api/match/concede"), 0)
        XCTAssertNil(model.destination)
    }

    func testARefusedGiveUpShowsTheServerMessage() async {
        let server = MockHTTPServer()
        stubDetail(server, poolJSON())
        server.stub("POST", "/api/match/concede", .json(["success": false, "message": "请先处理结束确认"]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        model.selectMenu(model.menuOptions[1])
        model.acceptConfirm()

        await waitUntil { model.toastMessage == "请先处理结束确认" }
        XCTAssertNil(model.destination)
    }

    func testPoolCreatorCanCancelBeforeTheFirstFrameWhileTheOtherPlayerCannot() async {
        for gameType in [3, 4] {
            for (isPlayer1, my, expected) in [(true, 0, true), (false, 0, false), (true, 1, false)] {
                let server = MockHTTPServer()
                stubDetail(server, poolJSON(
                    viewerRole: isPlayer1 ? "player1" : "player2",
                    isPlayer1: isPlayer1,
                    gameType: gameType,
                    my: my,
                    opponent: 0
                ))
                let (model, _) = await makeModel(server: server)
                await model.start()
                XCTAssertEqual(model.showCancelUnscoredButton, expected)
                model.stop()
            }
        }
    }

    func testTheFormatEditorTakesThePlaceOfTheDialAndTheSameTapClosesIt() async {
        let server = MockHTTPServer()
        stubDetail(server, poolJSON(my: 0, opponent: 0, matchFormat: PoolMatchFormat.free, targetWins: 0, extra: ["can_change_match_format": true]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()
        XCTAssertFalse(model.isPoolFormatEditorVisible)
        XCTAssertEqual(model.matchFormatLabel, "自由局数")

        model.toggleFormatEditor()
        XCTAssertTrue(model.isPoolFormatEditorVisible)
        model.toggleFormatEditor()
        XCTAssertFalse(model.isPoolFormatEditorVisible)

        // 对手先记了一局：不能再改，编辑卡片让回拨盘。
        model.toggleFormatEditor()
        channel.send(WSMessageType.scoreUpdate, ["server_revision": 6, "player1_score": 1, "player2_score": 0, "can_change_match_format": false])
        XCTAssertFalse(model.isPoolFormatEditorVisible)
        XCTAssertTrue(model.isWinDialVisible)
    }

    func testInARaceToOneOpeningTheFormatEditorDropsTheWaitingFrame() async {
        let server = MockHTTPServer()
        stubDetail(server, poolJSON(my: 0, opponent: 0, matchMode: "practice", targetWins: 1, extra: ["can_change_match_format": true]))
        let (model, _) = await makeModel(server: server)
        await model.start()
        await model.tapWin(model.winDialOptions[0], actor: 2)
        XCTAssertEqual(model.lastFrameScoreText, "0 : 1")

        model.toggleFormatEditor()
        XCTAssertNil(model.lastFrameWin)
        model.toggleFormatEditor()
        XCTAssertNil(model.lastFrameWin)
        XCTAssertEqual(server.requestCount("/api/match/round/end"), 0)
    }

    func testPoolLastWinFollowsPushesAndClearsAfterUndo() async {
        let server = MockHTTPServer()
        stubDetail(server, poolJSON(my: 0, opponent: 0))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()
        XCTAssertNil(model.boardLastScore)
        XCTAssertFalse(model.hasRecordedWin)

        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 6,
            "player1_score": 0,
            "player2_score": 1,
            "last_action": ["action_type": "win", "actor": 2, "score_change": 1, "description": "对手炸清，赢下本局"],
        ])
        XCTAssertEqual(model.boardLastScore, BoardLastScore(side: 1, text: "炸清", isFoul: false))
        XCTAssertTrue(model.hasRecordedWin)

        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 7,
            "player1_score": 0,
            "player2_score": 0,
            "last_action": NSNull(),
        ])
        XCTAssertNil(model.boardLastScore)
        XCTAssertFalse(model.hasRecordedWin)
    }

    // MARK: - 九球追分

    func testNineBallRefereeFoulSendsActorWithoutScore() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            viewerRole: "referee",
            gameType: 2,
            extra: ["can_change_match_format": false]
        ))
        server.stub("POST", "/api/match/foul", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        await model.foul(actor: 1)

        let body = try? XCTUnwrap(server.requests("/api/match/foul").first).bodyJSON
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 1)
        XCTAssertNil(body?["score"], "九球犯规不带分值")
        XCTAssertNil(model.toastMessage, "分数由记分牌反馈，不再弹提示")
        XCTAssertEqual(model.refereeWinGroups.map(\.label), ["选手1", "选手2"])
        XCTAssertEqual(model.refereeWinGroups.map(\.foulScoringLabel), ["选手2", "选手1"])
    }

    func testNineBallPlayerRecordsTheOpponentFromBothSides() async {
        for isPlayer1 in [true, false] {
            let server = MockHTTPServer()
            stubDetail(server, detailJSON(viewerRole: isPlayer1 ? "player1" : "player2", isPlayer1: isPlayer1, gameType: 2))
            server.stub("POST", "/api/match/round/end", .json(["success": true, "server_revision": 6]))
            server.stub("POST", "/api/match/foul", .json(["success": true, "server_revision": 7]))
            let (model, _) = await makeModel(server: server)
            await model.start()
            XCTAssertTrue(model.isBoardLayout)
            XCTAssertTrue(model.isWinDialVisible)

            // 服务端的 actor 1 固定是选手1。
            let opponent = isPlayer1 ? 2 : 1
            let option = model.winDialOptions[1]
            await model.addRoundWin(winType: option.type, score: option.score, winnerActor: 2)
            let win = try? XCTUnwrap(server.requests("/api/match/round/end").first).bodyJSON
            XCTAssertEqual(win?["win_type"] as? String, "small_gold")
            XCTAssertEqual((win?["score"] as? NSNumber)?.intValue, 7)
            XCTAssertEqual((win?["winner"] as? NSNumber)?.intValue, opponent)

            await model.foul(actor: 2)
            let foul = try? XCTUnwrap(server.requests("/api/match/foul").first).bodyJSON
            XCTAssertEqual((foul?["actor"] as? NSNumber)?.intValue, opponent, "对手犯规，我方得分")
        }
    }

    func testNineBallMenuOnlyInvitesARefereeAndIsEmptyOnceNobodyCan() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 2, challengeId: 7))
        let (model, _) = await makeModel(server: server)
        await model.start()
        XCTAssertEqual(model.menuOptions.map(\.title), ["邀请裁判"])

        stubDetail(server, detailJSON(viewerRole: "referee", gameType: 2, refereeBound: true))
        await model.retry()
        XCTAssertTrue(model.menuOptions.isEmpty)
        XCTAssertTrue(model.isWinDialVisible)

        stubDetail(server, detailJSON(gameType: 2, canScore: false, canUndo: false, canFinish: false, refereeBound: true))
        await model.retry()
        XCTAssertTrue(model.menuOptions.isEmpty)
        XCTAssertTrue(model.isBoardLayout)
        XCTAssertFalse(model.isWinDialVisible, "裁判接管后选手端只读")
    }

    func testNineBallLastScoreFollowsPushesAndClearsAfterUndo() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 2))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()
        XCTAssertNil(model.boardLastScore)
        XCTAssertFalse(model.hasRecordedWin)

        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 6,
            "player1_score": 1,
            "player2_score": 0,
            "last_action": ["action_type": "foul", "actor": 2, "score_change": 1, "description": "对手犯规，我方得1分"],
        ])
        XCTAssertEqual(model.boardLastScore, BoardLastScore(side: 0, text: "对手犯规 +1", isFoul: true))
        XCTAssertTrue(model.hasRecordedWin)

        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 7,
            "player1_score": 0,
            "player2_score": 0,
            "last_action": NSNull(),
        ])
        XCTAssertNil(model.boardLastScore)
        XCTAssertFalse(model.hasRecordedWin)
    }

    // MARK: - 斯诺克 V1

    private func snookerV1Extra(
        redBallCount: Int = 3,
        clearanceStarted: Bool = false,
        clearedColors: [Int] = [],
        expectedClearanceScore: Int = 0,
        clearanceCompleted: Bool = false,
        canChangeFormat: Bool = false
    ) -> [String: Any] {
        [
            "snooker_rules_version": 1,
            "snooker_format": "free",
            "snooker_target_wins": 0,
            "can_change_snooker_format": canChangeFormat,
            "red_ball_count": redBallCount,
            "snooker_clearance_started": clearanceStarted,
            "snooker_cleared_colors": clearedColors,
            "snooker_expected_clearance_score": expectedClearanceScore,
            "snooker_clearance_completed": clearanceCompleted,
        ]
    }

    func testSnookerV1ScoreSendsActorAndScore() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, extra: snookerV1Extra()))
        server.stub("POST", "/api/match/score", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        XCTAssertEqual(model.snookerRedBallText, "红球 3/15")
        await model.addSnookerScore(1)

        let body = try? XCTUnwrap(server.requests("/api/match/score").first).bodyJSON
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 2, "选手端只给对手计分")
        XCTAssertEqual((body?["score"] as? NSNumber)?.intValue, 1)
        XCTAssertNil(model.toastMessage, "分数由记分牌反馈，不再弹提示")
    }

    func testSnookerV1ClearanceBlocksOutOfOrderColors() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, extra: snookerV1Extra(
            redBallCount: 15,
            clearanceStarted: true,
            clearedColors: [2, 3],
            expectedClearanceScore: 4
        )))
        let (model, _) = await makeModel(server: server)
        await model.start()

        XCTAssertTrue(model.isSnookerRedDisabled)
        XCTAssertTrue(model.isSnookerScoreDisabled(2))
        XCTAssertFalse(model.isSnookerScoreDisabled(4))
        XCTAssertTrue(model.snookerRedHintText.contains("下一颗：咖啡球"))

        await model.addSnookerScore(5)
        XCTAssertEqual(model.toastMessage, "请先记 咖啡球")
        XCTAssertEqual(server.requestCount("/api/match/score"), 0)
    }

    func testSnookerV1FoulByScoreSendsFoulingActorAndScore() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            viewerRole: "referee",
            gameType: 1,
            extra: snookerV1Extra()
        ))
        server.stub("POST", "/api/match/foul", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        model.selectSnookerFoulingActor(2)
        await model.foulByScore(7)

        let body = try? XCTUnwrap(server.requests("/api/match/foul").first).bodyJSON
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 2)
        XCTAssertEqual((body?["score"] as? NSNumber)?.intValue, 7)
        XCTAssertNil(model.toastMessage, "分数由记分牌反馈，不再弹提示")
    }

    func testSnookerV1PlayerFoulGivesPointsToOpponent() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, extra: snookerV1Extra()))
        server.stub("POST", "/api/match/foul", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        XCTAssertEqual(model.snookerFoulTitle, "犯规")
        await model.foulByScore(4)

        let body = try? XCTUnwrap(server.requests("/api/match/foul").first).bodyJSON
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 1, "选手端只记录自己的犯规")
        XCTAssertNil(model.toastMessage, "分数由记分牌反馈，不再弹提示")
    }

    func testSnookerV1ScoreBeforeFrameStartsOnlyShowsHint() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(gameType: 1, frameStarted: false, extra: snookerV1Extra()))
        let (model, _) = await makeModel(server: server)
        await model.start()

        await model.addSnookerScore(1)

        XCTAssertEqual(model.toastMessage, "请先开始下一局")
        XCTAssertEqual(server.requestCount("/api/match/score"), 0)
    }

    // MARK: - 斯诺克 V2

    private func snookerV2Extra(
        ballOn: String = "red",
        phase: String = "reds",
        striker: Int = 1,
        redsRemaining: Int = 10,
        freeBallAvailable: Bool = false,
        cueBallInHand: Bool = false,
        missWarning: Bool = false,
        respottedBlackPending: Bool = false,
        pendingConcessionActor: Int = 0,
        pendingConcessionScope: String = "",
        canChangeFormat: Bool = true
    ) -> [String: Any] {
        [
            "snooker_rules_version": 2,
            "snooker_format": "race_to",
            "snooker_target_wins": 3,
            "best_of_frames": 5,
            "can_change_snooker_format": canChangeFormat,
            "starting_actor": 1,
            "snooker_phase": phase,
            "snooker_ball_on": ballOn,
            "snooker_striker": striker,
            "snooker_visit_no": 2,
            "snooker_current_break": 5,
            "snooker_reds_remaining": redsRemaining,
            "snooker_free_ball_available": freeBallAvailable,
            "snooker_cue_ball_in_hand": cueBallInHand,
            "snooker_miss_warning_active": missWarning,
            "snooker_respotted_black_pending": respottedBlackPending,
            "snooker_pending_concession_actor": pendingConcessionActor,
            "snooker_pending_concession_scope": pendingConcessionScope,
            "red_ball_count": 0,
            "snooker_clearance_started": false,
            "snooker_cleared_colors": [],
            "snooker_expected_clearance_score": 0,
            "snooker_clearance_completed": false,
        ]
    }

    private func makeSnookerV2Model(
        _ server: MockHTTPServer,
        viewerRole: String = "player1",
        isPlayer1: Bool = true,
        extra: [String: Any]? = nil
    ) async -> (LiveMatchModel, SessionStore) {
        stubDetail(server, detailJSON(
            viewerRole: viewerRole,
            isPlayer1: isPlayer1,
            gameType: 1,
            extra: extra ?? snookerV2Extra()
        ))
        let (model, session) = await makeModel(server: server)
        await model.start()
        return (model, session)
    }

    func testTickFollowsLiveConnectionDropAndRecovery() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON())
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()
        XCTAssertTrue(model.isConnected)

        channel.isConnected = false
        model.tick()
        XCTAssertFalse(model.isConnected, "断线后不再显示已同步")

        channel.isConnected = true
        model.tick()
        XCTAssertTrue(model.isConnected, "重连后恢复")
    }

    func testSnookerV2PotSendsStrokeAndNavigatesOnFinishedMatch() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json([
            "success": true,
            "snapshot": ["status": 2, "server_revision": 6],
        ]))
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "player2", isPlayer1: false)

        XCTAssertEqual(model.snookerV2PotOptions.map(\.key), ["red"])
        XCTAssertEqual(model.snookerV2BallOnLabel, "红球")

        await model.potSnookerV2Ball(SnookerV2.balls[0])

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual(body?["outcome"] as? String, "pot")
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual((body?["ball_on_value"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual((body?["potted_reds"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual(body?["ball_on_potted"] as? Bool, false)
        XCTAssertNil(model.toastMessage, "分数由记分牌反馈，不再弹提示")
        XCTAssertEqual(model.destination, .result(88))
    }

    func testSnookerDialHubTapRecordsOneRedForStriker() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server, extra: snookerV2Extra(striker: 2))

        XCTAssertEqual(model.snookerDialView.status, "")
        await model.tapSnookerDialHub()

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 2)
        XCTAssertEqual((body?["potted_reds"] as? NSNumber)?.intValue, 1)
        XCTAssertNil(model.choice, "轻点红球不弹出数量选择")
    }

    func testSnookerDialClosedColoursDoNotScoreWhileRedIsOn() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "player2", isPlayer1: false)

        await model.tapSnookerDialBall(5)

        XCTAssertEqual(server.requestCount("/api/match/snooker/stroke"), 0)
    }

    func testSnookerDialOpenColourRecordsThatColour() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "player2", isPlayer1: false, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red"))

        XCTAssertEqual(model.snookerDialView.tip, "轻点红球 +1，按住滑选彩球")
        XCTAssertTrue(model.openSnookerDialColors())
        XCTAssertTrue(model.isSnookerDialColorsOpen)
        XCTAssertEqual(server.requestCount("/api/match/snooker/stroke"), 0, "长按本身不记分")

        await model.tapSnookerDialBall(5)
        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual((body?["ball_on_value"] as? NSNumber)?.intValue, 5)
        XCTAssertEqual((body?["potted_reds"] as? NSNumber)?.intValue, 0)
        XCTAssertEqual(body?["ball_on_potted"] as? Bool, true)
        XCTAssertFalse(model.isSnookerDialColorsOpen, "选完彩球回到红球")
        XCTAssertEqual(model.snookerDialView.hub.value, 1)
    }

    func testSnookerDialColourNeedsRecordedRedWhileRedsRemain() async {
        // 还没记红球；以及红球是上一方记的、对手刚要上手。
        for extra in [snookerV2Extra(striker: 2), snookerV2Extra(ballOn: "color_choice", phase: "color_after_red", striker: 1)] {
            let server = MockHTTPServer()
            let (model, _) = await makeSnookerV2Model(server, extra: extra)

            XCTAssertFalse(model.openSnookerDialColors())
            await model.holdSnookerDialHub()
            await model.potSnookerV2Ball(SnookerV2.balls[4])

            XCTAssertEqual(model.toastMessage, "先记一颗红球，再选彩球")
            XCTAssertEqual(server.requestCount("/api/match/snooker/stroke"), 0, "长按既不记彩球也不误记红球")
        }
    }

    func testSnookerDialSlidePicksBallUnderFingerOnRelease() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(server, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red", striker: 2))
        let blue = SnookerDial.ballCenter(5)

        model.slideSnookerDial(x: blue.x, y: blue.y)
        XCTAssertEqual(model.releaseSnookerDial(), 0, "没按住展开时滑动无效")

        model.openSnookerDialColors()
        model.slideSnookerDial(x: blue.x, y: blue.y)
        XCTAssertEqual(model.snookerDialView.hub.title, "蓝球")
        XCTAssertEqual(model.releaseSnookerDial(), 5)
        XCTAssertFalse(model.isSnookerDialColorsOpen, "松手回到红球")
        XCTAssertEqual(model.snookerDialView.hub.value, 1)

        model.openSnookerDialColors()
        model.slideSnookerDial(x: blue.x, y: blue.y)
        model.slideSnookerDial(x: SnookerDial.center.x, y: SnookerDial.center.y)
        XCTAssertEqual(model.releaseSnookerDial(), 0, "滑回中心松手不记分")
        XCTAssertFalse(model.isSnookerDialColorsOpen)
    }

    func testSnookerDialHubClosesOpenColours() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(server, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red", striker: 2))

        model.openSnookerDialColors()
        XCTAssertEqual(model.snookerDialView.hub.title, "取消")
        await model.tapSnookerDialHub()

        XCTAssertFalse(model.isSnookerDialColorsOpen)
        XCTAssertEqual(server.requestCount("/api/match/snooker/stroke"), 0)
    }

    func testSnookerDialNextRedNeedsNoColourFirst() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "player2", isPlayer1: false, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red"))

        await model.tapSnookerDialHub()

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual((body?["ball_on_value"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual((body?["potted_reds"] as? NSNumber)?.intValue, 1)
    }

    func testSnookerDialMissedColourAfterLastRedAsksNothing() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "player2", isPlayer1: false, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red", redsRemaining: 0))

        XCTAssertEqual(model.snookerDialView.hub.title, "没进")
        await model.tapSnookerDialHub()

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual(body?["outcome"] as? String, "no_score")
        XCTAssertNil(model.choice)
        XCTAssertEqual(model.toastMessage, "已记录没进")
    }

    func testSnookerDialWaitsForTheColourAfterMyLastRed() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (waiting, _) = await makeSnookerV2Model(server, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red", striker: 1, redsRemaining: 0))

        XCTAssertEqual(waiting.snookerDialView.hub.title, "等待中")
        XCTAssertEqual(waiting.snookerDialTip, "等对手记完彩球")
        await waiting.tapSnookerDialHub()
        await waiting.holdSnookerDialHub()
        XCTAssertTrue(server.requests("/api/match/snooker/stroke").isEmpty)

        // 对手记了彩球（仍轮我方）或记了没进（换对手），都会进入清彩。
        for striker in [1, 2] {
            let (settled, _) = await makeSnookerV2Model(server, extra: snookerV2Extra(ballOn: "yellow", phase: "colors", striker: striker, redsRemaining: 0))
            XCTAssertEqual(settled.snookerDialView.hub.title, "黄球")
            XCTAssertFalse(settled.snookerDialView.hub.disabled)
        }
    }

    func testSnookerRefereeKeepsShotByShotDial() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "referee", extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red"))

        XCTAssertTrue(model.snookerDialView.hub.disabled, "任选彩球时中心按钮不记分")
        XCTAssertTrue(model.snookerDialView.balls.allSatisfy(\.open))
    }

    func testSnookerFoulSheetLabelsNameOffenderAndScorer() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "referee", extra: snookerV2Extra(ballOn: "blue", phase: "colors", redsRemaining: 0))

        XCTAssertEqual(model.snookerFoulActorLabel, "选手1")
        XCTAssertEqual(model.snookerFoulScorerLabel, "选手2")
        XCTAssertEqual(model.snookerFoulResolutions.map(\.label), ["选手2从现状击球", "由选手1从现状继续", "复原球位，由选手1重打"])
        XCTAssertEqual(model.snookerFoulMinimumPenalty, 5)
    }

    func testSnookerFoulColourChoiceRaisesPenaltyToMinimum() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(server, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red"))

        model.setSnookerFoulPenalty(4)
        model.selectSnookerFoulBallOnValue(6)

        XCTAssertEqual(model.snookerFoulMinimumPenalty, 6)
        XCTAssertEqual(model.snookerFoulPenalty, 6, "选定目标彩球后罚分抬到最低值")
    }

    func testSnookerV2ColorPotUsesServerBallOn() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "player2", isPlayer1: false, extra: snookerV2Extra(ballOn: "yellow", phase: "colors"))

        await model.potSnookerV2Ball(SnookerV2.balls[1])

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual((body?["ball_on_value"] as? NSNumber)?.intValue, 2)
        XCTAssertEqual(body?["ball_on_potted"] as? Bool, true)
        XCTAssertNil(model.toastMessage, "分数由记分牌反馈，不再弹提示")
    }

    func testSnookerPlayerOnMyTurnStillScoresOpponentButNotMyMissOrFreeBall() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server, extra: snookerV2Extra(freeBallAvailable: true))
        XCTAssertFalse(model.canRecordSnookerMiss)
        model.startSnookerV2FreeBall()
        await model.snookerV2NoScore()
        XCTAssertNil(model.choice)
        XCTAssertEqual(server.requestCount("/api/match/snooker/stroke"), 0)

        await model.tapSnookerDialHub()
        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 2, "换手由这一杆自动推断")
    }

    func testSnookerPlayerRecordsOwnFoulOnOpponentTurn() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server, extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red", striker: 2))

        XCTAssertEqual(model.snookerFoulState.ballOn, "red", "我方上手从红球开始")
        model.slideSnookerFoul(dx: -60, dy: 20)
        XCTAssertEqual(model.releaseSnookerFoul(), 0, "没按住展开时滑动无效")

        model.openSnookerFoulFan()
        XCTAssertEqual(model.snookerDialTip, "滑到罚分上松手记录")
        model.slideSnookerFoul(dx: -60, dy: 20)
        XCTAssertEqual(model.snookerDialTip, "犯规 6 分")
        model.slideSnookerFoul(dx: 0, dy: 0)
        XCTAssertEqual(model.releaseSnookerFoul(), 0, "滑回按钮松手不记录")
        XCTAssertFalse(model.isSnookerFoulFanOpen)

        model.openSnookerFoulFan()
        model.slideSnookerFoul(dx: -60, dy: 20)
        let penalty = model.releaseSnookerFoul()
        XCTAssertEqual(server.requestCount("/api/match/snooker/stroke"), 0)
        await model.recordSnookerFoul(penalty: penalty)

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual(body?["outcome"] as? String, "foul")
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual((body?["ball_on_value"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual((body?["penalty"] as? NSNumber)?.intValue, 6)
        XCTAssertEqual((body?["reds_removed"] as? NSNumber)?.intValue, 0)
        XCTAssertEqual(body?["foul_resolution"] as? String, "incoming_plays")
        XCTAssertNil(model.toastMessage, "分数由记分牌反馈，不再弹提示")
    }

    func testSnookerPlayerFoulBelowBallOnIsNotPickable() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(server, extra: snookerV2Extra(ballOn: "pink", phase: "colors", redsRemaining: 0))

        XCTAssertEqual(model.snookerPlayerFoulMinimum, 6)
        model.openSnookerFoulFan()
        model.slideSnookerFoul(dx: -60, dy: -20)
        XCTAssertEqual(model.releaseSnookerFoul(), 0)
        await model.recordSnookerFoul(penalty: 5)
        XCTAssertEqual(server.requestCount("/api/match/snooker/stroke"), 0)
    }

    func testSnookerConcedeFrameOnlyOnceOpponentIsOutOfReach() async {
        // 粉、黑还剩 13 分。
        for (mine, theirs, over, concede) in [(20, 33, false, false), (20, 34, true, true), (34, 20, true, false)] {
            let server = MockHTTPServer()
            server.stub("POST", "/api/match/snooker/frame-action", .json(["success": true, "server_revision": 6]))
            stubDetail(server, detailJSON(
                gameType: 1,
                frameMy: mine,
                frameOpponent: theirs,
                extra: snookerV2Extra(ballOn: "pink", phase: "colors", redsRemaining: 0)
            ))
            let (model, _) = await makeModel(server: server)
            await model.start()

            XCTAssertEqual(model.snookerRemainingPoints, 13)
            XCTAssertEqual(model.isSnookerOverScored, over)
            XCTAssertEqual(model.canConcedeSnookerFrame, concede)

            await model.concedeSnookerFrame()
            XCTAssertNil(model.confirm, "滑动本身就是确认，不再弹窗")
            guard concede else {
                XCTAssertEqual(server.requestCount("/api/match/snooker/frame-action"), 0)
                continue
            }
            let body = try? XCTUnwrap(server.requests("/api/match/snooker/frame-action").first).bodyJSON
            XCTAssertEqual(body?["action"] as? String, "concede_frame")
            XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 1)
            XCTAssertEqual(body?["start_next_frame"] as? Bool, true)
        }
    }

    private static let undoAfterConcession = "/api/match/undo"

    /// 我方被超分：粉、黑还剩 13 分，落后 14 分。
    private func overScoredDetail(opponentScore: Int = 0, format: String = "free") -> [String: Any] {
        var extra = snookerV2Extra(ballOn: "pink", phase: "colors", redsRemaining: 0)
        extra["snooker_format"] = format
        return detailJSON(
            gameType: 1,
            canFinish: false,
            opponentScore: opponentScore,
            frameMy: 20,
            frameOpponent: 34,
            extra: extra
        )
    }

    /// 认输后服务端直接开好第 2 局：不再给常规撤销，自由局数仍可结束整场。
    private func nextFrameResponse(revision: Int64 = 7, frameStarted: Bool = true) -> [String: Any] {
        var extra = snookerV2Extra(redsRemaining: 15)
        extra["snooker_format"] = "free"
        return [
            "success": true,
            "server_revision": revision,
            "snapshot": detailJSON(
                gameType: 1,
                revision: revision,
                canUndo: !frameStarted,
                opponentScore: 1,
                frameStarted: frameStarted,
                currentRound: frameStarted ? 2 : 1,
                extra: extra
            ),
        ]
    }

    private func concededModel(
        _ server: MockHTTPServer,
        channel: FakeLiveChannel,
        sleep: @escaping (TimeInterval) async throws -> Void
    ) async -> LiveMatchModel {
        stubDetail(server, overScoredDetail())
        server.stub("POST", "/api/match/snooker/frame-action", .json(nextFrameResponse()))
        let (model, _) = await makeModel(server: server, channel: channel, sleep: sleep)
        await model.start()
        XCTAssertEqual(model.concedeSliderLabel, "右滑认输本局")
        XCTAssertFalse(model.showConcedeUndo)
        await model.concedeSnookerFrame()
        return model
    }

    func testSnookerConcessionGoesStraightToNextFrameAndHidesUndoAfterCountdown() async {
        let server = MockHTTPServer()
        var slept: [TimeInterval] = []
        var expired = false
        let model = await concededModel(server, channel: FakeLiveChannel()) { seconds in
            slept.append(seconds)
            while !expired { try await Task.sleep(nanoseconds: 1_000_000) }
        }

        XCTAssertTrue(model.currentFrameStarted)
        XCTAssertEqual(model.currentRound, 2)
        XCTAssertTrue(model.showConcedeUndo)
        XCTAssertFalse(model.canConcedeSnookerFrame)
        XCTAssertNil(model.toastMessage, "倒计时条已经说明结果")
        await waitUntil { slept == [5] }

        expired = true
        await waitUntil { !model.showConcedeUndo }
        XCTAssertFalse(model.viewerUi.showUndoButton, "倒计时结束后不再能撤销认输")
        XCTAssertTrue(model.viewerUi.showFinishButton, "新局还没记分时自由局数仍可结束整场")
        model.finishMatch()
        XCTAssertEqual(model.confirm?.kind, .finishMatch)
    }

    func testSnookerConcessionUndoReturnsToConcededFrame() async {
        let server = MockHTTPServer()
        let model = await concededModel(server, channel: FakeLiveChannel()) { _ in
            try await Task.sleep(for: .seconds(60))
        }

        // 撤销失败：仍在新局，重新给出撤销时间。
        server.stub("POST", Self.undoAfterConcession, .json(["success": false, "message": "网络繁忙"], status: 500))
        await model.undoConcession()
        XCTAssertTrue(model.showConcedeUndo)
        XCTAssertEqual(model.concedeUndo?.isPending, false)

        var restored = overScoredDetail()
        restored["server_revision"] = 8
        server.stub("POST", Self.undoAfterConcession, .json(["success": true, "server_revision": 8, "snapshot": restored]))
        await model.undoConcession()
        XCTAssertEqual(server.requestCount(Self.undoAfterConcession), 2)
        XCTAssertNil(model.concedeUndo)
        XCTAssertEqual(model.currentRound, 1)
        XCTAssertEqual(model.currentFrameOpponentScore, 34)
        XCTAssertTrue(model.canConcedeSnookerFrame)

        await model.undoConcession()
        XCTAssertEqual(server.requestCount(Self.undoAfterConcession), 2, "倒计时外不能再撤销认输")
    }

    func testSnookerConcessionUndoDisappearsOnceNextFrameMovesOn() async {
        let server = MockHTTPServer()
        let channel = FakeLiveChannel()
        let model = await concededModel(server, channel: channel) { _ in
            try await Task.sleep(for: .seconds(60))
        }
        XCTAssertTrue(model.showConcedeUndo)

        channel.send(WSMessageType.scoreUpdate, ["server_revision": 8, "player1_score": 0, "player2_score": 1, "can_undo": true])
        XCTAssertFalse(model.showConcedeUndo)
        XCTAssertTrue(model.canUndo, "第一杆后恢复常规撤销")
    }

    func testSnookerConcessionWithoutNextFrameHasNoCountdown() async {
        // 旧服务端忽略 start_next_frame，停在局间页面。
        let server = MockHTTPServer()
        stubDetail(server, overScoredDetail())
        server.stub("POST", "/api/match/snooker/frame-action", .json(nextFrameResponse(revision: 6, frameStarted: false)))
        let (model, _) = await makeModel(server: server)
        await model.start()
        await model.concedeSnookerFrame()
        XCTAssertFalse(model.currentFrameStarted)
        XCTAssertNil(model.concedeUndo)

        // 抢 3 局、对方已有 2 胜：认输即结束整场。
        let decider = MockHTTPServer()
        stubDetail(decider, overScoredDetail(opponentScore: 2, format: "race_to"))
        let (deciding, _) = await makeModel(server: decider)
        await deciding.start()
        XCTAssertEqual(deciding.concedeSliderLabel, "右滑认输，结束比赛")
    }

    func testSnookerOpponentConcessionAnnouncesNextFrame() async {
        for (isPlayer1, expected) in [(false, "对手认输，第2局开始"), (true, nil)] as [(Bool, String?)] {
            let server = MockHTTPServer()
            let channel = FakeLiveChannel()
            stubDetail(server, detailJSON(
                viewerRole: isPlayer1 ? "player1" : "player2",
                isPlayer1: isPlayer1,
                gameType: 1,
                extra: snookerV2Extra()
            ))
            let (model, _) = await makeModel(server: server, channel: channel)
            await model.start()

            channel.send(WSMessageType.roundEnd, [
                "match_id": 88,
                "server_revision": 7,
                "player1_score": 0,
                "player2_score": 1,
                "winner": 2,
                "actor": "opponent",
                "round_no": 1,
                "current_round": 2,
                "current_frame_started": true,
                "current_frame_player1_score": 0,
                "current_frame_player2_score": 0,
            ])
            XCTAssertEqual(model.toastMessage, expected)
            XCTAssertEqual(model.currentRound, 2)
        }
    }

    func testSnookerV2NoScoreSendsBallOnWithoutScore() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "player2", isPlayer1: false)

        XCTAssertTrue(model.canRecordSnookerMiss)
        await model.snookerV2NoScore()

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual(body?["outcome"] as? String, "no_score")
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual((body?["ball_on_value"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual(model.toastMessage, "已记录没进")
    }

    func testSnookerV2FreeBallWalksChoiceSheetsForRed() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(
            server,
            viewerRole: "player2", isPlayer1: false,
            extra: snookerV2Extra(freeBallAvailable: true)
        )

        model.startSnookerV2FreeBall()
        XCTAssertEqual(model.choice?.options.first?.title, "指定黄球为自由球")
        XCTAssertEqual(model.choice?.recordsScore, false, "只是指定自由球，还没记分")

        model.selectChoice(0)
        XCTAssertEqual(model.choice?.options.map(\.title), [
            "仅自由球入袋", "仅真实目标球入袋", "自由球与真实目标球同时入袋", "均未入袋",
        ])
        XCTAssertEqual(model.choice?.recordsScore, true, "选完结果就记分，页面要震动")

        model.selectChoice(2)
        await waitUntil { server.requestCount("/api/match/snooker/stroke") == 1 }

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual(body?["outcome"] as? String, "pot")
        XCTAssertEqual((body?["free_ball_value"] as? NSNumber)?.intValue, 2)
        XCTAssertEqual(body?["free_ball_potted"] as? Bool, true)
        XCTAssertEqual((body?["potted_reds"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual(body?["ball_on_potted"] as? Bool, false, "红球为目标时不能上报 ball_on_potted")
        XCTAssertNil(model.toastMessage, "分数由记分牌反馈，不再弹提示")
    }

    func testSnookerV2FreeBallMissOnColorSendsNoScore() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(
            server,
            viewerRole: "player2", isPlayer1: false,
            extra: snookerV2Extra(ballOn: "yellow", phase: "colors", freeBallAvailable: true)
        )

        model.startSnookerV2FreeBall()
        XCTAssertEqual(model.choice?.options.first?.title, "指定绿球为自由球")

        model.selectChoice(0)
        XCTAssertEqual(model.choice?.options.last?.title, "均未入袋")

        model.selectChoice(3)
        await waitUntil { server.requestCount("/api/match/snooker/stroke") == 1 }

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual(body?["outcome"] as? String, "no_score")
        XCTAssertEqual((body?["ball_on_value"] as? NSNumber)?.intValue, 2)
        XCTAssertEqual((body?["free_ball_value"] as? NSNumber)?.intValue, 3)
        XCTAssertEqual(model.toastMessage, "自由球击球未进，上手已结束")
    }

    func testSnookerV2FoulPayloadCarriesRefereeDecisions() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server)

        model.toggleSnookerFoulEditor()
        XCTAssertTrue(model.isSnookerFoulEditorShown)
        model.setSnookerFoulPenalty(5)
        model.adjustSnookerFoulReds(2)
        model.toggleSnookerFoulAndMiss()
        model.toggleSnookerFreeBallAwarded()
        model.toggleSnookerFoulCueBallInHand()

        await model.submitSnookerV2Foul()
        XCTAssertFalse(model.isSnookerFoulEditorShown, "成功后收起编辑器")

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/stroke").first).bodyJSON
        XCTAssertEqual(body?["outcome"] as? String, "foul")
        XCTAssertEqual((body?["penalty"] as? NSNumber)?.intValue, 5)
        XCTAssertEqual((body?["reds_removed"] as? NSNumber)?.intValue, 2)
        XCTAssertEqual(body?["foul_resolution"] as? String, "incoming_plays")
        XCTAssertEqual(body?["free_ball_awarded"] as? Bool, true)
        XCTAssertEqual(body?["foul_and_miss"] as? Bool, true)
        XCTAssertEqual(body?["miss_sequence_eligible"] as? Bool, false)
        XCTAssertEqual(body?["cue_ball_in_hand"] as? Bool, true)
        XCTAssertNil(model.toastMessage, "分数由记分牌反馈，不再弹提示")
        XCTAssertFalse(model.snookerFoulAndMiss)
        XCTAssertFalse(model.snookerFreeBallAwarded)
        XCTAssertFalse(model.snookerFoulCueBallInHand)
    }

    func testSnookerV2FoulBelowMinimumOnlyShowsHint() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(
            server,
            extra: snookerV2Extra(ballOn: "color_choice", phase: "color_after_red")
        )

        model.toggleSnookerFoulEditor()
        model.selectSnookerFoulBallOnValue(7)
        model.setSnookerFoulPenalty(4)
        await model.submitSnookerV2Foul()

        XCTAssertEqual(model.toastMessage, "当前目标球至少罚7分")
        XCTAssertEqual(server.requestCount("/api/match/snooker/stroke"), 0)
        XCTAssertTrue(model.isSnookerFoulEditorShown)
    }

    func testSnookerV2RespottedBlackAndAwardFrame() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/frame-action", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(
            server,
            viewerRole: "referee",
            extra: snookerV2Extra(phase: "respotted_black_pending", respottedBlackPending: true)
        )

        XCTAssertTrue(model.canStartRespottedBlack(2))
        await model.startRespottedBlack(2)

        let black = try? XCTUnwrap(server.requests("/api/match/snooker/frame-action").first).bodyJSON
        XCTAssertEqual(black?["action"] as? String, "start_respotted_black")
        XCTAssertEqual((black?["actor"] as? NSNumber)?.intValue, 2)

        model.awardSnookerFrame(winner: 2)
        XCTAssertEqual(model.confirm?.kind, .awardSnookerFrame)
        XCTAssertEqual(model.confirm?.title, "判给选手2本局")

        model.acceptConfirm()
        await waitUntil { server.requestCount("/api/match/snooker/frame-action") == 2 }

        let awarded = try? XCTUnwrap(server.requests("/api/match/snooker/frame-action").last).bodyJSON
        XCTAssertEqual(awarded?["action"] as? String, "award_frame")
        XCTAssertEqual((awarded?["winner"] as? NSNumber)?.intValue, 2)
        XCTAssertEqual(awarded?["reason"] as? String, "裁判判局")
    }

    func testSnookerV2ConcessionOfferRequiresConfirmationAndScopesMatch() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/frame-action", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server)

        model.offerSnookerMatchConcession()
        XCTAssertEqual(model.confirm?.title, "认输整场比赛")
        XCTAssertEqual(model.confirm?.message, "对方接受后，本场比赛将立即结束，按负场结算，不可撤销。")

        model.cancelConfirm()
        XCTAssertEqual(server.requestCount("/api/match/snooker/frame-action"), 0)

        model.offerSnookerMatchConcession()
        model.acceptConfirm()
        await waitUntil { server.requestCount("/api/match/snooker/frame-action") == 1 }

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/frame-action").first).bodyJSON
        XCTAssertEqual(body?["action"] as? String, "offer_concession")
        XCTAssertEqual(body?["scope"] as? String, "match")
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 1)
        XCTAssertEqual(model.toastMessage, "认输提议已发送")
    }

    func testSnookerV2PendingConcessionOnlyOpponentCanRespond() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            viewerRole: "player2",
            isPlayer1: false,
            gameType: 1,
            extra: snookerV2Extra(pendingConcessionActor: 1, pendingConcessionScope: "frame")
        ))
        server.stub("POST", "/api/match/snooker/frame-action", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        XCTAssertTrue(model.canRespondToSnookerConcession)
        XCTAssertFalse(model.isSnookerV2ScorePanelVisible)

        await model.respondToSnookerConcession(accept: true)

        let body = try? XCTUnwrap(server.requests("/api/match/snooker/frame-action").first).bodyJSON
        XCTAssertEqual(body?["action"] as? String, "accept_concession")
        XCTAssertEqual((body?["actor"] as? NSNumber)?.intValue, 2)
        XCTAssertEqual(model.toastMessage, "已接受认输")
    }

    func testSnookerV2RefereeAcceptedConcessionRecordsBothSides() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/frame-action", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "referee")

        model.recordRefereeAcceptedConcession()
        XCTAssertEqual(model.choice?.options.map(\.title), ["选手1认输", "选手2认输"])

        model.selectChoice(1)
        XCTAssertEqual(model.choice?.options.map(\.title), ["认输本局", "认输整场比赛"])

        model.selectChoice(1)
        await waitUntil { server.requestCount("/api/match/snooker/frame-action") == 2 }

        let requests = server.requests("/api/match/snooker/frame-action")
        XCTAssertEqual(requests.first?.bodyJSON["action"] as? String, "offer_concession")
        XCTAssertEqual((requests.first?.bodyJSON["actor"] as? NSNumber)?.intValue, 2)
        XCTAssertEqual(requests.first?.bodyJSON["scope"] as? String, "match")
        XCTAssertEqual(requests.last?.bodyJSON["action"] as? String, "accept_concession")
        XCTAssertEqual((requests.last?.bodyJSON["actor"] as? NSNumber)?.intValue, 1)
    }

    func testSnookerV2WriteLockDropsDuplicateTap() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "player2", isPlayer1: false)

        let first = Task { await model.potSnookerV2Ball(SnookerV2.balls[0]) }
        await Task.yield()
        await model.potSnookerV2Ball(SnookerV2.balls[0])
        await first.value

        XCTAssertEqual(server.requestCount("/api/match/snooker/stroke"), 1)
    }

    func testSnookerV2BusinessFailureUsesUpdatedHint() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/stroke", .json(["success": false]))
        let (model, _) = await makeSnookerV2Model(server, viewerRole: "player2", isPlayer1: false)

        await model.potSnookerV2Ball(SnookerV2.balls[0])

        XCTAssertEqual(model.toastMessage, "局面已更新，请重试", "业务失败与网络异常的提示要区分")
    }

    func testSnookerV2ScoreActionRequiresScoringPermission() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(server)
        // 观赛/无记分权限时只提示，不发请求。
        stubDetail(server, detailJSON(
            viewerRole: "spectator",
            gameType: 1,
            canScore: false,
            extra: snookerV2Extra()
        ))
        await model.retry()
        XCTAssertFalse(model.viewerUi.showActionPanel)

        await model.potSnookerV2Ball(SnookerV2.balls[0])
        XCTAssertEqual(server.requestCount("/api/match/snooker/stroke"), 0)
    }

    func testSnookerFormatSaveSendsFormatFieldsWithoutActionId() async throws {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/format", .json([
            "success": true,
            "snapshot": [
                "game_type": 1,
                "server_revision": 6,
                "snooker_rules_version": 2,
                "snooker_format": "race_to",
                "snooker_target_wins": 4,
                "can_change_snooker_format": true,
                "best_of_frames": 7,
            ],
        ]))
        let (model, _) = await makeSnookerV2Model(server)

        XCTAssertTrue(model.canChangeSnookerFormat)
        model.toggleSnookerFormatEditor()
        XCTAssertTrue(model.isSnookerFormatEditorShown)
        model.selectSnookerFormatMode(SnookerMatchFormat.raceTo)
        model.setDraftSnookerTargetWins(4)
        await model.saveSnookerFormat()

        XCTAssertEqual(model.snookerFormat, SnookerMatchFormat.raceTo)
        XCTAssertEqual(model.snookerTargetWins, 4)
        XCTAssertEqual(model.snookerFormatLabel, "抢4局制")
        XCTAssertFalse(model.isSnookerFormatEditorShown)
        XCTAssertEqual(model.serverRevision, 6)

        let request = try XCTUnwrap(server.requests("/api/match/snooker/format").first)
        XCTAssertNil(request.bodyJSON["client_action_id"], "赛制接口不带幂等键")
        XCTAssertEqual((request.bodyJSON["base_revision"] as? NSNumber)?.intValue, 5)
        XCTAssertEqual(request.bodyJSON["snooker_format"] as? String, "race_to")
        XCTAssertEqual((request.bodyJSON["snooker_target_wins"] as? NSNumber)?.intValue, 4)
    }

    func testSnookerFormatSaveFailureKeepsEditorAndShowsInlineError() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/format", .json([
            "success": false,
            "message": "局面已变化，请重新核对",
        ]))
        let (model, _) = await makeSnookerV2Model(server)

        model.toggleSnookerFormatEditor()
        await model.saveSnookerFormat()

        XCTAssertTrue(model.isSnookerFormatEditorShown)
        XCTAssertEqual(model.snookerFormatError, "局面已变化，请重新核对")
    }

    func testSnookerNextRoundHiddenUntilFrameEndsAndTargetNotReached() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(server)

        XCTAssertTrue(model.canStartNextSnookerFrameValue, "3 抢 4 未分胜负仍可开新局")
        XCTAssertTrue(model.currentFrameStarted)

        stubDetail(server, detailJSON(
            gameType: 1,
            myScore: 4,
            opponentScore: 1,
            frameStarted: false,
            extra: snookerV2Extra()
        ))
        await model.retry()

        XCTAssertFalse(model.canStartNextSnookerFrameValue, "达到胜局后不再开新局")
        XCTAssertEqual(model.finishButtonLabel, "结束本场对局")
    }

    func testSnookerV2PlayerMenuHoldsInviteFormatAndConcessions() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(server)

        XCTAssertTrue(model.isSnookerV2Layout)
        XCTAssertEqual(model.menuOptions.map(\.title), ["邀请裁判", "对局赛制", "认输整场比赛"])
        XCTAssertEqual(model.menuOptions.map(\.isDestructive), [false, false, true])

        model.selectMenu(model.menuOptions.first { $0.kind == .snookerFormat }!)
        XCTAssertTrue(model.isSnookerFormatEditorShown)
    }

    func testSnookerV2MenuAndDialWhileConcessionPending() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(
            server,
            extra: snookerV2Extra(pendingConcessionActor: 2, pendingConcessionScope: "frame", canChangeFormat: false)
        )

        XCTAssertEqual(model.menuOptions.map(\.title), ["邀请裁判", "认输整场比赛"])
        XCTAssertFalse(model.isSnookerDialVisible)
    }

    func testSnookerV2RefereeMenuAwardsFrames() async {
        let server = MockHTTPServer()
        let (model, _) = await makeSnookerV2Model(
            server,
            viewerRole: "referee",
            extra: snookerV2Extra(canChangeFormat: false)
        )

        XCTAssertEqual(model.menuOptions.map(\.title), ["本局判给选手1", "本局判给选手2", "记录双方已接受的认输"])
        model.selectMenu(model.menuOptions.first { $0.kind == .awardFramePlayer2 }!)
        XCTAssertEqual(model.confirm?.title, "判给选手2本局")
    }

    func testSnookerV2StrikerSideFollowsViewerSeat() async {
        let first = MockHTTPServer()
        let (asPlayer1, _) = await makeSnookerV2Model(first, extra: snookerV2Extra(striker: 2))
        XCTAssertEqual(asPlayer1.snookerV2StrikerSide, 1)
        XCTAssertTrue(asPlayer1.isSnookerDialVisible)
        asPlayer1.stop()

        let second = MockHTTPServer()
        let (asPlayer2, _) = await makeSnookerV2Model(
            second,
            viewerRole: "player2",
            isPlayer1: false,
            extra: snookerV2Extra(striker: 2)
        )
        XCTAssertEqual(asPlayer2.snookerV2StrikerSide, 0)
    }

    func testSnookerV2MenuConcedeUsesConcessionFlowInsteadOfFinish() async {
        let server = MockHTTPServer()
        server.stub("POST", "/api/match/snooker/frame-action", .json(["success": true, "server_revision": 6]))
        let (model, _) = await makeSnookerV2Model(server)

        let concede = model.menuOptions.first { $0.kind == .concedeMatch }
        XCTAssertEqual(concede?.title, "认输整场比赛")
        model.selectMenu(concede!)

        XCTAssertEqual(model.confirm?.title, "认输整场比赛")
        model.acceptConfirm()
        await waitUntil { server.requestCount("/api/match/snooker/frame-action") == 1 }
        XCTAssertEqual(server.requestCount("/api/match/finish"), 0, "斯诺克认输不能误用结束接口")
    }

    // MARK: - 增量回归：版本冲突快照回写与并发结算

    func testRevisionConflictErrorBodyAppliesSnapshotAndUnblocksNextWrite() async throws {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(status: 1, revision: 5, myScore: 0, opponentScore: 0, currentRound: 1))
        server.stub("POST", "/api/match/round/end", .json([
            "success": false,
            "message": "比分已更新，请重试",
            "server_revision": 9,
            "snapshot": [
                "id": 88,
                "status": 1,
                "server_revision": 9,
                "my_score": 2,
                "opponent_score": 1,
                "current_round": 4,
            ],
        ]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        await model.addRoundWin(winType: "normal")

        XCTAssertEqual(model.serverRevision, 9, "业务冲突响应体中的最新 server_revision 必须回写，防止后续持续冲突死锁")
        XCTAssertEqual(model.myScore, 2)
        XCTAssertEqual(model.opponentScore, 1)
        XCTAssertEqual(model.currentRound, 4)
        XCTAssertEqual(model.toastMessage, "比分已更新，请重试")

        // 冲突恢复后，下一次写操作必须携带回写后的最新 base_revision = 9。
        server.stub("POST", "/api/match/round/end", .json([
            "success": true,
            "server_revision": 10,
            "snapshot": [
                "id": 88,
                "status": 1,
                "server_revision": 10,
                "my_score": 2,
                "opponent_score": 2,
                "current_round": 5,
            ],
        ]))
        await model.addRoundWin(winType: "normal")

        let secondRequest = try XCTUnwrap(server.requests("/api/match/round/end").last)
        XCTAssertEqual((secondRequest.bodyJSON["base_revision"] as? NSNumber)?.int64Value, 9)
        XCTAssertEqual(model.serverRevision, 10)
        XCTAssertEqual(model.opponentScore, 2)
    }

    func testRevisionConflictWithSettledSnapshotTriggersResultAndInvalidation() async {
        let settled = CallCounter()
        let invalidated = CallCounter()
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(status: 1, revision: 5, myScore: 2, opponentScore: 2, currentRound: 5, matchMode: "ranked"))
        server.stub("POST", "/api/match/round/end", .json([
            "success": false,
            "message": "对局已结束",
            "server_revision": 8,
            "snapshot": [
                "id": 88,
                "status": 2,
                "match_mode": "ranked",
                "server_revision": 8,
                "my_score": 3,
                "opponent_score": 2,
                "current_round": 6,
            ],
        ]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(
            server: server,
            channel: channel,
            onSettled: { settled.increment() },
            onRankInvalidated: { invalidated.increment() }
        )
        await model.start()

        await model.addRoundWin(winType: "normal")

        XCTAssertEqual(model.serverRevision, 8)
        XCTAssertEqual(model.destination, .result(88))
        XCTAssertEqual(settled.count, 1)
        XCTAssertEqual(invalidated.count, 1)
    }

    func testFinishSubmissionConflictRecoversPendingAndSettledSnapshots() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(status: 1, revision: 5, canRequestFinish: true))
        server.stub("POST", "/api/match/finish/request", .json([
            "success": false,
            "message": "对方已发起结束确认",
            "server_revision": 7,
            "snapshot": [
                "id": 88,
                "status": 1,
                "server_revision": 7,
                "finish_state": "pending_confirmation",
                "finish_requested_by": 99,
                "finish_request_remaining_seconds": 25,
                "can_confirm_finish": true,
                "can_dispute_finish": true,
            ],
        ]))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel)
        await model.start()

        model.requestFinish()
        model.acceptConfirm()
        await waitUntil { server.requestCount("/api/match/finish/request") == 1 }
        await waitUntil { model.serverRevision == 7 }

        XCTAssertEqual(model.finishState, "pending_confirmation")
        XCTAssertTrue(model.showFinishConfirmDialog)
        XCTAssertEqual(model.toastMessage, "对方已发起结束确认")

        // 超时自动结算后，异议被服务端拒绝但附带 status=2 快照，应直接跳转战报。
        server.stub("POST", "/api/match/finish/dispute", .json([
            "success": false,
            "message": "确认已超时，对局自动结束",
            "server_revision": 8,
            "snapshot": [
                "id": 88,
                "status": 2,
                "server_revision": 8,
            ],
        ]))
        await model.disputeFinish()

        XCTAssertEqual(model.serverRevision, 8)
        XCTAssertEqual(model.destination, .result(88))
        XCTAssertEqual(model.toastMessage, "确认已超时，对局自动结束")
    }

    func testLastActionUpdatesFromPeerPushClearsOnExplicitNullAndNavigatesOnSettledFinishEvent() async {
        let settled = CallCounter()
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            status: 1,
            revision: 5,
            extra: ["last_action": ["action_type": "win", "description": "对手赢下本局"]]
        ))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel, onSettled: { settled.increment() })
        await model.start()
        XCTAssertEqual(model.lastAction?.description, "对手赢下本局")

        // 1. 服务端推送带视角 last_action 时，应即时更新最近操作。
        channel.send(WSMessageType.roundEnd, [
            "server_revision": 6,
            "player1_score": 1,
            "player2_score": 0,
            "winner": 1,
            "actor": "me",
            "last_action": ["action_type": "win", "description": "我方赢下本局"],
        ])
        XCTAssertEqual(model.lastAction?.description, "我方赢下本局")

        // 2. 撤销回空时服务端显式返回 "last_action": null，必须清空而非保留旧值。
        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 7,
            "player1_score": 0,
            "player2_score": 0,
            "action_type": "undo",
            "last_action": NSNull(),
        ])
        XCTAssertNil(model.lastAction, "显式 null 必须清空已撤销的最近操作")

        // 3. 兼容旧服务端未携带 last_action 的推送：不得继续展示过期文案。
        channel.send(WSMessageType.roundEnd, [
            "server_revision": 8,
            "player1_score": 1,
            "player2_score": 0,
            "winner": 1,
            "actor": "me",
            "last_action": ["action_type": "win", "description": "我方赢下本局"],
        ])
        XCTAssertEqual(model.lastAction?.description, "我方赢下本局")
        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 9,
            "player1_score": 0,
            "player2_score": 0,
            "action_type": "undo",
        ])
        XCTAssertNil(model.lastAction, "旧服务端撤销推送缺少 last_action 时也应清除残留文案")

        // 4. 收到 match_finish_confirm 终态快照时，即使漏掉 match_end 也应直接跳转战报。
        channel.send(WSMessageType.matchFinishConfirm, [
            "server_revision": 10,
            "snapshot": [
                "id": 88,
                "status": 2,
                "server_revision": 10,
                "match_mode": "ranked",
                "my_score": 2,
                "opponent_score": 1,
            ],
        ])
        XCTAssertEqual(model.destination, .result(88))
        XCTAssertEqual(settled.count, 1)
    }

    func testPeerScorePushSyncsFinishAndFormatCapabilitiesAndCancelSyncLeavesPage() async {
        let settled = CallCounter()
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            status: 1,
            revision: 1,
            extra: [
                "game_type": 3,
                "match_mode": "practice",
                "match_format": "free",
                "my_score": 0,
                "opponent_score": 0,
                "can_finish": false,
                "can_request_finish": false,
                "can_change_match_format": true,
            ]
        ))
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, channel: channel, onSettled: { settled.increment() })
        await model.start()
        XCTAssertFalse(model.canFinish)
        XCTAssertTrue(model.canChangeMatchFormat)

        // 对手记分至 1:0：被动方应通过 WS 即时点亮 canFinish 并锁定赛制修改。
        channel.send(WSMessageType.roundEnd, [
            "server_revision": 2,
            "player1_score": 1,
            "player2_score": 0,
            "winner": 1,
            "actor": "me",
            "can_finish": true,
            "can_request_finish": false,
            "can_change_match_format": false,
            "status": 1,
        ])
        XCTAssertTrue(model.canFinish)
        XCTAssertFalse(model.canChangeMatchFormat)

        // 撤销回 0:0：熄灭 canFinish 并重新解锁房主赛制修改。
        channel.send(WSMessageType.scoreUpdate, [
            "server_revision": 3,
            "player1_score": 0,
            "player2_score": 0,
            "action_type": "undo",
            "can_finish": false,
            "can_request_finish": false,
            "can_change_match_format": true,
            "last_action": NSNull(),
            "status": 1,
        ])
        XCTAssertFalse(model.canFinish)
        XCTAssertTrue(model.canChangeMatchFormat)

        // 收到房主取消对局的 status=3 sync 广播：标记活动脏、提示并离页。
        channel.send(WSMessageType.sync, [
            "match_id": 88,
            "server_revision": 4,
            "status": 3,
            "player1_score": 0,
            "player2_score": 0,
        ])
        XCTAssertEqual(model.destination, .matchHistory)
        XCTAssertEqual(model.toastMessage, "该对局已取消")
        XCTAssertEqual(settled.count, 1)
    }

    func testSpectatorFinishCountdownRoutesToPublicDetailAndCancelDismisses() async {
        let server = MockHTTPServer()
        stubPublic(server, publicDetailJSON())
        let channel = FakeLiveChannel()
        let (model, _) = await makeModel(server: server, entry: .spectator, channel: channel)
        await model.start()

        XCTAssertEqual(model.readonlyTitle, "当前为只读观赛")
        XCTAssertEqual(model.readonlyDescription, "比分将随现场实时同步")
        XCTAssertTrue(model.menuOptions.isEmpty)
        XCTAssertFalse(model.isWinDialVisible)

        channel.send(WSMessageType.matchFinishRequest, [
            "server_revision": 6,
            "snapshot": [
                "id": 88,
                "status": 1,
                "server_revision": 6,
                "player1_score": 2,
                "player2_score": 1,
                "finish_state": "pending_confirmation",
                "finish_requested_by": 100,
                "finish_request_remaining_seconds": 25,
                "can_withdraw_finish": false,
                "can_confirm_finish": false,
                "can_dispute_finish": false,
            ],
        ])
        XCTAssertTrue(model.finishConfirmView.visible)
        XCTAssertEqual(model.finishConfirmView.role, "observer")
        XCTAssertFalse(model.finishConfirmView.finishing)
        XCTAssertEqual(model.finishConfirmView.title, "选手申请结束对局")
        XCTAssertEqual(model.finishConfirmView.desc, "25 秒内未处理，将按 2 : 1 自动结束。")
        XCTAssertFalse(model.showFinishConfirmDialog)
        XCTAssertTrue(model.showFinishConfirmPanel)
        XCTAssertEqual(model.readonlyDescription, "选手正在确认结束对局")

        channel.send(WSMessageType.matchEnd, [
            "server_revision": 7,
            "status": 2,
            "player1_score": 2,
            "player2_score": 1,
        ])
        XCTAssertEqual(model.destination, .publicDetail(88), "观赛端完赛应跳公开详情页而非参赛者私密战报页")

        // 观赛端收到取消广播时应直接 dismiss 返回，不跳个人历史对局页。
        let cancelChannel = FakeLiveChannel()
        let (cancelModel, _) = await makeModel(server: server, entry: .spectator, channel: cancelChannel)
        await cancelModel.start()
        cancelChannel.send(WSMessageType.sync, [
            "match_id": 88,
            "server_revision": 8,
            "status": 3,
            "player1_score": 2,
            "player2_score": 1,
        ])
        XCTAssertTrue(cancelModel.shouldDismiss)
        XCTAssertNil(cancelModel.destination)
    }

    func testNineBallZeroZeroEmptyUndoZeroSnapshotDoesNotLockReadonlyAndAllowsInitiatorCancel() async {
        let server = MockHTTPServer()
        stubDetail(server, detailJSON(
            gameType: 2,
            revision: 0,
            canScore: true,
            canUndo: true,
            canFinish: false,
            canRequestFinish: false,
            myScore: 0,
            opponentScore: 0
        ))
        server.stub("POST", "/api/match/undo", .json([
            "success": false,
            "accepted": false,
            "message": "没有可撤销的操作",
            "snapshot": [
                "match_id": 0,
                "status": 0,
                "server_revision": 0,
                "viewer_role": "",
                "can_score": false,
                "can_undo": false,
                "can_finish": false,
            ],
        ]))
        server.stub("POST", "/api/match/cancel", .json([
            "success": true,
            "message": "对局已取消",
        ]))
        let (model, _) = await makeModel(server: server)
        await model.start()

        XCTAssertTrue(model.canScore)
        XCTAssertTrue(model.showCancelUnscoredButton)

        // 点撤销收到 Go 零值 snapshot 时不得覆盖本地权限锁死成只读。
        await model.undo()
        XCTAssertTrue(model.canScore)
        XCTAssertTrue(model.canUndo)
        XCTAssertTrue(model.showCancelUnscoredButton)
        XCTAssertEqual(model.toastMessage, "没有可撤销的操作")

        // 发起方确认取消 0:0 对局后调用 /api/match/cancel 并退出到对局历史页。
        model.cancelUnscoredMatch()
        XCTAssertEqual(model.confirm?.kind, .cancelUnscoredMatch)
        model.acceptConfirm()
        await waitUntil { server.requestCount("/api/match/cancel") == 1 }
        await waitUntil { model.destination == .matchHistory }
        XCTAssertEqual(model.status, 3)
    }
}
