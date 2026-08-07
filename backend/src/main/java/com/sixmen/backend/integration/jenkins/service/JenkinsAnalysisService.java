package com.sixmen.backend.integration.jenkins.service;

import com.sixmen.backend.ai.buildlog.dto.BuildLogAnalysisResponse;
import com.sixmen.backend.ai.buildlog.service.BuildLogAnalysisJobService;
import com.sixmen.backend.ai.review.client.AiReviewJobClient;
import com.sixmen.backend.ai.review.client.dto.AiJobDispatchRequest;
import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.domain.AiReviewJobStatus;
import com.sixmen.backend.integration.jenkins.client.JenkinsClient;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildDetailResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsLogSnippetResponse;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.service.WorkspaceToolContextService;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 실패한 빌드의 콘솔 로그를 AI에 보내 원인 분석을 받는다.
 *
 * <p>흐름은 미리보기 → 전송 두 단계다. <b>사용자가 보낼 실제 문장을 보고 동의한 뒤에만 전송된다</b> —
 * 우리가 로그에서 실명이나 비밀값을 지워 주지 않으므로 사용자의 확인이 안전판이다(ADR-0018).
 *
 * <p><b>{@code @Transactional}을 붙이지 않는다.</b> Jenkins REST와 FastAPI 호출이 트랜잭션 안으로
 * 들어오면 DB 커넥션을 잡은 채 HTTP를 기다린다. DB 전이는 {@link BuildLogAnalysisJobService}가
 * 짧은 트랜잭션 여러 개로 나눠 맡는다({@code AiReviewDispatcher}와 같은 구조).
 *
 * <p><b>{@code @Async}로 빼지 않는다.</b> MR 리뷰의 디스패치는 GitLab 웹훅 수신 스레드에서 불려
 * 비동기가 필수지만, 이쪽은 사용자가 버튼을 누른 요청이다. 동기로 두면 전달 실패를 그 자리에서
 * 알릴 수 있고, FastAPI는 접수만 하고 즉시 202를 주므로 왕복이 짧다(LLM은 워커가 나중에 돈다).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JenkinsAnalysisService {

    /** 분석 대상이 되는 빌드 결과. 성공한 빌드에는 분석할 실패 원인이 없다. */
    private static final Set<String> ANALYZABLE_RESULTS = Set.of("FAILURE", "UNSTABLE");
    /**
     * 다시 요청해도 새 작업을 만들지 않는 상태.
     *
     * <p>버튼 연타로 같은 빌드가 중복 분석되는 것을 막는다. <b>유니크 제약을 걸지 않고 조회로
     * 막는다</b> — {@code ai_review_jobs}는 MR 리뷰와 공유하는 표라 제약을 더하는 편이 침습이 크다.
     *
     * <p>{@code FAILED}·{@code SKIPPED}는 여기 없다 — 실패한 분석은 다시 시도할 수 있어야 한다.
     */
    private static final Set<AiReviewJobStatus> ACTIVE_STATUSES = Set.of(
            AiReviewJobStatus.PENDING_DELIVERY, AiReviewJobStatus.SUBMITTED,
            AiReviewJobStatus.RESULT_RECEIVED, AiReviewJobStatus.COMPLETED);
    /** 계약의 {@code gitCommit} 예시가 8자다. 화면에도 짧은 해시를 쓴다. */
    private static final int SHORT_COMMIT_LENGTH = 8;
    /** 콘솔 로그 경로({@code .../console})에서 이 꼬리를 떼면 빌드 URL이 된다. */
    private static final String CONSOLE_SUFFIX = "console";

    private final WorkspaceToolContextService toolContextService;
    private final JenkinsConnectionRepository connectionRepository;
    private final OAuthTokenCipher cipher;
    private final JenkinsClient jenkinsClient;
    private final JenkinsBuildHistoryService buildHistoryService;
    private final BuildLogAnalysisJobService jobService;
    private final AiReviewJobClient jobClient;

    /**
     * AI에 보낼 로그를 미리 보여준다. <b>아무것도 전송하지 않는다.</b>
     *
     * <p>조회는 워크스페이스 멤버 전원에게 허용한다 — 같은 로그를 {@code logUrl}로 이미 볼 수 있고,
     * 빌드 이력·상세 조회와 같은 등급이다(ADR-0016 결정 4).
     *
     * @throws JenkinsApiException 연동이 없거나(404) job·빌드가 없거나(404) 호출에 실패한 경우
     */
    public JenkinsLogSnippetResponse preview(Long userId, Long workspaceId, String jobName,
                                             int buildNumber) {
        toolContextService.requireMember(userId, workspaceId);
        JenkinsLogSnippet snippet = fetchSnippet(workspaceId, jobName, buildNumber);
        return JenkinsLogSnippetResponse.from(jobName, buildNumber, snippet);
    }

    /**
     * 로그를 AI에 보내 분석 작업을 만든다. 사용자가 미리보기를 확인한 뒤 부른다.
     *
     * <p>같은 빌드에 진행 중이거나 이미 결과가 있는 작업이 있으면 <b>새로 만들지 않고 그것을
     * 돌려준다.</b> 빌드 로그는 불변이라 같은 빌드를 다시 분석할 이유가 없다.
     *
     * @throws JenkinsApiException 실패한 빌드가 아니거나(400) 로그가 비었거나(400) 조회에 실패한 경우
     */
    public BuildLogAnalysisResponse request(Long userId, Long workspaceId, String jobName,
                                           int buildNumber) {
        toolContextService.requireMember(userId, workspaceId);

        Optional<AiReviewJob> active = jobService.findLatest(workspaceId, jobName, buildNumber)
                .filter(job -> ACTIVE_STATUSES.contains(job.getStatus()));
        if (active.isPresent()) {
            log.debug("이미 진행 중이거나 끝난 분석을 돌려줍니다: job={}, build=#{}, status={}",
                    jobName, buildNumber, active.get().getStatus());
            return BuildLogAnalysisResponse.from(active.get());
        }

        // Why: 상세 조회가 메타데이터(커밋·브랜치·작성자)와 logUrl을 한 번에 준다. 변경집합이 빈
        // 빌드를 직전 빌드로 보완하는 규칙도 그쪽에 있어 여기서 다시 구현하지 않는다.
        JenkinsBuildDetailResponse detail =
                buildHistoryService.buildDetail(userId, workspaceId, jobName, buildNumber);
        requireFailedBuild(detail, jobName, buildNumber);

        JenkinsLogSnippet snippet = fetchSnippet(workspaceId, jobName, buildNumber);
        if (snippet.isEmpty()) {
            throw JenkinsApiException.logEmpty(jobName, buildNumber);
        }

        Map<String, Object> target = BuildLogAnalysisJobService.target(
                jobName, buildNumber, buildUrl(detail.logUrl()), shortCommit(detail.commitHash()),
                detail.targetBranch(), detail.commitAuthor());
        AiReviewJob job = jobService.create(workspaceId, target);

        boolean accepted = jobClient.dispatch(new AiJobDispatchRequest(
                job.getJobId(), BuildLogAnalysisJobService.JOB_TYPE, workspaceId,
                withLogSnippet(target, snippet)));
        if (!accepted) {
            log.warn("Jenkins 로그 분석 작업 전달에 실패했습니다: jobId={}, job={}, build=#{}",
                    job.getJobId(), jobName, buildNumber);
        }
        return BuildLogAnalysisResponse.from(jobService.markDelivered(job.getJobId(), accepted));
    }

    // ── 내부 유틸리티 ──────────────────────────────────────────────────────────

    /**
     * 콘솔 로그를 받아 AI에 보낼 본문을 고른다. <b>기본은 전문이다</b> — AI 파트가 전문을 받아
     * 자기들이 처리한다.
     *
     * <p>과대 로그는 읽기 상한과 앵커 추출로 해소되므로 실패로 다루지 않는다. 404와 연결 실패만
     * 예외가 되어 {@link JenkinsClient}가 그대로 올린다.
     */
    private JenkinsLogSnippet fetchSnippet(Long workspaceId, String jobName, int buildNumber) {
        JenkinsConnection connection = connectionRepository.findByWorkspaceId(workspaceId)
                .orElseThrow(JenkinsApiException::notConnected);
        String consoleText = jenkinsClient.fetchConsoleText(connection.getJenkinsUrl(),
                connection.getJenkinsUsername(), cipher.decrypt(connection.getEncryptedApiKey()),
                jobName, buildNumber);
        return JenkinsLogExtractor.forDispatch(consoleText);
    }

    /** 진행 중인 빌드와 성공한 빌드를 거른다. 진행 중이면 {@code result}가 {@code null}이다. */
    private void requireFailedBuild(JenkinsBuildDetailResponse detail, String jobName,
                                    int buildNumber) {
        if (detail.result() == null || !ANALYZABLE_RESULTS.contains(detail.result())) {
            throw JenkinsApiException.buildNotFailed(jobName, buildNumber);
        }
    }

    /**
     * 저장용 {@code target}에 로그를 얹어 전송용 본문을 만든다.
     *
     * <p><b>이 사본에만 로그가 담긴다.</b> 저장된 {@code target}은 그대로 남고, 콜백도 그것을
     * 덮어쓰지 않는다({@code AiReviewCallbackService.saveResult}는 결과만 반영한다). 그래서 우리 DB에
     * 로그가 남지 않는다 — AI 서비스의 {@code ai_job.target}에는 남는다(ADR-0018).
     */
    private static Map<String, Object> withLogSnippet(Map<String, Object> target,
                                                      JenkinsLogSnippet snippet) {
        Map<String, Object> dispatched = new LinkedHashMap<>(target);
        dispatched.put("logSnippet", snippet.text());
        return dispatched;
    }

    /** {@code .../123/console} → {@code .../123/}. 계약의 {@code buildUrl}이 이 모양이다. */
    private static String buildUrl(String logUrl) {
        if (logUrl == null || !logUrl.endsWith(CONSOLE_SUFFIX)) {
            return logUrl;
        }
        return logUrl.substring(0, logUrl.length() - CONSOLE_SUFFIX.length());
    }

    private static String shortCommit(String commitHash) {
        if (commitHash == null || commitHash.length() <= SHORT_COMMIT_LENGTH) {
            return commitHash;
        }
        return commitHash.substring(0, SHORT_COMMIT_LENGTH);
    }
}
