package com.sixmen.backend.integration.jenkins.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.response.ErrorResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

/**
 * 수신 경로에 담긴 검증 토큰이 로그·응답에 남지 않는지 <b>실제 스프링 컨텍스트</b>에서 검증한다.
 *
 * <p>단위 호출로는 이 advice가 전역 핸들러보다 먼저 잡히는지 알 수 없다. 우선순위가 뒤집히면
 * 토큰이 그대로 노출되므로 MockMvc로 실제 예외 처리 경로를 태운다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class JenkinsWebhookExceptionHandlerTest {

    private static final String CANARY_TOKEN = "canary-token-must-not-leak";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("연동이 없는 워크스페이스의 수신 요청은 401로 거부하고 경로의 토큰을 가린다")
    void handleResponseStatus_whenTokenRejected_masksTokenInResponseAndLog(CapturedOutput output) throws Exception {
        // given — 연동 기록이 없는 워크스페이스라 토큰 검증에서 401이 된다
        long unknownWorkspaceId = 999_999L;

        // when
        mockMvc.perform(post("/api/workspaces/{workspaceId}/jenkins/webhook/{secret}",
                        unknownWorkspaceId, CANARY_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                // then
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.path")
                        .value("/api/workspaces/" + unknownWorkspaceId + "/jenkins/webhook/***"));

        assertThat(output).doesNotContain(CANARY_TOKEN);
    }

    @Test
    @DisplayName("토큰을 경로에 싣지 않는 엔드포인트는 경로를 그대로 남긴다")
    void handleResponseStatus_whenPathHasNoToken_keepsPath() {
        // given
        String connectPath = "/api/workspaces/1/jenkins/connect";
        MockHttpServletRequest request = new MockHttpServletRequest("POST", connectPath);

        // when
        ResponseEntity<ErrorResponse> response = new JenkinsWebhookExceptionHandler().handleResponseStatus(
                new ResponseStatusException(HttpStatus.CONFLICT, "이미 연동돼 있습니다."), request);

        // then
        assertThat(response.getBody().path()).isEqualTo(connectPath);
    }
}
