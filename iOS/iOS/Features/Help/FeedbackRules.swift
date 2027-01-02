import Foundation

/// 投诉举报与意见反馈的分类与载荷，迁移自 `uniapp/utils/feedback-ticket.js`。
enum FeedbackCategory: String, CaseIterable, Identifiable {
    case feedback
    case complaint
    case report

    var id: String { rawValue }

    var label: String {
        switch self {
        case .feedback: "意见反馈"
        case .complaint: "投诉"
        case .report: "举报"
        }
    }

    /// 未知值回落到「意见反馈」。
    static func normalized(_ value: String) -> FeedbackCategory {
        FeedbackCategory(rawValue: value.trimmingCharacters(in: .whitespacesAndNewlines)) ?? .feedback
    }
}

enum FeedbackTargetType: String, Hashable, Equatable {
    case venue
    case user
}

struct FeedbackTarget: Hashable, Equatable {
    let type: FeedbackTargetType
    let id: Int64

    static func venue(_ id: Int64) -> FeedbackTarget? {
        id > 0 ? FeedbackTarget(type: .venue, id: id) : nil
    }

    static func user(_ id: Int64) -> FeedbackTarget? {
        id > 0 ? FeedbackTarget(type: .user, id: id) : nil
    }
}

struct FeedbackTicketPayload: Encodable, Equatable {
    let source: String
    let category: String
    let content: String
    let contact: String
    let targetType: String?
    let targetId: Int64?

    init(
        source: String,
        category: String,
        content: String,
        contact: String,
        targetType: String? = nil,
        targetId: Int64? = nil
    ) {
        self.source = source
        self.category = category
        self.content = content
        self.contact = contact
        self.targetType = targetType
        self.targetId = targetId
    }
}

enum FeedbackRules {
    static let maxContentLength = 1000

    static func payload(
        category: FeedbackCategory,
        content: String,
        contact: String,
        target: FeedbackTarget? = nil
    ) -> FeedbackTicketPayload {
        let validTarget = target.flatMap { $0.id > 0 ? $0 : nil }
        return FeedbackTicketPayload(
            source: "app",
            category: category.rawValue,
            content: content.trimmingCharacters(in: .whitespacesAndNewlines),
            contact: contact.trimmingCharacters(in: .whitespacesAndNewlines),
            targetType: validTarget?.type.rawValue,
            targetId: validTarget?.id
        )
    }
}
