import Foundation
import Network
import UIKit

struct WSTAvatarPrefetchState: Codable, Equatable, Sendable {
    var versionKey: String
    var done: Bool
    var attempts: Int
}

struct WSTAvatarPrefetchResult: Equatable, Sendable {
    let skipped: Bool
    let attempted: Int
    let failed: Int
    let done: Bool
}

/// 每个 App 版本首次进入主界面（且网络已连接）时，后台预取 WST 球员头像到本地磁盘目录。
actor WSTAvatarPrefetcher {
    static let storageKey = "wst_avatar_prefetch_v1"
    static let maxAttempts = 3
    static let maxFailureRatio = 0.1
    static let defaultConcurrency = 3

    static let shared = WSTAvatarPrefetcher()

    private let userDefaults: UserDefaults
    private let diskStore: RemoteImageDiskStore
    private let fetchURLs: @Sendable () async throws -> [String]
    private let download: @Sendable (URL) async throws -> Data
    private let versionKey: String
    private let isNetworkAvailable: @Sendable () async -> Bool
    private let concurrency: Int
    private var isRunning = false

    init(
        userDefaults: UserDefaults = .standard,
        diskStore: RemoteImageDiskStore = .shared,
        fetchURLs: @escaping @Sendable () async throws -> [String] = WSTAvatarPrefetcher.defaultFetchURLs,
        download: @escaping @Sendable (URL) async throws -> Data = WSTAvatarPrefetcher.defaultDownload,
        versionKey: String = WSTAvatarPrefetcher.currentVersionKey(),
        isNetworkAvailable: @escaping @Sendable () async -> Bool = WSTAvatarPrefetcher.checkNetworkAvailable,
        concurrency: Int = WSTAvatarPrefetcher.defaultConcurrency
    ) {
        self.userDefaults = userDefaults
        self.diskStore = diskStore
        self.fetchURLs = fetchURLs
        self.download = download
        self.versionKey = versionKey
        self.isNetworkAvailable = isNetworkAvailable
        self.concurrency = max(1, concurrency)
    }

    static func currentVersionKey(bundle: Bundle = .main) -> String {
        let shortVersion = (bundle.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let build = (bundle.object(forInfoDictionaryKey: "CFBundleVersion") as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if shortVersion.isEmpty && build.isEmpty {
            return "unknown"
        }
        return "\(shortVersion)(\(build))"
    }

    static func shouldRun(state: WSTAvatarPrefetchState?, versionKey: String) -> Bool {
        guard let state, state.versionKey == versionKey else { return true }
        if state.done { return false }
        return state.attempts < maxAttempts
    }

    static func isDone(attempted: Int, failed: Int) -> Bool {
        guard attempted > 0 else { return true }
        return Double(failed) / Double(attempted) <= maxFailureRatio
    }

    @discardableResult
    func runIfNeeded() async -> WSTAvatarPrefetchResult {
        if isRunning {
            return WSTAvatarPrefetchResult(skipped: true, attempted: 0, failed: 0, done: false)
        }
        let prevState = readState()
        guard Self.shouldRun(state: prevState, versionKey: versionKey) else {
            return WSTAvatarPrefetchResult(
                skipped: true,
                attempted: 0,
                failed: 0,
                done: prevState?.done ?? false
            )
        }
        guard await isNetworkAvailable() else {
            return WSTAvatarPrefetchResult(skipped: true, attempted: 0, failed: 0, done: false)
        }

        isRunning = true
        defer { isRunning = false }

        let prevAttempts = prevState?.versionKey == versionKey ? (prevState?.attempts ?? 0) : 0

        let rawURLs: [String]
        do {
            rawURLs = try await fetchURLs()
        } catch {
            writeState(WSTAvatarPrefetchState(versionKey: versionKey, done: false, attempts: prevAttempts + 1))
            return WSTAvatarPrefetchResult(skipped: false, attempted: 0, failed: 0, done: false)
        }

        var targetsByName: [String: URL] = [:]
        for raw in rawURLs {
            guard let url = URL(string: raw),
                  let name = RemoteImageDiskStore.fileName(for: url),
                  targetsByName[name] == nil else {
                continue
            }
            targetsByName[name] = url
        }

        let existing = diskStore.existingFileNames()
        let queue: [URL] = targetsByName.compactMap { name, url in
            if RemoteImageDiskStore.isContentAddressed(fileName: name) && existing.contains(name) {
                return nil
            }
            return url
        }

        var failed = 0
        let downloadFn = self.download
        let store = self.diskStore
        let maxParallel = min(concurrency, max(1, queue.count))

        if !queue.isEmpty {
            await withTaskGroup(of: Bool.self) { group in
                var iterator = queue.makeIterator()
                for _ in 0..<maxParallel {
                    guard let next = iterator.next() else { break }
                    group.addTask {
                        guard let data = try? await downloadFn(next),
                              UIImage(data: data) != nil else {
                            return false
                        }
                        do {
                            try store.write(data, for: next)
                            return true
                        } catch {
                            return false
                        }
                    }
                }

                for await succeeded in group {
                    if !succeeded { failed += 1 }
                    if let next = iterator.next() {
                        group.addTask {
                            guard let data = try? await downloadFn(next),
                                  UIImage(data: data) != nil else {
                                return false
                            }
                            do {
                                try store.write(data, for: next)
                                return true
                            } catch {
                                return false
                            }
                        }
                    }
                }
            }
        }

        diskStore.prune(keeping: Set(targetsByName.keys))

        let attempted = queue.count
        let done = Self.isDone(attempted: attempted, failed: failed)
        writeState(WSTAvatarPrefetchState(versionKey: versionKey, done: done, attempts: prevAttempts + 1))

        return WSTAvatarPrefetchResult(skipped: false, attempted: attempted, failed: failed, done: done)
    }

    private func readState() -> WSTAvatarPrefetchState? {
        guard let data = userDefaults.data(forKey: Self.storageKey) else { return nil }
        return try? JSONDecoder().decode(WSTAvatarPrefetchState.self, from: data)
    }

    private func writeState(_ state: WSTAvatarPrefetchState) {
        guard let data = try? JSONEncoder().encode(state) else { return }
        userDefaults.set(data, forKey: Self.storageKey)
    }

    private static let downloadSession: URLSession = {
        let config = URLSessionConfiguration.default
        config.urlCache = nil
        config.httpAdditionalHeaders = ["User-Agent": AppConfiguration.imageUserAgent]
        return URLSession(configuration: config)
    }()

    private static func defaultFetchURLs() async throws -> [String] {
        let response: WSTPlayerAvatarsResponse = try await APIClient().get("/api/public/wst/player-avatars")
        return response.urls
    }

    private static func defaultDownload(_ url: URL) async throws -> Data {
        let request = RemoteImageLoader.makeRequest(for: url)
        let (data, response) = try await downloadSession.data(for: request)
        guard let http = response as? HTTPURLResponse, http.statusCode == 200 else {
            throw URLError(.badServerResponse)
        }
        return data
    }

    private static func checkNetworkAvailable() async -> Bool {
        await withCheckedContinuation { continuation in
            let monitor = NWPathMonitor()
            let queue = DispatchQueue(label: "cn.zhuifen.wst-avatar-prefetch.network")
            let once = ResumeOnceBox()
            monitor.pathUpdateHandler = { path in
                guard once.tryClaim() else { return }
                monitor.cancel()
                let allowed = path.status == .satisfied
                continuation.resume(returning: allowed)
            }
            monitor.start(queue: queue)
        }
    }
}

private struct WSTPlayerAvatarsResponse: Decodable {
    let urls: [String]
}

private final class ResumeOnceBox: @unchecked Sendable {
    private let lock = NSLock()
    private var claimed = false

    func tryClaim() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        if claimed { return false }
        claimed = true
        return true
    }
}
