package main

import (
	"context"
	"encoding/json"
	"flag"
	"fmt"
	"log"
	"os"
	"os/signal"
	"syscall"
	"time"
)

func main() {
	printOnce := flag.Bool("print", false, "collect one sample and print it as JSON, without sending")
	sendOnce := flag.Bool("once", false, "collect and send one sample, then exit")
	showVersion := flag.Bool("version", false, "print the agent version and exit")
	flag.Parse()

	// 설치 스크립트가 "방금 깐 바이너리가 몇 버전인가"를 읽는 통로다. 설정을
	// 읽기 전에 처리한다 — 버전 확인은 환경변수와 무관해야 한다.
	if *showVersion {
		fmt.Println(agentVersion)
		return
	}

	cfg := LoadConfig()

	switch {
	case *printOnce:
		runPrint(cfg)
	case *sendOnce:
		runOnce(cfg)
	default:
		runLoop(cfg)
	}
}

func runPrint(cfg Config) {
	m := Collect(cfg.HealthURL)
	out, err := json.MarshalIndent(m, "", "  ")
	if err != nil {
		log.Fatalf("marshal metrics: %v", err)
	}
	fmt.Println(string(out))
}

func runOnce(cfg Config) {
	if cfg.ServerURL == "" {
		log.Fatal("SSAFY_AGENT_SERVER_URL is required for --once")
	}
	m := Collect(cfg.HealthURL)
	status, err := Send(context.Background(), cfg, m)
	if err != nil {
		log.Fatalf("send: %v", err)
	}
	fmt.Printf("collect: ok\nsend: %d\nsampleId: %s\n", status, m.SampleID)
}

func runLoop(cfg Config) {
	if cfg.ServerURL == "" {
		log.Fatal("SSAFY_AGENT_SERVER_URL is required")
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	log.Printf("ssafy-agent starting: server=%s interval=%s", cfg.ServerURL, cfg.Interval)

	tick := func() {
		m := Collect(cfg.HealthURL)
		status, err := Send(ctx, cfg, m)
		if err != nil {
			log.Printf("send failed: %v", err)
			return
		}
		log.Printf("sent sample %s: %d", m.SampleID, status)
	}

	tick()
	ticker := time.NewTicker(cfg.Interval)
	defer ticker.Stop()

	for {
		select {
		case <-ctx.Done():
			log.Println("shutting down")
			return
		case <-ticker.C:
			tick()
		}
	}
}
