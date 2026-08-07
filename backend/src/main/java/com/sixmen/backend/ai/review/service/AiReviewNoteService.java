package com.sixmen.backend.ai.review.service;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabNoteRecord;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContext;
import com.sixmen.backend.integration.gitlab.service.WorkspaceGitLabContextService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * AI 리뷰 결과를 GitLab MR note로 게시한다.
 *
 * <p><b>트랜잭션을 열지 않는다.</b> 호출부가 짧은 트랜잭션 사이에서 이 메서드를 부른다 — DB
 * 커넥션을 잡은 채 GitLab을 기다리면 커넥션 풀이 마른다.
 *
 * <p>실패하면 {@code GitLabDashboardApiException}이 그대로 올라가 5xx가 되고, FastAPI가 5회
 * backoff로 재시도한다. Spring에 재시도 코드를 두지 않는 이유다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiReviewNoteService {

    /** AI가 쓴 note임을 식별하는 marker. 중복 작성 방지와 Note Hook 무시에 함께 쓴다. */
    public static final String MARKER_PREFIX = "<!-- ssagy-ai-review:";

    private static final String NOTE_HEADING = "## 🤖 AI 코드 리뷰";

    private final GitLabMergeRequestDashboardClient client;
    private final WorkspaceGitLabContextService contextService;

    /** note를 쓰고 noteId를 돌려준다. 같은 marker가 이미 있으면 쓰지 않고 그 id를 돌려준다. */
    public Long publish(AiReviewJob job) {
        WorkspaceGitLabContext context = contextService.resolveForInternalJob(job.getWorkspaceId());
        String marker = marker(job.getJobId());

        // Why: note 작성 성공 직후 상태 저장 전에 프로세스가 죽으면 재시도 시 두 번 달린다.
        // gitlabNoteId(1차 방어)는 그 경우 비어 있으므로 GitLab을 직접 조회해 확인한다.
        Long existing = findByMarker(context.accessToken(), job, marker);
        if (existing != null) {
            log.info("AI 리뷰 note가 이미 존재합니다: jobId={}, noteId={}", job.getJobId(), existing);
            return existing;
        }

        GitLabNoteRecord created = client.createNote(
                context.accessToken(), job.projectId(), job.mrIid(), body(job, marker));
        return created.noteId();
    }

    private Long findByMarker(String accessToken, AiReviewJob job, String marker) {
        return client.notes(accessToken, job.projectId(), job.mrIid()).stream()
                .filter(note -> note.body() != null && note.body().contains(marker))
                .map(GitLabNoteRecord::noteId)
                .findFirst()
                .orElse(null);
    }

    private String body(AiReviewJob job, String marker) {
        Map<String, Object> result = job.getReviewResult();
        Object markdown = result == null ? null : result.get("markdown");
        return NOTE_HEADING + "\n\n" + (markdown == null ? "" : markdown) + "\n\n" + marker;
    }

    private String marker(String jobId) {
        return MARKER_PREFIX + jobId + " -->";
    }
}
