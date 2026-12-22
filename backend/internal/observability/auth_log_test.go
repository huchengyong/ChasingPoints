package observability

import (
	"bytes"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/golang-jwt/jwt/v4"
	"github.com/zeromicro/go-zero/core/logx"
	"github.com/zeromicro/go-zero/rest/handler"
)

func TestRedactAuthFailureLogsDropsRequestSecrets(t *testing.T) {
	var output bytes.Buffer
	previous := logx.Reset()
	t.Cleanup(func() {
		logx.Reset()
		if previous != nil {
			logx.SetWriter(previous)
		}
	})
	logx.SetWriter(logx.NewWriter(&output))
	RedactAuthFailureLogs()

	expired, err := jwt.NewWithClaims(jwt.SigningMethodHS256, jwt.MapClaims{
		"user_id": 101,
		"exp":     time.Now().Add(-time.Hour).Unix(),
	}).SignedString([]byte("test-secret"))
	if err != nil {
		t.Fatalf("sign token: %v", err)
	}

	request := httptest.NewRequest(http.MethodPost, "/api/match/score?ticket=query-secret", strings.NewReader(`{"code":"body-secret"}`))
	request.Header.Set("Authorization", "Bearer "+expired)
	request.Header.Set("Cookie", "session=cookie-secret")
	response := httptest.NewRecorder()
	handler.Authorize("test-secret")(http.HandlerFunc(func(http.ResponseWriter, *http.Request) {
		t.Fatal("expired token must not reach the handler")
	})).ServeHTTP(response, request)

	if response.Code != http.StatusUnauthorized {
		t.Fatalf("status = %d, want 401", response.Code)
	}
	logged := output.String()
	for _, secret := range []string{expired, "Authorization", "query-secret", "body-secret", "cookie-secret"} {
		if strings.Contains(logged, secret) {
			t.Errorf("log leaks %q", secret)
		}
	}
	for _, want := range []string{"authorize failed: ", "expired", "POST /api/match/score", "authhandler.go"} {
		if !strings.Contains(logged, want) {
			t.Errorf("log misses %q: %s", want, logged)
		}
	}

	output.Reset()
	logx.Error("查询对局失败\n=> detail")
	if !strings.Contains(output.String(), `查询对局失败\n=\u003e detail`) && !strings.Contains(output.String(), `查询对局失败\n=> detail`) {
		t.Errorf("other error logs must stay unchanged: %s", output.String())
	}
}
