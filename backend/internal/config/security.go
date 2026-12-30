package config

import (
	"crypto/subtle"
	"fmt"
	"net/url"
	"regexp"
	"strings"
)

var (
	reviewAccountPhonePattern = regexp.MustCompile(`^1[3-9]\d{9}$`)
	reviewAccountCodePattern  = regexp.MustCompile(`^\d{6}$`)
)

type SecurityConfig struct {
	HTTPAllowedOrigins       string `json:",env=HTTP_ALLOWED_ORIGINS,optional"`
	WebSocketAllowedOrigins  string `json:",env=WEBSOCKET_ALLOWED_ORIGINS,optional"`
	AllowNativeMissingOrigin bool   `json:",env=ALLOW_NATIVE_MISSING_ORIGIN,default=false"`

	HuaweiOAuth   HuaweiOAuthConfig
	MatchInvite   MatchInviteConfig
	ReviewAccount ReviewAccountConfig
}

// ReviewAccountConfig 配置应用商店审核专用手机号与固定验证码（仅经环境变量注入）。
// 支持 REVIEW_ACCOUNTS="手机号1:验证码1,手机号2:验证码2" 多账号配置，并兼容单账号 REVIEW_ACCOUNT_PHONE / REVIEW_ACCOUNT_CODE。
type ReviewAccountConfig struct {
	Enabled  bool   `json:",env=REVIEW_ACCOUNT_ENABLED,default=false"`
	Accounts string `json:",env=REVIEW_ACCOUNTS,optional"`
	Phone    string `json:",env=REVIEW_ACCOUNT_PHONE,optional"`
	Code     string `json:",env=REVIEW_ACCOUNT_CODE,optional"`
}

func (r ReviewAccountConfig) parseAccounts() (map[string]string, error) {
	accounts := make(map[string]string)

	for _, token := range strings.FieldsFunc(r.Accounts, func(ch rune) bool {
		return ch == ',' || ch == ';' || ch == '\n' || ch == '\r' || ch == '\t' || ch == ' '
	}) {
		rawPhone, rawCode, ok := strings.Cut(token, ":")
		if !ok {
			return nil, fmt.Errorf("review account is enabled but REVIEW_ACCOUNTS entry %q must use phone:code format", token)
		}
		phone := strings.TrimSpace(rawPhone)
		code := strings.TrimSpace(rawCode)
		if !reviewAccountPhonePattern.MatchString(phone) {
			return nil, fmt.Errorf("review account is enabled but REVIEW_ACCOUNTS contains invalid phone %q", phone)
		}
		if !reviewAccountCodePattern.MatchString(code) {
			return nil, fmt.Errorf("review account is enabled but REVIEW_ACCOUNTS contains invalid code for phone %q", phone)
		}
		if _, exists := accounts[phone]; exists {
			return nil, fmt.Errorf("review account is enabled but REVIEW_ACCOUNTS contains duplicate phone %q", phone)
		}
		accounts[phone] = code
	}

	legacyPhone := strings.TrimSpace(r.Phone)
	legacyCode := strings.TrimSpace(r.Code)
	if legacyPhone != "" || legacyCode != "" {
		if !reviewAccountPhonePattern.MatchString(legacyPhone) {
			return nil, fmt.Errorf("review account is enabled but REVIEW_ACCOUNT_PHONE is missing or invalid")
		}
		if !reviewAccountCodePattern.MatchString(legacyCode) {
			return nil, fmt.Errorf("review account is enabled but REVIEW_ACCOUNT_CODE is missing or invalid")
		}
		if _, exists := accounts[legacyPhone]; exists {
			return nil, fmt.Errorf("review account is enabled but duplicate phone %q is configured", legacyPhone)
		}
		accounts[legacyPhone] = legacyCode
	}

	if len(accounts) == 0 {
		return nil, fmt.Errorf("review account is enabled but REVIEW_ACCOUNTS is empty")
	}
	return accounts, nil
}

func (r ReviewAccountConfig) IsEnabled() bool {
	if !r.Enabled {
		return false
	}
	accounts, err := r.parseAccounts()
	return err == nil && len(accounts) > 0
}

func (r ReviewAccountConfig) MatchesPhone(phone string) bool {
	if !r.Enabled {
		return false
	}
	accounts, err := r.parseAccounts()
	if err != nil {
		return false
	}
	_, ok := accounts[strings.TrimSpace(phone)]
	return ok
}

func (r ReviewAccountConfig) MatchesCode(phone, code string) bool {
	if !r.Enabled {
		return false
	}
	accounts, err := r.parseAccounts()
	if err != nil {
		return false
	}
	expected, ok := accounts[strings.TrimSpace(phone)]
	return ok && subtle.ConstantTimeCompare([]byte(strings.TrimSpace(code)), []byte(expected)) == 1
}

type HuaweiOAuthConfig struct {
	Enabled          bool   `json:",env=ZHUIFEN_HM_OAUTH_ENABLED,default=false"`
	ClientID         string `json:",env=ZHUIFEN_HM_OAUTH_CLIENT_ID,optional"`
	ClientSecret     string `json:",env=ZHUIFEN_HM_OAUTH_CLIENT_SECRET,optional"`
	TokenURL         string `json:",env=ZHUIFEN_HM_OAUTH_TOKEN_URL,optional"`
	VerifyURL        string `json:",env=ZHUIFEN_HM_OAUTH_VERIFY_URL,optional"`
	AccessTokenURL   string `json:",env=ZHUIFEN_HM_OAUTH_ACCESS_TOKEN_VERIFY_URL,optional"`
	RequestTimeoutMs int    `json:",env=ZHUIFEN_HM_OAUTH_REQUEST_TIMEOUT_MS,default=5000"`
}

type MatchInviteConfig struct {
	SigningSecret string `json:",env=MATCH_INVITE_SIGNING_SECRET,optional"`
	TTLSeconds    int    `json:",env=MATCH_INVITE_TTL_SECONDS,default=300"`
}

func (c Config) ValidateProductionSecurity() error {
	return c.Security.ValidateForEnvironment(c.AppEnv)
}

func (s SecurityConfig) ValidateForEnvironment(appEnv string) error {
	if !IsProductionEnv(appEnv) {
		return nil
	}

	if err := validateProductionOrigins("HTTP allowed origins", s.HTTPOriginList()); err != nil {
		return err
	}
	if err := validateProductionOrigins("WebSocket allowed origins", s.WebSocketOriginList()); err != nil {
		return err
	}
	if s.HuaweiOAuth.Enabled {
		if strings.TrimSpace(s.HuaweiOAuth.ClientID) == "" ||
			strings.TrimSpace(s.HuaweiOAuth.ClientSecret) == "" ||
			(strings.TrimSpace(s.HuaweiOAuth.TokenURL) == "" && strings.TrimSpace(s.HuaweiOAuth.VerifyURL) == "") {
			return fmt.Errorf("Huawei OAuth verifier is enabled but required config is missing")
		}
		if s.HuaweiOAuth.RequestTimeoutMs <= 0 {
			return fmt.Errorf("Huawei OAuth verifier timeout must be positive")
		}
	}
	if strings.TrimSpace(s.MatchInvite.SigningSecret) == "" {
		return fmt.Errorf("match invite signing secret is required in production")
	}
	if s.MatchInvite.TTLSeconds <= 0 {
		return fmt.Errorf("match invite ttl must be positive")
	}
	if s.ReviewAccount.Enabled {
		if _, err := s.ReviewAccount.parseAccounts(); err != nil {
			return err
		}
	}
	return nil
}

func IsProductionEnv(appEnv string) bool {
	switch strings.ToLower(strings.TrimSpace(appEnv)) {
	case "prod", "production":
		return true
	default:
		return false
	}
}

func (s SecurityConfig) HTTPOriginList() []string {
	return parseOriginList(s.HTTPAllowedOrigins)
}

func (s SecurityConfig) WebSocketOriginList() []string {
	return parseOriginList(s.WebSocketAllowedOrigins)
}

func (s SecurityConfig) HTTPOriginAllowed(origin string) bool {
	return OriginAllowed(origin, s.HTTPOriginList())
}

func OriginAllowed(origin string, allowedOrigins []string) bool {
	origin = strings.TrimRight(strings.TrimSpace(origin), "/")
	if origin == "" {
		return false
	}
	for _, allowed := range allowedOrigins {
		if strings.EqualFold(origin, strings.TrimRight(strings.TrimSpace(allowed), "/")) {
			return true
		}
	}
	return false
}

func parseOriginList(raw string) []string {
	parts := strings.FieldsFunc(raw, func(r rune) bool {
		return r == ',' || r == ';' || r == '\n' || r == '\r' || r == '\t' || r == ' '
	})
	seen := make(map[string]struct{}, len(parts))
	origins := make([]string, 0, len(parts))
	for _, part := range parts {
		origin := strings.TrimRight(strings.TrimSpace(part), "/")
		if origin == "" {
			continue
		}
		key := strings.ToLower(origin)
		if _, ok := seen[key]; ok {
			continue
		}
		seen[key] = struct{}{}
		origins = append(origins, origin)
	}
	return origins
}

func validateProductionOrigins(name string, origins []string) error {
	if len(origins) == 0 {
		return fmt.Errorf("%s must not be empty in production", name)
	}
	for _, origin := range origins {
		if origin == "*" {
			return fmt.Errorf("%s must not contain wildcard origin", name)
		}
		if err := validateOrigin(origin); err != nil {
			return fmt.Errorf("%s contains invalid origin %q: %w", name, origin, err)
		}
	}
	return nil
}

func validateOrigin(origin string) error {
	parsed, err := url.Parse(origin)
	if err != nil {
		return err
	}
	if parsed.Scheme != "https" && parsed.Scheme != "http" {
		return fmt.Errorf("scheme must be http or https")
	}
	if parsed.Host == "" {
		return fmt.Errorf("host is required")
	}
	if parsed.Path != "" || parsed.RawQuery != "" || parsed.Fragment != "" {
		return fmt.Errorf("origin must not contain path, query or fragment")
	}
	return nil
}
