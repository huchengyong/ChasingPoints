import Foundation
import UIKit
import XCTest
@testable import iOS

@MainActor
final class RemoteImageLoaderTests: XCTestCase {
    func testImageUserAgentUsesDedicatedPrefix() {
        let userAgent = AppConfiguration.imageUserAgent
        XCTAssertTrue(userAgent.hasPrefix("ChasingPoints-iOS/"), userAgent)
        XCTAssertFalse(userAgent.contains(" "))
        XCTAssertTrue(userAgent.unicodeScalars.allSatisfy { $0.value >= 32 && $0.value <= 126 })
    }

    func testLoadImageSendsDedicatedUserAgentAndCachesMemoryResult() async throws {
        let server = MockHTTPServer()
        let url = try XCTUnwrap(URL(string: "https://cdn.example.test/avatars/4/avatar.png"))
        server.stub("GET", url.path, MockHTTPServer.Stub(
            status: 200,
            body: Self.pngData,
            headers: ["Content-Type": "image/png"]
        ))
        let loader = RemoteImageLoader(session: server.makeSession())

        let first = await loader.loadImage(url)
        let second = await loader.loadImage(url)

        XCTAssertNotNil(first)
        XCTAssertNotNil(second)
        XCTAssertEqual(server.requestCount(url.path), 1)
        XCTAssertEqual(server.requests(url.path).first?.userAgent, AppConfiguration.imageUserAgent)
        XCTAssertNotNil(loader.cachedImage(for: url))
    }

    func testLoadImageDoesNotCacheRejected403ResponseAndAllowsRetry() async throws {
        let server = MockHTTPServer()
        let url = try XCTUnwrap(URL(string: "https://cdn.example.test/avatars/4/blocked.png"))
        server.stub("GET", url.path, MockHTTPServer.Stub(
            status: 403,
            body: Data("forbidden".utf8),
            headers: ["Content-Type": "text/html", "x-error-detail": "ua-white"]
        ))
        let loader = RemoteImageLoader(session: server.makeSession())

        let failed = await loader.loadImage(url)
        XCTAssertNil(failed)
        XCTAssertNil(loader.cachedImage(for: url))

        server.stub("GET", url.path, MockHTTPServer.Stub(
            status: 200,
            body: Self.pngData,
            headers: ["Content-Type": "image/png"]
        ))
        let recovered = await loader.loadImage(url)
        XCTAssertNotNil(recovered)
        XCTAssertEqual(server.requestCount(url.path), 2)
    }

    func testConcurrentLoadsForSameURLDeduplicateNetworkRequest() async throws {
        let server = MockHTTPServer()
        let url = try XCTUnwrap(URL(string: "https://cdn.example.test/avatars/4/concurrent.png"))
        server.stub("GET", url.path) { _ in
            Thread.sleep(forTimeInterval: 0.05)
            return MockHTTPServer.Stub(
                status: 200,
                body: Self.pngData,
                headers: ["Content-Type": "image/png"]
            )
        }
        let loader = RemoteImageLoader(session: server.makeSession())

        async let first = loader.loadImage(url)
        async let second = loader.loadImage(url)
        let results = await (first, second)

        XCTAssertNotNil(results.0)
        XCTAssertNotNil(results.1)
        XCTAssertEqual(server.requestCount(url.path), 1)
    }

    func testNonHTTPSchemeIsRejectedWithoutNetworkRequest() async throws {
        let server = MockHTTPServer()
        let loader = RemoteImageLoader(session: server.makeSession())

        let fileResult = await loader.loadImage(try XCTUnwrap(URL(string: "file:///tmp/a.png")))
        let wxfileResult = await loader.loadImage(try XCTUnwrap(URL(string: "wxfile://tmp/a.png")))

        XCTAssertNil(fileResult)
        XCTAssertNil(wxfileResult)
        XCTAssertTrue(server.requests.isEmpty)
    }

    func testSharePosterImageDownloaderSendsDedicatedUserAgent() async throws {
        let server = MockHTTPServer()
        let url = try XCTUnwrap(URL(string: "https://cdn.example.test/avatars/4/poster.png"))
        server.stub("GET", url.path, MockHTTPServer.Stub(
            status: 200,
            body: Self.pngData,
            headers: ["Content-Type": "image/png"]
        ))
        let loader = RemoteImageLoader(session: server.makeSession())

        let image = await SharePosterImageDownloader.load(url, loader: loader)

        XCTAssertNotNil(image)
        XCTAssertEqual(server.requestCount(url.path), 1)
        XCTAssertEqual(server.requests(url.path).first?.userAgent, AppConfiguration.imageUserAgent)
    }

    private static let pngData: Data = {
        let image = UIGraphicsImageRenderer(size: CGSize(width: 2, height: 2)).image { ctx in
            UIColor.systemYellow.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 2, height: 2))
        }
        return image.pngData() ?? Data()
    }()
}
