package main

import (
	"context"
	"encoding/json"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"sort"
	"strings"
	"time"
)

// dockerSocket은 Docker Engine API의 유닉스 소켓 경로다. macOS의 OrbStack/Docker
// Desktop도 이 경로에 심볼릭 링크를 두므로 EC2와 같은 값으로 동작한다.
const dockerSocket = "/var/run/docker.sock"

// dockerClient는 유닉스 소켓으로 Docker Engine API를 호출한다. Docker SDK를
// 의존성으로 추가하지 않고 net/http의 DialContext만 바꿔 쓴다 — 우리가 필요한
// 것은 GET /containers/json 하나뿐이다.
var dockerClient = &http.Client{
	Timeout: 3 * time.Second,
	Transport: &http.Transport{
		DialContext: func(ctx context.Context, _, _ string) (net.Conn, error) {
			return (&net.Dialer{}).DialContext(ctx, "unix", dockerSocketPath())
		},
	},
}

func dockerSocketPath() string {
	if p := os.Getenv("SSAFY_AGENT_DOCKER_SOCKET"); p != "" {
		return p
	}
	return dockerSocket
}

// dockerContainer는 GET /containers/json 응답에서 우리가 쓰는 필드만 담는다.
// Id/Labels/Mounts/NetworkSettings 등은 화면에 쓰이지 않아 의도적으로 버린다.
type dockerContainer struct {
	Names   []string `json:"Names"`
	State   string   `json:"State"`
	Status  string   `json:"Status"`
	Image   string   `json:"Image"`
	Created int64    `json:"Created"`
	Ports   []struct {
		PrivatePort int    `json:"PrivatePort"`
		PublicPort  int    `json:"PublicPort"`
		Type        string `json:"Type"`
	} `json:"Ports"`
}

// CollectContainers는 실행 중인 컨테이너 목록을 반환한다. Docker가 없거나 소켓에
// 접근할 수 없으면 빈 슬라이스를 반환한다 — Collect()의 부분 실패 허용 방침과
// 같다. Docker를 쓰지 않는 EC2도 나머지 메트릭은 정상 수집된다.
func CollectContainers() []Container {
	req, err := http.NewRequest(http.MethodGet, "http://docker/containers/json", nil)
	if err != nil {
		log.Printf("collect: build docker request failed: %v", err)
		return []Container{}
	}

	resp, err := dockerClient.Do(req)
	if err != nil {
		// 소켓 부재(Docker 미사용)가 가장 흔한 경로다. 경고 한 줄만 남긴다.
		log.Printf("collect: docker unavailable: %v", err)
		return []Container{}
	}
	defer resp.Body.Close()

	if resp.StatusCode != http.StatusOK {
		log.Printf("collect: docker returned %d", resp.StatusCode)
		return []Container{}
	}

	var raw []dockerContainer
	if err := json.NewDecoder(resp.Body).Decode(&raw); err != nil {
		log.Printf("collect: decode docker response failed: %v", err)
		return []Container{}
	}

	out := make([]Container, 0, len(raw))
	for _, c := range raw {
		out = append(out, Container{
			Name:      containerName(c.Names),
			State:     c.State,
			Status:    c.Status,
			Image:     c.Image,
			Ports:     formatPorts(c),
			CreatedAt: c.Created,
		})
	}

	// 이름순으로 고정한다. Docker가 주는 순서는 보장이 없어서, 정렬하지 않으면
	// 내용이 같아도 매 샘플 JSON이 달라지고 화면의 목록 순서가 흔들린다.
	sort.Slice(out, func(i, j int) bool { return out[i].Name < out[j].Name })
	return out
}

// containerName은 Docker가 주는 "/name" 형태에서 선행 슬래시를 떼어낸다.
// Names는 배열이지만 실질적으로 첫 원소가 표시 이름이다.
func containerName(names []string) string {
	if len(names) == 0 {
		return ""
	}
	return strings.TrimPrefix(names[0], "/")
}

// formatPorts는 포트 매핑을 "8081->8080/tcp" 형태의 문자열로 만든다.
// PublicPort가 0인(외부에 노출되지 않은) 항목은 내부 포트만 표시한다.
// IPv4/IPv6로 같은 매핑이 두 번 오므로 중복을 제거한다.
func formatPorts(c dockerContainer) string {
	seen := make(map[string]bool)
	parts := make([]string, 0, len(c.Ports))
	for _, p := range c.Ports {
		var s string
		if p.PublicPort == 0 {
			s = fmt.Sprintf("%d/%s", p.PrivatePort, p.Type)
		} else {
			s = fmt.Sprintf("%d->%d/%s", p.PublicPort, p.PrivatePort, p.Type)
		}
		if !seen[s] {
			seen[s] = true
			parts = append(parts, s)
		}
	}
	return strings.Join(parts, ", ")
}
