package com.sixmen.backend.integration.gitlab.webhook;

import static org.mockito.Mockito.verify;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GitLabWebhookControllerTest {
    @Autowired private MockMvc mockMvc;
    @MockitoBean private GitLabWebhookReceiver receiver;

    @Test
    void acceptsUnauthenticatedWebhookPost() throws Exception {
        when(receiver.receive("Merge Request Hook", "secret", null, "delivery-1", "{}"))
                .thenReturn(receipt(GitLabWebhookReceipt.Outcome.ACCEPTED));
        mockMvc.perform(hook(null, "delivery-1")).andExpect(status().isNoContent());
    }

    @Test
    void passesIdempotencyKeyToReceiver() throws Exception {
        when(receiver.receive("Merge Request Hook", "secret", "idem-1", "delivery-1", "{}"))
                .thenReturn(receipt(GitLabWebhookReceipt.Outcome.ACCEPTED));

        mockMvc.perform(hook("idem-1", "delivery-1")).andExpect(status().isNoContent());

        verify(receiver).receive("Merge Request Hook", "secret", "idem-1", "delivery-1", "{}");
    }

    @Test
    void hidesProjectExistenceBehindUniformUnauthorized() throws Exception {
        when(receiver.receive("Merge Request Hook", "secret", "idem-2", "delivery-2", "{}"))
                .thenReturn(receipt(GitLabWebhookReceipt.Outcome.INVALID_SECRET));
        when(receiver.receive("Merge Request Hook", "secret", "idem-3", "delivery-3", "{}"))
                .thenReturn(receipt(GitLabWebhookReceipt.Outcome.UNKNOWN_PROJECT));

        mockMvc.perform(hook("idem-2", "delivery-2")).andExpect(status().isUnauthorized());
        mockMvc.perform(hook("idem-3", "delivery-3")).andExpect(status().isUnauthorized());
    }

    @Test
    void keepsAcceptedDuplicateAndIgnoredAsNoContent() throws Exception {
        when(receiver.receive("Merge Request Hook", "secret", "accepted", "accepted", "{}"))
                .thenReturn(receipt(GitLabWebhookReceipt.Outcome.ACCEPTED));
        when(receiver.receive("Merge Request Hook", "secret", "duplicate", "duplicate", "{}"))
                .thenReturn(receipt(GitLabWebhookReceipt.Outcome.DUPLICATE));
        when(receiver.receive("Merge Request Hook", "secret", "ignored", "ignored", "{}"))
                .thenReturn(receipt(GitLabWebhookReceipt.Outcome.IGNORED_EVENT));

        mockMvc.perform(hook("accepted", "accepted")).andExpect(status().isNoContent());
        mockMvc.perform(hook("duplicate", "duplicate")).andExpect(status().isNoContent());
        mockMvc.perform(hook("ignored", "ignored")).andExpect(status().isNoContent());
    }

    @Test
    void mapsInvalidPayloadToBadRequest() throws Exception {
        when(receiver.receive("Merge Request Hook", "secret", "invalid", "invalid", "{}"))
                .thenReturn(receipt(GitLabWebhookReceipt.Outcome.INVALID_PAYLOAD));

        mockMvc.perform(hook("invalid", "invalid")).andExpect(status().isBadRequest());
    }

    @Test
    void keepsWebhookGetProtected() throws Exception {
        mockMvc.perform(get("/api/gitlab/webhooks")).andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder hook(String idempotencyKey, String webhookUuid) {
        MockHttpServletRequestBuilder request = post("/api/gitlab/webhooks")
                .header("X-Gitlab-Event", "Merge Request Hook")
                .header("X-Gitlab-Token", "secret")
                .header("X-Gitlab-Webhook-UUID", webhookUuid)
                .contentType(MediaType.APPLICATION_JSON).content("{}");
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return request;
    }

    private GitLabWebhookReceipt receipt(GitLabWebhookReceipt.Outcome outcome) {
        return new GitLabWebhookReceipt(outcome, "Merge Request Hook", "delivery-1", 502L, 41L, 42L, "update");
    }
}
