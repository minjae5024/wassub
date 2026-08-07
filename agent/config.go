package main

import (
	"os"
	"time"

	"github.com/joho/godotenv"
)

type Config struct {
	ServerURL string
	Token     string
	Interval  time.Duration
	HealthURL string
}

const defaultInterval = 60 * time.Second

func LoadConfig() Config {
	_ = godotenv.Load()

	cfg := Config{
		ServerURL: os.Getenv("SSAFY_AGENT_SERVER_URL"),
		Token:     os.Getenv("SSAFY_AGENT_TOKEN"),
		Interval:  defaultInterval,
		HealthURL: os.Getenv("SSAFY_AGENT_HEALTH_URL"),
	}

	if raw := os.Getenv("SSAFY_AGENT_INTERVAL"); raw != "" {
		if d, err := time.ParseDuration(raw); err == nil {
			cfg.Interval = d
		}
	}

	return cfg
}
