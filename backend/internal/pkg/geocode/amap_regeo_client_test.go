package geocode

import (
	"context"
	"errors"
	"net/http"
	"testing"
	"time"
)

func TestAmapRegeoClientSuccess(t *testing.T) {
	client := NewAmapRegeoClient("https://example.com/regeo", "amap-key-value", "amap-secret-value", 2*time.Second)
	client.httpClient.Transport = roundTripFunc(func(r *http.Request) (*http.Response, error) {
		query := r.URL.Query()
		if got := query.Get("key"); got != "amap-key-value" {
			t.Fatalf("expected key=amap-key-value, got %s", got)
		}
		if got := query.Get("location"); got != "121.507572,31.234583" {
			t.Fatalf("expected location=121.507572,31.234583, got %s", got)
		}
		if got := query.Get("output"); got != "JSON" {
			t.Fatalf("expected output=JSON, got %s", got)
		}
		if got := query.Get("extensions"); got != "base" {
			t.Fatalf("expected extensions=base, got %s", got)
		}

		params := make(map[string]string, len(query))
		for name := range query {
			if name == "sig" {
				continue
			}
			params[name] = query.Get(name)
		}
		if got, expected := query.Get("sig"), amapSignature(params, "amap-secret-value"); got != expected {
			t.Fatalf("expected sig %s, got %s", expected, got)
		}

		return jsonResponse(`{"status":"1","info":"OK","infocode":"10000","regeocode":{"addressComponent":{"province":" 广东省 ","city":" 深圳市 ","district":" 南山区 "}}}`), nil
	})

	region, err := client.ReverseGeocode(context.Background(), 31.234583, 121.507572)
	if err != nil {
		t.Fatalf("expected nil error, got %v", err)
	}
	if region.Province != "广东省" || region.City != "深圳市" || region.District != "南山区" {
		t.Fatalf("unexpected region %#v", region)
	}
}

func TestAmapRegeoClientMunicipalityReturnsEmptyCity(t *testing.T) {
	client := NewAmapRegeoClient("https://example.com/regeo", "amap-key-value", "", 2*time.Second)
	client.httpClient.Transport = roundTripFunc(func(r *http.Request) (*http.Response, error) {
		if _, ok := r.URL.Query()["sig"]; ok {
			t.Fatalf("expected no sig without signing key, got %s", r.URL.Query().Get("sig"))
		}
		return jsonResponse(`{"status":"1","info":"OK","infocode":"10000","regeocode":{"addressComponent":{"province":"北京市","city":[],"district":"东城区"}}}`), nil
	})

	region, err := client.ReverseGeocode(context.Background(), 39.928353, 116.416357)
	if err != nil {
		t.Fatalf("expected nil error, got %v", err)
	}
	if region.Province != "北京市" || region.City != "" || region.District != "东城区" {
		t.Fatalf("unexpected municipality region %#v", region)
	}
}

func TestAmapRegeoClientAuthError(t *testing.T) {
	client := NewAmapRegeoClient("https://example.com/regeo", "bad-key", "", 2*time.Second)
	client.httpClient.Transport = roundTripFunc(func(r *http.Request) (*http.Response, error) {
		return jsonResponse(`{"status":"0","info":"INVALID_USER_KEY","infocode":"10001"}`), nil
	})

	_, err := client.ReverseGeocode(context.Background(), 31.234583, 121.507572)
	var providerErr *ProviderError
	if !errors.As(err, &providerErr) || providerErr.Kind != ErrorKindAuth {
		t.Fatalf("expected auth error, got %v", err)
	}
}

func TestAmapRegeoClientInvalidRegeocode(t *testing.T) {
	tests := []struct {
		name string
		body string
	}{
		{
			name: "regeocode 为空数组",
			body: `{"status":"1","info":"OK","infocode":"10000","regeocode":[]}`,
		},
		{
			name: "province 为空",
			body: `{"status":"1","info":"OK","infocode":"10000","regeocode":{"addressComponent":{"province":[],"city":[],"district":[]}}}`,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			client := NewAmapRegeoClient("https://example.com/regeo", "amap-key-value", "", 2*time.Second)
			client.httpClient.Transport = roundTripFunc(func(r *http.Request) (*http.Response, error) {
				return jsonResponse(tc.body), nil
			})

			_, err := client.ReverseGeocode(context.Background(), 31.234583, 121.507572)
			var providerErr *ProviderError
			if !errors.As(err, &providerErr) || providerErr.Kind != ErrorKindInvalidResponse {
				t.Fatalf("expected invalid_response error, got %v", err)
			}
		})
	}
}

func TestAmapRegeoClientHTTPServerError(t *testing.T) {
	client := NewAmapRegeoClient("https://example.com/regeo", "amap-key-value", "", 2*time.Second)
	client.httpClient.Transport = roundTripFunc(func(r *http.Request) (*http.Response, error) {
		return &http.Response{
			StatusCode: http.StatusInternalServerError,
			Body:       http.NoBody,
			Header:     make(http.Header),
		}, nil
	})

	_, err := client.ReverseGeocode(context.Background(), 31.234583, 121.507572)
	var providerErr *ProviderError
	if !errors.As(err, &providerErr) || providerErr.Kind != ErrorKindTemporary {
		t.Fatalf("expected temporary error, got %v", err)
	}
}
