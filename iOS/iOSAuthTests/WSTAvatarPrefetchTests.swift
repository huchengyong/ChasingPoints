import Foundation
import UIKit
import XCTest
@testable import iOS

final class WSTAvatarPrefetchTests: XCTestCase {
    private var tempDir: URL!
    private var suiteName: String!
    private var defaults: UserDefaults!

    override func setUpWithError() throws {
        tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("wst-avatar-tests-\(UUID().uuidString)", isDirectory: true)
        suiteName = "wst-avatar-tests-\(UUID().uuidString)"
        defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
    }

    override func tearDownWithError() throws {
        defaults?.removePersistentDomain(forName: suiteName)
        if let tempDir {
            try? FileManager.default.removeItem(at: tempDir)
        }
    }

    private func avatarURL(_ ch: String, ext: String = "png") -> URL {
        let digest = String(repeating: ch, count: 64)
        return URL(string: "https://cdn.zhuifen.cn/wst/players/\(digest).\(ext)")!
    }

    private static let pngData: Data = {
        let image = UIGraphicsImageRenderer(size: CGSize(width: 2, height: 2)).image { ctx in
            UIColor.systemGreen.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 2, height: 2))
        }
        return image.pngData() ?? Data()
    }()

    func testFileNameValidatesStrictHTTPSDigestPaths() throws {
        let digest = String(repeating: "a", count: 64)
        XCTAssertEqual(RemoteImageDiskStore.fileName(for: avatarURL("a")), "\(digest).png")
        XCTAssertEqual(RemoteImageDiskStore.fileName(for: avatarURL("b", ext: "JPEG")), "\(String(repeating: "b", count: 64)).JPEG")
        XCTAssertNil(RemoteImageDiskStore.fileName(for: try XCTUnwrap(URL(string: "http://cdn.zhuifen.cn/wst/players/\(digest).png"))))
        XCTAssertNil(RemoteImageDiskStore.fileName(for: try XCTUnwrap(URL(string: "https://cdn.zhuifen.cn/wst/players/\(digest).png?foo=bar"))))
        XCTAssertNil(RemoteImageDiskStore.fileName(for: try XCTUnwrap(URL(string: "https://cdn.zhuifen.cn/wst/players/\(digest).png?"))))
        XCTAssertNil(RemoteImageDiskStore.fileName(for: try XCTUnwrap(URL(string: "https://cdn.zhuifen.cn/wst/players/trump.png"))))
        XCTAssertNil(RemoteImageDiskStore.fileName(for: try XCTUnwrap(URL(string: "https://cdn.zhuifen.cn/wst/tournaments/\(digest).png"))))
    }

    func testDiskStoreWriteReadAndPrune() throws {
        let store = RemoteImageDiskStore(directory: tempDir)
        let urlA = avatarURL("a")
        let urlB = avatarURL("b")
        try store.write(Self.pngData, for: urlA)
        try store.write(Self.pngData, for: urlB)

        XCTAssertEqual(store.read(urlA), Self.pngData)
        XCTAssertEqual(store.existingFileNames().count, 2)

        let keep = Set([try XCTUnwrap(RemoteImageDiskStore.fileName(for: urlA))])
        store.prune(keeping: keep)
        XCTAssertNotNil(store.read(urlA))
        XCTAssertNil(store.read(urlB))
    }

    func testPrefetchVersionGateSkipAndRerun() async {
        let store = RemoteImageDiskStore(directory: tempDir)
        let counter = DownloadCounter()
        let urlA = avatarURL("a")
        let urlB = avatarURL("b")
        let urlC = avatarURL("c")

        let first = WSTAvatarPrefetcher(
            userDefaults: defaults,
            diskStore: store,
            fetchURLs: { [urlA.absoluteString, urlB.absoluteString] },
            download: { url in
                await counter.record(url)
                return Self.pngData
            },
            versionKey: "1.0.0(1)",
            isNetworkAvailable: { true }
        )
        let r1 = await first.runIfNeeded()
        XCTAssertEqual(r1, WSTAvatarPrefetchResult(skipped: false, attempted: 2, failed: 0, done: true))
        let countAfterFirst = await counter.urls.count
        XCTAssertEqual(countAfterFirst, 2)

        // 同版本已完成：跳过。
        let r2 = await first.runIfNeeded()
        XCTAssertEqual(r2, WSTAvatarPrefetchResult(skipped: true, attempted: 0, failed: 0, done: true))

        // 版本变更：重新拉取，跳过已缓存的 a，仅下载 c，并清理 b。
        let upgraded = WSTAvatarPrefetcher(
            userDefaults: defaults,
            diskStore: store,
            fetchURLs: { [urlA.absoluteString, urlC.absoluteString] },
            download: { url in
                await counter.record(url)
                return Self.pngData
            },
            versionKey: "1.1.0(2)",
            isNetworkAvailable: { true }
        )
        let r3 = await upgraded.runIfNeeded()
        XCTAssertEqual(r3, WSTAvatarPrefetchResult(skipped: false, attempted: 1, failed: 0, done: true))
        let allDownloaded = await counter.urls
        XCTAssertEqual(allDownloaded.count, 3)
        XCTAssertEqual(Set(allDownloaded), Set([urlA, urlB, urlC]))
        XCTAssertNotNil(store.read(urlA))
        XCTAssertNil(store.read(urlB))
        XCTAssertNotNil(store.read(urlC))
    }

    func testPrefetchCapsAttemptsOnFailuresAndSkipsOfflineNetwork() async {
        let store = RemoteImageDiskStore(directory: tempDir)
        let urlA = avatarURL("a")
        let fetchCounter = DownloadCounter()

        let offline = WSTAvatarPrefetcher(
            userDefaults: defaults,
            diskStore: store,
            fetchURLs: {
                await fetchCounter.record(urlA)
                return [urlA.absoluteString]
            },
            download: { _ in Self.pngData },
            versionKey: "1.0.0(1)",
            isNetworkAvailable: { false }
        )
        let skipped = await offline.runIfNeeded()
        XCTAssertEqual(skipped.skipped, true)
        let offlineFetches = await fetchCounter.urls.count
        XCTAssertEqual(offlineFetches, 0)

        let failing = WSTAvatarPrefetcher(
            userDefaults: defaults,
            diskStore: store,
            fetchURLs: {
                await fetchCounter.record(urlA)
                return [urlA.absoluteString]
            },
            download: { _ in throw URLError(.timedOut) },
            versionKey: "1.0.0(1)",
            isNetworkAvailable: { true }
        )
        for _ in 0..<3 {
            let res = await failing.runIfNeeded()
            XCTAssertEqual(res.done, false)
            XCTAssertEqual(res.failed, 1)
        }
        let fourth = await failing.runIfNeeded()
        XCTAssertEqual(fourth.skipped, true)
        let totalFetches = await fetchCounter.urls.count
        XCTAssertEqual(totalFetches, 3)
    }

    @MainActor
    func testRemoteImageLoaderHitsDiskStoreWithoutNetwork() async throws {
        let store = RemoteImageDiskStore(directory: tempDir)
        let url = avatarURL("d")
        try store.write(Self.pngData, for: url)

        let server = MockHTTPServer()
        let loader = RemoteImageLoader(session: server.makeSession(), diskStore: store)

        let image = await loader.loadImage(url)
        XCTAssertNotNil(image)
        XCTAssertTrue(server.requests.isEmpty)
    }

    func testFallbackPlaceholderAvatarIsAlwaysRefreshedOnNewVersion() async throws {
        let store = RemoteImageDiskStore(directory: tempDir)
        let fallbackURL = try XCTUnwrap(
            URL(string: "https://cdn.zhuifen.cn/static/images/wst-fallback/wst-player-placeholder.png")
        )
        XCTAssertEqual(RemoteImageDiskStore.fileName(for: fallbackURL), "wst-player-placeholder.png")
        XCTAssertNil(RemoteImageDiskStore.fileName(for: try XCTUnwrap(URL(string: "\(fallbackURL.absoluteString)?v=1"))))

        let counter = DownloadCounter()
        let v1 = WSTAvatarPrefetcher(
            userDefaults: defaults,
            diskStore: store,
            fetchURLs: { [fallbackURL.absoluteString] },
            download: { url in
                await counter.record(url)
                return Self.pngData
            },
            versionKey: "1.0.22(122)",
            isNetworkAvailable: { true }
        )
        let r1 = await v1.runIfNeeded()
        XCTAssertEqual(r1, WSTAvatarPrefetchResult(skipped: false, attempted: 1, failed: 0, done: true))

        let v2 = WSTAvatarPrefetcher(
            userDefaults: defaults,
            diskStore: store,
            fetchURLs: { [fallbackURL.absoluteString] },
            download: { url in
                await counter.record(url)
                return Self.pngData
            },
            versionKey: "1.0.23(123)",
            isNetworkAvailable: { true }
        )
        let r2 = await v2.runIfNeeded()
        XCTAssertEqual(r2, WSTAvatarPrefetchResult(skipped: false, attempted: 1, failed: 0, done: true))
        let count = await counter.urls.count
        XCTAssertEqual(count, 2)
    }
}

private actor DownloadCounter {
    var urls: [URL] = []
    func record(_ url: URL) {
        urls.append(url)
    }
}
