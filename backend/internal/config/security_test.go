package config

import (
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"

	"github.com/zeromicro/go-zero/core/conf"
)

const securityConfigYAML = `Security:
  HTTPAllowedOrigins: ""
  WebSocketAllowedOrigins: ""
  AllowNativeMissingOrigin: false
  HuaweiOAuth:
    Enabled: false
    ClientID: ""
    ClientSecret: ""
    TokenURL: ""
    VerifyURL: ""
    AccessTokenURL: ""
    RequestTimeoutMs: 5000
  MatchInvite:
    SigningSecret: ""
    TTLSeconds: 300
`

func TestSecurityConfigLoadsEnvironmentValues(t *testing.T) {
	t.Setenv("HTTP_ALLOWED_ORIGINS", "https://app.example.com, https://admin.example.com")
	t.Setenv("WEBSOCKET_ALLOWED_ORIGINS", "https://app.example.com")
	t.Setenv("ALLOW_NATIVE_MISSING_ORIGIN", "true")
	t.Setenv("ZHUIFEN_HM_OAUTH_ENABLED", "true")
	t.Setenv("ZHUIFEN_HM_OAUTH_CLIENT_ID", "huawei-client")
	t.Setenv("ZHUIFEN_HM_OAUTH_CLIENT_SECRET", "huawei-secret")
	t.Setenv("ZHUIFEN_HM_OAUTH_TOKEN_URL", "https://oauth-login.cloud.huawei.com/oauth2/v3/token")
	t.Setenv("ZHUIFEN_HM_OAUTH_VERIFY_URL", "https://oauth-login.cloud.huawei.com/oauth2/v3/tokeninfo")
	t.Setenv("ZHUIFEN_HM_OAUTH_ACCESS_TOKEN_VERIFY_URL", "https://oauth-api.cloud.huawei.com/rest.php?nsp_fmt=JSON&nsp_svc=huawei.oauth2.user.getTokenInfo")
	t.Setenv("ZHUIFEN_HM_OAUTH_REQUEST_TIMEOUT_MS", "3000")
	t.Setenv("MATCH_INVITE_SIGNING_SECRET", "invite-secret")
	t.Setenv("MATCH_INVITE_TTL_SECONDS", "180")

	path := filepath.Join(t.TempDir(), "config.yaml")
	if err := os.WriteFile(path, []byte(securityConfigYAML), 0o600); err != nil {
		t.Fatalf("write config: %v", err)
	}

	var cfg struct {
		Security SecurityConfig
	}
	if err := conf.Load(path, &cfg, conf.UseEnv()); err != nil {
		t.Fatalf("load config: %v", err)
	}
	if got := cfg.Security.HTTPOriginList(); len(got) != 2 || got[0] != "https://app.example.com" || got[1] != "https://admin.example.com" {
		t.Fatalf("unexpected http origins: %#v", got)
	}
	if !cfg.Security.AllowNativeMissingOrigin || !cfg.Security.HuaweiOAuth.Enabled {
		t.Fatalf("expected env booleans to load: %+v", cfg.Security)
	}
	if cfg.Security.HuaweiOAuth.RequestTimeoutMs != 3000 || cfg.Security.MatchInvite.TTLSeconds != 180 {
		t.Fatalf("expected env numeric values to load: %+v", cfg.Security)
	}
	if cfg.Security.HuaweiOAuth.TokenURL != "https://oauth-login.cloud.huawei.com/oauth2/v3/token" ||
		cfg.Security.HuaweiOAuth.AccessTokenURL != "https://oauth-api.cloud.huawei.com/rest.php?nsp_fmt=JSON&nsp_svc=huawei.oauth2.user.getTokenInfo" {
		t.Fatalf("expected huawei oauth URLs to load: %+v", cfg.Security.HuaweiOAuth)
	}
}

func TestValidateProductionSecurityRejectsUnsafeOrigins(t *testing.T) {
	cfg := validProductionConfig()

	cfg.Security.HTTPAllowedOrigins = ""
	if err := cfg.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "HTTP allowed origins") {
		t.Fatalf("expected empty HTTP origins to fail, got %v", err)
	}

	cfg = validProductionConfig()
	cfg.Security.WebSocketAllowedOrigins = "*"
	if err := cfg.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "wildcard") {
		t.Fatalf("expected wildcard websocket origin to fail, got %v", err)
	}
}

func TestSecurityHTTPOriginAllowedUsesExactConfiguredOrigins(t *testing.T) {
	security := SecurityConfig{
		HTTPAllowedOrigins: "https://app.example.com,https://admin-bm.dianzaozao.com",
	}

	if !security.HTTPOriginAllowed("https://admin-bm.dianzaozao.com") {
		t.Fatal("expected configured admin origin to be allowed")
	}
	if security.HTTPOriginAllowed("https://evil.example.com") {
		t.Fatal("expected unconfigured origin to be rejected")
	}
	if security.HTTPOriginAllowed("https://app.example.com.evil.test") {
		t.Fatal("expected suffix lookalike origin to be rejected")
	}
}

func TestValidateProductionSecurityRejectsMissingProviderConfig(t *testing.T) {
	cfg := validProductionConfig()
	cfg.Security.HuaweiOAuth.Enabled = true
	cfg.Security.HuaweiOAuth.ClientSecret = ""

	if err := cfg.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "Huawei OAuth") {
		t.Fatalf("expected missing Huawei config to fail, got %v", err)
	}
}

func TestValidateProductionSecurityRejectsMissingMatchInviteSecret(t *testing.T) {
	cfg := validProductionConfig()
	cfg.Security.MatchInvite.SigningSecret = ""

	if err := cfg.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "match invite") {
		t.Fatalf("expected missing match invite secret to fail, got %v", err)
	}
}

func TestValidateProductionSecurityAllowsExactOriginsAndRequiredSecrets(t *testing.T) {
	cfg := validProductionConfig()

	if err := cfg.ValidateProductionSecurity(); err != nil {
		t.Fatalf("expected valid production config, got %v", err)
	}
}

func TestValidateProductionSecuritySkipsLocalEnvironment(t *testing.T) {
	cfg := Config{}
	cfg.AppEnv = "local"
	cfg.Security.HTTPAllowedOrigins = "*"

	if err := cfg.ValidateProductionSecurity(); err != nil {
		t.Fatalf("expected local config to skip production security validation, got %v", err)
	}
}

func validProductionConfig() Config {
	cfg := Config{}
	cfg.AppEnv = "prod"
	cfg.Security.HTTPAllowedOrigins = "https://app.example.com,https://admin-bm.dianzaozao.com"
	cfg.Security.WebSocketAllowedOrigins = "https://app.example.com"
	cfg.Security.HuaweiOAuth.Enabled = true
	cfg.Security.HuaweiOAuth.ClientID = "huawei-client"
	cfg.Security.HuaweiOAuth.ClientSecret = "huawei-secret"
	cfg.Security.HuaweiOAuth.VerifyURL = "https://oauth-login.cloud.huawei.com/oauth2/v3/tokeninfo"
	cfg.Security.HuaweiOAuth.RequestTimeoutMs = 5000
	cfg.Security.MatchInvite.SigningSecret = "invite-secret"
	cfg.Security.MatchInvite.TTLSeconds = 300
	return cfg
}

func TestValidateProductionSecurityRejectsHuaweiEnabledWithoutClientID(t *testing.T) {
	cfg := validProductionConfig()
	cfg.Security.HuaweiOAuth.Enabled = true
	cfg.Security.HuaweiOAuth.ClientID = ""
	cfg.Security.HuaweiOAuth.ClientSecret = "huawei-secret"

	if err := cfg.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "Huawei OAuth") {
		t.Fatalf("expected Huawei enabled without client id to fail startup validation, got %v", err)
	}
}

func TestReviewAccountLoadsFromEnvAndValidatesInProduction(t *testing.T) {
	if os.Getenv("REVIEW_ACCOUNT_SUBPROCESS") == "1" {
		path := filepath.Join(t.TempDir(), "config.yaml")
		if err := os.WriteFile(path, []byte(securityConfigYAML), 0o600); err != nil {
			t.Fatalf("write config: %v", err)
		}
		var cfg struct {
			Security SecurityConfig
		}
		if err := conf.Load(path, &cfg, conf.UseEnv()); err != nil {
			t.Fatalf("load config: %v", err)
		}
		if !cfg.Security.ReviewAccount.IsEnabled() {
			t.Fatalf("expected review accounts to be enabled from env: %+v", cfg.Security.ReviewAccount)
		}
		if !cfg.Security.ReviewAccount.MatchesCode("13900001001", "654321") {
			t.Fatal("expected first review account phone and code to match")
		}
		if !cfg.Security.ReviewAccount.MatchesCode("13900001002", "654322") {
			t.Fatal("expected second review account phone and code to match")
		}
		if cfg.Security.ReviewAccount.MatchesCode("13900001001", "654322") {
			t.Fatal("expected cross-account review code to be rejected")
		}
		if cfg.Security.ReviewAccount.MatchesPhone("13900001003") {
			t.Fatal("expected unknown phone not to match")
		}
		return
	}

	// go-zero 的 proc.Env 会缓存首次读取到的进程环境，用子进程验证独立启动时无需 YAML 区块也能读到 env 标签。
	cmd := exec.Command(os.Args[0], "-test.run=^TestReviewAccountLoadsFromEnvAndValidatesInProduction$")
	cmd.Env = append(os.Environ(),
		"REVIEW_ACCOUNT_SUBPROCESS=1",
		"REVIEW_ACCOUNT_ENABLED=true",
		"REVIEW_ACCOUNTS=13900001001:654321,13900001002:654322",
	)
	if out, err := cmd.CombinedOutput(); err != nil {
		t.Fatalf("env subprocess failed: %v\n%s", err, out)
	}

	prod := validProductionConfig()
	if prod.Security.ReviewAccount.IsEnabled() {
		t.Fatal("expected review account disabled by default")
	}
	prod.Security.ReviewAccount = ReviewAccountConfig{Enabled: true}
	if err := prod.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "REVIEW_ACCOUNTS is empty") {
		t.Fatalf("expected empty review accounts error, got %v", err)
	}
	prod.Security.ReviewAccount = ReviewAccountConfig{Enabled: true, Accounts: "13900001001"}
	if err := prod.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "phone:code") {
		t.Fatalf("expected missing colon error, got %v", err)
	}
	prod.Security.ReviewAccount = ReviewAccountConfig{Enabled: true, Accounts: "bad:654321"}
	if err := prod.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "invalid phone") {
		t.Fatalf("expected invalid phone in REVIEW_ACCOUNTS error, got %v", err)
	}
	prod.Security.ReviewAccount = ReviewAccountConfig{Enabled: true, Accounts: "13900001001:12345"}
	if err := prod.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "invalid code") {
		t.Fatalf("expected invalid code in REVIEW_ACCOUNTS error, got %v", err)
	}
	prod.Security.ReviewAccount = ReviewAccountConfig{Enabled: true, Accounts: "13900001001:654321,13900001001:654322"}
	if err := prod.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "duplicate phone") {
		t.Fatalf("expected duplicate phone error, got %v", err)
	}
	prod.Security.ReviewAccount = ReviewAccountConfig{Enabled: true, Phone: "bad", Code: "654321"}
	if err := prod.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "REVIEW_ACCOUNT_PHONE") {
		t.Fatalf("expected invalid legacy review phone error, got %v", err)
	}
	prod.Security.ReviewAccount = ReviewAccountConfig{Enabled: true, Phone: "13900001234", Code: "12345"}
	if err := prod.ValidateProductionSecurity(); err == nil || !strings.Contains(err.Error(), "REVIEW_ACCOUNT_CODE") {
		t.Fatalf("expected invalid legacy review code error, got %v", err)
	}
	prod.Security.ReviewAccount = ReviewAccountConfig{Enabled: true, Accounts: "13900001001:654321,13900001002:654322"}
	if err := prod.ValidateProductionSecurity(); err != nil {
		t.Fatalf("expected valid two-account config to pass, got %v", err)
	}
}
