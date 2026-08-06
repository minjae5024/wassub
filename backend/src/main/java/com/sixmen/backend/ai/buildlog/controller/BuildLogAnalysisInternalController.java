package com.sixmen.backend.ai.buildlog.controller;

import com.sixmen.backend.ai.review.client.dto.AiReviewCallbackRequest;
import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.domain.AiReviewJobStatus;
import com.sixmen.backend.ai.review.service.AiReviewCallbackService;
import com.sixmen.backend.notification.event.JenkinsAnalysisCompleted;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import jakarta.validation.Valid;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * FastAPI worker가 {@code X-Internal-Api-Key}로 호출하는 빌드 로그 분석 결과 수신부.
 *
 * <p><b>MR 리뷰의 콜백과 경로를 나눈 이유</b>: 후처리가 다르다 — MR은 GitLab note를 쓰고, 이쪽은
 * SSE만 발행한다. AI 파트가 {@code job_type}으로 경로를 갈라 보낸다
 * ({@code ai/jobs/spring_client.py}의 {@code _CALLBACK_PATHS}).
 *
 * <p>프론트용 조회 API({@code /api/**}, JWT)와 클래스를 분리한다 — 인가는 클래스가 아니라 URL
 * 경로로 판단되므로 한 클래스에 섞으면 어느 메서드가 어느 인증을 받는지 알 수 없다
 * ({@code AiReviewInternalController}와 같은 이유).
 *
 * <p><b>이 경로는 두 곳에 등록해야 열린다</b> — {@code InternalApiKeyFilter}(키 검증)와
 * {@code SecurityConfig}(JWT 필터 통과). 하나만 하면 401이거나 키 검증이 뚫린다.
 */
@Slf4j
@RestController
@RequestMapping("/internal/jenkins-analysis")
@RequiredArgsConstructor
public class BuildLogAnalysisInternalController {

    private final AiReviewCallbackService callbackService;
    private final DashboardEventBus eventBus;

    /**
     * 분석 결과 수신 → SSE. <b>전부 동기</b>다.
     *
     * <p>{@code @Async}로 빼지 않는 이유는 MR 리뷰와 같다 — 2xx를 보낸 뒤에는 실패를 알릴 방법이
     * 없다. 동기로 두면 예외가 5xx가 되어 FastAPI의 재시도(5회 backoff)가 그대로 동작한다.
     *
     * <p><b>결과 저장 뒤 곧바로 {@code COMPLETED}로 올린다.</b> {@code isSettled}가 걸러내는 집합은
     * {@code COMPLETED}·{@code SKIPPED}·{@code FAILED}이고 {@code RESULT_RECEIVED}는 들어 있지 않다.
     * {@code RESULT_RECEIVED}에서 멈추면 우리 2xx가 유실됐을 때 재전송이 전부 통과해 SSE가 중복
     * 발행된다. {@code gitlabNoteId}는 nullable이라 note 없이 {@code COMPLETED}로 올려도 무해하다.
     */
    @PostMapping("/callbacks")
    public ResponseEntity<Void> callback(@Valid @RequestBody AiReviewCallbackRequest request) {
        if (callbackService.isSettled(request.jobId())) {
            log.info("중복 callback을 무시합니다: jobId={}", request.jobId());
            return ResponseEntity.ok().build();
        }

        AiReviewJob job = callbackService.saveResult(request);

        // Why: 분석 본문이 있는 경우에만 알린다. FAILED·SKIPPED는 조회할 결과가 없으므로 발행하면
        // 프런트가 빈 카드를 열러 온다. 그 상태들은 이미 settled라 재전송도 걸러진다.
        if (job.getStatus() != AiReviewJobStatus.RESULT_RECEIVED) {
            return ResponseEntity.ok().build();
        }

        callbackService.markCompleted(job.getJobId(), null);
        publishCompleted(job);
        return ResponseEntity.ok().build();
    }

    /**
     * Why: SSE는 best-effort다. 발행 실패로 5xx를 주면 이미 저장된 결과를 FastAPI가 다시 보낸다.
     *
     * <p>{@code jobName}·{@code buildNumber}는 저장된 {@code target}에서 읽는다. jsonb를 다시 읽으면
     * Jackson이 작은 수를 {@code Integer}로 돌려주므로 {@code Number}로 받아 변환한다.
     */
    private void publishCompleted(AiReviewJob job) {
        try {
            eventBus.publish(new JenkinsAnalysisCompleted(
                    job.getWorkspaceId(), job.getJobId(), jobName(job), buildNumber(job),
                    Instant.now()));
        } catch (RuntimeException exception) {
            log.warn("빌드 로그 분석 완료 SSE 발행에 실패했습니다: jobId={}", job.getJobId(), exception);
        }
    }

    private static String jobName(AiReviewJob job) {
        Object jobName = job.getTarget().get("jobName");
        return jobName instanceof String text ? text : null;
    }

    private static int buildNumber(AiReviewJob job) {
        Object buildNumber = job.getTarget().get("buildNumber");
        return buildNumber instanceof Number number ? number.intValue() : 0;
    }
}
