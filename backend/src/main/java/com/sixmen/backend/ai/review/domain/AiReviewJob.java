package com.sixmen.backend.ai.review.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** GitLab MR 한 건에 대한 AI 리뷰 작업. Spring과 FastAPI가 {@code jobId}로 상호 참조한다. */
@Entity
@Table(name = "ai_review_jobs", indexes = {
        @Index(name = "idx_ai_review_job_job_id", columnList = "job_id", unique = true)
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiReviewJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 멱등 키. Spring이 UUID로 생성해 FastAPI에 넘긴다. */
    @Column(name = "job_id", nullable = false, unique = true)
    private String jobId;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    // Why: 작업 타입마다 식별자가 다르다(MR: projectId/mrIid/headSha, Jenkins: jobName/buildNumber).
    // 컬럼으로 늘리면 테이블이 sparse해지고 새 타입마다 스키마가 바뀐다. FastAPI ai_job.target과 같은 구조다.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "target", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> target;

    @Column(name = "job_type", nullable = false)
    private String jobType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AiReviewJobStatus status;

    @Column(name = "skip_reason", columnDefinition = "text")
    private String skipReason;

    @Column(name = "error_code", columnDefinition = "text")
    private String errorCode;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "review_result", columnDefinition = "jsonb")
    private Map<String, Object> reviewResult;

    /** GitLab note 작성 성공 시 채워진다. 중복 작성 판단의 1차 근거. */
    @Column(name = "gitlab_note_id")
    private Long gitlabNoteId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "result_received_at")
    private Instant resultReceivedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    private AiReviewJob(String jobId, String jobType, Long workspaceId, Map<String, Object> target) {
        this.jobId = requireText(jobId, "jobId");
        this.jobType = requireText(jobType, "jobType");
        this.workspaceId = Objects.requireNonNull(workspaceId, "workspaceId는 필수입니다.");
        this.target = Objects.requireNonNull(target, "target은 필수입니다.");
        this.status = AiReviewJobStatus.PENDING_DELIVERY;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static AiReviewJob create(String jobId, String jobType, Long workspaceId,
                                     Map<String, Object> target) {
        return new AiReviewJob(jobId, jobType, workspaceId, target);
    }

    /** FastAPI가 202로 접수했다. */
    public void markSubmitted() {
        this.status = AiReviewJobStatus.SUBMITTED;
        this.submittedAt = Instant.now();
        touch();
    }

    /** 영구 실패. 전달 실패와 callback의 FAILED 모두 여기로 온다. */
    public void markFailed(String errorCode) {
        this.status = AiReviewJobStatus.FAILED;
        this.errorCode = errorCode;
        touch();
    }

    /** callback 결과를 반영한다. skip은 실패가 아니지만 note를 쓰지 않으므로 별도 상태로 둔다. */
    public void applyResult(String skipReason, String errorCode, Map<String, Object> result) {
        this.skipReason = skipReason;
        this.errorCode = errorCode;
        this.reviewResult = result;
        this.resultReceivedAt = Instant.now();
        if (errorCode != null) {
            this.status = AiReviewJobStatus.FAILED;
        } else if (skipReason != null) {
            this.status = AiReviewJobStatus.SKIPPED;
        } else {
            this.status = AiReviewJobStatus.RESULT_RECEIVED;
        }
        touch();
    }

    /** GitLab note 작성 완료. */
    public void markCompleted(Long noteId) {
        this.status = AiReviewJobStatus.COMPLETED;
        this.gitlabNoteId = noteId;
        this.completedAt = Instant.now();
        touch();
    }

    // Why: JSONB를 다시 읽으면 Jackson이 작은 수를 Integer로 돌려준다. (Long) 캐스팅은 ClassCastException.
    public Long projectId() {
        return ((Number) target.get("projectId")).longValue();
    }

    public Long mrIid() {
        return ((Number) target.get("mrIid")).longValue();
    }

    public String headSha() {
        return (String) target.get("headSha");
    }

    private void touch() {
        this.updatedAt = Instant.now();
    }

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }
}
