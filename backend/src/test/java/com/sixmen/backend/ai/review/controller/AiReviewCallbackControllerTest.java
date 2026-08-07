package com.sixmen.backend.ai.review.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.repository.AiReviewJobRepository;
import com.sixmen.backend.ai.review.service.AiReviewCallbackService;
import com.sixmen.backend.ai.review.service.AiReviewNoteService;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContextService;
import com.sixmen.backend.notification.event.AiReviewCompleted;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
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
class AiReviewCallbackControllerTest {

    private static final String PATH = "/internal/ai-review/callbacks";
    private static final String KEY_HEADER = "X-Internal-Api-Key";
    private static final String VALID_KEY = "test-internal-api-key";

    private static final String DONE_BODY = """
            {"jobId":"job-1","jobType":"MR_REVIEW",
             "target":{"projectId":1373907,"mrIid":112,"headSha":"e66e4e0e"},
             "status":"DONE","skipReason":null,"errorCode":null,
             "result":{"markdown":"## 리뷰","data":{}}}
            """;

    private static final String SKIPPED_BODY = """
            {"jobId":"job-1","jobType":"MR_REVIEW",
             "target":{"projectId":1373907,"mrIid":112,"headSha":"e66e4e0e"},
             "status":"DONE","skipReason":"no_files","errorCode":null,
             "result":{"markdown":"","data":{}}}
            """;

    private static final String FAILED_BODY = """
            {"jobId":"job-1","jobType":"MR_REVIEW",
             "target":{"projectId":1373907,"mrIid":112,"headSha":"e66e4e0e"},
             "status":"FAILED","skipReason":null,"errorCode":"CONTEXT_TOO_LONG",
             "result":{"markdown":"","data":{}}}
            """;

    @Autowired private MockMvc mockMvc;
    @MockitoBean private AiReviewCallbackService callbackService;
    @MockitoBean private AiReviewNoteService noteService;
    @MockitoBean private DashboardEventBus eventBus;
    @MockitoBean private AiReviewJobRepository repository;
    @MockitoBean private WorkspaceGitLabContextService contextService;

    private AiReviewJob jobWith(String skipReason, String errorCode) {
        AiReviewJob job = AiReviewJob.create("job-1", "MR_REVIEW", 5L,
                Map.of("projectId", 1373907L, "mrIid", 112L, "headSha", "e66e4e0e"));
        job.markSubmitted();
        job.applyResult(skipReason, errorCode, Map.of("markdown", "## 리뷰"));
        return job;
    }

    @Test
    @DisplayName("callback_리뷰 성공_note를 쓰고 SSE를 발행한다")
    void callback_reviewed_publishesNoteAndSse() throws Exception {
        when(callbackService.isSettled("job-1")).thenReturn(false);
        when(callbackService.saveResult(any())).thenReturn(jobWith(null, null));
        when(noteService.publish(any())).thenReturn(921L);

        mockMvc.perform(post(PATH).header(KEY_HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(DONE_BODY))
                .andExpect(status().isOk());

        verify(noteService).publish(any());
        verify(callbackService).markCompleted("job-1", 921L);
        verify(eventBus).publish(any(AiReviewCompleted.class));
    }

    @Test
    @DisplayName("callback_skipReason이 있음_note를 쓰지 않는다")
    void callback_skipped_doesNotPublishNote() throws Exception {
        when(callbackService.isSettled("job-1")).thenReturn(false);
        when(callbackService.saveResult(any())).thenReturn(jobWith("no_files", null));

        mockMvc.perform(post(PATH).header(KEY_HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(SKIPPED_BODY))
                .andExpect(status().isOk());

        verify(noteService, never()).publish(any());
        verify(callbackService, never()).markCompleted(anyString(), anyLong());
    }

    @Test
    @DisplayName("callback_리뷰 실패_note도 SSE도 발행하지 않는다")
    void callback_failed_publishesNeitherNoteNorSse() throws Exception {
        // Why: ai.review.completed는 "조회할 리뷰가 준비됐다"는 신호다. 실패한 job에 발행하면
        // 프런트가 존재하지 않는 리뷰를 조회하러 간다.
        when(callbackService.isSettled("job-1")).thenReturn(false);
        when(callbackService.saveResult(any())).thenReturn(jobWith(null, "CONTEXT_TOO_LONG"));

        mockMvc.perform(post(PATH).header(KEY_HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(FAILED_BODY))
                .andExpect(status().isOk());

        verify(noteService, never()).publish(any());
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("callback_skipReason이 있음_SSE를 발행하지 않는다")
    void callback_skipped_doesNotPublishSse() throws Exception {
        // 리뷰할 파일이 없어 note가 없다. 조회할 본문도 없으므로 알릴 이유가 없다.
        when(callbackService.isSettled("job-1")).thenReturn(false);
        when(callbackService.saveResult(any())).thenReturn(jobWith("no_files", null));

        mockMvc.perform(post(PATH).header(KEY_HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(SKIPPED_BODY))
                .andExpect(status().isOk());

        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("callback_이미 종결된 작업_멱등하게 무시하고 200을 반환한다")
    void callback_alreadySettled_isIdempotent() throws Exception {
        // Why: FastAPI가 최대 5회 재시도하므로 중복 수신이 정상 시나리오다.
        when(callbackService.isSettled("job-1")).thenReturn(true);

        mockMvc.perform(post(PATH).header(KEY_HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(DONE_BODY))
                .andExpect(status().isOk());

        verify(callbackService, never()).saveResult(any());
        verify(noteService, never()).publish(any());
    }

    @Test
    @DisplayName("callback_GitLab note 작성이 5xx_503을 반환해 FastAPI 재시도를 유도한다")
    void callback_noteWriteUnavailable_returns5xx() throws Exception {
        when(callbackService.isSettled("job-1")).thenReturn(false);
        when(callbackService.saveResult(any())).thenReturn(jobWith(null, null));
        when(noteService.publish(any())).thenThrow(
                new GitLabDashboardApiException(GitLabDashboardApiException.Reason.UNAVAILABLE));

        mockMvc.perform(post(PATH).header(KEY_HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(DONE_BODY))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    @DisplayName("callback_내부 API 키 불일치_401을 반환한다")
    void callback_wrongInternalKey_returnsUnauthorized() throws Exception {
        mockMvc.perform(post(PATH).header(KEY_HEADER, "wrong-key")
                        .contentType(MediaType.APPLICATION_JSON).content(DONE_BODY))
                .andExpect(status().isUnauthorized());
    }
}
