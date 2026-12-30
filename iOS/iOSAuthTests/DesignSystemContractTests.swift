import SwiftUI
import XCTest
@testable import iOS

final class DesignSystemContractTests: XCTestCase {
    func testRankMedalForegroundFollowsDesignSpec() {
        for scheme in [ColorScheme.light, .dark] {
            let palette = AppTheme.palette(for: scheme)
            XCTAssertEqual(AppTheme.rankMedalForeground(1, palette: palette), .white)
            XCTAssertEqual(AppTheme.rankMedalForeground(2, palette: palette), Color(hex: 0x2F3640))
            XCTAssertEqual(AppTheme.rankMedalForeground(3, palette: palette), .white)
            XCTAssertEqual(AppTheme.rankMedalForeground(4, palette: palette), palette.textSecondary)
        }
    }

    func testFeaturesRespectDesignTokenAndControlContracts() throws {
        let testFileURL = URL(fileURLWithPath: #filePath)
        let featuresDir = testFileURL
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("iOS/Features")

        let enumerator = FileManager.default.enumerator(
            at: featuresDir,
            includingPropertiesForKeys: nil
        )
        var swiftFiles: [URL] = []
        while let url = enumerator?.nextObject() as? URL {
            if url.pathExtension == "swift" {
                swiftFiles.append(url)
            }
        }
        XCTAssertFalse(swiftFiles.isEmpty, "应扫描到 Features 目录下的 Swift 文件")

        var violations: [String] = []
        for url in swiftFiles {
            let relPath = url.path.replacingOccurrences(of: featuresDir.path + "/", with: "")
            let source = try String(contentsOf: url, encoding: .utf8)

            if source.contains(".buttonStyle(.borderedProminent)") {
                violations.append("\(relPath): 使用了系统 .borderedProminent，应统一使用 .appPrimary")
            }
            if source.contains(".textFieldStyle(.roundedBorder)") {
                violations.append("\(relPath): 使用了系统 .roundedBorder，应使用暖中性表面输入框")
            }
            if relPath.hasPrefix("VitalityChase/") && source.contains("Color(hex: 0x231C0B)") {
                violations.append("\(relPath): 品牌金按钮文字应消费 AppTheme.onPrimary，不写死 #231C0B")
            }
            if relPath.hasPrefix("VitalityChase/") && source.contains("Color(hex: 0x18B05B)") {
                violations.append("\(relPath): 正向状态色应消费 palette.success 以适配暗色主题")
            }
            if relPath == "Season/SeasonView.swift" && (source.contains("0xC2410C") || source.contains("0xFED7AA")) {
                violations.append("\(relPath): 铜牌不得使用橙色，应复用 AppTheme.rankMedal*")
            }
            if relPath == "Rank/RankExplainView.swift" && source.contains("0xB77908") {
                violations.append("\(relPath): 错误态不得使用金色图标")
            }
        }

        XCTAssertEqual(violations, [], "发现违反 DESIGN.md 的 iOS 代码:\n" + violations.joined(separator: "\n"))
    }

    /// DESIGN.md 9.1：按钮文字与背景对比度在亮暗主题下都不低于 4.5:1。
    func testButtonColorPairsMeetReadableContrast() {
        XCTAssertGreaterThanOrEqual(contrast(AppTheme.onPrimary, AppTheme.primary), 4.5, "品牌金底 + onPrimary")
        XCTAssertGreaterThanOrEqual(contrast(.white, AppTheme.danger), 4.5, "实心破坏性按钮白字")
        for scheme in [ColorScheme.light, .dark] {
            let palette = AppTheme.palette(for: scheme)
            XCTAssertGreaterThanOrEqual(contrast(AppTheme.onPrimary, palette.gradientStart), 4.5, "\(scheme) 渐变起点")
            XCTAssertGreaterThanOrEqual(contrast(AppTheme.onPrimary, palette.gradientEnd), 4.5, "\(scheme) 渐变终点")
            XCTAssertGreaterThanOrEqual(contrast(palette.brandStrong, palette.subtle), 4.5, "\(scheme) 次要按钮文字")
            XCTAssertGreaterThanOrEqual(contrast(palette.danger, palette.card), 4.5, "\(scheme) 描边破坏性按钮文字")
        }
    }

    func testGoldButtonLabelsDoNotUseWhiteText() throws {
        let appDir = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("iOS")
        let enumerator = FileManager.default.enumerator(at: appDir, includingPropertiesForKeys: nil)
        var violations: [String] = []
        while let url = enumerator?.nextObject() as? URL {
            guard url.pathExtension == "swift" else { continue }
            let lines = try String(contentsOf: url, encoding: .utf8).components(separatedBy: "\n")
            for (index, line) in lines.enumerated() where line.contains(".foregroundStyle(.white)") {
                let after = lines[index..<min(lines.count, index + 7)].joined(separator: "\n")
                let before = lines[max(0, index - 8)..<index].joined(separator: "\n")
                let onGold = after.contains("AppTheme.primary") || after.contains("palette.gradientStart")
                let inButton = before.contains("Button") || before.contains("NavigationLink")
                if onGold && inButton {
                    violations.append("\(url.lastPathComponent):\(index + 1)")
                }
            }
        }
        XCTAssertEqual(violations, [], "品牌金按钮应使用 AppTheme.onPrimary 文字:\n" + violations.joined(separator: "\n"))
    }

    /// 首页「发起对局」的文字色写在条件表达式里，上面按 `.foregroundStyle(.white)` 的扫描看不到。
    func testHomePlayButtonUsesOnPrimaryText() throws {
        let homeView = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("iOS/Features/Home/HomeView.swift")
        let source = try String(contentsOf: homeView, encoding: .utf8)
        let start = try XCTUnwrap(source.range(of: "func playButtonLabel("), "应找到首页按钮样式")
        let body = source[start.lowerBound...].prefix(while: { $0 != "}" })
        XCTAssertTrue(body.contains(".foregroundStyle(ghost ? palette.brandStrong : AppTheme.onPrimary)"))
    }

    /// 界面写法：表情在不同系统上长得不一样，用 SF Symbols；比分写成「7 : 4」；「发起对局」「排位分」各只有一种叫法。
    func testAppSourcesUseOneWordingScoreStyleAndIconsInsteadOfEmoji() throws {
        let appDir = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("iOS")
        let dashScore = #"[Ss]core[^"\n]*\)\s*-\s*\\\([^"\n]*[Ss]core"#
        let oldWording = #"段位分|发起(一场)?\s?PK|开始新的\s?PK"#
        XCTAssertNotNil(#""\(item.myScore) - \(item.opponentScore)""#.range(of: dashScore, options: .regularExpression))
        XCTAssertTrue(containsEmoji("🏆") && containsEmoji("⚫") && !containsEmoji("设置 → 帮助"))

        let enumerator = FileManager.default.enumerator(at: appDir, includingPropertiesForKeys: nil)
        var fileCount = 0
        var violations: [String] = []
        while let url = enumerator?.nextObject() as? URL {
            guard url.pathExtension == "swift" else { continue }
            fileCount += 1
            let lines = try String(contentsOf: url, encoding: .utf8).components(separatedBy: "\n")
            for (index, line) in lines.enumerated() {
                let place = "\(url.lastPathComponent):\(index + 1)"
                if containsEmoji(line) {
                    violations.append("\(place): 界面图标不使用表情")
                }
                if line.range(of: dashScore, options: .regularExpression) != nil {
                    violations.append("\(place): 比分使用「a : b」")
                }
                if line.range(of: oldWording, options: .regularExpression) != nil {
                    violations.append("\(place): 统一使用「发起对局」「排位分」")
                }
            }
        }
        XCTAssertGreaterThan(fileCount, 0, "应扫描到 iOS 源码")
        XCTAssertEqual(violations, [], "发现不一致的界面写法:\n" + violations.joined(separator: "\n"))
    }

    /// 对局记录里「胜利」是结果状态，用成功色，不用品牌金。
    func testMatchHistoryWinBadgeUsesSuccessColor() throws {
        let historyViews = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("iOS/MatchHistoryViews.swift")
        let source = try String(contentsOf: historyViews, encoding: .utf8)
        let start = try XCTUnwrap(source.range(of: "struct OutcomeBadge"), "应找到胜负标签")
        let end = try XCTUnwrap(source[start.upperBound...].range(of: "\n}\n"))
        let body = source[start.lowerBound..<end.lowerBound]
        XCTAssertTrue(body.contains(".foregroundStyle(isWin ? palette.success"))
        XCTAssertFalse(body.contains("AppTheme.primary"))
    }

    private func containsEmoji(_ text: String) -> Bool {
        text.unicodeScalars.contains { $0.properties.isEmojiPresentation || $0.value == 0xFE0F }
    }

    private func contrast(_ first: Color, _ second: Color) -> Double {
        let a = relativeLuminance(first)
        let b = relativeLuminance(second)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    private func relativeLuminance(_ color: Color) -> Double {
        var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
        UIColor(color).getRed(&red, green: &green, blue: &blue, alpha: &alpha)
        func channel(_ value: CGFloat) -> Double {
            let v = Double(value)
            return v <= 0.03928 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(red) + 0.7152 * channel(green) + 0.0722 * channel(blue)
    }

    func testRefreshBannersDoNotUseGoldErrorStyling() throws {
        let testFileURL = URL(fileURLWithPath: #filePath)
        let appDir = testFileURL
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("iOS")

        let enumerator = FileManager.default.enumerator(
            at: appDir,
            includingPropertiesForKeys: nil
        )
        var swiftFiles: [URL] = []
        while let url = enumerator?.nextObject() as? URL {
            if url.pathExtension == "swift" {
                swiftFiles.append(url)
            }
        }
        XCTAssertFalse(swiftFiles.isEmpty)

        var violations: [String] = []
        for url in swiftFiles {
            let relPath = url.path.replacingOccurrences(of: appDir.path + "/", with: "")
            let source = try String(contentsOf: url, encoding: .utf8)
            for body in extractRefreshBannerBodies(from: source) {
                if body.contains("palette.brandTint") {
                    violations.append("\(relPath): refreshBanner 不得使用金色背景 palette.brandTint")
                }
                if body.contains("AppTheme.danger") && body.contains("palette.brandStrong") {
                    violations.append("\(relPath): 红色 refreshBanner 内重试按钮不得使用 palette.brandStrong")
                }
            }
        }

        XCTAssertEqual(violations, [], "发现违反错误提示色规范的 refreshBanner:\n" + violations.joined(separator: "\n"))
    }

    private func extractRefreshBannerBodies(from source: String) -> [String] {
        var bodies: [String] = []
        var searchRange = source.startIndex..<source.endIndex
        while let matchRange = source.range(of: "func refreshBanner", range: searchRange) {
            guard let braceStart = source[matchRange.upperBound...].firstIndex(of: "{") else { break }
            var depth = 0
            var index = braceStart
            while index < source.endIndex {
                let ch = source[index]
                if ch == "{" {
                    depth += 1
                } else if ch == "}" {
                    depth -= 1
                    if depth == 0 {
                        bodies.append(String(source[braceStart...index]))
                        searchRange = source.index(after: index)..<source.endIndex
                        break
                    }
                }
                index = source.index(after: index)
            }
            if depth != 0 { break }
        }
        return bodies
    }
}
