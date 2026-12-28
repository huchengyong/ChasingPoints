import SwiftUI
import UIKit

/// 在系统切换 Tab 之前拦下「扫码」：只触发回调，当前 Tab 保持不动。
///
/// `TabView` 自己做不到这一点，只能先切过去再切回来：iOS 18 上同一轮里切走又切回，原 Tab 的导航控制器会停在
/// 「已消失」状态，之后打开的页面没有安全区，返回也不再同步 `AppNavigator`；晚一轮再切回则会闪一下白屏。
struct ScanTabInterceptor: UIViewControllerRepresentable {
    let onScan: () -> Void

    func makeCoordinator() -> TabDelegate { TabDelegate() }

    func makeUIViewController(context: Context) -> Host { Host(tabDelegate: context.coordinator) }

    func updateUIViewController(_ host: Host, context: Context) {
        context.coordinator.onScan = onScan
        host.install()
    }

    /// 作为 `TabView` 的背景与它同级，借此找到背后的 `UITabBarController`。
    final class Host: UIViewController {
        private let tabDelegate: TabDelegate

        init(tabDelegate: TabDelegate) {
            self.tabDelegate = tabDelegate
            super.init(nibName: nil, bundle: nil)
        }

        required init?(coder: NSCoder) { nil }

        override func viewDidAppear(_ animated: Bool) {
            super.viewDidAppear(animated)
            install()
        }

        func install() {
            guard let tabs = parent?.children.lazy.compactMap({ $0 as? UITabBarController }).first,
                  let current = tabs.delegate, current !== tabDelegate else { return }
            tabDelegate.original = current
            tabs.delegate = tabDelegate
        }
    }

    /// 只多拦一个扫码 Tab，其余回调原样交还给 SwiftUI 的代理。
    final class TabDelegate: NSObject, UITabBarControllerDelegate {
        var onScan: () -> Void = {}
        /// 系统只在设置代理时查一次它能响应哪些方法，所以要一直持有，不能先被释放。
        var original: UITabBarControllerDelegate?

        override func responds(to selector: Selector!) -> Bool {
            super.responds(to: selector) || original?.responds(to: selector) == true
        }

        override func forwardingTarget(for selector: Selector!) -> Any? { original }

        func tabBarController(_ tabs: UITabBarController, shouldSelect viewController: UIViewController) -> Bool {
            guard tabs.viewControllers?.firstIndex(of: viewController) != MainTab.scan.rawValue else {
                onScan()
                return false
            }
            return original?.tabBarController?(tabs, shouldSelect: viewController) ?? true
        }

        /// 新系统的 SwiftUI 改用 `UITab`，不再走上面的旧接口。
        @available(iOS 18.0, *)
        func tabBarController(_ tabs: UITabBarController, shouldSelectTab tab: UITab) -> Bool {
            guard tabs.tabs.firstIndex(of: tab) != MainTab.scan.rawValue else {
                onScan()
                return false
            }
            return original?.tabBarController?(tabs, shouldSelectTab: tab) ?? true
        }
    }
}
