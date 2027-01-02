package admin

import (
	"strings"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/types"
)

func collectFeedbackTicketTargetIDs(list []model.FeedbackTicket) ([]int64, []int64) {
	var venueIDs []int64
	var userIDs []int64
	seenVenues := make(map[int64]struct{})
	seenUsers := make(map[int64]struct{})
	for _, ticket := range list {
		if ticket.TargetId <= 0 {
			continue
		}
		switch ticket.TargetType {
		case model.FeedbackTicketTargetTypeVenue:
			if _, ok := seenVenues[ticket.TargetId]; !ok {
				seenVenues[ticket.TargetId] = struct{}{}
				venueIDs = append(venueIDs, ticket.TargetId)
			}
		case model.FeedbackTicketTargetTypeUser:
			if _, ok := seenUsers[ticket.TargetId]; !ok {
				seenUsers[ticket.TargetId] = struct{}{}
				userIDs = append(userIDs, ticket.TargetId)
			}
		}
	}
	return venueIDs, userIDs
}

func buildAdminFeedbackTicketInfo(
	ticket model.FeedbackTicket,
	venues map[int64]model.Venue,
	users map[int64]model.User,
) types.AdminFeedbackTicketInfo {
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
	if ticket.TargetType != "" && ticket.TargetId > 0 {
		info.TargetType = ticket.TargetType
		info.TargetTypeText = feedbackTicketTargetTypeText(ticket.TargetType)
		info.TargetId = ticket.TargetId
		switch ticket.TargetType {
		case model.FeedbackTicketTargetTypeVenue:
			if venue, ok := venues[ticket.TargetId]; ok {
				info.TargetName = strings.TrimSpace(venue.Name)
			}
		case model.FeedbackTicketTargetTypeUser:
			if user, ok := users[ticket.TargetId]; ok {
				info.TargetName = strings.TrimSpace(user.Nickname)
			}
		}
	}
	if ticket.HandlerId != nil {
		info.HandlerId = *ticket.HandlerId
	}
	if ticket.ProcessedAt != nil {
		info.ProcessedAt = logicx.FormatInstantPtr(ticket.ProcessedAt)
	}
	return info
}

func feedbackTicketTargetTypeText(targetType string) string {
	switch targetType {
	case model.FeedbackTicketTargetTypeVenue:
		return "球馆"
	case model.FeedbackTicketTargetTypeUser:
		return "用户"
	default:
		return ""
	}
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
