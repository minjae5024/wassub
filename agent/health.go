package main

import (
	"log"
	"net/http"
	"time"
)

// healthClient는 헬스체크 전용 클라이언트다. 리다이렉트를 따라가지 않는다 —
// 우리가 알고 싶은 것은 "지정한 URL이 무엇을 응답하는가"이고, 302를 따라가면
// 최종 목적지의 상태가 섞여 판정이 흐려진다.
var healthClient = &http.Client{
	Timeout: 3 * time.Second,
	CheckRedirect: func(*http.Request, []*http.Request) error {
		return http.ErrUseLastResponse
	},
}

// CheckHealth는 지정된 URL에 GET을 던져 상태 코드와 응답 시간(ms)을 반환한다.
// URL이 비어 있으면(미설정) 둘 다 nil을 반환해 "검사하지 않음"과 "검사 실패"를
// 구분한다.
//
// 검사 대상 URL은 설치 시점에 EC2 소유자가 인자로 넣은 고정값이다. 서버가
// 내려주는 값을 쓰지 않는 이유는 그 구조가 SSRF가 되기 때문이다 — 에이전트는
// EC2 내부에 있어서 IMDS(169.254.169.254) 같은 곳에 닿을 수 있다.
func CheckHealth(url string) (*int, *int) {
	if url == "" {
		return nil, nil
	}

	start := time.Now()
	resp, err := healthClient.Get(url)
	elapsed := int(time.Since(start).Milliseconds())

	if err != nil {
		// 대상이 죽은 것도 유의미한 관측 결과다. 상태 코드는 없지만 나머지
		// 메트릭 전송을 막지 않는다.
		log.Printf("health: %s unreachable: %v", url, err)
		return nil, &elapsed
	}
	defer resp.Body.Close()

	return &resp.StatusCode, &elapsed
}
