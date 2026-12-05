package geocode

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"
)

const defaultAmapRegeoEndpoint = "https://restapi.amap.com/v3/geocode/regeo"

type Region struct {
	Province string
	City     string
	District string
}

type ReverseGeocoder interface {
	ReverseGeocode(ctx context.Context, latitude, longitude float64) (*Region, error)
}

type AmapRegeoClient struct {
	baseURL    string
	key        string
	signingKey string
	httpClient *http.Client
}

type amapRegeoResponse struct {
	Status    string          `json:"status"`
	Info      string          `json:"info"`
	Infocode  string          `json:"infocode"`
	Regeocode json.RawMessage `json:"regeocode"`
}

type amapRegeocodePayload struct {
	AddressComponent struct {
		Province amapText `json:"province"`
		City     amapText `json:"city"`
		District amapText `json:"district"`
	} `json:"addressComponent"`
}

func NewAmapRegeoClient(baseURL, key, signingKey string, timeout time.Duration) *AmapRegeoClient {
	if strings.TrimSpace(baseURL) == "" {
		baseURL = defaultAmapRegeoEndpoint
	}
	if timeout <= 0 {
		timeout = 5 * time.Second
	}

	return &AmapRegeoClient{
		baseURL:    baseURL,
		key:        key,
		signingKey: signingKey,
		httpClient: &http.Client{
			Timeout: timeout,
		},
	}
}

// ReverseGeocode 调用高德逆地理编码接口将 GCJ-02 坐标解析为省市区。
func (c *AmapRegeoClient) ReverseGeocode(ctx context.Context, latitude, longitude float64) (*Region, error) {
	params := map[string]string{
		"key":        c.key,
		"location":   strconv.FormatFloat(longitude, 'f', 6, 64) + "," + strconv.FormatFloat(latitude, 'f', 6, 64),
		"output":     "JSON",
		"extensions": "base",
	}
	if c.signingKey != "" {
		params["sig"] = amapSignature(params, c.signingKey)
	}

	queryURL, err := url.Parse(c.baseURL)
	if err != nil {
		return nil, NewProviderError(ErrorKindTemporary, requestErrorMessage(err))
	}

	query := queryURL.Query()
	for name, value := range params {
		query.Set(name, value)
	}
	queryURL.RawQuery = query.Encode()

	req, err := http.NewRequestWithContext(ctx, http.MethodGet, queryURL.String(), nil)
	if err != nil {
		return nil, NewProviderError(ErrorKindTemporary, requestErrorMessage(err))
	}

	resp, err := c.httpClient.Do(req)
	if err != nil {
		return nil, NewProviderError(ErrorKindTemporary, requestErrorMessage(err))
	}
	defer resp.Body.Close()

	if resp.StatusCode != http.StatusOK {
		return nil, NewProviderError(ErrorKindTemporary, fmt.Sprintf("amap http status %d", resp.StatusCode))
	}

	var payload amapRegeoResponse
	if err := json.NewDecoder(resp.Body).Decode(&payload); err != nil {
		return nil, NewProviderError(ErrorKindInvalidResponse, err.Error())
	}

	if payload.Status != "1" {
		return nil, NewProviderError(classifyAmapError(payload.Infocode), fmt.Sprintf("amap %s %s", payload.Infocode, payload.Info))
	}

	var regeocode amapRegeocodePayload
	if len(payload.Regeocode) == 0 || json.Unmarshal(payload.Regeocode, &regeocode) != nil {
		return nil, NewProviderError(ErrorKindInvalidResponse, "amap no regeo result")
	}

	province := strings.TrimSpace(string(regeocode.AddressComponent.Province))
	city := strings.TrimSpace(string(regeocode.AddressComponent.City))
	district := strings.TrimSpace(string(regeocode.AddressComponent.District))
	if province == "" {
		return nil, NewProviderError(ErrorKindInvalidResponse, "amap no regeo result")
	}

	return &Region{
		Province: province,
		City:     city,
		District: district,
	}, nil
}
