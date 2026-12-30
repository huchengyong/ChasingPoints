package oauth

import (
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"chasing_points/internal/config"
)

func makeTestIDToken(t *testing.T, claims map[string]any) string {
	t.Helper()
	header, err := json.Marshal(map[string]any{"alg": "RS256", "typ": "JWT"})
	if err != nil {
		t.Fatalf("marshal header: %v", err)
	}
	payload, err := json.Marshal(claims)
	if err != nil {
		t.Fatalf("marshal claims: %v", err)
	}
	return base64.RawURLEncoding.EncodeToString(header) + "." +
		base64.RawURLEncoding.EncodeToString(payload) + ".sig"
}

func TestHuaweiVerifierAuthorizationCodeExchangesTokenAndVerifiesAccessToken(t *testing.T) {
	var tokenCalled, accessInfoCalled bool
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if err := r.ParseForm(); err != nil {
			t.Fatalf("parse form: %v", err)
		}
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/oauth2/v3/token":
			tokenCalled = true
			if r.Form.Get("grant_type") != "authorization_code" ||
				r.Form.Get("code") != "auth-code-1" ||
				r.Form.Get("client_id") != "huawei-client" ||
				r.Form.Get("client_secret") != "huawei-secret" {
				t.Fatalf("unexpected token form: %s", r.Form.Encode())
			}
			_, _ = w.Write([]byte(`{"access_token":"at-1","id_token":"ignored"}`))
		case "/getTokenInfo":
			accessInfoCalled = true
			if r.Form.Get("access_token") != "at-1" || r.Form.Get("open_id") != "OPENID" {
				t.Fatalf("unexpected getTokenInfo form: %s", r.Form.Encode())
			}
			_, _ = w.Write([]byte(`{"client_id":"huawei-client","open_id":"huawei-openid-1","union_id":"union-1"}`))
		default:
			t.Fatalf("unexpected path: %s", r.URL.Path)
		}
	}))
	defer server.Close()

	verifier := NewHuaweiVerifier(config.HuaweiOAuthConfig{
		Enabled:          true,
		ClientID:         "huawei-client",
		ClientSecret:     "huawei-secret",
		TokenURL:         server.URL + "/oauth2/v3/token",
		VerifyURL:        server.URL + "/oauth2/v3/tokeninfo",
		AccessTokenURL:   server.URL + "/getTokenInfo",
		RequestTimeoutMs: 1000,
	})

	identity, err := verifier.Verify(context.Background(), VerifyRequest{
		Provider:       ProviderHuawei,
		Credential:     "auth-code-1",
		CredentialType: "authorization_code",
		Platform:       "app-harmony",
	})
	if err != nil {
		t.Fatalf("verify: %v", err)
	}
	if !tokenCalled || !accessInfoCalled {
		t.Fatalf("expected both token and getTokenInfo calls, got token=%v info=%v", tokenCalled, accessInfoCalled)
	}
	if identity.Subject != "huawei-openid-1" || identity.UnionID != "union-1" || identity.Provider != ProviderHuawei {
		t.Fatalf("unexpected identity: %+v", identity)
	}
}

func TestHuaweiVerifierAuthorizationCodeFallsBackToIDToken(t *testing.T) {
	now := time.Unix(1800000000, 0)
	idToken := makeTestIDToken(t, map[string]any{
		"aud":    "huawei-client",
		"sub":    "union-from-sub",
		"openid": "openid-from-idtoken",
		"exp":    now.Add(10 * time.Minute).Unix(),
	})

	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/oauth2/v3/token":
			_, _ = w.Write([]byte(`{"access_token":"at-1","id_token":"` + idToken + `"}`))
		case "/getTokenInfo":
			w.WriteHeader(http.StatusBadGateway)
			_, _ = w.Write([]byte(`{}`))
		default:
			t.Fatalf("unexpected path: %s", r.URL.Path)
		}
	}))
	defer server.Close()

	verifier := NewHuaweiVerifier(config.HuaweiOAuthConfig{
		Enabled:          true,
		ClientID:         "huawei-client",
		ClientSecret:     "huawei-secret",
		TokenURL:         server.URL + "/oauth2/v3/token",
		AccessTokenURL:   server.URL + "/getTokenInfo",
		RequestTimeoutMs: 1000,
	})
	verifier.now = func() time.Time { return now }

	identity, err := verifier.Verify(context.Background(), VerifyRequest{
		Provider:   ProviderHuawei,
		Credential: "auth-code-2",
	})
	if err != nil {
		t.Fatalf("verify: %v", err)
	}
	if identity.Subject != "openid-from-idtoken" || identity.UnionID != "union-from-sub" {
		t.Fatalf("unexpected identity: %+v", identity)
	}
}

func TestHuaweiVerifierDirectIDTokenAndAccessToken(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if err := r.ParseForm(); err != nil {
			t.Fatalf("parse form: %v", err)
		}
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/oauth2/v3/tokeninfo":
			if r.Form.Get("id_token") != "id-tok-1" {
				t.Fatalf("unexpected tokeninfo form: %s", r.Form.Encode())
			}
			_, _ = w.Write([]byte(`{"aud":"huawei-client","open_id":"oi-idtok","sub":"ui-idtok"}`))
		case "/getTokenInfo-ok":
			_, _ = w.Write([]byte(`{"client_id":"huawei-client","open_id":"oi-at","union_id":"ui-at"}`))
		case "/getTokenInfo-missing-aud":
			_, _ = w.Write([]byte(`{"open_id":"oi-at","union_id":"ui-at"}`))
		case "/getTokenInfo-wrong-aud":
			_, _ = w.Write([]byte(`{"client_id":"other-client","open_id":"oi-at"}`))
		case "/getTokenInfo-nsp-reject":
			w.Header().Set("NSP_STATUS", "6")
			_, _ = w.Write([]byte(`{"error":"invalid session"}`))
		default:
			t.Fatalf("unexpected path: %s", r.URL.Path)
		}
	}))
	defer server.Close()

	verifier := NewHuaweiVerifier(config.HuaweiOAuthConfig{
		Enabled:          true,
		ClientID:         "huawei-client",
		ClientSecret:     "huawei-secret",
		VerifyURL:        server.URL + "/oauth2/v3/tokeninfo",
		AccessTokenURL:   server.URL + "/getTokenInfo-ok",
		RequestTimeoutMs: 1000,
	})

	identity, err := verifier.Verify(context.Background(), VerifyRequest{
		Provider:       ProviderHuawei,
		Credential:     "id-tok-1",
		CredentialType: "id_token",
	})
	if err != nil || identity.Subject != "oi-idtok" || identity.UnionID != "ui-idtok" {
		t.Fatalf("direct id_token failed: identity=%+v err=%v", identity, err)
	}

	identity, err = verifier.Verify(context.Background(), VerifyRequest{
		Provider:       ProviderHuawei,
		Credential:     "at-direct",
		CredentialType: "access_token",
	})
	if err != nil || identity.Subject != "oi-at" || identity.UnionID != "ui-at" {
		t.Fatalf("direct access_token failed: identity=%+v err=%v", identity, err)
	}

	for _, tc := range []struct {
		name string
		path string
	}{
		{name: "missing client_id", path: "/getTokenInfo-missing-aud"},
		{name: "wrong client_id", path: "/getTokenInfo-wrong-aud"},
		{name: "nsp reject", path: "/getTokenInfo-nsp-reject"},
	} {
		t.Run(tc.name, func(t *testing.T) {
			v := NewHuaweiVerifier(config.HuaweiOAuthConfig{
				Enabled:          true,
				ClientID:         "huawei-client",
				ClientSecret:     "huawei-secret",
				AccessTokenURL:   server.URL + tc.path,
				RequestTimeoutMs: 1000,
			})
			_, err := v.Verify(context.Background(), VerifyRequest{
				Provider:       ProviderHuawei,
				Credential:     "at-direct",
				CredentialType: "access_token",
			})
			if CategoryOf(err) != ErrorRejected {
				t.Fatalf("expected ErrorRejected, got %v", err)
			}
		})
	}
}

func TestHuaweiVerifierRejectsFailedAndInvalidResponses(t *testing.T) {
	tests := []struct {
		name     string
		status   int
		body     string
		category ErrorCategory
	}{
		{name: "http 400", status: http.StatusBadRequest, body: `{"error":1101,"sub_error":20152,"error_description":"invalid code"}`, category: ErrorRejected},
		{name: "http 401", status: http.StatusUnauthorized, body: `{"error":"invalid_token"}`, category: ErrorRejected},
		{name: "numeric error in 200", status: http.StatusOK, body: `{"error":1101,"error_description":"invalid code"}`, category: ErrorRejected},
		{name: "invalid json", status: http.StatusOK, body: `not-json`, category: ErrorInvalidResponse},
		{name: "audience mismatch", status: http.StatusOK, body: `{"sub":"huawei-openid-1","aud":"other-client"}`, category: ErrorRejected},
		{name: "upstream unavailable", status: http.StatusBadGateway, body: `{}`, category: ErrorUnavailable},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				w.WriteHeader(tt.status)
				_, _ = w.Write([]byte(tt.body))
			}))
			defer server.Close()

			verifier := NewHuaweiVerifier(config.HuaweiOAuthConfig{
				Enabled:          true,
				ClientID:         "huawei-client",
				ClientSecret:     "huawei-secret",
				TokenURL:         server.URL,
				RequestTimeoutMs: 1000,
			})
			_, err := verifier.Verify(context.Background(), VerifyRequest{Provider: ProviderHuawei, Credential: "credential-1"})
			if CategoryOf(err) != tt.category {
				t.Fatalf("expected category %s, got %v", tt.category, err)
			}
			if err != nil && (strings.Contains(err.Error(), "credential-1") || strings.Contains(err.Error(), "huawei-secret")) {
				t.Fatalf("verifier error leaked credential or secret: %v", err)
			}
			if tt.name == "http 400" {
				cause := errors.Unwrap(err)
				if cause == nil {
					t.Fatalf("expected unwrapped Huawei error detail for http 400, got nil")
				}
				causeText := cause.Error()
				for _, want := range []string{"1101", "20152", "invalid code"} {
					if !strings.Contains(causeText, want) {
						t.Fatalf("expected error detail to contain %q, got %q", want, causeText)
					}
				}
				if strings.Contains(causeText, "credential-1") || strings.Contains(causeText, "huawei-secret") {
					t.Fatalf("error detail leaked credential or secret: %q", causeText)
				}
			}
		})
	}
}

func TestHuaweiVerifierRejectsExpiredIDTokenAndUnknownType(t *testing.T) {
	now := time.Unix(1800000000, 0)
	expired := makeTestIDToken(t, map[string]any{
		"aud":    "huawei-client",
		"openid": "openid-expired",
		"exp":    now.Add(-2 * time.Minute).Unix(),
	})
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{"id_token":"` + expired + `"}`))
	}))
	defer server.Close()

	verifier := NewHuaweiVerifier(config.HuaweiOAuthConfig{
		Enabled:          true,
		ClientID:         "huawei-client",
		ClientSecret:     "huawei-secret",
		TokenURL:         server.URL,
		RequestTimeoutMs: 1000,
	})
	verifier.now = func() time.Time { return now }

	if _, err := verifier.Verify(context.Background(), VerifyRequest{Provider: ProviderHuawei, Credential: "code-expired"}); CategoryOf(err) != ErrorRejected {
		t.Fatalf("expected expired id_token to be rejected, got %v", err)
	}
	if _, err := verifier.Verify(context.Background(), VerifyRequest{Provider: ProviderHuawei, Credential: "x", CredentialType: "unknown"}); CategoryOf(err) != ErrorRejected {
		t.Fatalf("expected unknown credential_type to be rejected, got %v", err)
	}
}
