package com.sixmen.backend.global.controller;

import io.swagger.v3.oas.annotations.Operation;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 프로세스 생존 확인용 엔드포인트.
 *
 * <p>경로가 {@code /api} 아래인 이유: nginx는 {@code /api}만 백엔드로 프록시하고 나머지
 * ({@code location /})는 Next.js로 보낸다. {@code /health}에 두면 프론트가 응답해서
 * 백엔드 상태와 무관한 200이 돌아온다 — 헬스체크로서는 최악의 실패 방식이라, 죽은 것을
 * 살아 있다고 보고한다.
 *
 * <p>{@code SecurityConfig.PUBLIC_PATHS}에 등록되어 인증 없이 응답한다. 노출되는 정보는
 * {@code {"status":"UP"}} 한 줄뿐이다. 에이전트의 기본 헬스체크 대상
 * ({@code AGENT_DEFAULT_HEALTH_URL})이 이 경로를 가리키므로 공개여야 한다.
 *
 * <p>blue-green 배포로 호스트 포트가 오가기 때문에 이 경로를 nginx 경유로 두는 것이
 * 중요하다. {@code 127.0.0.1:<port>}로는 배포마다 대상이 바뀌어 고정할 수 없다.
 *
 * <p>actuator를 쓰지 않는 이유: 의존성 추가와 인가 설정 확장이 따라오는데 얻는 것은
 * 응답 body의 모양뿐이다. DB 연결 상태 등이 실제로 필요해지면 그때 도입한다.
 */
@RestController
public class HealthController {

    @Operation(summary = "헬스체크", description = "프로세스가 살아 있으면 200 UP.")
    @GetMapping("/api/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }
}
