package com.sixmen.backend.notification.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GitLabNoteEventTest {

    @Test
    @DisplayName("type은 gitlab.note이고 data에 코멘트 본문·작성자를 담지 않는다")
    void contract() {
        GitLabNoteEvent event =
                new GitLabNoteEvent(5L, 17L, 42L, "create", Instant.parse("2026-08-03T12:40:02Z"));

        assertThat(event.type()).isEqualTo("gitlab.note");
        assertThat(event.data()).isEqualTo(new GitLabNoteEvent.Data(17L, 42L, "create"));
        assertThat(GitLabNoteEvent.Data.class.getRecordComponents()).hasSize(3);
    }
}
