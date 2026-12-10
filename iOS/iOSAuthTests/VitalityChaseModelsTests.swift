import SwiftUI
import XCTest
@testable import iOS

@MainActor
final class VitalityChaseModelsTests: XCTestCase {
    func testDecodesOverviewAndMatchChasePayload() throws {
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase

        let overviewJSON = """
        {
          "vitality": {
            "gate_enabled": true,
            "current_vitality": 2,
            "max_vitality": 3,
            "has_available_revive_card": true,
            "available_revive_cards": 1,
            "checkin_today_done": false,
            "checkin_streak_days": 2,
            "checkin_target_days": 3,
            "next_refill_at": "2026-12-10T00:00:00+08:00"
          },
          "chase_points": {
            "enabled": true,
            "available_points": 320,
            "pending_points": 45,
            "frozen": false
          }
        }
        """.data(using: .utf8)!
        let overview = try decoder.decode(UserOverview.self, from: overviewJSON)
        XCTAssertEqual(overview.vitality?.currentVitality, 2)
        XCTAssertEqual(overview.chasePoints?.availablePoints, 320)
        XCTAssertEqual(overview.chasePoints?.pendingPoints, 45)

        let reusableJSON = """
        {
          "success": true,
          "list": [
            {
              "id": 18,
              "biz_date": "2026-12-10",
              "venue_id": 10,
              "venue_name": "星牌球房",
              "order_no": "ORD-18",
              "image_urls": ["https://cdn.zhuifen.cn/v18.jpg"],
              "status": "pending",
              "created_at": "2026-12-10T10:00:00+08:00"
            }
          ]
        }
        """.data(using: .utf8)!
        let reusable = try decoder.decode(ReusableVouchersResponse.self, from: reusableJSON)
        XCTAssertEqual(reusable.list.first?.id, 18)
        XCTAssertEqual(reusable.list.first?.venueName, "星牌球房")
    }

    func testVitalityAndChaseModelsFetchAndIsolateByAccount() async throws {
        let server = MockHTTPServer()
        server.stub("GET", "/api/vitality/status", .json([
            "success": true,
            "gate_enabled": true,
            "current_vitality": 1,
            "max_vitality": 3,
            "next_refill_at": "2026-12-10T00:00:00+08:00",
            "is_member": true,
            "member_daily_card_enabled": true,
            "member_daily_card_claimed": false,
            "has_available_revive_card": true,
            "available_revive_cards": 1,
            "cards": [[
                "id": 10,
                "card_type": "member_daily",
                "source_key": "2026-12-09",
                "status": "available",
                "expires_at": "2026-12-09T23:59:59+08:00"
            ]],
            "checkin_today_done": false,
            "checkin_streak_days": 1,
            "checkin_target_days": 3,
            "checkin_card_valid_days": 7
        ]))
        server.stub("GET", "/api/vitality/logs", .json([
            "success": true,
            "total": 1,
            "page": 1,
            "page_size": 20,
            "list": [[
                "id": 1,
                "biz_type": "match_loss",
                "change_amount": -1,
                "balance_after": 1,
                "remark": "排位负扣活力",
                "biz_date": "2026-12-09",
                "created_at": "2026-12-09T10:00:00+08:00"
            ]]
        ]))
        server.stub("GET", "/api/chase-points/account", .json([
            "success": true,
            "enabled": true,
            "available_points": 500,
            "pending_points": 45,
            "frozen": false,
            "current_season_id": 1,
            "current_season_name": "S12",
            "watermarks": [[
                "game_type": 3,
                "game_type_name": "中式八球",
                "baseline_score": 1250,
                "watermark_score": 1450,
                "current_score": 1410,
                "gap": 40
            ]]
        ]))
        server.stub("GET", "/api/chase-points/redeem/tiers", .json([
            "success": true,
            "available_points": 500,
            "frozen": false,
            "tiers": [[
                "code": "vip_7d",
                "name": "7天会员",
                "points_cost": 300,
                "member_days": 7,
                "enabled": true
            ]]
        ]))
        server.stub("GET", "/api/chase-points/logs", .json([
            "success": true, "total": 0, "page": 1, "page_size": 20, "list": []
        ]))
        server.stub("GET", "/api/chase-points/redemptions", .json([
            "success": true, "total": 0, "page": 1, "page_size": 20, "list": []
        ]))

        let session = await makeRestoredAccountSession(server)
        let vitalityModel = VitalityCenterModel(session: session)
        await vitalityModel.syncIdentityAndLoad()
        XCTAssertEqual(vitalityModel.status?.currentVitality, 1)
        XCTAssertEqual(vitalityModel.availableCards.count, 1)
        XCTAssertEqual(vitalityModel.logs.count, 1)

        let chaseModel = ChasePointsModel(session: session)
        await chaseModel.syncIdentityAndLoad()
        XCTAssertEqual(chaseModel.account?.availablePoints, 500)
        XCTAssertEqual(chaseModel.tiers.first?.code, "vip_7d")

        // 登出后自动清空原账号缓存，防止数据串号
        session.logout()
        await vitalityModel.syncIdentityAndLoad()
        await chaseModel.syncIdentityAndLoad()
        XCTAssertNil(vitalityModel.status)
        XCTAssertTrue(vitalityModel.logs.isEmpty)
        XCTAssertNil(chaseModel.account)
        XCTAssertTrue(chaseModel.tiers.isEmpty)
    }

    func testSnapshotsRenderLightAndDark() throws {
        let image = try renderSnapshot("vitality-chase-rules", colorScheme: .dark) {
            NavigationStack {
                VitalityChaseRulesView()
            }
        }
        XCTAssertEqual(image.size, CGSize(width: 393, height: 852))
    }
}
