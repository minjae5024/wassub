package com.sixmen.backend.ai.buildlog.repository;

import com.sixmen.backend.ai.review.domain.AiReviewJob;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 빌드 로그 분석 작업 조회. <b>{@code ai_review_jobs}를 MR 리뷰와 공유한다</b> —
 * {@link AiReviewJob}이 이미 job type에 무관하게 일반화돼 있다(ADR-0018 결정 5).
 *
 * <p><b>{@code AiReviewJobRepository}에 메서드를 더하지 않고 리포지토리를 따로 둔다.</b> 같은
 * 엔티티에 리포지토리가 둘이어도 Spring Data는 허용하며, 이렇게 하면 MR 리뷰 소유 파일을 한 줄도
 * 건드리지 않는다.
 */
public interface BuildLogAnalysisJobRepository extends JpaRepository<AiReviewJob, Long> {

    Optional<AiReviewJob> findByJobId(String jobId);

    /**
     * 빌드 한 건의 <b>가장 최근</b> 분석 작업을 찾는다.
     *
     * <p>3단 상세 조회가 매번 부르고, 분석 요청의 멱등 판정도 이 결과를 쓴다.
     *
     * <p><b>native 질의인 이유</b>: 식별자가 {@code target} jsonb 안에 있다(MR은 projectId/mrIid,
     * 빌드 로그는 jobName/buildNumber). JPQL로는 jsonb 안을 볼 수 없고, 워크스페이스의 작업을 전부
     * 읽어 자바에서 걸러내면 호버마다 표 전체를 읽는다.
     *
     * <p><b>H2에서는 실행되지 않는다</b> — {@code ->>}가 PostgreSQL 연산자다. 이 메서드를 쓰는
     * 서비스 테스트는 리포지토리를 mock한다. native 질의는 기동 시 검증되지 않으므로 컨텍스트
     * 로딩에는 영향이 없다.
     *
     * <p>{@code buildNumber}를 문자열로 받는 이유는 {@code ->>}가 text를 돌려주기 때문이다.
     */
    @Query(value = """
            SELECT * FROM ai_review_jobs
             WHERE workspace_id = :workspaceId
               AND job_type = :jobType
               AND target ->> 'jobName' = :jobName
               AND target ->> 'buildNumber' = :buildNumber
             ORDER BY id DESC
             LIMIT 1
            """, nativeQuery = true)
    Optional<AiReviewJob> findLatestByJobNameAndBuildNumber(@Param("workspaceId") Long workspaceId,
                                                           @Param("jobType") String jobType,
                                                           @Param("jobName") String jobName,
                                                           @Param("buildNumber") String buildNumber);
}
