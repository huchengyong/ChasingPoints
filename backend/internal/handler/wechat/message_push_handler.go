package wechat

import (
	"context"
	"errors"
	"io"
	"net/http"

	"chasing_points/internal/pkg/wechatmini"

	"github.com/zeromicro/go-zero/core/logx"
)

// MessagePushPath is the public WeChat message-push callback path.
const MessagePushPath = "/api/wechat/message-push"

const messagePushMaxBodyBytes = 64 << 10

// MessagePushHandler 处理微信配置服务器地址时的 GET 验证请求。
func MessagePushHandler(token string) http.HandlerFunc {
	verifier := wechatmini.MessagePushVerifier{Token: token}
	return func(w http.ResponseWriter, r *http.Request) {
		if token == "" {
			writeStatus(w, http.StatusServiceUnavailable)
			return
		}

		query := r.URL.Query()
		echostr := query.Get("echostr")
		if echostr == "" || !verifier.VerifySignature(query) {
			writeStatus(w, http.StatusForbidden)
			return
		}
		writeText(w, echostr)
	}
}

// MessageEventHandler 接收微信 POST 推送的事件，校验来源后交给 onEvent；处理失败返回 500，由微信重推。
func MessageEventHandler(verifier wechatmini.MessagePushVerifier, onEvent func(context.Context, *wechatmini.MediaCheckEvent) error) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if verifier.Token == "" {
			writeStatus(w, http.StatusServiceUnavailable)
			return
		}
		body, err := io.ReadAll(http.MaxBytesReader(w, r.Body, messagePushMaxBodyBytes))
		if err != nil {
			writeStatus(w, http.StatusBadRequest)
			return
		}

		event, err := verifier.ParseEvent(r.URL.Query(), body)
		if err != nil {
			logx.WithContext(r.Context()).Errorf("微信消息推送校验失败: %v", err)
			if errors.Is(err, wechatmini.ErrMessagePushSignature) {
				writeStatus(w, http.StatusForbidden)
				return
			}
			writeStatus(w, http.StatusBadRequest)
			return
		}
		if err := onEvent(r.Context(), event); err != nil {
			logx.WithContext(r.Context()).Errorf("微信消息推送处理失败: event=%s err=%v", event.Event, err)
			writeStatus(w, http.StatusInternalServerError)
			return
		}
		writeText(w, "success")
	}
}

func writeStatus(w http.ResponseWriter, code int) {
	http.Error(w, http.StatusText(code), code)
}

func writeText(w http.ResponseWriter, body string) {
	w.Header().Set("Content-Type", "text/plain; charset=utf-8")
	_, _ = w.Write([]byte(body))
}
