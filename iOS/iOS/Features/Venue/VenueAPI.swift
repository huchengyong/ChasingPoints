import Foundation

struct VenuePage: Equatable {
    let items: [VenueInfo]
    let total: Int
}

struct VenueCreateResult: Equatable {
    let venueId: Int64
    let message: String
}

struct VenueReverseRegion: Decodable, Equatable {
    let province: String
    let city: String
    let district: String
}

/// 球馆模块的请求门面。公开读取走 optionalAuthRequest，写入走 authorizedPost。
@MainActor
struct VenueAPI {
    static let listPageSize = 10
    nonisolated static let nearbyRadius = 10000
    nonisolated static let nearbyLimit = 20

    let session: SessionStore

    func list(page: Int, coordinate: Coordinate?) async throws -> VenuePage {
        let path = APIQuery.path("/api/venue/list", [
            "page": page,
            "page_size": Self.listPageSize,
            "latitude": coordinate?.latitude,
            "longitude": coordinate?.longitude,
        ])
        let response: VenueListResponse = try await session.optionalAuthRequest(path)
        return VenuePage(items: response.list, total: Int(response.total))
    }

    /// 附近球馆：列表页固定 radius 10000、limit 20；首页预览传 5km / 3 条。
    func nearby(
        _ coordinate: Coordinate,
        radius: Int = nearbyRadius,
        limit: Int = nearbyLimit
    ) async throws -> VenuePage {
        let path = APIQuery.path("/api/venue/nearby", [
            "latitude": coordinate.latitude,
            "longitude": coordinate.longitude,
            "radius": radius,
            "limit": limit,
        ])
        let response: VenueListResponse = try await session.optionalAuthRequest(path)
        return VenuePage(items: response.list, total: Int(response.total))
    }

    func detail(id: Int64, coordinate: Coordinate? = nil) async throws -> VenueDetailPayload {
        guard id > 0 else {
            throw APIError(message: "未找到球馆信息，请返回球馆列表后重试。", statusCode: 404)
        }
        let validCoord = coordinate.flatMap { coord -> Coordinate? in
            coord.latitude.isFinite && coord.longitude.isFinite && coord.latitude != 0 && coord.longitude != 0 ? coord : nil
        }
        let path = APIQuery.path("/api/venue/detail", [
            "venue_id": id,
            "latitude": validCoord?.latitude,
            "longitude": validCoord?.longitude,
        ])
        let response: VenueDetailResponse = try await session.optionalAuthRequest(path)
        guard let venue = response.venue else {
            throw APIError(message: "球馆不存在或已下线", statusCode: 404)
        }
        return VenueDetailPayload(
            venue: venue,
            hasCheckedIn: response.hasCheckedIn ?? false,
            recentCheckins: response.recentCheckins ?? []
        )
    }

    func areas(parentId: Int64) async throws -> [VenueAreaOption] {
        let path = APIQuery.path("/api/venue/areas", ["parent_id": parentId])
        let response: VenueAreaResponse = try await session.optionalAuthRequest(path)
        return response.list
    }

    func create(_ payload: VenueSubmitPayload) async throws -> VenueCreateResult {
        let response: VenueCreateResponse = try await session.authorizedPost("/api/venue/create", body: payload)
        return VenueCreateResult(venueId: response.venueId, message: response.message)
    }

    func reverseRegion(_ coordinate: Coordinate) async throws -> VenueReverseRegion {
        let path = APIQuery.path("/api/venue/reverse-region", [
            "latitude": coordinate.latitude,
            "longitude": coordinate.longitude,
        ])
        return try await session.authorizedRequest(path)
    }

    func checkin(venueId: Int64, coordinate: Coordinate? = nil) async throws -> String {
        let response: VenueCheckinResponse = try await session.authorizedPost(
            "/api/venue/checkin",
            body: VenueCheckinBody(
                venueId: venueId,
                latitude: coordinate?.latitude,
                longitude: coordinate?.longitude
            )
        )
        return response.message
    }
}

private struct VenueListResponse: Decodable {
    let total: Int64
    let list: [VenueInfo]
}

private struct VenueDetailResponse: Decodable {
    let venue: VenueInfo?
    let hasCheckedIn: Bool?
    let recentCheckins: [VenueRecentCheckin]?
}

private struct VenueAreaResponse: Decodable {
    let list: [VenueAreaOption]
}

private struct VenueCreateResponse: Decodable {
    let venueId: Int64
    let message: String
}

private struct VenueCheckinResponse: Decodable {
    let message: String
}

private struct VenueCheckinBody: Encodable {
    let venueId: Int64
    let latitude: Double?
    let longitude: Double?
}
