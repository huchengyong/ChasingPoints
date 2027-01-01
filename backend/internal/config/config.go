package config

import (
	"github.com/zeromicro/go-zero/rest"
)

type Config struct {
	rest.RestConf

	// 应用环境：local, dev, prod
	AppEnv string `json:",env=APP_ENV,default=local"`

	// JWT配置
	Auth struct {
		AccessSecret  string
		AccessExpire  int64
		RefreshExpire int64 `json:",default=2592000"`
	}

	// 管理后台配置
	Admin struct {
		SetupToken string `json:",env=ADMIN_SETUP_TOKEN,optional"`
	}

	// 合规收口配置
	Compliance ComplianceConfig

	// 生产安全边界配置
	Security SecurityConfig

	// MySQL配置
	MySQL struct {
		DataSource string
	}

	// Redis配置
	Redis struct {
		Host     string
		Password string
		DB       int
	}

	// 阿里云短信配置
	AliSms struct {
		AccessKeyId     string
		AccessKeySecret string
		SignName        string
		TemplateCode    string
		Endpoint        string
	}

	// 推送配置
	UniPush struct {
		AppId        string `json:",env=UNIPUSH_APP_ID,default="`
		AppKey       string `json:",env=UNIPUSH_APP_KEY,default="`
		MasterSecret string `json:",env=UNIPUSH_MASTER_SECRET,default="`
		Enabled      bool   `json:",env=UNIPUSH_ENABLED,default=false"`
	}

	// 七牛上传配置
	Qiniu struct {
		AccessKey    string `json:",env=QINIU_ACCESS_KEY,optional"`
		SecretKey    string `json:",env=QINIU_SECRET_KEY,optional"`
		Bucket       string `json:",env=QINIU_BUCKET,optional"`
		UploadUrl    string `json:",env=QINIU_UPLOAD_URL,default=https://up-z2.qiniup.com"`
		PublicDomain string `json:",env=QINIU_PUBLIC_DOMAIN,optional"`
	}

	// 球馆地理解析配置
	Geocode struct {
		WorkerEnabled    bool   `json:",env=GEOCODE_WORKER_ENABLED,default=true"`
		PollIntervalMs   int    `json:",env=GEOCODE_POLL_INTERVAL_MS,default=3000"`
		RequestTimeoutMs int    `json:",env=GEOCODE_REQUEST_TIMEOUT_MS,default=5000"`
		MaxAttempts      int    `json:",env=GEOCODE_MAX_ATTEMPTS,default=5"`
		BatchSize        int    `json:",env=GEOCODE_BATCH_SIZE,default=5"`
		AutoPublish      bool   `json:",env=GEOCODE_AUTO_PUBLISH,default=true"`
		Provider         string `json:",env=GEOCODE_PROVIDER,default=amap"`
		AmapKey          string `json:",env=AMAP_WEB_SERVICE_KEY,optional"`
		AmapSigningKey   string `json:",env=AMAP_WEB_SERVICE_SIGNING_KEY,optional"`
	}

	WSTSync WSTSyncConfig

	SeasonLifecycle SeasonLifecycleConfig

	Ranking RankingConfig

	Observability ObservabilityConfig

	CompetitiveReadModel CompetitiveReadModelConfig

	// 支付宝支付配置
	Alipay struct {
		AppId      int64
		PrivateKey string
		PublicKey  string
		PublicCert string
		AppCert    string
		RootCert   string
		NotifyUrl  string
		ReturnUrl  string
		Charset    string
		SignType   string
	}

	// 微信支付配置
	WechatPay struct {
		AppId      int64
		MchId      int64
		ApiKey     string
		SerialNo   string
		ApiV3Key   string
		PrivateKey string
		NotifyUrl  string
	}

	// 微信小程序登录配置
	WechatMiniProgram struct {
		AppId                     string
		AppSecret                 string
		RequestTimeoutMs          int `json:",default=5000"`
		MessagePushToken          string
		MessagePushEncodingAESKey string
	}
}

type WSTSyncConfig struct {
	Enabled            bool `json:",env=WST_SYNC_ENABLED,default=true"`
	IntervalMinutes    int  `json:",env=WST_SYNC_INTERVAL_MINUTES,default=720"`
	LookbackDays       int  `json:",env=WST_SYNC_LOOKBACK_DAYS,default=30"`
	LookaheadDays      int  `json:",env=WST_SYNC_LOOKAHEAD_DAYS,default=7"`
	Publish            bool `json:",env=WST_SYNC_PUBLISH,default=true"`
	HotEnabled         bool `json:",env=WST_SYNC_HOT_ENABLED,default=true"`
	HotIntervalMinutes int  `json:",env=WST_SYNC_HOT_INTERVAL_MINUTES,default=15"`
	HotLookbackDays    int  `json:",env=WST_SYNC_HOT_LOOKBACK_DAYS,default=2"`
	HotLookaheadDays   int  `json:",env=WST_SYNC_HOT_LOOKAHEAD_DAYS,default=7"`
	// MediaAuthorized 控制公开赛程接口是否允许返回官方 WST 封面图与球员头像。
	// 默认 false（未授权时返回无侵权默认图），取得授权后改为 true 即刻生效。
	MediaAuthorized bool `json:",env=WST_MEDIA_AUTHORIZED,default=false"`
}

func (c Config) WSTMediaAuthorized() bool {
	return c.WSTSync.MediaAuthorized
}

type SeasonLifecycleConfig struct {
	Enabled       bool   `json:",env=SEASON_LIFECYCLE_ENABLED,default=false"`
	AnchorDate    string `json:",env=SEASON_LIFECYCLE_ANCHOR_DATE,optional"`
	InitialNumber int    `json:",env=SEASON_LIFECYCLE_INITIAL_NUMBER,default=1"`
	CycleMonths   int    `json:",env=SEASON_LIFECYCLE_CYCLE_MONTHS,default=1"`
	Timezone      string `json:",env=SEASON_LIFECYCLE_TIMEZONE,default=Asia/Shanghai"`
}

type RankingConfig struct {
	// RatingV2StartDate 为排位规则 V2 的生效日期（YYYY-MM-DD，按赛季业务时区的 00:00），必须是赛季起点。
	RatingV2StartDate string `json:",env=RANKING_RATING_V2_START_DATE,optional"`
	// RatingV2StartAt 为排位规则 V2 的即时生效时刻（RFC3339，如 2026-10-20T18:00:00+08:00），与生效日期二选一。
	// 即时生效不要求对齐赛季起点：切换时点之前的当前赛季仍按旧赛季口径结算。两项都留空则保持旧规则。
	RatingV2StartAt string `json:",env=RANKING_RATING_V2_START_AT,optional"`
}

type ObservabilityConfig struct {
	SlowSQLThresholdMs int `json:",env=OBSERVABILITY_SLOW_SQL_THRESHOLD_MS,default=500"`
}

type CompetitiveReadModelConfig struct {
	// ReadMode must remain disabled until completed_at backfill, rebuild and audit converge.
	ReadMode string `json:",env=COMPETITIVE_READ_MODEL_READ_MODE,default=disabled"`
}
