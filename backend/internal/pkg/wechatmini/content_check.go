package wechatmini

import (
	"context"
	"strings"
)

// ContentScene 是微信内容安全接口的场景枚举。
type ContentScene int

const (
	ContentSceneProfile ContentScene = 1 // 资料
	ContentSceneComment ContentScene = 2 // 评论
)

const (
	contentCheckVersion     = 2
	contentCheckMediaImage  = 2
	contentCheckSuggestPass = "pass"
)

// ContentCheckResult 是微信内容安全的综合结论，suggest 取值为 risky、pass、review。
type ContentCheckResult struct {
	Suggest string `json:"suggest" xml:"suggest"`
	Label   int    `json:"label" xml:"label"`
}

// Passed 只认明确的 pass；review 没有人工复核环节，按未通过处理。
func (r ContentCheckResult) Passed() bool {
	return r.Suggest == contentCheckSuggestPass
}

func (c *HTTPClient) CheckText(ctx context.Context, openID, content string, scene ContentScene) (bool, error) {
	if !c.isConfigured() {
		return false, &Error{Kind: ErrorKindUnavailable}
	}

	var payload struct {
		Result ContentCheckResult `json:"result"`
	}
	if err := c.postWithAccessToken(ctx, c.textCheckEndpoint, map[string]any{
		"openid":  openID,
		"scene":   scene,
		"version": contentCheckVersion,
		"content": content,
	}, &payload); err != nil {
		return false, err
	}
	if payload.Result.Suggest == "" {
		return false, &Error{Kind: ErrorKindInvalidResponse}
	}
	return payload.Result.Passed(), nil
}

func (c *HTTPClient) SubmitImageCheck(ctx context.Context, openID, imageURL string, scene ContentScene) (string, error) {
	if !c.isConfigured() {
		return "", &Error{Kind: ErrorKindUnavailable}
	}

	var payload struct {
		TraceID string `json:"trace_id"`
	}
	if err := c.postWithAccessToken(ctx, c.mediaCheckEndpoint, map[string]any{
		"openid":     openID,
		"scene":      scene,
		"version":    contentCheckVersion,
		"media_url":  imageURL,
		"media_type": contentCheckMediaImage,
	}, &payload); err != nil {
		return "", err
	}
	if strings.TrimSpace(payload.TraceID) == "" {
		return "", &Error{Kind: ErrorKindInvalidResponse}
	}
	return payload.TraceID, nil
}
