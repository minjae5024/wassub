package com.sixmen.backend.ai.buildlog.service;

import com.sixmen.backend.ai.buildlog.repository.BuildLogAnalysisJobRepository;
import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.global.exception.BusinessException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 빌드 로그 분석 작업의 <b>DB 상태 전이만</b> 담당한다. 외부 호출은 하지 않는다.
 *
 * <p><b>이 패키지에 있는 이유</b>: 여기 담긴 것은 AI 파트와의 계약이다 — job type 문자열,
 * {@code target}의 필드 이름, 상태 기계. Jenkins REST 호출과 로그 처리는 반대로
 * {@code integration/jenkins/}에 있다(ADR-0018).
 *
 * <p>{@code AiReviewDispatchService}와 역할이 같지만 <b>그 클래스를 쓰지 않는다</b> — 거기에는
 * {@code JOB_TYPE_MR_REVIEW}가 상수로 박혀 있고 {@code createJob(workspaceId, projectId, mrIid,
 * headSha)}가 MR을 전제한다. 분기를 끼워넣는 대신 진입점을 따로 둔다.
 *
 * <p>각 메서드가 곧 하나의 짧은 트랜잭션이다 — 호출부가 이들 사이에서 트랜잭션 없이 Jenkins·
 * FastAPI를 호출한다. DB 커넥션을 잡은 채 HTTP를 기다리면 커넥션 풀이 마른다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BuildLogAnalysisJobService {

    /**
     * FastAPI가 executor를 고르는 값. {@code ai/jobs/runner.py}의 {@code _EXECUTORS} 키와 같아야
     * 하고, 콜백 경로도 이 값으로 갈린다({@code ai/jobs/spring_client.py}의 {@code _CALLBACK_PATHS}).
     */
    public static final String JOB_TYPE = "JENKINS_FAILURE_ANALYSIS";

    private final BuildLogAnalysisJobRepository repository;

    /** 빌드 한 건의 가장 최근 분석 작업. 없으면 비어 있다. */
    public Optional<AiReviewJob> findLatest(Long workspaceId, String jobName, int buildNumber) {
        return repository.findLatestByJobNameAndBuildNumber(
                workspaceId, JOB_TYPE, jobName, String.valueOf(buildNumber));
    }

    /**
     * 작업을 {@code PENDING_DELIVERY}로 저장한다.
     *
     * <p><b>{@code target}에 로그를 넣지 않는다.</b> 저장되는 것은 식별자와 메타데이터뿐이고 로그는
     * 전송 요청에만 실린다 — 우리 DB에 로그를 보관하지 않기 위함이다(ADR-0018 결정 4).
     */
    @Transactional
    public AiReviewJob create(Long workspaceId, Map<String, Object> target) {
        return repository.save(
                AiReviewJob.create(UUID.randomUUID().toString(), JOB_TYPE, workspaceId, target));
    }

    /**
     * FastAPI 전달 결과를 확정한다. 재시도하지 않으므로 전달 실패는 곧 영구 실패다.
     *
     * <p>사용자가 버튼을 다시 누르면 새 작업이 만들어진다 — {@code FAILED}는 멱등 판정에서
     * "진행 중"으로 보지 않는다.
     */
    @Transactional
    public AiReviewJob markDelivered(String jobId, boolean accepted) {
        AiReviewJob job = repository.findByJobId(jobId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "분석 작업을 찾을 수 없습니다."));
        if (accepted) {
            job.markSubmitted();
        } else {
            job.markFailed("DISPATCH_FAILED");
        }
        return job;
    }

    /**
     * 저장용 {@code target}을 만든다. <b>필드 이름이 AI 파트와의 계약이다.</b>
     *
     * <p>Why: {@code Map.of}는 순서를 보장하지 않는다. jsonb를 눈으로 볼 일이 많아 키 순서를 고정한다.
     *
     * <p><b>{@code null} 값은 넣지 않는다.</b> 계약에서 필수는 {@code jobName}·{@code buildNumber}·
     * {@code logSnippet} 셋이고 나머지는 선택이다. 첫 빌드나 SCM 없는 job에서는 커밋 정보가 아예 없다.
     *
     * <p><b>{@code triggerUser}에 커밋 작성자를 넣는다.</b> Jenkins REST는 유발자를 주지 않는다
     * (ADR-0017 실측). 이름과 값이 어긋나므로 필드명 변경을 AI 파트에 제안해 뒀다.
     */
    public static Map<String, Object> target(String jobName, int buildNumber, String buildUrl,
                                             String gitCommit, String gitBranch,
                                             String commitAuthor) {
        Map<String, Object> target = new LinkedHashMap<>();
        target.put("jobName", jobName);
        target.put("buildNumber", buildNumber);
        putIfPresent(target, "buildUrl", buildUrl);
        putIfPresent(target, "gitCommit", gitCommit);
        putIfPresent(target, "gitBranch", gitBranch);
        putIfPresent(target, "triggerUser", commitAuthor);
        return target;
    }

    private static void putIfPresent(Map<String, Object> target, String key, String value) {
        if (value != null && !value.isBlank()) {
            target.put(key, value);
        }
    }
}
