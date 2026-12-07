import Foundation

/// WebSocket 连接的最小抽象，便于在测试里注入替身。
protocol RealtimeSocket: AnyObject {
    func send(_ text: String) async throws
    func receive() async throws -> String
    func close()
}

protocol RealtimeTransport {
    func connect(url: URL) async throws -> RealtimeSocket
}

/// 系统实现：URLSessionWebSocketTask（通过 URLSessionWebSocketDelegate 感知 HTTP 101 握手完成）。
struct URLSessionRealtimeTransport: RealtimeTransport {
    private let configuration: URLSessionConfiguration

    init(configuration: URLSessionConfiguration = .default) {
        self.configuration = configuration
    }

    func connect(url: URL) async throws -> RealtimeSocket {
        let delegate = WebSocketHandshakeDelegate()
        let session = URLSession(configuration: configuration, delegate: delegate, delegateQueue: nil)
        let task = session.webSocketTask(with: url)
        let socket = URLSessionRealtimeSocket(session: session, task: task)
        do {
            try await withTaskCancellationHandler {
                try await delegate.waitForOpen(starting: task)
            } onCancel: {
                Task { @MainActor in socket.close() }
            }
        } catch {
            socket.close()
            throw error
        }
        return socket
    }
}

/// 监听 URLSessionWebSocketTask 的握手结果；只恢复一次 continuation，避免早关或取消导致重复 resume。
private final class WebSocketHandshakeDelegate: NSObject, URLSessionWebSocketDelegate, @unchecked Sendable {
    private let lock = NSLock()
    private var continuation: CheckedContinuation<Void, Error>?
    private var pendingResult: Result<Void, Error>?

    func waitForOpen(starting task: URLSessionWebSocketTask) async throws {
        try await withCheckedThrowingContinuation { continuation in
            lock.lock()
            if let result = pendingResult {
                pendingResult = nil
                lock.unlock()
                continuation.resume(with: result)
                return
            }
            self.continuation = continuation
            lock.unlock()
            task.resume()
        }
    }

    private func finish(_ result: Result<Void, Error>) {
        lock.lock()
        let continuation = self.continuation
        self.continuation = nil
        if continuation == nil {
            if pendingResult == nil {
                pendingResult = result
            }
            lock.unlock()
            return
        }
        lock.unlock()
        continuation?.resume(with: result)
    }

    func urlSession(
        _ session: URLSession,
        webSocketTask: URLSessionWebSocketTask,
        didOpenWithProtocol protocol: String?
    ) {
        finish(.success(()))
    }

    func urlSession(
        _ session: URLSession,
        webSocketTask: URLSessionWebSocketTask,
        didCloseWith closeCode: URLSessionWebSocketTask.CloseCode,
        reason: Data?
    ) {
        finish(.failure(RealtimeError(message: "实时连接已关闭")))
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if let http = task.response as? HTTPURLResponse, http.statusCode != 101 {
            finish(.failure(APIError(message: "实时连接握手失败", statusCode: http.statusCode)))
            return
        }
        finish(.failure(error ?? RealtimeError(message: "实时连接已断开")))
    }
}

final class URLSessionRealtimeSocket: RealtimeSocket {
    private let session: URLSession
    private let task: URLSessionWebSocketTask

    init(session: URLSession, task: URLSessionWebSocketTask) {
        self.session = session
        self.task = task
    }

    func send(_ text: String) async throws {
        try await task.send(.string(text))
    }

    func receive() async throws -> String {
        switch try await task.receive() {
        case .string(let text):
            return text
        case .data(let data):
            return String(decoding: data, as: UTF8.self)
        @unknown default:
            throw RealtimeError(message: "不支持的实时消息格式")
        }
    }

    func close() {
        task.cancel(with: .normalClosure, reason: nil)
        session.invalidateAndCancel()
    }
}
