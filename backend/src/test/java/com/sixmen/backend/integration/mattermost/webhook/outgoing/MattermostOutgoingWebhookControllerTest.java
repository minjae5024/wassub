package com.sixmen.backend.integration.mattermost.webhook.outgoing;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.integration.mattermost.webhook.outgoing.dto.MattermostOutgoingWebhookRequest;
import com.sixmen.backend.global.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        value = MattermostOutgoingWebhookController.class,
        properties = {
                "spring.security.oauth2.client.registration.gitlab.client-id=test-client-id",
                "spring.security.oauth2.client.registration.gitlab.client-secret=test-client-secret"
        })
@AutoConfigureMockMvc(addFilters = false)
class MattermostOutgoingWebhookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MattermostOutgoingWebhookService outgoingWebhookService;

    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @Test
    void handleTrigger_validToken_returnsOk_andDelegatesToService() throws Exception {
        when(outgoingWebhookService.isValidToken("correct-token")).thenReturn(true);

        mockMvc.perform(post("/api/mattermost/webhook/outgoing")
                        .param("token", "correct-token")
                        .param("channel_id", "channel-1")
                        .param("user_name", "hjw")
                        .param("trigger_word", "/wassub")
                        .param("text", "/wassub"))
                .andExpect(status().isOk());

        verify(outgoingWebhookService).handleTrigger(new MattermostOutgoingWebhookRequest(
                "correct-token", null, null, "channel-1", null, null, null, null, "hjw", "/wassub", "/wassub"
        ));
    }

    @Test
    void handleTrigger_invalidToken_returnsUnauthorized_andDoesNotDelegate() throws Exception {
        when(outgoingWebhookService.isValidToken("wrong-token")).thenReturn(false);

        mockMvc.perform(post("/api/mattermost/webhook/outgoing")
                        .param("token", "wrong-token"))
                .andExpect(status().isUnauthorized());

        verify(outgoingWebhookService, never()).handleTrigger(any());
    }

    @Test
    void handleTrigger_missingToken_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/mattermost/webhook/outgoing"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(outgoingWebhookService);
    }
}
