package com.sixmen.backend.notification.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GitLabMergeRequestEventTest {

    @Test
    @DisplayName("type은 gitlab.merge_request이고 data는 식별자와 action만 담는다")
    void contract() {
        GitLabMergeRequestEvent event =
                new GitLabMergeRequestEvent(5L, 17L, 42L, "update", Instant.parse("2026-08-03T12:34:56Z"));

        assertThat(event.type()).isEqualTo("gitlab.merge_request");
        assertThat(event.workspaceId()).isEqualTo(5L);
        assertThat(event.data()).isEqualTo(new GitLabMergeRequestEvent.Data(17L, 42L, "update"));
    }
}
