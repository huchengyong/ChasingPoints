package main

import (
	"context"
	"net/http"
	"path"

	"chasing_points/internal/config"
	wechat "chasing_points/internal/handler/wechat"
	"chasing_points/internal/pkg/wechatmini"

	"github.com/zeromicro/go-zero/rest"
)

func withWechatMessagePushRoute(cfg config.Config, onEvent func(context.Context, *wechatmini.MediaCheckEvent) error) rest.StartOption {
	verifyHandler := wechat.MessagePushHandler(cfg.WechatMiniProgram.MessagePushToken)
	eventHandler := wechat.MessageEventHandler(wechatmini.MessagePushVerifier{
		Token:          cfg.WechatMiniProgram.MessagePushToken,
		EncodingAESKey: cfg.WechatMiniProgram.MessagePushEncodingAESKey,
		AppID:          cfg.WechatMiniProgram.AppId,
	}, onEvent)

	return func(server *http.Server) {
		next := server.Handler
		server.Handler = http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			if path.Clean(r.URL.Path) != wechat.MessagePushPath {
				next.ServeHTTP(w, r)
				return
			}

			switch r.Method {
			case http.MethodGet:
				verifyHandler.ServeHTTP(w, r)
			case http.MethodPost:
				eventHandler.ServeHTTP(w, r)
			default:
				w.Header().Set("Allow", http.MethodGet+", "+http.MethodPost)
				w.WriteHeader(http.StatusMethodNotAllowed)
			}
		})
	}
}
