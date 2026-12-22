package wechatmini

import (
	"errors"
	"net/url"
	"strings"
	"testing"
)

// 密文、签名与密钥取自微信官方「消息推送」文档的安全模式示例。
const officialEncrypt = "+qdx1OKCy+5JPCBFWw70tm0fJGb2Jmeia4FCB7kao+/Q5c/ohsOzQHi8khUOb05JCpj0JB4RvQMkUyus8TPxLKJGQqcvZqzDpVzazhZv6JsXUnnR8XGT740XgXZUXQ7vJVnAG+tE8NUd4yFyjPy7GgiaviNrlCTj+l5kdfMuFUPpRSrfMZuMcp3Fn2Pede2IuQrKEYwKSqFIZoNqJ4M8EajAsjLY2km32IIjdf8YL/P50F7mStwntrA2cPDrM1kb6mOcfBgRtWygb3VIYnSeOBrebufAlr7F9mFUPAJGj04="

func officialVerifier() MessagePushVerifier {
	return MessagePushVerifier{Token: "AAAAA", EncodingAESKey: strings.Repeat("A", 43), AppID: "wxba5fad812f8e6fb9"}
}

func officialQuery() url.Values {
	return url.Values{
		"signature":     {"6c5c811b55cc85e0e1b54100749188c20beb3f5d"},
		"timestamp":     {"1714112445"},
		"nonce":         {"415670741"},
		"encrypt_type":  {"aes"},
		"msg_signature": {"046e02f8204d34f8ba5fa3b1db94908f3df2e9b3"},
	}
}

func TestParseEventDecryptsOfficialSecureModeSample(t *testing.T) {
	for name, body := range map[string]string{
		"json": `{"ToUserName":"gh_97417a04a28d","Encrypt":"` + officialEncrypt + `"}`,
		"xml":  `<xml><ToUserName><![CDATA[gh_97417a04a28d]]></ToUserName><Encrypt><![CDATA[` + officialEncrypt + `]]></Encrypt></xml>`,
	} {
		t.Run(name, func(t *testing.T) {
			event, err := officialVerifier().ParseEvent(officialQuery(), []byte(body))
			if err != nil {
				t.Fatalf("parse event: %v", err)
			}
			if event.Event != "debug_demo" {
				t.Fatalf("event = %q, want debug_demo", event.Event)
			}
		})
	}
}

func TestParseEventRejectsUntrustedSecurePayload(t *testing.T) {
	body := []byte(`{"Encrypt":"` + officialEncrypt + `"}`)

	query := officialQuery()
	query.Set("msg_signature", query.Get("signature"))
	if _, err := officialVerifier().ParseEvent(query, body); !errors.Is(err, ErrMessagePushSignature) {
		t.Fatalf("url signature must not authenticate ciphertext, got %v", err)
	}

	verifier := officialVerifier()
	verifier.AppID = "wx-other-app"
	if _, err := verifier.ParseEvent(officialQuery(), body); !errors.Is(err, ErrMessagePushPayload) {
		t.Fatalf("expected foreign appid to be rejected, got %v", err)
	}

	verifier = officialVerifier()
	verifier.EncodingAESKey = ""
	if _, err := verifier.ParseEvent(officialQuery(), body); !errors.Is(err, ErrMessagePushPayload) {
		t.Fatalf("expected missing aes key to be rejected, got %v", err)
	}
}

func TestParseEventReadsPlainMediaCheckResult(t *testing.T) {
	query := url.Values{
		"signature": {"899cf89e464efb63f54ddac96b0a0a235f53aa78"},
		"timestamp": {"1714037059"},
		"nonce":     {"486452656"},
	}
	for name, body := range map[string]string{
		"json": `{"Event":"wxa_media_check","trace_id":"trace-1","errcode":0,"result":{"suggest":"review","label":20002},"detail":[{"suggest":"pass"}]}`,
		"xml":  `<xml><Event><![CDATA[wxa_media_check]]></Event><trace_id><![CDATA[trace-1]]></trace_id><errcode>0</errcode><result><suggest><![CDATA[review]]></suggest><label>20002</label></result></xml>`,
	} {
		t.Run(name, func(t *testing.T) {
			event, err := officialVerifier().ParseEvent(query, []byte(body))
			if err != nil {
				t.Fatalf("parse event: %v", err)
			}
			if event.Event != EventMediaCheck || event.TraceID != "trace-1" || event.Result.Label != 20002 || event.Result.Passed() {
				t.Fatalf("unexpected event: %#v", event)
			}
		})
	}
}
