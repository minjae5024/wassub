package com.sixmen.backend.integration.jira.repository;

import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.jira.entity.WebhookStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JiraConnectionDetailRepository extends JpaRepository<JiraConnectionDetail, Long> {

    Optional<JiraConnectionDetail> findByOwnerId(Long ownerId);

    /** 웹훅 수신 시 발신자 검증에 쓴다. */
    Optional<JiraConnectionDetail> findByWebhookToken(String webhookToken);

    boolean existsByWebhookToken(String webhookToken);

    /**
     * 만료 갱신 대상 조회. Jira 전용 테이블이라 provider 조건이 필요 없다.
     *
     * <p><b>소유자 조건이 없는 전역 조회</b>라 스케줄러 전용이다. 사용자 요청을 처리하는 경로에서
     * 쓰면 남의 연동까지 반환된다 — 실제로 웹훅 점검 API가 이런 조회를 그대로 응답에 실어
     * 노출된 적이 있다. 사용자 스코프 조회는 {@link #findByOwnerId}를 쓴다.
     */
    List<JiraConnectionDetail> findByWebhookStatus(WebhookStatus webhookStatus);
}
