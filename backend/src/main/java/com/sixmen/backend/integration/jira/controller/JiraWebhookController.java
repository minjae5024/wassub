package com.sixmen.backend.integration.jira.controller;

import com.sixmen.backend.integration.jira.service.JiraWebhookReceiver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Jira 동적 웹훅 수신.
 *
 * <p><b>이 경로는 외부(Jira)에서 인증 없이 들어온다.</b> Jira 웹훅에는 서명 헤더가 없으므로 URL
 * 경로의 추측 불가능한 토큰이 유일한 발신자 검증 수단이다. {@code SecurityConfig}에서 이 경로를
 * 인증·CSRF 예외로 두되, 반드시 {@code /api/**} 규칙보다 <b>먼저</b> 선언해야 한다.
 *
 * <p><b>즉시 200을 돌려준다.</b> 응답이 느리면 Jira가 전달 실패로 간주하므로, 무거운 처리는
 * 비동기로 넘긴다.
 */
@Slf4j
@Tag(name = "Jira 웹훅")
@RestController
@RequestMapping("/api/jira/webhooks")
@RequiredArgsConstructor
public class JiraWebhookController {

    private final JiraWebhookReceiver receiver;

    @Operation(summary = "Jira 웹훅 수신",
            description = "경로 토큰으로 발신자를 검증하고, 이벤트 로그 적재와 캐시 무효화를 비동기로 넘긴다.")
    @PostMapping("/{token}")
    public ResponseEntity<Void> receive(@PathVariable String token, @RequestBody(required = false) String payload) {
        if (!receiver.isKnownToken(token)) {
            // 토큰 값은 로그에 남기지 않는다.
            log.warn("알 수 없는 토큰으로 웹훅이 들어왔습니다.");
            return ResponseEntity.notFound().build();
        }

        receiver.handle(token, payload);
        return ResponseEntity.ok().build();
    }
}
