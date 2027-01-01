import XCTest
@testable import iOS

@MainActor
final class VenueDetailModelTests: XCTestCase {
    func testLoadsPublicDetailWithoutLogin() async {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json([
            "success": true,
            "venue": VenueFixtures.venueJSON(id: 7, name: "南山台球会"),
        ]))

        let model = VenueDetailModel(session: session, venueId: 7)
        await model.loadIfNeeded()

        XCTAssertEqual(model.venue?.name, "南山台球会")
        XCTAssertNil(server.requests("/api/venue/detail").first?.bearerToken)
        XCTAssertEqual(server.requests("/api/venue/detail").first?.query, ["venue_id": "7"])
    }

    /// 页面只观察 model：读取结果必须经 model 通知，否则一直停在骨架屏。
    func testLoadedDetailNotifiesPage() async {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json([
            "success": true,
            "venue": VenueFixtures.venueJSON(id: 7, name: "南山台球会"),
        ]))
        let model = VenueDetailModel(session: session, venueId: 7)
        var loadingBeforeChange: [Bool] = []
        let observation = model.objectWillChange.sink { loadingBeforeChange.append(model.loader.isLoading) }

        await model.loadIfNeeded()

        XCTAssertNotNil(model.venue)
        XCTAssertTrue(loadingBeforeChange.contains(true), "从加载中变为已加载时要通知页面")
        withExtendedLifetime(observation) {}
    }

    func testCheckinRequiresLoginWithoutSendingRequest() async {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        let model = VenueDetailModel(session: session, venueId: 7)

        let result = await model.checkin()

        XCTAssertEqual(result, .requiresLogin)
        XCTAssertEqual(server.requestCount("/api/venue/checkin"), 0)
        XCTAssertFalse(model.hasCheckedIn)
    }

    func testSuccessfulCheckinRefreshesDetail() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json([
            "success": true,
            "venue": VenueFixtures.venueJSON(id: 7, checkinCount: 3),
        ]))
        server.stub("POST", "/api/venue/checkin", .json(["success": true, "message": "签到成功！"]))
        let location = StubLocationProvider(result: .success(Coordinate(latitude: 22.541, longitude: 113.918)))
        let model = VenueDetailModel(session: session, venueId: 7, location: location)
        await model.loadIfNeeded()

        let result = await model.checkin()

        XCTAssertEqual(result, .success)
        XCTAssertTrue(model.hasCheckedIn)
        XCTAssertEqual(model.notice, "签到成功！")
        XCTAssertEqual(location.preciseCallCount, 1)
        let request = server.requests("/api/venue/checkin").first
        XCTAssertEqual(request?.bodyJSON["venue_id"] as? Int, 7)
        XCTAssertEqual(request?.bodyJSON["latitude"] as? Double, 22.541)
        XCTAssertEqual(request?.bodyJSON["longitude"] as? Double, 113.918)
        XCTAssertEqual(request?.bearerToken, AuthFixtures.oldAccess)
        XCTAssertEqual(server.requestCount("/api/venue/detail"), 2, "成功后应刷新详情")
    }

    func testCheckinSkipsLocationWhenVenueHasNoCoordinates() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json([
            "success": true,
            "venue": VenueFixtures.venueJSON(id: 7, latitude: 0, longitude: 0),
        ]))
        server.stub("POST", "/api/venue/checkin", .json(["success": true, "message": "签到成功！"]))
        let location = StubLocationProvider(result: .failure(.denied))
        let model = VenueDetailModel(session: session, venueId: 7, location: location)
        await model.loadIfNeeded()

        let result = await model.checkin()

        XCTAssertEqual(result, .success)
        XCTAssertEqual(location.preciseCallCount, 0)
        XCTAssertFalse(model.showsLocationPermissionAlert)
        let request = server.requests("/api/venue/checkin").first
        XCTAssertEqual(request?.bodyJSON.keys.sorted(), ["venue_id"])
    }

    func testCheckinShowsPermissionAlertWhenLocationDenied() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json([
            "success": true,
            "venue": VenueFixtures.venueJSON(id: 7),
        ]))
        let location = StubLocationProvider(result: .failure(.denied))
        let model = VenueDetailModel(session: session, venueId: 7, location: location)
        await model.loadIfNeeded()

        let result = await model.checkin()

        XCTAssertEqual(result, .failed)
        XCTAssertTrue(model.showsLocationPermissionAlert)
        XCTAssertEqual(server.requestCount("/api/venue/checkin"), 0)
    }

    func testCheckinShowsFailureToastWhenLocationUnavailable() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json([
            "success": true,
            "venue": VenueFixtures.venueJSON(id: 7),
        ]))
        let location = StubLocationProvider(result: .failure(.unavailable))
        let model = VenueDetailModel(session: session, venueId: 7, location: location)
        await model.loadIfNeeded()

        let result = await model.checkin()

        XCTAssertEqual(result, .failed)
        XCTAssertFalse(model.showsLocationPermissionAlert)
        XCTAssertEqual(model.notice, "定位失败，请检查手机定位是否开启")
        XCTAssertEqual(server.requestCount("/api/venue/checkin"), 0)
    }

    func testFailedCheckinKeepsStateAndShowsFailureCopy() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json([
            "success": true,
            "venue": VenueFixtures.venueJSON(id: 7),
        ]))
        server.stub("POST", "/api/venue/checkin", .raw("down", status: 503))
        let location = StubLocationProvider(result: .success(Coordinate(latitude: 22.54, longitude: 113.91)))
        let model = VenueDetailModel(session: session, venueId: 7, location: location)
        await model.loadIfNeeded()

        let result = await model.checkin()

        XCTAssertEqual(result, .failed)
        XCTAssertFalse(model.hasCheckedIn)
        XCTAssertEqual(model.notice, "签到失败")
        XCTAssertEqual(server.requestCount("/api/venue/detail"), 1)
    }

    func testBusinessFailureSurfacesTooFarMessage() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json([
            "success": true,
            "venue": VenueFixtures.venueJSON(id: 7),
        ]))
        server.stub("POST", "/api/venue/checkin", .json([
            "success": false,
            "message": "离球馆约 445 米，到店后再签到",
        ]))
        let location = StubLocationProvider(result: .success(Coordinate(latitude: 22.544, longitude: 113.91)))
        let model = VenueDetailModel(session: session, venueId: 7, location: location)
        await model.loadIfNeeded()

        let result = await model.checkin()

        XCTAssertEqual(result, .failed)
        XCTAssertFalse(model.hasCheckedIn)
        XCTAssertEqual(model.notice, "离球馆约 445 米，到店后再签到")
    }

    func testSecondCheckinOnlyShowsAlreadyCheckedInNotice() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json([
            "success": true,
            "venue": VenueFixtures.venueJSON(id: 7),
        ]))
        server.stub("POST", "/api/venue/checkin", .json(["success": true, "message": "签到成功！"]))
        let location = StubLocationProvider(result: .success(Coordinate(latitude: 22.54, longitude: 113.91)))
        let model = VenueDetailModel(session: session, venueId: 7, location: location)
        await model.loadIfNeeded()

        _ = await model.checkin()
        let result = await model.checkin()

        XCTAssertEqual(result, .ignored)
        XCTAssertEqual(model.notice, "今日已签到")
        XCTAssertEqual(server.requestCount("/api/venue/checkin"), 1)
    }

    func testMissingVenueReportsNotFound() async {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json(["success": true, "venue": NSNull()]))

        let model = VenueDetailModel(session: session, venueId: 99)
        await model.loadIfNeeded()

        XCTAssertEqual(model.loader.failure?.category, .notFound)
        XCTAssertNil(model.venue)
    }

    func testServerHasCheckedInAndRecentCheckinsArePreservedAndClearedOnIdentityChange() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("GET", "/api/venue/detail", .json(VenueFixtures.detailResponse(
            VenueFixtures.venueJSON(id: 7, checkinCount: 5),
            hasCheckedIn: true,
            recentCheckins: [
                VenueFixtures.recentCheckinJSON(userId: 101, nickname: "阿伟"),
            ]
        )))

        let model = VenueDetailModel(
            session: session,
            venueId: 7,
            coordinate: Coordinate(latitude: 22.54, longitude: 113.91)
        )
        await model.loadIfNeeded()

        XCTAssertTrue(model.hasCheckedIn)
        XCTAssertEqual(model.recentCheckins.map(\.userId), [101])
        XCTAssertEqual(server.requests("/api/venue/detail").first?.query["latitude"], "22.54")

        session.logout()
        model.syncIdentity()

        XCTAssertFalse(model.hasCheckedIn)
        XCTAssertTrue(model.recentCheckins.isEmpty)
    }
}
