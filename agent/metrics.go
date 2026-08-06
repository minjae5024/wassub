package main

import (
	"crypto/rand"
	"fmt"
	"time"
)

type Metrics struct {
	SampleID            string    `json:"sampleId"`
	AgentVersion        string    `json:"agentVersion"`
	CollectedAt         time.Time `json:"collectedAt"`
	CPUPercent          float64   `json:"cpuPercent"`
	LogicalCPUCount     int       `json:"logicalCpuCount"`
	MemoryUsedPercent   float64   `json:"memoryUsedPercent"`
	DiskUsedPercent     float64   `json:"diskUsedPercent"`
	NetworkRxBytesTotal uint64    `json:"networkRxBytesTotal"`
	NetworkTxBytesTotal uint64    `json:"networkTxBytesTotal"`
	Load1               float64   `json:"load1"`
	Load5               float64   `json:"load5"`
	Load15              float64   `json:"load15"`
	UptimeSeconds       uint64    `json:"uptimeSeconds"`

	// 호스트 사양·식별 정보. 거의 변하지 않지만 매 샘플에 담는다 — 에이전트를
	// 무상태로 유지하기 위해서다. "한 번만 보냈는지"를 기억하려면 상태 파일이
	// 필요하고, 재시작하면 그 판단이 깨진다. 서버는 workspaces에 덮어쓴다.
	Host *HostInfo `json:"host"`

	// 헬스체크 결과. 미설정이면 둘 다 null이라 "검사 안 함"과 "검사 실패"가
	// 구분된다.
	HealthStatusCode *int `json:"healthStatusCode"`
	HealthLatencyMs  *int `json:"healthLatencyMs"`

	// 실행 중인 컨테이너 목록. Docker 미사용 환경에서는 빈 배열이다.
	Containers []Container `json:"containers"`
}

// HostInfo는 호스트의 사양과 신원이다. 퍼센트만으로는 "82%가 얼마나 심각한가"를
// 판단할 수 없어서 총량을 함께 보낸다 — 전체가 20GB인지 500GB인지에 따라 남은
// 여유가 다르다.
//
// IP·지리적 위치는 담지 않는다. 공인 IP를 알려면 IMDS(169.254.169.254)를 조회해야
// 하는데, health.go가 SSRF를 피하려고 URL을 설치 인자로 고정한 것과 정면으로
// 충돌한다. 서버는 메트릭 POST의 소스 IP로 이미 알 수 있다.
type HostInfo struct {
	Hostname         string `json:"hostname"`
	OS               string `json:"os"`              // ex: linux
	Platform         string `json:"platform"`        // ex: ubuntu
	PlatformVersion  string `json:"platformVersion"` // ex: 24.04
	KernelVersion    string `json:"kernelVersion"`
	KernelArch       string `json:"kernelArch"` // ex: x86_64
	Virtualization   string `json:"virtualization"`
	ProcessCount     uint64 `json:"processCount"`
	CPUModel         string `json:"cpuModel"`
	MemoryTotalBytes uint64 `json:"memoryTotalBytes"`
	DiskTotalBytes   uint64 `json:"diskTotalBytes"`
	DiskFstype       string `json:"diskFstype"`
}

// Container는 화면에 표시할 컨테이너 정보다. Docker Engine API 응답에서 필요한
// 필드만 골라 담는다.
type Container struct {
	Name      string `json:"name"`
	State     string `json:"state"`
	Status    string `json:"status"`
	Image     string `json:"image"`
	Ports     string `json:"ports"`
	CreatedAt int64  `json:"createdAt"`
}

const agentVersion = "0.3.0"

func newSampleID() string {
	b := make([]byte, 16)
	rand.Read(b)
	b[6] = (b[6] & 0x0f) | 0x40
	b[8] = (b[8] & 0x3f) | 0x80
	return fmt.Sprintf("%x-%x-%x-%x-%x", b[0:4], b[4:6], b[6:8], b[8:10], b[10:16])
}
