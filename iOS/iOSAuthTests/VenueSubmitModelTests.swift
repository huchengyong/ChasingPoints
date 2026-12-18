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

    func testSubmitRequiresLoginWithoutSendingRequest() async {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        let model = makeModel(session)
        fill(model)

        await model.submit()

        XCTAssertEqual(model.notice, "请先登录")
        XCTAssertFalse(model.didSubmit)
        XCTAssertEqual(server.requestCount("/api/venue/create"), 0)
    }

    func testSuccessfulSubmitSendsBasicFieldsAndLocation() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        server.stub("POST", "/api/venue/create", .json([
            "success": true,
            "venue_id": 42,
            "message": "提交成功，等待审核",
        ]))
        let model = makeModel(session)
        fill(model)

        await model.submit()

        XCTAssertTrue(model.didSubmit)
        XCTAssertFalse(model.isSubmitting)
        XCTAssertEqual(model.notice, "提交成功，等待审核")
        let request = server.requests("/api/venue/create").first
        XCTAssertEqual(request?.bearerToken, AuthFixtures.oldAccess)
        XCTAssertEqual(request?.bodyJSON.keys.sorted(), ["address", "city", "district", "latitude", "longitude", "name"])
        XCTAssertEqual(request?.bodyJSON["city"] as? String, "深圳市")
        XCTAssertEqual(request?.bodyJSON["latitude"] as? Double, 22.54)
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

        await model.submit()

        XCTAssertFalse(model.didSubmit)
        XCTAssertFalse(model.isSubmitting)
        XCTAssertEqual(model.notice, "提交失败，请稍后重试")
        XCTAssertEqual(model.form.name, "星轨台球")
        XCTAssertEqual(model.form.address, "科苑路 8 号")

        await model.submit()

        XCTAssertTrue(model.didSubmit)
        XCTAssertEqual(model.notice, "已提交，审核通过后会展示给附近球友")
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

        await model.submit()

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

        let first = Task { await model.submit() }
        await waitUntil { server.requestCount("/api/venue/create") == 1 }

        await model.submit()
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

    func testConfirmWithoutCityShowsIncompleteRegionCopy() async {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        server.stub("GET", "/api/venue/areas", .json(["success": true, "list": []]))
        let model = makeModel(session)

        await model.loadIfNeeded()
        let confirmed = await model.confirmAreaSelection()

        XCTAssertFalse(confirmed)
        XCTAssertFalse(model.isAreaReady)
        XCTAssertEqual(model.notice, "请选择完整地区")
        XCTAssertEqual(model.form.regionText, "")
    }

    func testAreaLoadFailureShowsCopy() async {
        let server = MockHTTPServer()
        let session = makeGuestVenueSession(server)
        server.stub("GET", "/api/venue/areas", .raw("down", status: 503))
        let model = makeModel(session)

        await model.loadIfNeeded()

        XCTAssertFalse(model.isAreaReady)
        XCTAssertEqual(model.notice, "地区数据加载失败")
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
        XCTAssertTrue(model.intro.desc.contains("VIP"))
        fill(model)
        XCTAssertEqual(model.barCopy.tip, "")
    }

    func testAccountChangeClearsDraft() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        let model = makeModel(session)
        fill(model)
        XCTAssertFalse(model.form.name.isEmpty)

        session.logout()
        model.syncIdentity()

        XCTAssertEqual(model.form, VenueSubmitForm())
        XCTAssertFalse(model.showValidation)
        XCTAssertFalse(model.didSubmit)
    }

    func testApplyPickedLocationAutoFillsNameRegionAndStrippedAddress() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        stubAreas(server)
        let model = makeModel(session)

        await model.applyPickedLocation(PickedLocation(
            latitude: 22.54,
            longitude: 113.91,
            name: "星轨台球俱乐部",
            address: "广东省深圳市南山区科苑路 8 号"
        ))

        XCTAssertEqual(model.form.name, "星轨台球俱乐部")
        XCTAssertEqual(model.form.regionText, "广东省 深圳市 南山区")
        XCTAssertEqual(model.form.city, "深圳市")
        XCTAssertEqual(model.form.district, "南山区")
        XCTAssertEqual(model.form.address, "科苑路 8 号")
        XCTAssertEqual(server.requestCount("/api/venue/reverse-region"), 0)
    }

    func testApplyPickedLocationFallsBackToReverseRegionWhenAddressLacksPrefix() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        stubAreas(server)
        server.stub("GET", "/api/venue/reverse-region", .json([
            "success": true,
            "province": "广东省",
            "city": "深圳市",
            "district": "南山区",
        ]))
        let model = makeModel(session)

        await model.applyPickedLocation(PickedLocation(
            latitude: 22.54,
            longitude: 113.91,
            name: "",
            address: "科苑路 8 号"
        ))

        XCTAssertEqual(model.form.name, "")
        XCTAssertEqual(model.form.regionText, "广东省 深圳市 南山区")
        XCTAssertEqual(model.form.address, "科苑路 8 号")
        XCTAssertEqual(server.requestCount("/api/venue/reverse-region"), 1)
    }

    func testApplyPickedLocationPreservesManualNameAndAddressEdits() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        stubAreas(server)
        let model = makeModel(session)

        await model.applyPickedLocation(PickedLocation(
            latitude: 22.54,
            longitude: 113.91,
            name: "第一家球馆",
            address: "广东省深圳市南山区科苑路 8 号"
        ))
        model.form.name = "我的自定义球馆"
        model.form.address = "科苑路 8 号 3 楼"

        await model.applyPickedLocation(PickedLocation(
            latitude: 22.55,
            longitude: 113.92,
            name: "第二家球馆",
            address: "广东省深圳市南山区海德三道 100 号"
        ))

        XCTAssertEqual(model.form.name, "我的自定义球馆")
        XCTAssertEqual(model.form.address, "科苑路 8 号 3 楼")
    }

    func testSubmitBlockedWhileResolvingLocationRegion() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        stubAreas(server)
        let gate = DispatchSemaphore(value: 0)
        server.stub("GET", "/api/venue/reverse-region") { _ in
            _ = gate.wait(timeout: .now() + 5)
            return .json([
                "success": true,
                "province": "广东省",
                "city": "深圳市",
                "district": "南山区",
            ])
        }
        let model = makeModel(session)
        fill(model)

        let task = Task {
            await model.applyPickedLocation(PickedLocation(
                latitude: 22.54,
                longitude: 113.91,
                name: "星轨台球",
                address: "科苑路 8 号"
            ))
        }
        await waitUntil { model.isResolvingLocationRegion }

        await model.submit()
        XCTAssertEqual(model.notice, "正在识别位置地区，请稍候")
        XCTAssertEqual(server.requestCount("/api/venue/create"), 0)

        gate.signal()
        await task.value
        XCTAssertFalse(model.isResolvingLocationRegion)
    }

    func testClearLocationAndAccountChangeInvalidateInFlightRegionResolution() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        stubAreas(server)
        let gate = DispatchSemaphore(value: 0)
        server.stub("GET", "/api/venue/reverse-region") { _ in
            _ = gate.wait(timeout: .now() + 5)
            return .json([
                "success": true,
                "province": "广东省",
                "city": "深圳市",
                "district": "南山区",
            ])
        }
        let model = makeModel(session)

        let task = Task {
            await model.applyPickedLocation(PickedLocation(
                latitude: 22.54,
                longitude: 113.91,
                name: "",
                address: "科苑路 8 号"
            ))
        }
        await waitUntil { model.isResolvingLocationRegion && server.requestCount("/api/venue/reverse-region") == 1 }

        model.clearLocation()
        XCTAssertNil(model.form.location)
        XCTAssertFalse(model.isResolvingLocationRegion)

        gate.signal()
        await task.value
        XCTAssertEqual(model.form.regionText, "")

        // 切号也必须丢弃迟到的地区识别结果
        let gate2 = DispatchSemaphore(value: 0)
        server.stub("GET", "/api/venue/reverse-region") { _ in
            _ = gate2.wait(timeout: .now() + 5)
            return .json([
                "success": true,
                "province": "广东省",
                "city": "深圳市",
                "district": "南山区",
            ])
        }
        let task2 = Task {
            await model.applyPickedLocation(PickedLocation(
                latitude: 22.54,
                longitude: 113.91,
                name: "星轨台球",
                address: "科苑路 8 号"
            ))
        }
        await waitUntil { model.isResolvingLocationRegion && server.requestCount("/api/venue/reverse-region") == 2 }

        session.logout()
        model.syncIdentity()
        gate2.signal()
        await task2.value

        XCTAssertEqual(model.form, VenueSubmitForm())
        XCTAssertFalse(model.isResolvingLocationRegion)
    }

    func testConfirmAreaSelectionReStripsPickedAddressWhenAutoFilled() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        stubAreas(server)
        let model = makeModel(session)

        await model.loadIfNeeded()
        await model.applyPickedLocation(PickedLocation(
            latitude: 22.54,
            longitude: 113.91,
            name: "星轨台球",
            address: "广东省深圳市南山区科苑路 8 号"
        ))
        model.form.address = ""
        await model.applyPickedLocation(PickedLocation(
            latitude: 22.54,
            longitude: 113.91,
            name: "星轨台球",
            address: "广东省深圳市南山区科苑路 8 号"
        ))
        // 模拟用户改选地区后再次确认，自动填充的详细地址应按新地区重新剥离前缀
        model.form.address = "广东省深圳市南山区海德三道 100 号"
        // 若先用未知前缀自动填过完整地址，再手动确认地区应重剥离
        let model2 = makeModel(session)
        await model2.loadIfNeeded()
        await model2.applyPickedLocation(PickedLocation(
            latitude: 22.54,
            longitude: 113.91,
            name: "星轨台球",
            address: "广东省深圳市南山区科苑路 8 号"
        ))
        XCTAssertEqual(model2.form.address, "科苑路 8 号")

        let confirmed = await model2.confirmAreaSelection()
        XCTAssertTrue(confirmed)
        XCTAssertEqual(model2.form.address, "科苑路 8 号")
    }

    func testLocationAndRegionFieldHintsAlignWithUniApp() async {
        let server = MockHTTPServer()
        let session = await makeSignedInVenueSession(server)
        stubAreas(server)
        let model = makeModel(session)

        XCTAssertEqual(model.locationFieldHint, "")
        XCTAssertEqual(model.regionFieldHint, "")

        await model.applyPickedLocation(PickedLocation(
            latitude: 22.54,
            longitude: 113.91,
            name: "星轨台球",
            address: "广东省深圳市南山区科苑路 8 号"
        ))
        XCTAssertEqual(model.locationFieldHint, "")
        XCTAssertEqual(model.regionFieldHint, "")

        model.clearLocation()
        XCTAssertEqual(model.locationFieldHint, "")
        XCTAssertEqual(model.regionFieldHint, "")

        server.stub("GET", "/api/venue/reverse-region", .raw("down", status: 503))
        model.form.regionText = ""
        await model.applyPickedLocation(PickedLocation(
            latitude: 22.54,
            longitude: 113.91,
            name: "星轨台球",
            address: "未知路 1 号"
        ))
        XCTAssertEqual(model.locationFieldHint, "已记录地图位置，未能自动匹配地区，请手动选择地区。")
        XCTAssertEqual(model.regionFieldHint, "")

        await model.loadIfNeeded()
        _ = await model.confirmAreaSelection()
        XCTAssertEqual(model.locationFieldHint, "")
        XCTAssertEqual(model.regionFieldHint, "")
    }

    private func makeModel(_ session: SessionStore) -> VenueSubmitModel {
        VenueSubmitModel(session: session, rewardStatusLoader: { nil })
    }

    private func fill(_ model: VenueSubmitModel) {
        model.form.name = "星轨台球"
        model.form.regionText = "广东省 深圳市 南山区"
        model.form.areaIds = [19, 321, 2723]
        model.form.city = "深圳市"
        model.form.district = "南山区"
        model.form.address = "科苑路 8 号"
        model.form.location = PickedLocation(latitude: 22.54, longitude: 113.91, name: "", address: "")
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
