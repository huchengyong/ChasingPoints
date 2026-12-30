import Foundation
import XCTest
@testable import iOS

@MainActor
final class VenueSubmitModelTests: XCTestCase {
    func testValidationReportsFirstMissingFieldInSourceOrder() {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        let model = makeModel(session)

        XCTAssertEqual(model.validate(), "请输入球馆名称")
        XCTAssertTrue(model.showValidation)

        model.form.name = " 星轨台球 "
        XCTAssertEqual(model.validate(), "请选择地区")

        model.form.regionText = "广东省 深圳市 南山区"
        XCTAssertEqual(model.validate(), "请输入详细地址")

        model.form.address = "科苑路 8 号"
        XCTAssertNil(model.validate())
        XCTAssertEqual(model.barCopy.title, "")
    }

    func testRequestSubmitChecksFieldsAndLoginBeforeConfirmingInVenue() {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        let location = StubLocationProvider(result: .success(Coordinate(latitude: 22.54, longitude: 113.91)))
        let model = makeModel(session, location: location)

        model.requestSubmit()
        XCTAssertEqual(model.notice, "请输入球馆名称")
        XCTAssertNil(model.activeAlert)
        XCTAssertEqual(location.preciseCallCount, 0)

        fill(model)
        model.requestSubmit()
        XCTAssertEqual(model.notice, "请先登录")
        XCTAssertNil(model.activeAlert)
        XCTAssertEqual(location.preciseCallCount, 0)
    }

    func testConfirmInVenueSubmitsOnSiteCoordinates() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("POST", "/api/venue/create", .json([
            "success": true,
            "venue_id": 42,
            "message": "提交成功，等待审核",
        ]))
        let location = StubLocationProvider(
            result: .success(Coordinate(latitude: 31.210445, longitude: 121.62593)),
            accuracyMeters: 35
        )
        let model = makeModel(session, location: location)
        fill(model)

        model.requestSubmit()
        XCTAssertEqual(model.activeAlert, .confirmInVenue)

        await model.confirmInVenueAndSubmit()

        XCTAssertNil(model.activeAlert)
        XCTAssertTrue(model.didSubmit)
        XCTAssertFalse(model.isSubmitting)
        XCTAssertEqual(model.notice, "提交成功，等待审核")
        XCTAssertEqual(location.preciseCallCount, 1)
        let request = server.requests("/api/venue/create").first
        XCTAssertEqual(request?.bearerToken, AuthFixtures.oldAccess)
        XCTAssertEqual(request?.bodyJSON.keys.sorted(), ["address", "city", "district", "latitude", "longitude", "name", "on_site"])
        XCTAssertEqual(request?.bodyJSON["latitude"] as? Double, 31.210445)
        XCTAssertEqual(request?.bodyJSON["longitude"] as? Double, 121.62593)
        XCTAssertEqual(request?.bodyJSON["on_site"] as? Bool, true)
    }

    func testAccuracyLimitIsAcceptedAndAboveLimitIsRejected() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("POST", "/api/venue/create", .json(["success": true, "venue_id": 42, "message": ""]))

        let inaccurate = StubLocationProvider(
            result: .success(Coordinate(latitude: 31.21, longitude: 121.62)),
            accuracyMeters: 1500
        )
        let badModel = makeModel(session, location: inaccurate)
        fill(badModel)
        await badModel.confirmInVenueAndSubmit()
        XCTAssertEqual(badModel.activeAlert, .inaccurateLocation(meters: 1500))
        XCTAssertFalse(badModel.didSubmit)
        XCTAssertEqual(server.requestCount("/api/venue/create"), 0)

        let boundary = StubLocationProvider(
            result: .success(Coordinate(latitude: 31.21, longitude: 121.62)),
            accuracyMeters: 100
        )
        let okModel = makeModel(session, location: boundary)
        fill(okModel)
        await okModel.confirmInVenueAndSubmit()
        XCTAssertTrue(okModel.didSubmit)
        XCTAssertEqual(okModel.notice, "已提交，待审核")
        XCTAssertEqual(server.requestCount("/api/venue/create"), 1)
    }

    func testPermissionDeniedAndUnavailableBlockSubmit() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)

        let deniedModel = makeModel(session, location: StubLocationProvider(result: .failure(.denied)))
        fill(deniedModel)
        await deniedModel.confirmInVenueAndSubmit()
        XCTAssertEqual(deniedModel.activeAlert, .permissionDenied)
        XCTAssertEqual(server.requestCount("/api/venue/create"), 0)

        let unavailableModel = makeModel(session, location: StubLocationProvider(result: .failure(.unavailable)))
        fill(unavailableModel)
        await unavailableModel.confirmInVenueAndSubmit()
        XCTAssertNil(unavailableModel.activeAlert)
        XCTAssertEqual(unavailableModel.notice, "定位失败，请检查手机定位是否开启")
        XCTAssertEqual(server.requestCount("/api/venue/create"), 0)
    }

    func testFailedSubmitKeepsFormAndCanRetry() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        let attempts = LockedCounter()
        server.stub("POST", "/api/venue/create") { _ in
            attempts.next() == 1
                ? .raw("down", status: 503)
                : .json(["success": true, "venue_id": 42, "message": ""])
        }
        let model = makeModel(session)
        fill(model)

        await model.confirmInVenueAndSubmit()

        XCTAssertFalse(model.didSubmit)
        XCTAssertFalse(model.isSubmitting)
        XCTAssertEqual(model.notice, "提交失败，请稍后重试")
        XCTAssertEqual(model.form.name, "星轨台球")

        await model.confirmInVenueAndSubmit()

        XCTAssertTrue(model.didSubmit)
        XCTAssertEqual(model.notice, "已提交，待审核")
        XCTAssertEqual(server.requestCount("/api/venue/create"), 2)
    }

    func testBusinessFailureSurfacesServerMessage() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("POST", "/api/venue/create", .json([
            "success": false,
            "message": "该地址已存在，请勿重复上传",
        ]))
        let model = makeModel(session)
        fill(model)

        await model.confirmInVenueAndSubmit()

        XCTAssertFalse(model.didSubmit)
        XCTAssertEqual(model.notice, "该地址已存在，请勿重复上传")
    }

    func testSubmittingBlocksDuplicateRequests() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        let gate = DispatchSemaphore(value: 0)
        server.stub("POST", "/api/venue/create") { _ in
            _ = gate.wait(timeout: .now() + 5)
            return .json(["success": true, "venue_id": 42, "message": "已提交"])
        }
        let model = makeModel(session)
        fill(model)

        let first = Task { await model.confirmInVenueAndSubmit() }
        await waitUntil { server.requestCount("/api/venue/create") == 1 }

        await model.confirmInVenueAndSubmit()
        XCTAssertEqual(server.requestCount("/api/venue/create"), 1)

        gate.signal()
        await first.value
        XCTAssertTrue(model.didSubmit)
    }

    func testAreasLoadAndConfirmSelection() async {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        stubAreas(server)
        let model = makeModel(session)

        await model.loadIfNeeded()

        XCTAssertTrue(model.isAreaReady)
        XCTAssertEqual(model.columns.map(\.count), [1, 1, 1])
        let confirmed = await model.confirmAreaSelection()
        XCTAssertTrue(confirmed)
        XCTAssertEqual(model.form.regionText, "广东省 深圳市 南山区")
        XCTAssertEqual(model.form.city, "深圳市")
        XCTAssertEqual(model.form.district, "南山区")
        XCTAssertEqual(model.form.areaIds, [19, 321, 2723])
    }

    func testRewardStatusDrivesIntroCopy() async {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        let status = FavoriteVenueRewardStatus(
            success: true,
            enabled: true,
            popupEnabled: true,
            rewardDays: 30,
            newUserWindowDays: 7,
            status: "not_started",
            memberExpiresAt: nil,
            submittedVenueId: nil,
            submittedVenueName: nil,
            rejectReason: nil
        )
        let model = VenueSubmitModel(session: session, rewardStatusLoader: { status })
        stubAreas(server)

        await model.loadIfNeeded()

        XCTAssertEqual(model.intro.title, "免费领取 1 个月VIP")
        XCTAssertTrue(model.intro.desc.hasPrefix("请在球馆里提交，你当时的位置会保存为球馆坐标"))
    }

    func testAccountChangeClearsDraftAndAlert() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        let model = makeModel(session)
        fill(model)
        model.requestSubmit()
        XCTAssertEqual(model.activeAlert, .confirmInVenue)

        session.logout()
        model.syncIdentity()

        XCTAssertEqual(model.form, VenueSubmitForm())
        XCTAssertNil(model.activeAlert)
        XCTAssertFalse(model.showValidation)
        XCTAssertFalse(model.didSubmit)
    }

    private func makeModel(
        _ session: SessionStore,
        location: LocationProviding? = nil
    ) -> VenueSubmitModel {
        VenueSubmitModel(
            session: session,
            location: location ?? StubLocationProvider(result: .success(Coordinate(latitude: 22.54, longitude: 113.91))),
            rewardStatusLoader: { nil }
        )
    }

    private func fill(_ model: VenueSubmitModel) {
        model.form.name = "星轨台球"
        model.form.regionText = "广东省 深圳市 南山区"
        model.form.areaIds = [19, 321, 2723]
        model.form.city = "深圳市"
        model.form.district = "南山区"
        model.form.address = "科苑路 8 号"
    }

    private func stubAreas(_ server: MockHTTPServer) {
        server.stub("GET", "/api/venue/areas") { request in
            switch request.query["parent_id"] {
            case "0":
                return .json(VenueFixtures.areaJSON([(id: 19, parentId: 0, name: "广东省")]))
            case "19":
                return .json(VenueFixtures.areaJSON([(id: 321, parentId: 19, name: "深圳市")]))
            default:
                return .json(VenueFixtures.areaJSON([(id: 2723, parentId: 321, name: "南山区")]))
            }
        }
    }
}
