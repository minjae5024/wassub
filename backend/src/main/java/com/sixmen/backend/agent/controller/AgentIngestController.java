package com.sixmen.backend.agent.controller;

import com.sixmen.backend.agent.dto.AgentMetricRequest;
import com.sixmen.backend.agent.security.AgentTokenFilter;
import com.sixmen.backend.agent.service.AgentMetricIngestService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * EC2 에이전트가 호출하는 수집 엔드포인트.
 *
 * <p>인증은 {@link AgentTokenFilter}가 이미 끝냈다. 워크스페이스 ID는 request
 * attribute에서 읽는다 — body의 값을 쓰면 토큰 소유자가 남의 워크스페이스에 데이터를
 * 넣을 수 있다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/agents")
public class AgentIngestController {

    private final AgentMetricIngestService ingestService;

    @Operation(summary = "메트릭 수신",
            description = "에이전트가 60초 간격으로 호출한다. JWT가 아니라 "
                    + "Authorization: Bearer <에이전트 토큰>으로 인증한다.")
    @PostMapping("/metrics")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void ingest(HttpServletRequest request, @Valid @RequestBody AgentMetricRequest body) {
        Long workspaceId = (Long) request.getAttribute(AgentTokenFilter.WORKSPACE_ID_ATTRIBUTE);
        ingestService.ingest(workspaceId, body);
    }
}
