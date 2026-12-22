package wechatmini

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func newContentCheckTestClient(t *testing.T, tokenCalls *int, check http.HandlerFunc) *HTTPClient {
	t.Helper()
	mux := http.NewServeMux()
	mux.HandleFunc("/token", func(w http.ResponseWriter, _ *http.Request) {
		*tokenCalls++
		_, _ = fmt.Fprintf(w, `{"access_token":"token-%d","expires_in":7200}`, *tokenCalls)
	})
	mux.HandleFunc("/check", check)
	server := httptest.NewServer(mux)
	t.Cleanup(server.Close)

	client := NewHTTPClient("mini-app-id", "mini-app-secret", time.Second)
	client.accessTokenEndpoint = server.URL + "/token"
	client.textCheckEndpoint = server.URL + "/check"
	client.mediaCheckEndpoint = server.URL + "/check"
	return client
}

func TestCheckTextOnlyAcceptsPass(t *testing.T) {
	for suggest, want := range map[string]bool{"pass": true, "review": false, "risky": false} {
		t.Run(suggest, func(t *testing.T) {
			tokenCalls := 0
			client := newContentCheckTestClient(t, &tokenCalls, func(w http.ResponseWriter, r *http.Request) {
				var body struct {
					OpenID  string `json:"openid"`
					Scene   int    `json:"scene"`
					Version int    `json:"version"`
					Content string `json:"content"`
				}
				if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
					t.Errorf("decode request: %v", err)
				}
				if body.OpenID != "openid-1" || body.Scene != 1 || body.Version != 2 || body.Content != "昵称<1>" {
					t.Errorf("unexpected request: %#v", body)
				}
				_, _ = fmt.Fprintf(w, `{"errcode":0,"errmsg":"ok","result":{"suggest":%q,"label":100}}`, suggest)
			})

			passed, err := client.CheckText(context.Background(), "openid-1", "昵称<1>", ContentSceneProfile)
			if err != nil || passed != want {
				t.Fatalf("passed = %v err = %v, want %v", passed, err, want)
			}
		})
	}
}

func TestCheckTextRefreshesInvalidatedAccessTokenOnce(t *testing.T) {
	tokenCalls, checkCalls := 0, 0
	client := newContentCheckTestClient(t, &tokenCalls, func(w http.ResponseWriter, r *http.Request) {
		checkCalls++
		if r.URL.Query().Get("access_token") == "token-1" {
			_, _ = io.WriteString(w, `{"errcode":40001,"errmsg":"invalid credential"}`)
			return
		}
		_, _ = io.WriteString(w, `{"errcode":0,"result":{"suggest":"pass","label":100}}`)
	})

	passed, err := client.CheckText(context.Background(), "openid-1", "昵称", ContentSceneProfile)
	if err != nil || !passed || tokenCalls != 2 || checkCalls != 2 {
		t.Fatalf("passed=%v err=%v tokenCalls=%d checkCalls=%d", passed, err, tokenCalls, checkCalls)
	}
}

func TestContentCheckReportsFailuresInsteadOfPassing(t *testing.T) {
	for name, body := range map[string]string{
		"quota exceeded":    `{"errcode":45009,"errmsg":"reach max api daily quota limit"}`,
		"missing result":    `{"errcode":0}`,
		"token never valid": `{"errcode":40001}`,
	} {
		t.Run(name, func(t *testing.T) {
			tokenCalls := 0
			client := newContentCheckTestClient(t, &tokenCalls, func(w http.ResponseWriter, _ *http.Request) {
				_, _ = io.WriteString(w, body)
			})
			if passed, err := client.CheckText(context.Background(), "openid-1", "昵称", ContentSceneProfile); err == nil || passed {
				t.Fatalf("text check: passed=%v err=%v", passed, err)
			}
			if traceID, err := client.SubmitImageCheck(context.Background(), "openid-1", "https://cdn.example.com/a.png", ContentSceneProfile); err == nil || traceID != "" {
				t.Fatalf("image check: traceID=%q err=%v", traceID, err)
			}
		})
	}
}
