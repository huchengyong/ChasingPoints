package admin

import (
	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/types"
)

func buildAdminFeedbackTicketInfo(ticket model.FeedbackTicket) types.AdminFeedbackTicketInfo {
	info := types.AdminFeedbackTicketInfo{
		Id:            ticket.Id,
		Source:        ticket.Source,
		SourceText:    feedbackTicketSourceText(ticket.Source),
		Category:      ticket.Category,
		CategoryText:  feedbackTicketCategoryText(ticket.Category),
		Content:       ticket.Content,
		Contact:       ticket.Contact,
		Status:        ticket.Status,
		StatusText:    feedbackTicketStatusText(ticket.Status),
		ProcessResult: ticket.ProcessResult,
		CreatedAt:     logicx.FormatInstant(ticket.CreatedAt),
		UpdatedAt:     logicx.FormatInstant(ticket.UpdatedAt),
	}
	if ticket.UserId != nil {
		info.UserId = *ticket.UserId
	}
	if ticket.HandlerId != nil {
		info.HandlerId = *ticket.HandlerId
	}
	if ticket.ProcessedAt != nil {
		info.ProcessedAt = logicx.FormatInstantPtr(ticket.ProcessedAt)
	}
	return info
}

func feedbackTicketSourceText(source string) string {
	switch source {
	case model.FeedbackTicketSourceWebsite:
		return "官网"
	default:
		return "App"
	}
}

func feedbackTicketCategoryText(category string) string {
	switch category {
	case model.FeedbackTicketCategoryComplaint:
		return "投诉"
	case model.FeedbackTicketCategoryReport:
		return "举报"
	default:
		return "意见反馈"
	}
}

func feedbackTicketStatusText(status int) string {
	switch status {
	case model.FeedbackTicketStatusProcessing:
		return "处理中"
	case model.FeedbackTicketStatusResolved:
		return "已办结"
	case model.FeedbackTicketStatusClosed:
		return "已关闭"
	default:
		return "待处理"
	}
}
