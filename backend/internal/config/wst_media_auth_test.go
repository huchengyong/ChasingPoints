package config

import (
	"os"
	"os/exec"
	"path/filepath"
	"testing"

	"github.com/zeromicro/go-zero/core/conf"
)

func loadRepoConfigYAMLForTest(t *testing.T) Config {
	t.Helper()
	t.Setenv("APP_PORT", "8898")
	t.Setenv("APP_ENV", "test")
	t.Setenv("REDIS_HOST", "127.0.0.1")
	t.Setenv("REDIS_PORT", "6379")

	yamlPath := filepath.Join("..", "..", "etc", "chasing_points-api.yaml")
	var cfg Config
	if err := conf.Load(yamlPath, &cfg, conf.UseEnv()); err != nil {
		t.Fatalf("load config yaml %s: %v", yamlPath, err)
	}
	return cfg
}

// TestWSTMediaAuthorizedEnvToggle runs each case in a fresh subprocess because go-zero's
// proc.Env caches environment variables for the lifetime of the process.
func TestWSTMediaAuthorizedEnvToggle(t *testing.T) {
	if mode := os.Getenv("WST_MEDIA_TEST_CHILD"); mode != "" {
		cfg := loadRepoConfigYAMLForTest(t)
		want := mode == "true"
		if cfg.WSTMediaAuthorized() != want {
			t.Fatalf("mode=%s: got WSTMediaAuthorized()=%v, want %v", mode, cfg.WSTMediaAuthorized(), want)
		}
		return
	}

	cases := []struct {
		name  string
		set   bool
		value string
		want  string
	}{
		{name: "unset defaults to false", set: false, want: "false"},
		{name: "explicit false", set: true, value: "false", want: "false"},
		{name: "explicit true", set: true, value: "true", want: "true"},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			cmd := exec.Command(os.Args[0], "-test.run=^TestWSTMediaAuthorizedEnvToggle$")
			env := make([]string, 0, len(os.Environ())+2)
			for _, kv := range os.Environ() {
				if len(kv) >= 21 && kv[:21] == "WST_MEDIA_AUTHORIZED=" {
					continue
				}
				env = append(env, kv)
			}
			if tc.set {
				env = append(env, "WST_MEDIA_AUTHORIZED="+tc.value)
			}
			env = append(env, "WST_MEDIA_TEST_CHILD="+tc.want)
			cmd.Env = env
			out, err := cmd.CombinedOutput()
			if err != nil {
				t.Fatalf("subprocess failed: %v\n%s", err, string(out))
			}
		})
	}
}
