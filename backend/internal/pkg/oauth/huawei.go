package oauth

import (
	"context"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"math"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"

	"chasing_points/internal/config"
)

const (
	maxVerifierResponseBytes          = 1 << 20
	defaultHuaweiTokenURL             = "https://oauth-login.cloud.huawei.com/oauth2/v3/token"
	defaultHuaweiIDTokenVerifyURL     = "https://oauth-login.cloud.huawei.com/oauth2/v3/tokeninfo"
	defaultHuaweiAccessTokenVerifyURL = "https://oauth-api.cloud.huawei.com/rest.php?nsp_fmt=JSON&nsp_svc=huawei.oauth2.user.getTokenInfo"
	huaweiIDTokenClockSkew            = 60 * time.Second
)

type HuaweiVerifier struct {
	cfg    config.HuaweiOAuthConfig
	client *http.Client
	now    func() time.Time
}

func NewHuaweiVerifier(cfg config.HuaweiOAuthConfig) *HuaweiVerifier {
	timeout := time.Duration(cfg.RequestTimeoutMs) * time.Millisecond
	if timeout <= 0 {
		timeout = 5 * time.Second
	}
	return &HuaweiVerifier{
		cfg: cfg,
		client: &http.Client{
			Timeout: timeout,
		},
		now: time.Now,
	}
}

func (v *HuaweiVerifier) tokenURL() string {
	if trimmed := strings.TrimSpace(v.cfg.TokenURL); trimmed != "" {
		return trimmed
	}
	return defaultHuaweiTokenURL
}

func (v *HuaweiVerifier) idTokenVerifyURL() string {
	if trimmed := strings.TrimSpace(v.cfg.VerifyURL); trimmed != "" {
		return trimmed
	}
	return defaultHuaweiIDTokenVerifyURL
}

func (v *HuaweiVerifier) accessTokenVerifyURL() string {
	if trimmed := strings.TrimSpace(v.cfg.AccessTokenURL); trimmed != "" {
		return trimmed
	}
	return defaultHuaweiAccessTokenVerifyURL
}

func (v *HuaweiVerifier) currentTime() time.Time {
	if v != nil && v.now != nil {
		return v.now()
	}
	return time.Now()
}

func (v *HuaweiVerifier) Verify(ctx context.Context, req VerifyRequest) (*Identity, error) {
	if v == nil || !v.cfg.Enabled {
		return nil, NewVerifyError(ErrorUnavailable, "Huawei verifier is not enabled", nil)
	}
	if strings.TrimSpace(v.cfg.ClientID) == "" || strings.TrimSpace(v.cfg.ClientSecret) == "" {
		return nil, NewVerifyError(ErrorUnavailable, "Huawei verifier is not configured", nil)
	}
	credential := strings.TrimSpace(req.Credential)
	if credential == "" {
		return nil, NewVerifyError(ErrorRejected, "OAuth credential is required", nil)
	}

	switch strings.ToLower(strings.TrimSpace(req.CredentialType)) {
	case "", "authorization_code":
		return v.verifyAuthorizationCode(ctx, credential)
	case "id_token":
		return v.verifyIDToken(ctx, credential)
	case "access_token":
		return v.verifyAccessToken(ctx, credential, true)
	default:
		return nil, NewVerifyError(ErrorRejected, "unsupported OAuth credential type", nil)
	}
}

func (v *HuaweiVerifier) verifyAuthorizationCode(ctx context.Context, code string) (*Identity, error) {
	form := url.Values{}
	form.Set("grant_type", "authorization_code")
	form.Set("client_id", strings.TrimSpace(v.cfg.ClientID))
	form.Set("client_secret", strings.TrimSpace(v.cfg.ClientSecret))
	form.Set("code", code)

	payload, err := v.postForm(ctx, v.tokenURL(), form, false)
	if err != nil {
		return nil, err
	}

	accessToken := firstString(payload, "access_token")
	idToken := firstString(payload, "id_token")
	if accessToken == "" && idToken == "" {
		if hasAudience(payload) && !audienceMatches(payload, strings.TrimSpace(v.cfg.ClientID)) {
			return nil, NewVerifyError(ErrorRejected, "Huawei credential audience mismatch", nil)
		}
		return identityFromPayload(payload)
	}

	if accessToken != "" {
		identity, accessErr := v.verifyAccessToken(ctx, accessToken, false)
		if accessErr == nil {
			return identity, nil
		}
		if idToken != "" {
			return parseAndVerifyIDToken(idToken, strings.TrimSpace(v.cfg.ClientID), v.currentTime())
		}
		return nil, accessErr
	}

	return parseAndVerifyIDToken(idToken, strings.TrimSpace(v.cfg.ClientID), v.currentTime())
}

func (v *HuaweiVerifier) verifyIDToken(ctx context.Context, idToken string) (*Identity, error) {
	form := url.Values{}
	form.Set("id_token", idToken)

	payload, err := v.postForm(ctx, v.idTokenVerifyURL(), form, false)
	if err != nil {
		return nil, err
	}
	if !audienceMatches(payload, strings.TrimSpace(v.cfg.ClientID)) {
		return nil, NewVerifyError(ErrorRejected, "Huawei credential audience mismatch", nil)
	}
	return identityFromPayload(payload)
}

func (v *HuaweiVerifier) verifyAccessToken(ctx context.Context, accessToken string, requireClientID bool) (*Identity, error) {
	form := url.Values{}
	form.Set("access_token", accessToken)
	form.Set("open_id", "OPENID")

	payload, err := v.postForm(ctx, v.accessTokenVerifyURL(), form, true)
	if err != nil {
		return nil, err
	}
	expectedClientID := strings.TrimSpace(v.cfg.ClientID)
	if requireClientID && !hasAudience(payload) {
		return nil, NewVerifyError(ErrorRejected, "Huawei credential audience missing", nil)
	}
	if hasAudience(payload) && !audienceMatches(payload, expectedClientID) {
		return nil, NewVerifyError(ErrorRejected, "Huawei credential audience mismatch", nil)
	}
	return identityFromPayload(payload)
}

func (v *HuaweiVerifier) postForm(ctx context.Context, endpoint string, form url.Values, checkNSPStatus bool) (map[string]any, error) {
	httpReq, err := http.NewRequestWithContext(ctx, http.MethodPost, endpoint, strings.NewReader(form.Encode()))
	if err != nil {
		return nil, NewVerifyError(ErrorUnavailable, "Huawei verifier request setup failed", err)
	}
	httpReq.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	httpReq.Header.Set("Accept", "application/json")

	resp, err := v.client.Do(httpReq)
	if err != nil {
		return nil, NewVerifyError(ErrorUnavailable, "Huawei verifier request failed", err)
	}
	defer resp.Body.Close()

	body, err := io.ReadAll(io.LimitReader(resp.Body, maxVerifierResponseBytes))
	if err != nil {
		return nil, NewVerifyError(ErrorUnavailable, "Huawei verifier response read failed", err)
	}

	if checkNSPStatus {
		if nspStatus := strings.TrimSpace(resp.Header.Get("NSP_STATUS")); nspStatus != "" && nspStatus != "0" {
			if nspStatus == "6" {
				return nil, NewVerifyError(ErrorRejected, "Huawei rejected OAuth access token", nil)
			}
			return nil, NewVerifyError(ErrorUnavailable, "Huawei verifier returned error status", nil)
		}
	}

	if resp.StatusCode == http.StatusUnauthorized || resp.StatusCode == http.StatusForbidden || resp.StatusCode == http.StatusBadRequest {
		var errPayload map[string]any
		var cause error
		if json.Unmarshal(body, &errPayload) == nil {
			if detail := formatHuaweiErrorDetail(errPayload, v.cfg.ClientSecret); detail != "" {
				cause = fmt.Errorf("%s", detail)
			}
		}
		return nil, NewVerifyError(ErrorRejected, "Huawei rejected OAuth credential", cause)
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, NewVerifyError(ErrorUnavailable, "Huawei verifier returned unavailable status", nil)
	}

	var payload map[string]any
	if err := json.Unmarshal(body, &payload); err != nil {
		return nil, NewVerifyError(ErrorInvalidResponse, "Huawei verifier response is not valid JSON", err)
	}
	if message := formatHuaweiErrorDetail(payload, v.cfg.ClientSecret); message != "" {
		return nil, NewVerifyError(ErrorRejected, "Huawei rejected OAuth credential", fmt.Errorf("%s", message))
	}
	return payload, nil
}

func parseAndVerifyIDToken(idToken, expectedClientID string, now time.Time) (*Identity, error) {
	parts := strings.Split(idToken, ".")
	if len(parts) != 3 {
		return nil, NewVerifyError(ErrorInvalidResponse, "Huawei id_token format is invalid", nil)
	}
	decoded, err := base64.RawURLEncoding.DecodeString(parts[1])
	if err != nil {
		return nil, NewVerifyError(ErrorInvalidResponse, "Huawei id_token payload decode failed", err)
	}
	var payload map[string]any
	if err := json.Unmarshal(decoded, &payload); err != nil {
		return nil, NewVerifyError(ErrorInvalidResponse, "Huawei id_token payload is not valid JSON", err)
	}
	if !audienceMatches(payload, expectedClientID) {
		return nil, NewVerifyError(ErrorRejected, "Huawei credential audience mismatch", nil)
	}
	exp, ok := parseNumericClaim(payload, "exp")
	if !ok {
		return nil, NewVerifyError(ErrorInvalidResponse, "Huawei id_token missing expiration", nil)
	}
	if now.Add(-huaweiIDTokenClockSkew).Unix() > exp {
		return nil, NewVerifyError(ErrorRejected, "Huawei id_token expired", nil)
	}
	return identityFromPayload(payload)
}

func identityFromPayload(payload map[string]any) (*Identity, error) {
	openID := firstString(payload, "open_id", "openid")
	sub := firstString(payload, "sub", "user_id")
	subject := openID
	if subject == "" {
		subject = sub
	}
	unionID := firstString(payload, "union_id", "unionid")
	if unionID == "" && openID != "" && sub != "" && sub != openID {
		unionID = sub
	}
	identity, err := NormalizeIdentity(ProviderHuawei, subject, unionID)
	if err != nil {
		return nil, NewVerifyError(ErrorInvalidResponse, "Huawei verifier response missing identity", err)
	}
	return identity, nil
}

func hasAudience(payload map[string]any) bool {
	return len(audienceValues(payload)) > 0
}

func audienceMatches(payload map[string]any, expected string) bool {
	if expected == "" {
		return false
	}
	for _, value := range audienceValues(payload) {
		if value == expected {
			return true
		}
	}
	return false
}

func audienceValues(payload map[string]any) []string {
	var values []string
	for _, key := range []string{"aud", "client_id", "azp"} {
		value, ok := payload[key]
		if !ok {
			continue
		}
		switch typed := value.(type) {
		case string:
			if trimmed := strings.TrimSpace(typed); trimmed != "" {
				values = append(values, trimmed)
			}
		case []any:
			for _, item := range typed {
				if text, ok := item.(string); ok {
					if trimmed := strings.TrimSpace(text); trimmed != "" {
						values = append(values, trimmed)
					}
				}
			}
		}
	}
	return values
}

func parseNumericClaim(payload map[string]any, key string) (int64, bool) {
	value, ok := payload[key]
	if !ok {
		return 0, false
	}
	switch typed := value.(type) {
	case float64:
		if math.IsNaN(typed) || math.IsInf(typed, 0) {
			return 0, false
		}
		return int64(typed), true
	case string:
		parsed, err := strconv.ParseInt(strings.TrimSpace(typed), 10, 64)
		if err != nil {
			return 0, false
		}
		return parsed, true
	default:
		return 0, false
	}
}

func formatHuaweiErrorDetail(payload map[string]any, secret string) string {
	var parts []string
	for _, key := range []string{"error", "sub_error", "error_description"} {
		value := firstErrorText(payload, key)
		if value == "" {
			continue
		}
		value = strings.ReplaceAll(strings.ReplaceAll(value, "\r", " "), "\n", " ")
		if trimmedSecret := strings.TrimSpace(secret); trimmedSecret != "" {
			value = strings.ReplaceAll(value, trimmedSecret, "[redacted]")
		}
		parts = append(parts, key+"="+value)
	}
	detail := strings.Join(parts, " ")
	if len(detail) > 200 {
		detail = detail[:200]
	}
	return detail
}

func firstErrorText(payload map[string]any, keys ...string) string {
	for _, key := range keys {
		value, ok := payload[key]
		if !ok || value == nil {
			continue
		}
		switch typed := value.(type) {
		case string:
			if trimmed := strings.TrimSpace(typed); trimmed != "" {
				return trimmed
			}
		case float64:
			if typed != 0 && !math.IsNaN(typed) && !math.IsInf(typed, 0) {
				return strconv.FormatInt(int64(typed), 10)
			}
		}
	}
	return ""
}

func firstString(payload map[string]any, keys ...string) string {
	for _, key := range keys {
		value, ok := payload[key]
		if !ok {
			continue
		}
		switch typed := value.(type) {
		case string:
			if trimmed := strings.TrimSpace(typed); trimmed != "" {
				return trimmed
			}
		case []any:
			for _, item := range typed {
				if text, ok := item.(string); ok {
					if trimmed := strings.TrimSpace(text); trimmed != "" {
						return trimmed
					}
				}
			}
		}
	}
	return ""
}
