import Combine
import Foundation
import SwiftUI

/// 监听系统时区变更与自然日切换，驱动视图在运行期实时按新本地时区重绘时间。
@MainActor
final class TimeZoneObserver: ObservableObject {
    @Published private(set) var revision: Int = 0

    private var observers: [NSObjectProtocol] = []

    init(center: NotificationCenter = .default) {
        let names: [Notification.Name] = [
            .NSSystemTimeZoneDidChange,
            .NSCalendarDayChanged,
        ]
        observers = names.map { name in
            center.addObserver(forName: name, object: nil, queue: .main) { [weak self] _ in
                Task { @MainActor in
                    self?.revision += 1
                }
            }
        }
    }

    deinit {
        observers.forEach { NotificationCenter.default.removeObserver($0) }
    }
}

private struct TimeZoneRevisionKey: EnvironmentKey {
    static let defaultValue: Int = 0
}

extension EnvironmentValues {
    var timeZoneRevision: Int {
        get { self[TimeZoneRevisionKey.self] }
        set { self[TimeZoneRevisionKey.self] = newValue }
    }
}
