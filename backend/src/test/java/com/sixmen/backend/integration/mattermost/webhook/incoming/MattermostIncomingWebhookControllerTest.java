package com.sixmen.backend.integration.mattermost.webhook.incoming;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.integration.mattermost.webhook.incoming.dto.MattermostIncomingWebhookRequest;
import com.sixmen.backend.global.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        value = MattermostIncomingWebhookController.class,
        properties = {
                "spring.security.oauth2.client.registration.gitlab.client-id=test-client-id",
                "spring.security.oauth2.client.registration.gitlab.client-secret=test-client-secret"
        })
@AutoConfigureMockMvc(addFilters = false)
class MattermostIncomingWebhookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MattermostIncomingWebhookService incomingWebhookService;

    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @Test
    void sendMessage_forwardsTextToService_andReturnsSuccessEnvelope() throws Exception {
        mockMvc.perform(post("/api/mattermost/webhook/incoming/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text": "안녕하세요"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200));

        verify(incomingWebhookService).sendMessage(new MattermostIncomingWebhookRequest("안녕하세요"));
    }

    @Test
    void sendMessage_blankText_returnsBadRequest_andDoesNotCallService() throws Exception {
        mockMvc.perform(post("/api/mattermost/webhook/incoming/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text": ""}
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(incomingWebhookService);
    }

    @Test
    void sendMessage_missingTextField_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/mattermost/webhook/incoming/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(incomingWebhookService);
    }
}
