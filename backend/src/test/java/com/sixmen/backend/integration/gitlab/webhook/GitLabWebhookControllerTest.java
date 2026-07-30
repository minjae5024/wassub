package com.sixmen.backend.integration.gitlab.webhook;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.integration.gitlab.webhook.dto.GitLabWebhookReceipt;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GitLabWebhookControllerTest {
    @Autowired private MockMvc mockMvc;
    @MockitoBean private GitLabWebhookReceiver receiver;

    @Test
    void acceptsUnauthenticatedWebhookPost() throws Exception {
        when(receiver.receive("Push Hook", "secret", "delivery-1", "{}"))
                .thenReturn(receipt(GitLabWebhookReceipt.Outcome.ACCEPTED));
        mockMvc.perform(post("/api/gitlab/webhooks").header("X-Gitlab-Event", "Push Hook")
                        .header("X-Gitlab-Token", "secret").header("X-Gitlab-Webhook-UUID", "delivery-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void keepsWebhookGetProtected() throws Exception {
        mockMvc.perform(get("/api/gitlab/webhooks")).andExpect(status().isUnauthorized());
    }

    private GitLabWebhookReceipt receipt(GitLabWebhookReceipt.Outcome outcome) {
        return new GitLabWebhookReceipt(outcome, "Push Hook", "delivery-1", 502L, 41L, null, null, null);
    }
}
