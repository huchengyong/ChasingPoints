package observability

import (
	"strings"

	"github.com/zeromicro/go-zero/core/logx"
)

// authLogWriter 清理 go-zero JWT 鉴权失败日志。框架会把整个请求（含 Authorization 头与请求体）
// 写入 error.log 且没有关闭开关，这里只保留失败原因、请求方法和路径。
type authLogWriter struct {
	logx.Writer
}

// RedactAuthFailureLogs 包装当前日志 Writer，须在日志初始化之后调用。
func RedactAuthFailureLogs() {
	if writer := logx.Reset(); writer != nil {
		logx.SetWriter(authLogWriter{Writer: writer})
	}
}

func (w authLogWriter) Error(v any, fields ...logx.LogField) {
	if message, ok := v.(string); ok && strings.HasPrefix(message, "authorize failed: ") {
		reason, request, _ := strings.Cut(message, "\n=> ")
		requestLine, _, _ := strings.Cut(request, "\r\n")
		target, _, _ := strings.Cut(requestLine, " HTTP/")
		target, _, _ = strings.Cut(target, "?")
		v = reason + " => " + target
	}
	w.Writer.Error(v, fields...)
}
