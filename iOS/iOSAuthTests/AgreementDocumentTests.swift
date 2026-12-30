import XCTest
@testable import iOS

/// 应用内协议正文的结构与关键条款。
final class AgreementDocumentTests: XCTestCase {
    func testUserAgreementMatchesPageStructure() {
        let document = AgreementContent.userAgreement

        XCTAssertEqual(document.navigationTitle, "用户协议")
        XCTAssertEqual(document.title, "追分用户服务协议")
        XCTAssertEqual(document.updatedAt, "更新日期：2026年12月22日")
        XCTAssertEqual(document.sections.count, 8)
        XCTAssertEqual(document.sections.first?.title, "一、总则")
        XCTAssertTrue(document.sections.allSatisfy { !$0.paragraphs.isEmpty })
        let fullText = document.sections.flatMap(\.paragraphs).joined(separator: "\n")
        XCTAssertTrue(fullText.contains("上海点早早互联网络科技有限公司"))
        XCTAssertTrue(fullText.contains("service@dianzaozao.com"))
    }

    func testPrivacyPolicyMatchesPageStructure() {
        let document = AgreementContent.privacyPolicy

        XCTAssertEqual(document.navigationTitle, "隐私政策")
        XCTAssertEqual(document.title, "追分隐私政策")
        XCTAssertEqual(document.updatedAt, "更新日期：2026年12月30日")
        XCTAssertEqual(document.sections.count, 9)
        XCTAssertEqual(document.sections.first?.title, "引言")
        XCTAssertTrue(document.sections.allSatisfy { !$0.title.isEmpty && !$0.paragraphs.isEmpty })
        let fullText = document.sections.flatMap(\.paragraphs).joined(separator: "\n")
        XCTAssertTrue(fullText.contains("上海点早早互联网络科技有限公司"))
        XCTAssertTrue(fullText.contains("位置权限"))
        XCTAssertTrue(fullText.contains("核对您是否到店"))
        XCTAssertTrue(fullText.contains("保存为该球馆的坐标"))
        XCTAssertTrue(fullText.contains("相机权限"))
        XCTAssertTrue(fullText.contains("相册权限"))
        XCTAssertTrue(fullText.contains("阿里云短信服务"))
        XCTAssertTrue(fullText.contains("七牛云对象存储/CDN"))
        XCTAssertTrue(fullText.contains("Apple 系统地图服务"))
        XCTAssertFalse(fullText.contains("地图选点"))
        XCTAssertTrue(fullText.contains("IP 地址还用于限制短信发送频率和保障账号安全"))
        XCTAssertTrue(fullText.contains("设置 → 注销账号"))
        XCTAssertTrue(fullText.contains("service@dianzaozao.com"))
    }

    func testEveryParagraphIsNonEmpty() {
        for document in [AgreementContent.userAgreement, AgreementContent.privacyPolicy] {
            for section in document.sections {
                XCTAssertTrue(section.paragraphs.allSatisfy { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty })
            }
        }
    }
}
