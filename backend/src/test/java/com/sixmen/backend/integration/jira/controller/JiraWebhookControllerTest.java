package com.sixmen.backend.integration.jira.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.integration.jira.service.JiraWebhookReceiver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 웹훅 수신 엔드포인트.
 *
 * <p><b>dev 프로파일을 켜지 않는다.</b> 실제 배포 환경과 같은 조건에서 이 경로가 인증 없이 열려
 * 있는지 확인해야 하기 때문이다. dev를 켜면 {@code /api/jira/**}가 통째로 열려 있어 웹훅 예외
 * 규칙이 동작하는지 알 수 없다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class JiraWebhookControllerTest {

    private static final String PAYLOAD = """
            { "webhookEvent": "jira:issue_updated", "issue": { "key": "S15P11A502-4" } }
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JiraWebhookReceiver receiver;

    @Test
    @DisplayName("★ 인증 없이도 수신된다 (Jira는 우리 JWT를 갖고 있지 않다)")
    void acceptsUnauthenticatedRequest() throws Exception {
        when(receiver.isKnownToken("valid-token")).thenReturn(true);

        mockMvc.perform(post("/api/jira/webhooks/valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PAYLOAD))
                .andExpect(status().isOk());

        verify(receiver).handle("valid-token", PAYLOAD);
    }

    @Test
    @DisplayName("알 수 없는 토큰은 404로 막고 캐시를 건드리지 않는다")
    void rejectsUnknownToken() throws Exception {
        when(receiver.isKnownToken(anyString())).thenReturn(false);

        mockMvc.perform(post("/api/jira/webhooks/bogus-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PAYLOAD))
                .andExpect(status().isNotFound());

        verify(receiver, never()).handle(anyString(), anyString());
    }

    @Test
    @DisplayName("본문이 없어도 200을 돌려준다 (Jira의 연결 확인 요청)")
    void acceptsEmptyBody() throws Exception {
        when(receiver.isKnownToken("valid-token")).thenReturn(true);

        mockMvc.perform(post("/api/jira/webhooks/valid-token"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("위젯 API는 여전히 인증을 요구한다 (웹훅 예외가 너무 넓지 않은지)")
    void widgetApiStillRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/api/jira/boards/1/sprint-dashboard"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("★ 웹훅 경로에 열려 있는 것은 POST 수신뿐이다 (GET은 인증 필요)")
    void onlyPostIsPublicUnderWebhookPath() throws Exception {
        // 예전에는 /api/jira/webhooks/** 가 모든 메서드에 대해 열려 있어, 이 아래에 추가된
        // 점검용 GET 엔드포인트가 인증 없이 공개돼 버렸다. 메서드까지 좁혔는지 고정한다.
        mockMvc.perform(get("/api/jira/webhooks/anything"))
                .andExpect(status().isUnauthorized());
    }
}
