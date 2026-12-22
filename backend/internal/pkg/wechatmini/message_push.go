package wechatmini

import (
	"bytes"
	"crypto/aes"
	"crypto/cipher"
	"crypto/sha1"
	"crypto/subtle"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"encoding/xml"
	"errors"
	"net/url"
	"sort"
	"strings"
)

// EventMediaCheck 是图片、音频异步检测结果的推送事件名。
const EventMediaCheck = "wxa_media_check"

const (
	messagePushRandomSize = 16
	messagePushLengthSize = 4
	messagePushPadBlock   = 32
)

var (
	ErrMessagePushSignature = errors.New("wechat message push signature mismatch")
	ErrMessagePushPayload   = errors.New("wechat message push payload invalid")
)

// MediaCheckEvent 是微信推送的事件；非 wxa_media_check 事件只有 Event 有意义。
type MediaCheckEvent struct {
	Event   string             `json:"Event" xml:"Event"`
	TraceID string             `json:"trace_id" xml:"trace_id"`
	ErrCode int                `json:"errcode" xml:"errcode"`
	Result  ContentCheckResult `json:"result" xml:"result"`
}

// MessagePushVerifier 校验并解密微信消息推送，兼容明文与安全模式、JSON 与 XML 格式。
type MessagePushVerifier struct {
	Token          string
	EncodingAESKey string
	AppID          string
}

// VerifySignature 校验 URL 上的 signature，适用于服务器验证与明文模式。
func (v MessagePushVerifier) VerifySignature(query url.Values) bool {
	return v.matchSignature(query.Get("signature"), query.Get("timestamp"), query.Get("nonce"))
}

// ParseEvent 校验推送来源并返回事件；安全模式必须使用 msg_signature 校验密文。
func (v MessagePushVerifier) ParseEvent(query url.Values, body []byte) (*MediaCheckEvent, error) {
	var envelope struct {
		Encrypt string `json:"Encrypt" xml:"Encrypt"`
	}
	if err := unmarshalMessage(body, &envelope); err != nil {
		return nil, ErrMessagePushPayload
	}

	if envelope.Encrypt != "" {
		if !v.matchSignature(query.Get("msg_signature"), query.Get("timestamp"), query.Get("nonce"), envelope.Encrypt) {
			return nil, ErrMessagePushSignature
		}
		plain, err := v.decrypt(envelope.Encrypt)
		if err != nil {
			return nil, err
		}
		body = plain
	} else if !v.VerifySignature(query) {
		return nil, ErrMessagePushSignature
	}

	var event MediaCheckEvent
	if err := unmarshalMessage(body, &event); err != nil {
		return nil, ErrMessagePushPayload
	}
	return &event, nil
}

func (v MessagePushVerifier) matchSignature(signature string, parts ...string) bool {
	if v.Token == "" || signature == "" {
		return false
	}
	for _, part := range parts {
		if part == "" {
			return false
		}
	}
	parts = append(parts, v.Token)
	sort.Strings(parts)
	sum := sha1.Sum([]byte(strings.Join(parts, "")))
	return subtle.ConstantTimeCompare([]byte(hex.EncodeToString(sum[:])), []byte(signature)) == 1
}

// decrypt 解出 random(16B) + msg_len(4B) + msg + appid 中的 msg，并核对 appid。
func (v MessagePushVerifier) decrypt(encrypted string) ([]byte, error) {
	key, err := base64.StdEncoding.DecodeString(v.EncodingAESKey + "=")
	if err != nil || len(key) != 32 {
		return nil, ErrMessagePushPayload
	}
	data, err := base64.StdEncoding.DecodeString(encrypted)
	if err != nil || len(data) == 0 || len(data)%aes.BlockSize != 0 {
		return nil, ErrMessagePushPayload
	}
	block, err := aes.NewCipher(key)
	if err != nil {
		return nil, ErrMessagePushPayload
	}
	cipher.NewCBCDecrypter(block, key[:aes.BlockSize]).CryptBlocks(data, data)

	padding := int(data[len(data)-1])
	if padding < 1 || padding > messagePushPadBlock || padding > len(data) {
		return nil, ErrMessagePushPayload
	}
	data = data[:len(data)-padding]

	const headerSize = messagePushRandomSize + messagePushLengthSize
	if len(data) < headerSize {
		return nil, ErrMessagePushPayload
	}
	size := uint64(binary.BigEndian.Uint32(data[messagePushRandomSize:headerSize]))
	content := data[headerSize:]
	if size > uint64(len(content)) || string(content[size:]) != v.AppID {
		return nil, ErrMessagePushPayload
	}
	return content[:size], nil
}

func unmarshalMessage(body []byte, target any) error {
	if bytes.HasPrefix(bytes.TrimSpace(body), []byte("<")) {
		return xml.Unmarshal(body, target)
	}
	return json.Unmarshal(body, target)
}
