package com.sixmen.backend.integration.jenkins.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 우리가 웹훅 엔드포인트를 주입한 Jenkins job 기록.
 *
 * <p><b>레코드의 존재가 곧 "주입했다"는 뜻이다.</b> 별도 상태 컬럼을 두지 않는다
 * (ADR-0011 결정 2).
 *
 * <p><b>이 표는 진실이 아니라 우리 의도의 기록이다.</b> 진실은 Jenkins의 job 설정이므로 주입
 * 요청을 처리할 때 항상 실제 상태와 대조한다 — ADR-0011 결정 1과
 * {@link com.sixmen.backend.integration.jenkins.service.JenkinsJobInjectionService} 참조.
 */
@Entity
@Table(
        name = "jenkins_job_injections",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_jenkins_job_injections_workspace_job",
                columnNames = {"workspace_id", "job_full_name"})
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JenkinsJobInjection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 워크스페이스 ID. {@code jenkins_connections}와 같은 방식으로 워크스페이스에 귀속시킨다.
     *
     * <p>연동 레코드의 FK가 아니라 workspaceId를 직접 두는 이유: 재연동하면
     * {@code JenkinsConnection}은 갱신되지만(같은 행 유지) 주입 기록은 그대로 유효해야 한다.
     * 연동을 해제하면 주입 기록도 함께 지운다.
     */
    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    /** Jenkins job의 fullName. 폴더 안에 있으면 {@code folder/job} 형태다. */
    @Column(name = "job_full_name", nullable = false, length = 512)
    private String jobFullName;

    /**
     * Groovy 스크립트가 분류한 아이템 종류 (FREESTYLE / PIPELINE / MATRIX / MAVEN / OTHER).
     *
     * <p>Why: 문자열로 두는 이유는 ADR-0011 결정 3 참조 — 종류 목록이 사용자의 Jenkins에 깔린
     * 플러그인에 달려 있어 Java enum으로 굳히면 새 값이 올 때 조회가 깨진다.
     */
    @Column(name = "item_type", nullable = false, length = 64)
    private String itemType;

    @Column(name = "injected_at", nullable = false)
    private Instant injectedAt;

    @Builder
    private JenkinsJobInjection(Long workspaceId, String jobFullName, String itemType) {
        this.workspaceId = workspaceId;
        this.jobFullName = jobFullName;
        this.itemType = itemType;
        this.injectedAt = Instant.now();
    }

    /** 재주입(drift 복구) 시 주입 시각과 아이템 종류를 갱신한다. */
    public void reinjected(String itemType) {
        this.itemType = itemType;
        this.injectedAt = Instant.now();
    }
}
