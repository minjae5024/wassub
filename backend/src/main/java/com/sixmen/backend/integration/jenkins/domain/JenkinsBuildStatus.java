package com.sixmen.backend.integration.jenkins.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * job별 <b>최근</b> 빌드 결과. 이력은 남기지 않는다 — 빌드마다 이 행을 덮어쓴다(ADR-0014 결정 2).
 *
 * <p>{@code jenkins_job_injections}와 별도 테이블인 이유는 성격이 다르기 때문이다. 주입 기록은
 * "우리가 심었다"는 <b>우리 의도</b>이고 이 테이블은 "이렇게 끝났다"는 <b>외부에서 관측된 사실</b>이다.
 * 섞으면 주입을 해제해도 마지막 빌드 결과는 남아 있는 상태를 표현할 수 없다(ADR-0014 결정 3).
 */
@Entity
@Table(name = "jenkins_build_statuses",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_jenkins_build_status_workspace_job",
                columnNames = {"workspace_id", "job_full_name"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JenkinsBuildStatus {

    /**
     * {@code job_full_name} 컬럼 길이. 저장 전에 호출부가 이 값으로 검사한다.
     *
     * <p>Jenkins는 job 이름 길이를 제한하지 않는다(실측: 300자도 통과). 폴더 중첩과 멀티브랜치
     * 인코딩({@code /} → {@code %2F}, 3배)이 겹치면 초과가 가능하다.
     */
    public static final int JOB_FULL_NAME_MAX_LENGTH = 512;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    /**
     * Jenkins job full name. 폴더 안이면 {@code my-folder/be-ci} 형태다.
     *
     * <p>웹훅 페이로드의 {@code name}은 폴더 경로가 빠진 leaf 이름이라 폴더가 다른 동명 job이
     * 충돌한다. 최상위 {@code url}에서 되돌린 full name을 키로 쓴다(ADR-0014 결정 1).
     */
    @Column(name = "job_full_name", nullable = false, length = JOB_FULL_NAME_MAX_LENGTH)
    private String jobFullName;

    @Column(name = "build_number", nullable = false)
    private int buildNumber;

    /** Jenkins가 보낸 값 그대로. {@code hudson.model.Result}의 다섯 값 — {@code SUCCESS} | {@code FAILURE} | {@code UNSTABLE} | {@code NOT_BUILT} | {@code ABORTED} */
    @Column(name = "build_status", nullable = false, length = 32)
    private String buildStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public JenkinsBuildStatus(Long workspaceId, String jobFullName, int buildNumber, String buildStatus) {
        this.workspaceId = workspaceId;
        this.jobFullName = jobFullName;
        this.buildNumber = buildNumber;
        this.buildStatus = buildStatus;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    /** 더 최신 빌드 결과로 갱신한다. 역행 여부 판단은 호출부가 한다. */
    public void updateBuild(int buildNumber, String buildStatus) {
        this.buildNumber = buildNumber;
        this.buildStatus = buildStatus;
    }

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }
}
