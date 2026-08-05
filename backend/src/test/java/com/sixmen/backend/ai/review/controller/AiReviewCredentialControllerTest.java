package com.sixmen.backend.ai.review.controller;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.repository.AiReviewJobRepository;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContext;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContextService;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AiReviewCredentialControllerTest {

    private static final String PATH = "/internal/ai-review/jobs/{jobId}/gitlab-credential";
    private static final String KEY_HEADER = "X-Internal-Api-Key";
    private static final String VALID_KEY = "test-internal-api-key";

    @Autowired private MockMvc mockMvc;
    @MockitoBean private AiReviewJobRepository repository;
    @MockitoBean private WorkspaceGitLabContextService contextService;

    private AiReviewJob submittedJob() {
        AiReviewJob job = AiReviewJob.create("job-1", "MR_REVIEW", 5L,
                Map.of("projectId", 1373907L, "mrIid", 112L, "headSha", "e66e4e0e"));
        job.markSubmitted();
        return job;
    }

    @Test
    @DisplayName("credential_SUBMITTED 작업_복호화한 PAT를 반환한다")
    void credential_submittedJob_returnsDecryptedPat() throws Exception {
        when(repository.findByJobId("job-1")).thenReturn(Optional.of(submittedJob()));
        when(contextService.resolveForInternalJob(5L))
                .thenReturn(new WorkspaceGitLabContext(1373907L, "glpat-secret"));

        mockMvc.perform(post(PATH, "job-1").header(KEY_HEADER, VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pat").value("glpat-secret"));
    }

    @Test
    @DisplayName("credential_존재하지 않는 jobId_404를 반환한다")
    void credential_unknownJobId_returnsNotFound() throws Exception {
        when(repository.findByJobId("nope")).thenReturn(Optional.empty());

        mockMvc.perform(post(PATH, "nope").header(KEY_HEADER, VALID_KEY))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("credential_아직 전달 전인 작업_403을 반환하고 PAT를 복호화하지 않는다")
    void credential_notSubmitted_returnsForbidden() throws Exception {
        // Why: FastAPI는 401/403이면 재시도 없이 즉시 FAILED로 끝낸다. 일시 오류(5xx)와 구분돼야 한다.
        AiReviewJob pending = AiReviewJob.create("job-2", "MR_REVIEW", 5L,
                Map.of("projectId", 1L, "mrIid", 1L, "headSha", "abc"));
        when(repository.findByJobId("job-2")).thenReturn(Optional.of(pending));

        mockMvc.perform(post(PATH, "job-2").header(KEY_HEADER, VALID_KEY))
                .andExpect(status().isForbidden());

        verify(contextService, never()).resolveForInternalJob(anyLong());
    }

    @Test
    @DisplayName("credential_내부 API 키 불일치_401을 반환한다")
    void credential_wrongInternalKey_returnsUnauthorized() throws Exception {
        mockMvc.perform(post(PATH, "job-1").header(KEY_HEADER, "wrong-key"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("credential_내부 API 키 누락_401을 반환한다")
    void credential_missingInternalKey_returnsUnauthorized() throws Exception {
        mockMvc.perform(post(PATH, "job-1"))
                .andExpect(status().isUnauthorized());
    }
}
