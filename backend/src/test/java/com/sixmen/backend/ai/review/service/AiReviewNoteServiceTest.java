package com.sixmen.backend.ai.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabNoteRecord;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContext;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContextService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AiReviewNoteServiceTest {

    @Mock private GitLabMergeRequestDashboardClient client;
    @Mock private WorkspaceGitLabContextService contextService;
    @InjectMocks private AiReviewNoteService noteService;

    /** 기존 GitLabNoteRecord는 필드가 6개다. 이 테스트가 쓰는 두 개만 채운다. */
    private static GitLabNoteRecord note(Long id, String body) {
        return new GitLabNoteRecord(id, body, false, null, null, null);
    }

    private AiReviewJob reviewedJob() {
        AiReviewJob job = AiReviewJob.create("job-1", "MR_REVIEW", 5L,
                Map.of("projectId", 1373907L, "mrIid", 112L, "headSha", "e66e4e0e"));
        job.markSubmitted();
        job.applyResult(null, null, Map.of("markdown", "## 리뷰 결과", "data", Map.of()));
        return job;
    }

    @BeforeEach
    void setUp() {
        when(contextService.resolveForInternalJob(5L))
                .thenReturn(new WorkspaceGitLabContext(1373907L, "glpat-secret"));
    }

    @Test
    @DisplayName("publish_기존 note 없음_marker를 붙여 새 note를 작성한다")
    void publish_noExistingNote_createsNoteWithMarker() {
        when(client.notes("glpat-secret", 1373907L, 112L)).thenReturn(List.of());
        when(client.createNote(anyString(), anyLong(), anyLong(), anyString()))
                .thenReturn(note(921L, "..."));

        Long noteId = noteService.publish(reviewedJob());

        assertThat(noteId).isEqualTo(921L);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(client).createNote(anyString(), anyLong(), anyLong(), body.capture());
        assertThat(body.getValue()).contains("## 리뷰 결과");
        assertThat(body.getValue()).endsWith("<!-- ssagy-ai-review:job-1 -->");
    }

    @Test
    @DisplayName("publish_같은 marker의 note가 이미 있음_다시 쓰지 않고 기존 id를 돌려준다")
    void publish_markerAlreadyExists_reusesExistingNoteId() {
        // Why: note 작성 성공 직후 프로세스가 죽으면 상태 저장 전에 재시도가 온다. marker로 막는다.
        when(client.notes("glpat-secret", 1373907L, 112L)).thenReturn(List.of(
                note(900L, "사람 코멘트"),
                note(921L, "## 리뷰\n<!-- ssagy-ai-review:job-1 -->")));

        Long noteId = noteService.publish(reviewedJob());

        assertThat(noteId).isEqualTo(921L);
        verify(client, never()).createNote(anyString(), anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("publish_다른 job의 marker만 있음_새 note를 작성한다")
    void publish_differentJobMarker_createsNewNote() {
        when(client.notes("glpat-secret", 1373907L, 112L)).thenReturn(List.of(
                note(900L, "## 이전 리뷰\n<!-- ssagy-ai-review:other-job -->")));
        when(client.createNote(anyString(), anyLong(), anyLong(), anyString()))
                .thenReturn(note(922L, "..."));

        assertThat(noteService.publish(reviewedJob())).isEqualTo(922L);
    }
}
