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
                violations.append("\(relPath): 品牌金按钮不得使用深色字 #231C0B，应使用 .white")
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
}
