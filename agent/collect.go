package main

import (
	"log"
	"time"

	"github.com/shirou/gopsutil/v4/cpu"
	"github.com/shirou/gopsutil/v4/disk"
	"github.com/shirou/gopsutil/v4/host"
	"github.com/shirou/gopsutil/v4/load"
	"github.com/shirou/gopsutil/v4/mem"
	"github.com/shirou/gopsutil/v4/net"
)

// Collect gathers system metrics. A single failing metric is logged and left
// at its zero value rather than aborting the whole sample.
func Collect(healthURL string) Metrics {
	m := Metrics{
		SampleID:     newSampleID(),
		AgentVersion: agentVersion,
		CollectedAt:  time.Now().UTC(),
	}

	if pct, err := cpu.Percent(time.Second, false); err != nil {
		log.Printf("collect: cpu.Percent failed: %v", err)
	} else if len(pct) > 0 {
		m.CPUPercent = pct[0]
	}

	if n, err := cpu.Counts(true); err != nil {
		log.Printf("collect: cpu.Counts failed: %v", err)
	} else {
		m.LogicalCPUCount = n
	}

	// 총량은 host 블록으로 간다. 같은 호출의 반환값을 재사용하므로 수집 비용이
	// 늘지 않는다.
	hostInfo := HostInfo{}

	if vm, err := mem.VirtualMemory(); err != nil {
		log.Printf("collect: mem.VirtualMemory failed: %v", err)
	} else {
		m.MemoryUsedPercent = vm.UsedPercent
		hostInfo.MemoryTotalBytes = vm.Total
	}

	if du, err := disk.Usage("/"); err != nil {
		log.Printf("collect: disk.Usage failed: %v", err)
	} else {
		m.DiskUsedPercent = du.UsedPercent
		hostInfo.DiskTotalBytes = du.Total
		hostInfo.DiskFstype = du.Fstype
	}

	if counters, err := net.IOCounters(false); err != nil {
		log.Printf("collect: net.IOCounters failed: %v", err)
	} else if len(counters) > 0 {
		m.NetworkRxBytesTotal = counters[0].BytesRecv
		m.NetworkTxBytesTotal = counters[0].BytesSent
	}

	if avg, err := load.Avg(); err != nil {
		log.Printf("collect: load.Avg failed: %v", err)
	} else {
		m.Load1, m.Load5, m.Load15 = avg.Load1, avg.Load5, avg.Load15
	}

	if info, err := host.Info(); err != nil {
		log.Printf("collect: host.Info failed: %v", err)
	} else {
		m.UptimeSeconds = info.Uptime
		hostInfo.Hostname = info.Hostname
		hostInfo.OS = info.OS
		hostInfo.Platform = info.Platform
		hostInfo.PlatformVersion = info.PlatformVersion
		hostInfo.KernelVersion = info.KernelVersion
		hostInfo.KernelArch = info.KernelArch
		hostInfo.Virtualization = info.VirtualizationSystem
		hostInfo.ProcessCount = info.Procs
	}

	// cpu.Info()는 코어마다 한 항목을 주지만 모델명은 전부 같다. 첫 항목만 쓴다.
	if infos, err := cpu.Info(); err != nil {
		log.Printf("collect: cpu.Info failed: %v", err)
	} else if len(infos) > 0 {
		hostInfo.CPUModel = infos[0].ModelName
	}

	m.Host = &hostInfo

	m.Containers = CollectContainers()
	m.HealthStatusCode, m.HealthLatencyMs = CheckHealth(healthURL)

	return m
}
