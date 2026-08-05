package com.sixmen.backend.ai.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.domain.AiReviewJobStatus;
import com.sixmen.backend.ai.review.dto.AiReviewResponse;
import com.sixmen.backend.ai.review.repository.AiReviewJobRepository;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class AiReviewQueryServiceTest {

    @Mock private AiReviewJobRepository repository;
    @Mock private WorkspaceMemberRepository memberRepository;
    @InjectMocks private AiReviewQueryService queryService;

    private AiReviewJob completedJob() {
        AiReviewJob job = AiReviewJob.create("job-1", "MR_REVIEW", 5L,
                Map.of("projectId", 1373907L, "mrIid", 112L, "headSha", "e66e4e0e"));
        job.markSubmitted();
        job.applyResult(null, null, Map.of("markdown", "## 리뷰", "data", Map.of()));
        job.markCompleted(921L);
        return job;
    }

    @Test
    @DisplayName("getByJobId_멤버가 조회_리뷰 본문과 noteId를 반환한다")
    void getByJobId_member_returnsReviewBody() {
        when(memberRepository.existsByWorkspaceIdAndUserId(5L, 1L)).thenReturn(true);
        when(repository.findByJobId("job-1")).thenReturn(Optional.of(completedJob()));

        AiReviewResponse response = queryService.getByJobId(1L, 5L, "job-1");

        assertThat(response.jobId()).isEqualTo("job-1");
        assertThat(response.status()).isEqualTo(AiReviewJobStatus.COMPLETED);
        assertThat(response.mrIid()).isEqualTo(112L);
        assertThat(response.gitlabNoteId()).isEqualTo(921L);
        assertThat(response.review()).containsEntry("markdown", "## 리뷰");
    }

    @Test
    @DisplayName("getByJobId_워크스페이스 비멤버_403을 던진다")
    void getByJobId_notMember_throwsForbidden() {
        when(memberRepository.existsByWorkspaceIdAndUserId(5L, 99L)).thenReturn(false);

        assertThatThrownBy(() -> queryService.getByJobId(99L, 5L, "job-1"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("getByJobId_다른 워크스페이스의 작업_404를 던진다")
    void getByJobId_jobFromAnotherWorkspace_throwsNotFound() {
        // Why: 404로 숨긴다. 403을 주면 jobId를 바꿔가며 다른 워크스페이스에 어떤 리뷰가 있는지 알 수 있다.
        when(memberRepository.existsByWorkspaceIdAndUserId(7L, 1L)).thenReturn(true);
        when(repository.findByJobId("job-1")).thenReturn(Optional.of(completedJob()));

        assertThatThrownBy(() -> queryService.getByJobId(1L, 7L, "job-1"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("getByJobId_존재하지 않는 jobId_404를 던진다")
    void getByJobId_unknownJobId_throwsNotFound() {
        when(memberRepository.existsByWorkspaceIdAndUserId(5L, 1L)).thenReturn(true);
        when(repository.findByJobId("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> queryService.getByJobId(1L, 5L, "nope"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.NOT_FOUND);
    }
}
