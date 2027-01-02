import SwiftUI
import UIKit

/// 统一远程图片加载器：附带专属 `User-Agent`、内存缓存与同 URL 并发去重，
/// 避免 SwiftUI 原生 `AsyncImage` 的默认 CFNetwork UA 被七牛 CDN 白名单拦截。
@MainActor
final class RemoteImageLoader {
    static let shared = RemoteImageLoader()

    private let session: URLSession
    private let userAgent: String
    private let diskStore: RemoteImageDiskStore?
    private let cache = NSCache<NSURL, UIImage>()
    private var inFlight: [URL: Task<UIImage?, Never>] = [:]

    convenience init(
        userAgent: String = AppConfiguration.imageUserAgent,
        diskStore: RemoteImageDiskStore? = .shared
    ) {
        let configuration = URLSessionConfiguration.default
        configuration.urlCache = URLCache(
            memoryCapacity: 16 * 1024 * 1024,
            diskCapacity: 64 * 1024 * 1024
        )
        configuration.httpAdditionalHeaders = ["User-Agent": userAgent]
        self.init(
            session: URLSession(configuration: configuration),
            userAgent: userAgent,
            diskStore: diskStore
        )
    }

    init(
        session: URLSession,
        userAgent: String = AppConfiguration.imageUserAgent,
        diskStore: RemoteImageDiskStore? = .shared
    ) {
        self.session = session
        self.userAgent = userAgent
        self.diskStore = diskStore
    }

    nonisolated static func makeRequest(
        for url: URL,
        userAgent: String = AppConfiguration.imageUserAgent,
        timeout: TimeInterval = 15
    ) -> URLRequest {
        var request = URLRequest(url: url)
        request.timeoutInterval = timeout
        request.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        return request
    }

    func cachedImage(for url: URL) -> UIImage? {
        cache.object(forKey: url as NSURL)
    }

    func loadImage(_ url: URL, timeout: TimeInterval = 15) async -> UIImage? {
        let scheme = url.scheme?.lowercased()
        guard scheme == "http" || scheme == "https" else {
            return nil
        }

        if let cached = cachedImage(for: url) {
            return cached
        }

        if let existing = inFlight[url] {
            return await existing.value
        }

        let request = Self.makeRequest(for: url, userAgent: userAgent, timeout: timeout)
        let session = self.session
        let diskStore = self.diskStore
        let task = Task.detached(priority: .userInitiated) { () -> UIImage? in
            if let data = diskStore?.read(url),
               let image = UIImage(data: data) {
                return image
            }
            guard let (data, response) = try? await session.data(for: request),
                  let httpResponse = response as? HTTPURLResponse,
                  (200..<300).contains(httpResponse.statusCode),
                  let image = UIImage(data: data) else {
                return nil
            }
            return image
        }
        inFlight[url] = task

        let image = await task.value
        inFlight.removeValue(forKey: url)
        if let image {
            cache.setObject(image, forKey: url as NSURL)
        }
        return image
    }
}

/// 远程图片：地址为空或加载失败时保持占位内容。
struct RemoteImage<Placeholder: View>: View {
    private let url: URL?
    private let contentMode: ContentMode
    private let loader: RemoteImageLoader
    private let placeholder: () -> Placeholder

    @State private var loadedURL: URL?
    @State private var loadedImage: UIImage?

    init(
        url: URL?,
        contentMode: ContentMode = .fill,
        loader: RemoteImageLoader? = nil,
        @ViewBuilder placeholder: @escaping () -> Placeholder
    ) {
        self.url = url
        self.contentMode = contentMode
        self.loader = loader ?? .shared
        self.placeholder = placeholder
    }

    private var displayedImage: UIImage? {
        guard let url else { return nil }
        if loadedURL == url, let loadedImage {
            return loadedImage
        }
        return loader.cachedImage(for: url)
    }

    var body: some View {
        Group {
            if let image = displayedImage {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
            } else {
                placeholder()
            }
        }
        .task(id: url) {
            guard let url else {
                loadedURL = nil
                loadedImage = nil
                return
            }
            if let cached = loader.cachedImage(for: url) {
                loadedURL = url
                loadedImage = cached
                return
            }
            if loadedURL != url {
                loadedURL = url
                loadedImage = nil
            }
            let image = await loader.loadImage(url)
            guard !Task.isCancelled else { return }
            loadedURL = url
            loadedImage = image
        }
    }
}
