import Foundation

/// WST 球员头像专用磁盘缓存：只存储通过严格 URL 校验的内容寻址头像文件（`<sha256>.<ext>`）。
/// 非 MainActor，所有读写应在后台任务中调用。
struct RemoteImageDiskStore: Sendable {
    static let defaultDirectoryName = "wst-player-avatars"
    static let shared = RemoteImageDiskStore()

    private static let urlPattern = try! NSRegularExpression(
        pattern: #"^https://[a-z0-9.-]+(?::\d+)?/wst/players/([0-9a-f]{64}\.(?:png|jpe?g|webp|gif))$"#,
        options: [.caseInsensitive]
    )
    private static let fallbackURLPattern = try! NSRegularExpression(
        pattern: #"^https://[a-z0-9.-]+(?::\d+)?/static/images/wst-fallback/(wst-player-placeholder\.png)$"#,
        options: [.caseInsensitive]
    )
    private static let contentAddressedNamePattern = try! NSRegularExpression(
        pattern: #"^[0-9a-f]{64}\.(?:png|jpe?g|webp|gif)$"#,
        options: [.caseInsensitive]
    )

    let directory: URL

    init(directory: URL? = nil) {
        if let directory {
            self.directory = directory
        } else {
            let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
                ?? FileManager.default.temporaryDirectory
            self.directory = caches.appendingPathComponent(Self.defaultDirectoryName, isDirectory: true)
        }
    }

    static func fileName(for url: URL) -> String? {
        let raw = url.absoluteString
        let range = NSRange(raw.startIndex..<raw.endIndex, in: raw)
        for regex in [urlPattern, fallbackURLPattern] {
            if let match = regex.firstMatch(in: raw, options: [], range: range),
               match.numberOfRanges >= 2,
               let nameRange = Range(match.range(at: 1), in: raw) {
                return String(raw[nameRange])
            }
        }
        return nil
    }

    static func isContentAddressed(fileName: String) -> Bool {
        let range = NSRange(fileName.startIndex..<fileName.endIndex, in: fileName)
        return contentAddressedNamePattern.firstMatch(in: fileName, options: [], range: range) != nil
    }

    func fileURL(for url: URL) -> URL? {
        guard let name = Self.fileName(for: url) else { return nil }
        return directory.appendingPathComponent(name, isDirectory: false)
    }

    func read(_ url: URL) -> Data? {
        guard let target = fileURL(for: url),
              FileManager.default.fileExists(atPath: target.path) else {
            return nil
        }
        return try? Data(contentsOf: target)
    }

    func write(_ data: Data, for url: URL) throws {
        guard let target = fileURL(for: url) else { return }
        let fm = FileManager.default
        if !fm.fileExists(atPath: directory.path) {
            try fm.createDirectory(at: directory, withIntermediateDirectories: true)
        }
        try data.write(to: target, options: .atomic)
    }

    func existingFileNames() -> Set<String> {
        let fm = FileManager.default
        guard let items = try? fm.contentsOfDirectory(atPath: directory.path) else {
            return []
        }
        return Set(items)
    }

    func prune(keeping: Set<String>) {
        let fm = FileManager.default
        guard let items = try? fm.contentsOfDirectory(atPath: directory.path) else {
            return
        }
        for name in items where !keeping.contains(name) {
            let path = directory.appendingPathComponent(name, isDirectory: false)
            try? fm.removeItem(at: path)
        }
    }
}
